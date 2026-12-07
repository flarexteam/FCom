package az.flare.fcom.profile

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import java.io.File
import az.flare.fcom.data.FireRepo
import kotlin.random.Random

data class Profile(
    val code: String,
    val name: String,
    val bio: String,
    val instagram: String,
    val telegram: String,
    val website: String,
    val avatarPath: String?
)

private const val ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789"

// 6% şans: kod GTX / RTX / GT ilə bitir
fun generateProfileCode(random: Random = Random.Default): String {
    val suffix = when (random.nextInt(100)) {
        in 0..1 -> "GTX"
        in 2..3 -> "RTX"
        in 4..5 -> "GT"
        else -> ""
    }
    val head = (1..(5 - suffix.length)).map { ALPHABET[random.nextInt(ALPHABET.length)] }
    return head.joinToString("") + suffix
}

class ProfileStore(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences("profile", Context.MODE_PRIVATE)

    fun load(): Profile {
        var code = prefs.getString("code", null)
        if (code == null) {
            code = generateProfileCode()
            prefs.edit().putString("code", code).apply()
        }
        return Profile(
            code = code,
            name = prefs.getString("name", "") ?: "",
            bio = prefs.getString("bio", "") ?: "",
            instagram = prefs.getString("instagram", "") ?: "",
            telegram = prefs.getString("telegram", "") ?: "",
            website = prefs.getString("website", "") ?: "",
            avatarPath = prefs.getString("avatar", null)
        )
    }

    fun setCode(code: String) {
        prefs.edit().putString("code", code).apply()
    }

    fun save(p: Profile) {
        prefs.edit()
            .putString("name", p.name)
            .putString("bio", p.bio)
            .putString("instagram", p.instagram)
            .putString("telegram", p.telegram)
            .putString("website", p.website)
            .putString("avatar", p.avatarPath)
            .apply()
            FireRepo.pushProfile(p)
    }

    // Şəkli 512px-ə qədər kiçildib daxili yaddaşa yazır, yeni yolu qaytarır
    fun saveAvatar(uri: Uri): String? {
        val resolver = appContext.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0) return null
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= 512) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        val bmp = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
            ?: return null
        val scale = 512f / maxOf(bmp.width, bmp.height)
        val out = if (scale < 1f) {
            Bitmap.createScaledBitmap(bmp, (bmp.width * scale).toInt(), (bmp.height * scale).toInt(), true)
        } else bmp
        val file = File(appContext.filesDir, "avatar_${System.currentTimeMillis()}.jpg")
        file.outputStream().use { out.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        prefs.getString("avatar", null)?.let { File(it).delete() }
        return file.absolutePath
    }
}
