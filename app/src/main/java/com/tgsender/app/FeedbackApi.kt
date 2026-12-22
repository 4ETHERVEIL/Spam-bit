package com.tgsender.app

import android.util.Base64
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Klien untuk API feedback upload (gambar base64 + caption HTML).
 *
 * Kontrak mengikuti file referensi 07_valkyrie_feedback_upload_clean.lua:
 * - POST application/x-www-form-urlencoded, timeout 60 detik.
 * - Mode AUTO_FEEDBACK: base64_image, caption, bot_token=<UploadKey>.
 * - Mode MXP_FEEDBACK: base64_image, caption, vip_key, hwid, brand, brand_token=<UploadKey>.
 * - Sukses bila respons JSON memuat "status": true.
 * UploadKey tidak pernah dicetak ke log.
 */
class FeedbackApi(
    endpoint: String,
    uploadKey: String,
    private val mode: ApiMode,
    private val brand: String,
    private val vipKey: String,
    private val hwid: String
) {
    private val url = endpoint.trim()
    private val key = uploadKey.trim()

    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(65, TimeUnit.SECONDS)
        .writeTimeout(90, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    /** Bebaskan resource jaringan setelah selesai dipakai. */
    fun close() {
        try {
            client.connectionPool.evictAll()
            client.dispatcher.executorService.shutdown()
        } catch (_: Exception) {
            // abaikan
        }
    }

    private suspend fun Call.awaitResponse(): Response = suspendCancellableCoroutine { cont ->
        cont.invokeOnCancellation {
            try {
                cancel()
            } catch (_: Throwable) {
                // abaikan
            }
        }
        enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (cont.isActive) cont.resumeWithException(e)
            }

            override fun onResponse(call: Call, response: Response) {
                if (cont.isActive) cont.resume(response) else response.close()
            }
        })
    }

    suspend fun sendPhoto(jpegBytes: ByteArray, caption: String): TgResult<String> {
        val base64Image = Base64.encodeToString(jpegBytes, Base64.NO_WRAP)
        val form = FormBody.Builder()
            .add("base64_image", base64Image)
            .add("caption", caption)
        when (mode) {
            ApiMode.AUTO_FEEDBACK -> form.add("bot_token", key)
            ApiMode.MXP_FEEDBACK -> {
                form.add("vip_key", vipKey.trim())
                form.add("hwid", hwid.trim())
                form.add("brand", brand.trim().ifBlank { DEFAULT_BRAND })
                form.add("brand_token", key)
            }
        }
        val request = Request.Builder().url(url).post(form.build()).build()

        return try {
            val response = client.newCall(request).awaitResponse()
            response.use { resp ->
                val bodyText = resp.body?.string().orEmpty()
                val json = try {
                    JSONObject(bodyText)
                } catch (_: Exception) {
                    null
                }
                val accepted = json?.optBoolean("status", false) == true
                val msg = json?.let { str(it, "msg") ?: str(it, "message") }

                if (resp.isSuccessful && accepted) {
                    TgResult.Ok(msg ?: "ok")
                } else {
                    val retryAfter = json?.optInt("retry_after", -1)?.takeIf { it > 0 }
                        ?: json?.optJSONObject("parameters")
                            ?.optInt("retry_after", -1)
                            ?.takeIf { it > 0 }
                    val desc = msg ?: if (bodyText.isBlank()) {
                        "HTTP ${resp.code}"
                    } else {
                        bodyText.take(300)
                    }
                    val code = when {
                        resp.code == 429 -> 429
                        resp.isSuccessful -> 200
                        else -> resp.code
                    }
                    TgResult.Err(code, desc, retryAfter)
                }
            }
        } catch (e: IOException) {
            TgResult.Err(-1, "Gagal terhubung ke API: ${e.message ?: e.javaClass.simpleName}")
        }
    }

    /** org.json mengembalikan "null" untuk JSON null; normalkan menjadi null. */
    private fun str(obj: JSONObject, key: String): String? {
        if (!obj.has(key) || obj.isNull(key)) return null
        return obj.optString(key).takeIf { it.isNotBlank() && it != "null" }
    }

    companion object {
        const val DEFAULT_ENDPOINT = "https://mandau-xp.click/api/feedback.php"
        const val DEFAULT_BRAND = "valkyrie"
        const val MIN_KEY_LENGTH = 16
    }
}
