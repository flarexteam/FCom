package az.flare.fcom.ui

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import java.io.File

enum class ThemeMode(val label: String) {
    SYSTEM("Sistem"),
    LIGHT("Ağ"),
    DARK("Qaranlıq")
}

enum class Wallpaper(val label: String, val colors: List<Color>) {
    NONE("Yoxdur", emptyList()),
    SUNSET("Qürub", listOf(Color(0xFF3A1500), Color(0xFF8A3A00))),
    NIGHT("Gecə", listOf(Color(0xFF07070C), Color(0xFF1E1E30))),
    EMBER("Közərmə", listOf(Color(0xFF1A0000), Color(0xFF6A1F00))),
    CUSTOM("Şəkil", emptyList())
}

object AppSettings {
    private var prefs: SharedPreferences? = null

    var themeMode by mutableStateOf(ThemeMode.SYSTEM)
        private set
    var wallpaper by mutableStateOf(Wallpaper.NONE)
        private set
    var wallpaperPath by mutableStateOf<String?>(null)
        private set
    var liveLocation by mutableStateOf(false)
        private set

    fun init(context: Context) {
        val p = context.applicationContext.getSharedPreferences("settings", Context.MODE_PRIVATE)
        prefs = p
        themeMode = runCatching { ThemeMode.valueOf(p.getString("theme", "") ?: "") }.getOrDefault(ThemeMode.SYSTEM)
        wallpaper = runCatching { Wallpaper.valueOf(p.getString("wallpaper", "") ?: "") }.getOrDefault(Wallpaper.NONE)
        wallpaperPath = p.getString("wallpaperPath", null)
        liveLocation = p.getBoolean("liveLocation", false)
    }

    fun setTheme(mode: ThemeMode) {
        themeMode = mode
        prefs?.edit()?.putString("theme", mode.name)?.apply()
    }

    @JvmName("applyWallpaper")
    fun setWallpaper(w: Wallpaper) {
        wallpaper = w
        prefs?.edit()?.putString("wallpaper", w.name)?.apply()
    }

    @JvmName("applyLiveLocation")
    fun setLiveLocation(on: Boolean) {
        liveLocation = on
        prefs?.edit()?.putBoolean("liveLocation", on)?.apply()
    }

    fun setCustomWallpaper(context: Context, uri: Uri): Boolean {
        val path = saveScaled(context, uri, 1080) ?: return false
        wallpaperPath?.let { File(it).delete() }
        wallpaperPath = path
        prefs?.edit()?.putString("wallpaperPath", path)?.apply()
        setWallpaper(Wallpaper.CUSTOM)
        return true
    }

    private fun saveScaled(context: Context, uri: Uri, max: Int): String? {
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0) return null
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= max) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        val bmp = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) } ?: return null
        val scale = max.toFloat() / maxOf(bmp.width, bmp.height)
        val out = if (scale < 1f) {
            Bitmap.createScaledBitmap(bmp, (bmp.width * scale).toInt(), (bmp.height * scale).toInt(), true)
        } else bmp
        val file = File(context.filesDir, "wallpaper_${System.currentTimeMillis()}.jpg")
        file.outputStream().use { out.compress(Bitmap.CompressFormat.JPEG, 88, it) }
        return file.absolutePath
    }
}