package ir.behfar.lifemanager.data.remote

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Public client configuration. The anon key is designed for client-side use;
 * authorization of user rows must always be enforced by database RLS policies.
 * Never replace this value with a service_role/secret key.
 */
object ArianetConfig {
    const val BASE_URL = "https://vn06svrpyusf612dfh48.baas.arianet.app"
    const val ANON_KEY = "eyJhbGciOiJFUzI1NiIsImtpZCI6ImtfYjljMDFiMmY3NGI4ODI3MSIsInR5cCI6IkpXVCJ9.eyJleHAiOjIxMTM4NDIzMDAsImlhdCI6MTc5ODQ4MjMwMCwiaXNzIjoiaHR0cHM6Ly92bjA2c3ZycHl1c2Y2MTJkZmg0OC5iYWFzLmFyaWFuZXQuYXBwL2F1dGgvdjEiLCJyZWYiOiJ2bjA2c3ZycHl1c2Y2MTJkZmg0OCIsInJvbGUiOiJhbm9uIn0.tVtzwFRtsjxQucFR2CMsHcf-D0zFS9yc0GAJIfKJ0Rp5Lgqvd76Hrvlg27Xzjt0IWLvVui-g5x3_IZGSweI7wA"
}

data class ArianetSession(
    val accessToken: String,
    val refreshToken: String,
    val userId: String,
    val email: String?
)

class ArianetAuthClient(
    private val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()
) {
    private val jsonType = "application/json; charset=utf-8".toMediaType()

    @Throws(IOException::class)
    fun signInWithPassword(email: String, password: String): ArianetSession =
        authenticate(
            "/auth/v1/token?grant_type=password",
            JSONObject().put("email", email.trim()).put("password", password)
        )

    @Throws(IOException::class)
    fun signUp(email: String, password: String, displayName: String): ArianetSession? {
        val payload = JSONObject()
            .put("email", email.trim())
            .put("password", password)
            .put("data", JSONObject().put("display_name", displayName.trim()))
        val request = request("/auth/v1/signup", payload).build()
        http.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) throw IOException(errorMessage(body, response.code))
            if (body.isBlank()) return null
            val result = JSONObject(body)
            return sessionOrNull(result)
        }
    }

    private fun authenticate(path: String, payload: JSONObject): ArianetSession {
        val request = request(path, payload).build()
        http.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) throw IOException(errorMessage(body, response.code))
            return sessionOrNull(JSONObject(body))
                ?: throw IOException("پاسخ سرور فاقد نشست ورود است.")
        }
    }

    private fun request(path: String, payload: JSONObject): Request.Builder =
        Request.Builder()
            .url(ArianetConfig.BASE_URL + path)
            .header("apikey", ArianetConfig.ANON_KEY)
            .header("Content-Type", "application/json")
            .post(payload.toString().toRequestBody(jsonType))

    fun refreshSession(refreshToken: String): ArianetSession? {
        if (refreshToken.isBlank()) return null
        val request = request(
            "/auth/v1/token?grant_type=refresh_token",
            JSONObject().put("refresh_token", refreshToken)
        ).build()
        http.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) throw IOException(errorMessage(body, response.code))
            return sessionOrNull(JSONObject(body))
        }
    }

    private fun sessionOrNull(json: JSONObject): ArianetSession? {
        val access = json.optString("access_token").takeIf { it.isNotBlank() } ?: return null
        val user = json.optJSONObject("user") ?: return null
        val id = user.optString("id").takeIf { it.isNotBlank() } ?: return null
        return ArianetSession(
            accessToken = access,
            refreshToken = json.optString("refresh_token"),
            userId = id,
            email = user.optString("email").takeIf { it.isNotBlank() }
        )
    }

    private fun errorMessage(body: String, status: Int): String = try {
        val json = JSONObject(body)
        json.optString("msg").ifBlank {
            json.optString("message").ifBlank { "خطای سرور ($status)" }
        }
    } catch (_: Exception) {
        "خطای ارتباط با سرور ($status)"
    }
}
