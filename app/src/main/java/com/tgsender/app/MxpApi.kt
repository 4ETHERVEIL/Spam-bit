package com.tgsender.app

import android.util.Base64
import kotlinx.coroutines.CancellationException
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
 * Klien MXP.Feedback (mengikuti payload Valkyrie):
 * POST ke endpoint feedback (default https://mandau-xp.click/api/feedback.php)
 * dengan body application/x-www-form-urlencoded berisi field:
 * base64_image, caption, vip_key, hwid, brand, brand_token.
 *
 * brand_token adalah token brand yang tertanam di aplikasi dan di-decode saat
 * runtime oleh [MxpToken] (XOR key "VK5ALT!"), bukan token bot pengguna.
 * Timeout 60 detik; respons dianggap sukses bila HTTP 2xx dan JSON memuat
 * "status": true. Token tidak pernah dicetak ke log.
 */
class MxpApi(
    endpoint: String,
    brandToken: String,
    brand: String,
    vipKey: String,
    hwid: String
) {
    private val feedbackUrl = endpoint.trim()
    private val token = brandToken.trim()
    private val brandSlug = brand.trim().ifBlank { DEFAULT_BRAND }
    private val vip = vipKey.trim()
    private val deviceHwid = hwid.trim()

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

    /** MXP.Feedback: kirim JPEG (base64) + caption HTML + identitas brand. */
    suspend fun sendFeedback(jpegBytes: ByteArray, caption: String): TgResult<String> {
        val form = FormBody.Builder()
            .add("base64_image", Base64.encodeToString(jpegBytes, Base64.NO_WRAP))
            .add("caption", caption)
            .add("vip_key", vip)
            .add("hwid", deviceHwid)
            .add("brand", brandSlug)
            .add("brand_token", token)
            .build()
        return when (val r = postForm(feedbackUrl, form)) {
            is TgResult.Ok -> TgResult.Ok(str(r.value, "msg") ?: "ok")
            is TgResult.Err -> r
        }
    }

    private suspend fun postForm(url: String, body: FormBody): TgResult<JSONObject> {
        val request = Request.Builder().url(url).post(body).build()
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
                if (resp.isSuccessful && accepted) {
                    TgResult.Ok(json ?: JSONObject())
                } else {
                    val msg = json?.let { str(it, "msg") ?: str(it, "message") ?: str(it, "error") }
                    val retryAfter = json?.optInt("retry_after", -1)?.takeIf { it > 0 }
                        ?: json?.optJSONObject("parameters")
                            ?.optInt("retry_after", -1)
                            ?.takeIf { it > 0 }
                    val desc = msg ?: if (bodyText.isBlank()) {
                        "HTTP ${resp.code}"
                    } else {
                        bodyText.take(300)
                    }
                    TgResult.Err(resp.code, desc, retryAfter)
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: IOException) {
            TgResult.Err(-1, "Gagal terhubung ke API: ${e.message ?: e.javaClass.simpleName}")
        } catch (e: Exception) {
            TgResult.Err(-1, "Permintaan API gagal: ${e.message ?: e.javaClass.simpleName}")
        }
    }

    /** org.json mengembalikan "null" untuk JSON null; normalkan menjadi null. */
    private fun str(obj: JSONObject, key: String): String? {
        if (!obj.has(key) || obj.isNull(key)) return null
        return obj.optString(key).takeIf { it.isNotBlank() && it != "null" }
    }

    companion object {
        const val DEFAULT_FEEDBACK_URL = "https://mandau-xp.click/api/feedback.php"
        const val DEFAULT_BRAND = "valkyrie"
        const val MIN_TOKEN_LENGTH = 16
    }
}
