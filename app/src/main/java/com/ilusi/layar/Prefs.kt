package com.ilusi.layar

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.math.roundToInt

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
    val dim: Float = 0.55f,     // kegelapan aplikasi di balik celah (0..1)
    val muted: Boolean = true,
    val cover: Boolean = true,  // true = crop memenuhi layar, false = stretch
) {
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
        dim = sp.getFloat("dim", 0.55f),
        muted = sp.getBoolean("muted", true),
        cover = sp.getBoolean("cover", true),
    )

    fun save(s: Settings) {
        sp.edit()
            .putString("uri", s.uri)
            .putBoolean("auto", s.auto)
            .putInt("cell", s.manualCell)
            .putFloat("hole", s.hole)
            .putFloat("dim", s.dim)
            .putBoolean("muted", s.muted)
            .putBoolean("cover", s.cover)
            .apply()
    }
}
