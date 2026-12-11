package com.ilusi.layar

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.math.roundToInt

/**
 * Transparansi jendela overlay. Android 12+ memblokir sentuhan yang menembus overlay
 * bila nilainya di atas 0,8, jadi dipilih 0,75 agar aman. Redup dan kecerahan
 * dihitung di shader dengan memperhitungkan nilai ini.
 */
const val WINDOW_ALPHA = 0.75f

/** Status service, dibaca oleh UI Compose. */
object OverlayState {
    var running by mutableStateOf(false)
    var paused by mutableStateOf(false)
}

data class Settings(
    val uri: String? = null,
    val auto: Boolean = true,
    val manualCell: Int = 4,
    val hole: Float = 0.4f,     // porsi celah dalam satu sel (0..1)
    val dim: Float = 0.7f,      // redup aplikasi di balik celah (0..1)
    val fullColor: Boolean = false, // true = overlay pekat (tidak transparan)
    val bright: Float = 1.0f,   // kecerahan video (0.2..1.5)
    val muted: Boolean = true,
    val cover: Boolean = true,  // true = crop memenuhi layar, false = stretch
) {
    /** Transparansi jendela: pekat di mode full color, 0,75 di mode transparan. */
    fun windowAlpha(): Float = if (fullColor) 1f else WINDOW_ALPHA

    /** Ukuran sel (px). Otomatis mengikuti kepadatan layar. */
    fun cellPx(densityDpi: Int): Int =
        if (auto) (densityDpi / 160f).roundToInt().coerceIn(2, 12) else manualCell.coerceIn(2, 12)

    /** Ukuran titik video (px) di dalam sel. */
    fun dotPx(cell: Int): Int = (cell * (1f - hole)).roundToInt().coerceIn(1, cell - 1)
}

class Prefs(context: Context) {
    val sp: SharedPreferences =
        context.applicationContext.getSharedPreferences("ilusi", Context.MODE_PRIVATE)

    fun load() = Settings(
        uri = sp.getString("uri", null),
        auto = sp.getBoolean("auto", true),
        manualCell = sp.getInt("cell", 4),
        hole = sp.getFloat("hole", 0.4f),
        dim = sp.getFloat("dimPct", 0.7f),
        fullColor = sp.getBoolean("fullColor", false),
        bright = sp.getFloat("bright", 1.0f),
        muted = sp.getBoolean("muted", true),
        cover = sp.getBoolean("cover", true),
    )

    fun save(s: Settings) {
        sp.edit()
            .putString("uri", s.uri)
            .putBoolean("auto", s.auto)
            .putInt("cell", s.manualCell)
            .putFloat("hole", s.hole)
            .putFloat("dimPct", s.dim)
            .putBoolean("fullColor", s.fullColor)
            .putFloat("bright", s.bright)
            .putBoolean("muted", s.muted)
            .putBoolean("cover", s.cover)
            .apply()
    }
}
