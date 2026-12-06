package az.flare.fcom.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

object Config {
    const val BASE_URL = "https://api.example.com"
}

class CodeException(message: String) : Exception(message)

object CodeApi {
    suspend fun send(token: String) = post("/auth/send-code", token, JSONObject())

    suspend fun verify(token: String, code: String) =
        post("/auth/verify-code", token, JSONObject().put("code", code))

    private suspend fun post(path: String, token: String, body: JSONObject) = withContext(Dispatchers.IO) {
        val c = URL(Config.BASE_URL + path).openConnection() as HttpURLConnection
        try {
            c.requestMethod = "POST"
            c.connectTimeout = 10000
            c.readTimeout = 10000
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json")
            c.setRequestProperty("Authorization", "Bearer $token")
            c.outputStream.use { it.write(body.toString().toByteArray()) }
            val code = c.responseCode
            if (code !in 200..299) {
                throw CodeException(
                    if (code == 400) "Kod yanlışdır və ya vaxtı bitib" else "Server xətası ($code)"
                )
            }
        } finally {
            c.disconnect()
        }
    }
}
