package az.flare.fcom.data

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.os.Environment
import az.flare.fcom.AppConfig
import com.google.firebase.auth.FirebaseAuth
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject

object ServerApi {
    private const val CHUNK = 16 * 1024 * 1024
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .writeTimeout(120, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .build()
    private val binary = "application/octet-stream".toMediaType()
    private val json = "application/json".toMediaType()

    private fun base(): String {
        if (AppConfig.SERVER_URL.isBlank()) throw IOException("Server ünvanı daxil edilməyib")
        return AppConfig.SERVER_URL.trimEnd('/')
    }

    private suspend fun token(): String =
        FirebaseAuth.getInstance().currentUser?.getIdToken(false)?.awaitTask()?.token
            ?: throw IOException("Giriş edilməyib")

    fun localFile(context: Context, id: String): File = File(context.cacheDir, "dl_$id")

    private suspend fun postJson(path: String, body: JSONObject): String {
        val req = Request.Builder()
            .url("${base()}$path")
            .header("Authorization", "Bearer ${token()}")
            .post(body.toString().toRequestBody(json))
            .build()
        return client.newCall(req).execute().use { r ->
            if (r.code == 413) throw IOException("Fayl 300 MB-dan böyükdür")
            if (!r.isSuccessful) throw IOException("Server xətası: ${r.code}")
            r.body?.string().orEmpty()
        }
    }

    private fun readFully(input: InputStream, buffer: ByteArray): Int {
        var offset = 0
        while (offset < buffer.size) {
            val n = input.read(buffer, offset, buffer.size - offset)
            if (n < 0) break
            offset += n
        }
        return offset
    }

    suspend fun upload(context: Context, uri: Uri, name: String, size: Long): String =
        withContext(Dispatchers.IO) {
            if (size > AppConfig.MAX_FILE_BYTES) throw IOException("Fayl 300 MB-dan böyükdür")
            val start = postJson("/files/start", JSONObject().put("name", name).put("size", size))
            val id = JSONObject(start).getString("id")
            val input = context.contentResolver.openInputStream(uri) ?: throw IOException("Fayl açılmadı")
            input.use { stream ->
                val buffer = ByteArray(CHUNK)
                var index = 0
                while (true) {
                    val read = readFully(stream, buffer)
                    if (read <= 0) break
                    val req = Request.Builder()
                        .url("${base()}/files/$id/chunk/$index")
                        .header("Authorization", "Bearer ${token()}")
                        .put(buffer.toRequestBody(binary, 0, read))
                        .build()
                    client.newCall(req).execute().use { r ->
                        if (!r.isSuccessful) throw IOException("Server xətası: ${r.code}")
                    }
                    index++
                }
            }
            postJson("/files/$id/finish", JSONObject())
            id
        }

    suspend fun fetch(context: Context, id: String): File = withContext(Dispatchers.IO) {
        val file = localFile(context, id)
        if (file.exists() && file.length() > 0) return@withContext file
        val req = Request.Builder()
            .url("${base()}/files/$id")
            .header("Authorization", "Bearer ${token()}")
            .build()
        client.newCall(req).execute().use { r ->
            if (!r.isSuccessful) throw IOException("Server xətası: ${r.code}")
            val part = File(file.parentFile, file.name + ".part")
            val body = r.body ?: throw IOException("Boş cavab")
            body.byteStream().use { input -> part.outputStream().use { input.copyTo(it) } }
            part.renameTo(file)
        }
        file
    }

    suspend fun downloadToDevice(context: Context, id: String, name: String) {
        val safeName = name.replace(Regex("[\\\\/:*?\"<>|]"), "_").ifBlank { "fayl" }
        val request = DownloadManager.Request(Uri.parse("${base()}/files/$id"))
            .addRequestHeader("Authorization", "Bearer ${token()}")
            .setTitle(safeName)
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, safeName)
        (context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager).enqueue(request)
    }

    suspend fun notify(conv: Conversation, preview: String) {
        withContext(Dispatchers.IO) {
            postJson(
                "/notify",
                JSONObject().put("conv", conv.id).put("group", conv.isGroup).put("preview", preview.take(120))
            )
        }
    }
}
