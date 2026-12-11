package com.ilusi.layar

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.media.MediaPlayer
import android.net.Uri
import android.opengl.GLSurfaceView
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings as AndroidSettings
import android.view.Surface
import android.view.WindowManager
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat

class OverlayService : Service() {

    private val main = Handler(Looper.getMainLooper())
    private lateinit var wm: WindowManager
    private lateinit var prefs: Prefs
    private var glView: GLSurfaceView? = null
    private var renderer: IllusionRenderer? = null
    private var player: MediaPlayer? = null
    private var surface: Surface? = null
    private var settings = Settings()
    private var overlayLp: WindowManager.LayoutParams? = null

    private val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
        main.post { onSettingsChanged() }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        prefs = Prefs(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_TOGGLE -> {
                togglePause()
                return START_NOT_STICKY
            }
        }

        startForegroundCompat()

        if (!AndroidSettings.canDrawOverlays(this)) {
            Toast.makeText(this, "Izin tampil di atas aplikasi lain belum diberikan", Toast.LENGTH_LONG).show()
            stopSelf()
            return START_NOT_STICKY
        }
        if (glView == null) {
            settings = prefs.load()
            createOverlay()
            prefs.sp.registerOnSharedPreferenceChangeListener(listener)
            OverlayState.running = true
            OverlayState.paused = false
        }
        return START_NOT_STICKY
    }

    private fun createOverlay() {
        val r = IllusionRenderer(
            onSurface = { s -> main.post { attachSurface(s) } },
            requestRender = { glView?.requestRender() },
        )
        applyToRenderer(r)

        val view = GLSurfaceView(this).apply {
            setEGLContextClientVersion(2)
            setEGLConfigChooser(8, 8, 8, 8, 0, 0)
            holder.setFormat(PixelFormat.TRANSLUCENT)
            setZOrderOnTop(true)
            setRenderer(r)
            renderMode = GLSurfaceView.RENDERMODE_WHEN_DIRTY
        }

        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.TRANSLUCENT,
        ).apply {
            // Android 12+ memblokir sentuhan yang menembus jendela overlay dengan alpha > 0.8.
            // Pakai nilai di bawah batas, bukan tepat 0.8, supaya aman dari pembulatan float.
            alpha = settings.windowAlpha()
            if (Build.VERSION.SDK_INT >= 30) {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            } else if (Build.VERSION.SDK_INT >= 28) {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }

        overlayLp = lp
        renderer = r
        glView = view
        wm.addView(view, lp)
        view.onResume()
    }

    private fun applyToRenderer(r: IllusionRenderer) {
        val cell = settings.cellPx(resources.displayMetrics.densityDpi)
        r.cell = cell.toFloat()
        r.dot = settings.dotPx(cell).toFloat()
        r.dim = settings.dim.coerceIn(0f, 1f)
        r.bright = settings.bright
        r.cover = settings.cover
    }

    private fun attachSurface(s: Surface) {
        surface = s
        val p = player
        if (p == null) startPlayer() else try {
            p.setSurface(s)
        } catch (_: Exception) {
            releasePlayer(); startPlayer()
        }
    }

    private fun startPlayer() {
        val s = surface ?: return
        val uriStr = settings.uri ?: return
        try {
            val p = MediaPlayer()
            p.setSurface(s)
            p.setDataSource(this, Uri.parse(uriStr))
            p.isLooping = true
            p.setOnVideoSizeChangedListener { _, vw, vh ->
                renderer?.videoW = vw
                renderer?.videoH = vh
                glView?.requestRender()
            }
            p.setOnPreparedListener { mp ->
                applyVolume(mp)
                if (!OverlayState.paused) mp.start()
            }
            p.setOnErrorListener { _, _, _ ->
                Toast.makeText(this, "Video tidak bisa diputar", Toast.LENGTH_LONG).show()
                true
            }
            player = p
            p.prepareAsync()
        } catch (e: Exception) {
            Toast.makeText(this, "Gagal membuka video: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun applyVolume(p: MediaPlayer) {
        val v = if (settings.muted) 0f else 1f
        p.setVolume(v, v)
    }

    private fun onSettingsChanged() {
        val old = settings
        settings = prefs.load()
        renderer?.let { applyToRenderer(it) }
        val lp = overlayLp
        val v = glView
        if (lp != null && v != null && lp.alpha != settings.windowAlpha()) {
            lp.alpha = settings.windowAlpha()
            try { wm.updateViewLayout(v, lp) } catch (_: Exception) {}
        }
        glView?.requestRender()
        if (old.uri != settings.uri) {
            releasePlayer()
            startPlayer()
        } else {
            player?.let { applyVolume(it) }
        }
    }

    private fun togglePause() {
        val p = player ?: return
        try {
            if (OverlayState.paused) {
                p.start(); OverlayState.paused = false
            } else {
                p.pause(); OverlayState.paused = true
            }
        } catch (_: Exception) {
        }
        updateNotification()
    }

    private fun releasePlayer() {
        player?.let {
            try { it.stop() } catch (_: Exception) {}
            it.release()
        }
        player = null
    }

    // ---------- notifikasi ----------

    private fun buildNotification(): Notification {
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL, "Overlay ilusi", NotificationManager.IMPORTANCE_LOW)
            )
        }
        fun action(a: String, code: Int) = PendingIntent.getService(
            this, code, Intent(this, OverlayService::class.java).setAction(a),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle("Ilusi Layar aktif")
            .setContentText(if (OverlayState.paused) "Video dijeda" else "Video diputar di atas layar")
            .setContentIntent(open)
            .setOngoing(true)
            .addAction(0, if (OverlayState.paused) "Lanjut" else "Jeda", action(ACTION_TOGGLE, 1))
            .addAction(0, "Berhenti", action(ACTION_STOP, 2))
            .build()
    }

    private fun updateNotification() {
        (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).notify(NOTIF_ID, buildNotification())
    }

    private fun startForegroundCompat() {
        val type = if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
        ServiceCompat.startForeground(this, NOTIF_ID, buildNotification(), type)
    }

    override fun onDestroy() {
        prefs.sp.unregisterOnSharedPreferenceChangeListener(listener)
        releasePlayer()
        glView?.let {
            it.onPause()
            try { wm.removeView(it) } catch (_: Exception) {}
        }
        glView = null
        overlayLp = null
        renderer?.release()
        renderer = null
        OverlayState.running = false
        OverlayState.paused = false
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "com.ilusi.layar.START"
        const val ACTION_STOP = "com.ilusi.layar.STOP"
        const val ACTION_TOGGLE = "com.ilusi.layar.TOGGLE"
        private const val CHANNEL = "ilusi_overlay"
        private const val NOTIF_ID = 42

        fun start(ctx: Context) {
            ctx.startForegroundService(Intent(ctx, OverlayService::class.java).setAction(ACTION_START))
        }

        fun stop(ctx: Context) {
            ctx.startService(Intent(ctx, OverlayService::class.java).setAction(ACTION_STOP))
        }
    }
}
