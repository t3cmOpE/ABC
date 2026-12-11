
@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
package com.ilusi.layar

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import android.provider.Settings as AndroidSettings
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { IlusiTheme { IlusiApp() } }
    }
}

@Composable
fun IlusiTheme(content: @Composable () -> Unit) {
    val ctx = LocalContext.current
    val dark = androidx.compose.foundation.isSystemInDarkTheme()
    val scheme = when {
        Build.VERSION.SDK_INT >= 31 -> if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
        dark -> darkColorScheme()
        else -> lightColorScheme()
    }
    MaterialTheme(
        colorScheme = scheme,
        content = content,
    )
}

@Composable
fun IlusiApp() {
    val ctx = LocalContext.current
    val prefs = remember { Prefs(ctx) }
    var s by remember { mutableStateOf(prefs.load()) }
    fun update(n: Settings) { s = n; prefs.save(n) }

    val density = ctx.resources.displayMetrics.densityDpi
    val cell = s.cellPx(density)
    val dot = s.dotPx(cell)
    val running = OverlayState.running

    val videoName = remember(s.uri) { s.uri?.let { queryName(ctx, Uri.parse(it)) } }

    val pickVideo = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            try {
                ctx.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (_: Exception) {}
            update(s.copy(uri = uri.toString()))
        }
    }
    val notifPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        OverlayService.start(ctx)
    }

    fun toggle() {
        if (running) { OverlayService.stop(ctx); return }
        if (!AndroidSettings.canDrawOverlays(ctx)) {
            ctx.startActivity(
                Intent(AndroidSettings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${ctx.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            return
        }
        if (Build.VERSION.SDK_INT >= 33) notifPerm.launch(Manifest.permission.POST_NOTIFICATIONS)
        else OverlayService.start(ctx)
    }

    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        topBar = {
            LargeTopAppBar(
                title = { Text("Ilusi Layar", fontWeight = FontWeight.SemiBold) },
                scrollBehavior = scroll,
            )
        },
    ) { pad ->
        Column(
            Modifier.padding(pad).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // ---- tombol utama ----
            val radius by animateDpAsState(if (running) 28.dp else 48.dp, label = "r")
            Button(
                onClick = ::toggle,
                enabled = running || s.uri != null,
                modifier = Modifier.fillMaxWidth().height(96.dp),
                shape = RoundedCornerShape(radius),
                colors = if (running) ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                ) else ButtonDefaults.buttonColors(),
            ) {
                Text(
                    if (running) "Berhenti" else "Mulai ilusi",
                    style = MaterialTheme.typography.headlineSmall,
                )
            }
            if (s.uri == null) {
                Text(
                    "Pilih video dulu untuk memulai.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            // ---- video ----
            SectionCard("Video") {
                Text(
                    videoName ?: "Belum ada video",
                    style = MaterialTheme.typography.bodyLarge,
                )
                Spacer(Modifier.height(8.dp))
                FilledTonalButton(onClick = { pickVideo.launch(arrayOf("video/*")) }) {
                    Text(if (s.uri == null) "Pilih video" else "Ganti video")
                }
                Spacer(Modifier.height(8.dp))
                SwitchRow("Bisukan suara", s.muted) { update(s.copy(muted = it)) }
                Text("Mode tampilan", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = s.cover, onClick = { update(s.copy(cover = true)) }, label = {
                        Text("Crop penuh")
                    })
                    FilterChip(selected = !s.cover, onClick = { update(s.copy(cover = false)) }, label = {
                        Text("Regangkan")
                    })
                }
            }

            // ---- grid ----
            SectionCard("Ukuran piksel") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = s.auto, onClick = { update(s.copy(auto = true)) }, label = {
                        Text("Otomatis")
                    })
                    FilterChip(selected = !s.auto, onClick = { update(s.copy(auto = false)) }, label = {
                        Text("Manual")
                    })
                }
                Spacer(Modifier.height(8.dp))
                if (s.auto) {
                    Text(
                        "Mengikuti kepadatan layar ($density dpi): sel $cell px, titik video $dot px.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                } else {
                    LabeledSlider("Ukuran sel: $cell px", s.manualCell.toFloat(), 2f..12f, 9) {
                        update(s.copy(manualCell = it.roundToInt()))
                    }
                }
                LabeledSlider("Celah: ${(s.hole * 100).roundToInt()}%  (titik video $dot px)", s.hole, 0.1f..0.7f) {
                    update(s.copy(hole = it))
                }
            }

            // ---- redup ----
            SectionCard("Mode video") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = !s.fullColor, onClick = { update(s.copy(fullColor = false)) }, label = {
                        Text("Transparan")
                    })
                    FilterChip(selected = s.fullColor, onClick = { update(s.copy(fullColor = true)) }, label = {
                        Text("Full color")
                    })
                }
                Text(
                    if (s.fullColor)
                        "Video tampil pekat dan warnanya penuh. Di Android 12+, Android memblokir sentuhan " +
                            "ke aplikasi lain selama overlay pekat, jadi layar tidak bisa disentuh."
                    else
                        "Video sedikit tembus pandang (75%) sehingga sentuhan tetap sampai ke aplikasi di bawahnya.",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (s.fullColor) MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            SectionCard("Kecerahan") {
                LabeledSlider("Kecerahan video: ${(s.bright * 100).roundToInt()}%", s.bright, 0.2f..1.5f) {
                    update(s.copy(bright = it))
                }
                LabeledSlider("Redup aplikasi: ${(s.dim * 100).roundToInt()}%", s.dim, 0f..1f) {
                    update(s.copy(dim = it))
                }
                Text(
                    "Kecerahan mengatur terang titik video. Redup mengatur gelap aplikasi di belakang celah. Atur keduanya agar kontras video terlihat jelas dari jauh.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            // ---- pratinjau ----
            SectionCard("Pratinjau pola (diperbesar)") {
                PatternPreview(cell, dot, s.dim, s.bright)
            }

            Text(
                "Pada mode Transparan, sentuhan tembus ke aplikasi di bawahnya. Overlay dibatasi 75% " +
                    "agar Android 12+ tidak memblokir sentuhan.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun SectionCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    ElevatedCard(shape = RoundedCornerShape(28.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(4.dp))
            content()
        }
    }
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun LabeledSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    steps: Int = 0,
    onChange: (Float) -> Unit,
) {
    Text(label, style = MaterialTheme.typography.bodyMedium)
    Slider(value = value, onValueChange = onChange, valueRange = range, steps = steps)
}

@Composable
private fun PatternPreview(cell: Int, dot: Int, dim: Float, bright: Float) {
    val dotColor = androidx.compose.ui.graphics.lerp(Color.Black, Color.White, bright.coerceIn(0f, 1f))
    Canvas(Modifier.fillMaxWidth().height(120.dp)) {
        // latar bergaris warna sebagai "aplikasi" di belakang overlay
        drawRect(
            Brush.horizontalGradient(listOf(Color(0xFF42A5F5), Color(0xFF66BB6A), Color(0xFFFFCA28))),
        )
        val scale = 10f // 1 piksel asli digambar 10 px
        val c = cell * scale
        val d = dot * scale
        var y = 0f
        while (y < size.height) {
            var x = 0f
            while (x < size.width) {
                // celah = hitam semi transparan
                drawRect(Color.Black.copy(alpha = dim), Offset(x, y), Size(c, c))
                // titik video
                drawRect(dotColor, Offset(x, y), Size(d, d))
                x += c
            }
            y += c
        }
    }
}

private fun queryName(ctx: android.content.Context, uri: Uri): String? = try {
    ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
        if (it.moveToFirst()) it.getString(0) else null
    }
} catch (_: Exception) { null }
