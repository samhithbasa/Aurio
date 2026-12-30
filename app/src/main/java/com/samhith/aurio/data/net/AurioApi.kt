package com.samhith.aurio.data.net

import com.samhith.aurio.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

/** The server answered, but said no. [message] can be shown to the user. */
class ApiException(val code: Int, message: String) : Exception(message)

/**
 * The one door to the Aurio server (the Python app in /server). The phone holds no database or email keys,
 * only the signed-in user's own session token.
 */
object AurioApi {
    val baseUrl: String = BuildConfig.AURIO_SERVER_URL.trimEnd('/')
    val isConfigured: Boolean get() = baseUrl.startsWith("http")

    @Volatile
    var token: String = ""

    // A free server sleeps when unused and needs up to a minute to wake
    val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(70, TimeUnit.SECONDS)
        .pingInterval(15, TimeUnit.SECONDS)
        .build()

    private val json = "application/json; charset=utf-8".toMediaType()

    fun request(path: String): Request.Builder =
        Request.Builder().url(baseUrl + path).apply {
            if (token.isNotBlank()) header("Authorization", "Bearer $token")
        }

    /** Returns the raw answer, or a failure whose message is ready to show. */
    private suspend fun call(method: String, path: String, body: JSONObject?): Result<String> =
        withContext(Dispatchers.IO) {
            if (!isConfigured) return@withContext Result.failure(ApiException(0, "The Aurio server is not set up yet"))
            try {
                val payload = body?.toString()?.toRequestBody(json)
                    ?: if (method == "GET" || method == "DELETE") null else "{}".toRequestBody(json)
                client.newCall(request(path).method(method, payload).build()).execute().use { answer ->
                    val text = answer.body?.string().orEmpty()
                    if (answer.isSuccessful) Result.success(text)
                    else Result.failure(ApiException(answer.code, reason(answer.code, text)))
                }
            } catch (e: IOException) {
                Result.failure(ApiException(0, "Can't reach Aurio. Check your internet and try again."))
            }
        }

    private fun reason(code: Int, text: String): String {
        val detail = runCatching { JSONObject(text).opt("detail") }.getOrNull()
        return when {
            detail is String -> detail
            code == 422 -> "Please check what you typed and try again."
            else -> "Aurio has a problem right now. Please try again in a minute."
        }
    }

    suspend fun get(path: String): Result<JSONObject> = call("GET", path, null).parse()
    suspend fun post(path: String, body: JSONObject = JSONObject()): Result<JSONObject> = call("POST", path, body).parse()
    suspend fun patch(path: String, body: JSONObject): Result<JSONObject> = call("PATCH", path, body).parse()
    suspend fun delete(path: String): Result<JSONObject> = call("DELETE", path, null).parse()
    suspend fun list(path: String): Result<List<JSONObject>> = call("GET", path, null).mapCatching { text ->
        val array = JSONArray(text)
        List(array.length()) { array.getJSONObject(it) }
    }

    /** Signs one session out. Takes the token itself, because the current one is already cleared. */
    suspend fun logout(oldToken: String) {
        if (!isConfigured) return
        withContext(Dispatchers.IO) {
            runCatching {
                client.newCall(
                    Request.Builder().url("$baseUrl/auth/logout").header("Authorization", "Bearer $oldToken")
                        .post("{}".toRequestBody(json)).build()
                ).execute().close()
            }
        }
    }

    private fun Result<String>.parse(): Result<JSONObject> = mapCatching { JSONObject(it) }
}
