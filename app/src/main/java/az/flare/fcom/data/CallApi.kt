package az.flare.fcom.data

import az.flare.fcom.AppConfig
import com.google.firebase.auth.FirebaseAuth
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import org.webrtc.PeerConnection

object CallApi {
    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    private val fallback = listOf(
        PeerConnection.IceServer.builder("stun:stun.l.google.com:19302").createIceServer()
    )

    private suspend fun token(): String =
        FirebaseAuth.getInstance().currentUser?.getIdToken(false)?.await()?.token
            ?: throw IOException("Giriş edilməyib")

    private fun url(path: String) = AppConfig.SERVER_URL.trimEnd('/') + path

    suspend fun signal(callId: String, action: String): Int = withContext(Dispatchers.IO) {
        val body = JSONObject().put("callId", callId).put("action", action).toString()
        val req = Request.Builder()
            .url(url("/call"))
            .header("Authorization", "Bearer ${token()}")
            .post(body.toRequestBody("application/json".toMediaType()))
            .build()
        client.newCall(req).execute().use { it.code }
    }

    suspend fun iceServers(): List<PeerConnection.IceServer> = withContext(Dispatchers.IO) {
        try {
            val req = Request.Builder()
                .url(url("/ice"))
                .header("Authorization", "Bearer ${token()}")
                .build()
            client.newCall(req).execute().use { r ->
                if (!r.isSuccessful) return@use fallback
                val arr = JSONObject(r.body?.string().orEmpty()).getJSONArray("iceServers")
                val list = mutableListOf<PeerConnection.IceServer>()
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val urls = o.getJSONArray("urls")
                    val urlList = (0 until urls.length()).map { urls.getString(it) }
                    val b = PeerConnection.IceServer.builder(urlList)
                    if (o.has("username")) b.setUsername(o.getString("username"))
                    if (o.has("credential")) b.setPassword(o.getString("credential"))
                    list.add(b.createIceServer())
                }
                list.ifEmpty { fallback }
            }
        } catch (e: Exception) {
            fallback
        }
    }
}
