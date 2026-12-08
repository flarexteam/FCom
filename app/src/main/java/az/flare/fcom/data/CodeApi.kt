package az.flare.fcom.data

import az.flare.fcom.AppConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

object Config {
    val BASE_URL: String get() = AppConfig.SERVER_URL.trimEnd('/')
}

class CodeException(message: String) : Exception(message)

object CodeApi {
    suspend fun send(token: String) = post("/auth/send-code", token, JSONObject())

    suspend fun verify(token: String, code: String) =
        post("/auth/verify-code", token, JSONObject().put("code", code))

    private suspend fun post(path: String, token: String, body: JSONObject) = withContext(Dispatchers.IO) {
        if (Config.BASE_URL.isBlank()) throw CodeException("Server ünvanı daxil edilməyib")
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
                    when (code) {
                        400 -> "Kod yanlışdır və ya vaxtı bitib"
                        429 -> "Çox tez-tez cəhd edildi, bir az gözlə"
                        else -> "Server xətası ($code)"
                    }
                )
            }
        } finally {
            c.disconnect()
        }
    }
}