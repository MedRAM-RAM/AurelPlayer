package com.medram.aurelplayer

import android.content.Context
import android.os.Build
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject

/** Only explicit reports. The dashboard must never receive Jellyfin headers, logs or telemetry IDs. */
internal class UserFeedback(context: Context) {
    private val prefs = context.getSharedPreferences("user_feedback_draft", Context.MODE_PRIVATE)
    val body get() = prefs.getString("body", "").orEmpty()
    val bug get() = prefs.getBoolean("bug", false)
    val device = JSONObject()
        .put("brand", Build.MANUFACTURER).put("model", Build.MODEL)
        .put("name", "${Build.MANUFACTURER} ${Build.MODEL}").put("android", Build.VERSION.RELEASE)
        .put("sdk", Build.VERSION.SDK_INT.toString()).put("abi", Build.SUPPORTED_ABIS.firstOrNull().orEmpty())
        .put("language", context.resources.configuration.locales[0].toLanguageTag())

    fun save(text: String, problem: Boolean) {
        prefs.edit().putString("body", text).putBoolean("bug", problem).apply()
    }

    fun prepare(): JSONObject {
        val message = body.trim()
        require(valid(message))
        val type = if (bug) "bug" else "suggestion"
        // A timed-out POST may already have been accepted. Reuse its id for an unchanged retry.
        val fingerprint = "$type\n$message"
        val previous = prefs.getString("pending_id", null)?.takeIf { prefs.getString("pending_body", null) == fingerprint }
        val id = previous ?: UUID.randomUUID().toString()
        prefs.edit().putString("pending_body", fingerprint).putString("pending_id", id).apply()
        return JSONObject().put("app", "player").put("id", id).put("type", type).put("body", message)
            .put("version", BuildConfig.VERSION_NAME).put("version_code", BuildConfig.VERSION_CODE).put("device", device)
    }

    enum class Result { SENT, RATE_LIMITED, FAILED }

    fun accept(id: String, code: Int, response: String): Result {
        if (code == 429) return Result.RATE_LIMITED
        if (code !in 200..201) return Result.FAILED
        val data = runCatching { JSONObject(response) }.getOrNull() ?: return Result.FAILED
        if (!data.optBoolean("ok") || data.optString("id") != id) return Result.FAILED
        if (prefs.getString("pending_id", null) == id) prefs.edit().clear().apply()
        return Result.SENT
    }

    suspend fun send(): Result {
        val payload = prepare()
        val request = Request.Builder().url("https://dashboard.medram.win/feedback")
            .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType())).build()
        val (code, response) = withContext(Dispatchers.IO) {
            try {
                http.newCall(request).execute().use { it.code to if (it.code in 200..201) it.body.string() else "" }
            } catch (_: java.io.IOException) {
                0 to ""
            }
        }
        return accept(payload.getString("id"), code, response)
    }

    companion object {
        const val MAX = 4000
        fun valid(body: String) = body.trim().length in 10..MAX
        private val http by lazy {
            OkHttpClient.Builder().followRedirects(false).callTimeout(35, TimeUnit.SECONDS)
                .connectTimeout(15, TimeUnit.SECONDS).readTimeout(20, TimeUnit.SECONDS).build()
        }
    }
}
