package com.tgsender.app

import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Klien ringan untuk Telegram Bot API (https://core.telegram.org/bots/api).
 * Token hanya dikirim ke api.telegram.org dan tidak pernah dicetak ke log.
 */
class TelegramApi(token: String) {

    private val base = "https://api.telegram.org/bot${token.trim()}/"

    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .writeTimeout(180, TimeUnit.SECONDS)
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

    // ------------------------------------------------------------------ HTTP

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

    private suspend fun execute(request: Request): TgResult<JSONObject> {
        return try {
            val response = client.newCall(request).awaitResponse()
            response.use { resp ->
                val bodyText = resp.body?.string().orEmpty()
                val json = try {
                    JSONObject(bodyText)
                } catch (_: Exception) {
                    null
                }
                when {
                    json == null -> TgResult.Err(
                        code = resp.code,
                        description = if (bodyText.isBlank()) "HTTP ${resp.code}" else bodyText.take(300)
                    )
                    json.optBoolean("ok", false) -> TgResult.Ok(json)
                    else -> {
                        val code = json.optInt("error_code", resp.code)
                        val desc = str(json, "description") ?: "Terjadi kesalahan (HTTP ${resp.code})"
                        val retryAfter = json.optJSONObject("parameters")
                            ?.optInt("retry_after", -1)
                            ?.takeIf { it > 0 }
                        TgResult.Err(code, desc, retryAfter)
                    }
                }
            }
        } catch (e: IOException) {
            TgResult.Err(-1, "Gagal terhubung ke Telegram: ${e.message ?: e.javaClass.simpleName}")
        }
    }

    // --------------------------------------------------------------- Methods

    suspend fun getMe(): TgResult<TgUser> {
        val request = Request.Builder().url(base + "getMe").get().build()
        return when (val r = execute(request)) {
            is TgResult.Err -> r
            is TgResult.Ok -> {
                val res = r.value.optJSONObject("result")
                    ?: return TgResult.Err(-2, "Respons getMe tidak valid.")
                TgResult.Ok(
                    TgUser(
                        id = res.optLong("id"),
                        username = str(res, "username"),
                        firstName = str(res, "first_name")
                    )
                )
            }
        }
    }

    suspend fun sendMessage(chatId: String, text: String): TgResult<Long> {
        val form = FormBody.Builder()
            .add("chat_id", chatId)
            .add("text", text)
            .build()
        val request = Request.Builder().url(base + "sendMessage").post(form).build()
        return when (val r = execute(request)) {
            is TgResult.Err -> r
            is TgResult.Ok -> TgResult.Ok(
                r.value.optJSONObject("result")?.optLong("message_id") ?: 0L
            )
        }
    }

    suspend fun sendPhoto(chatId: String, photo: PreparedPhoto, caption: String?): TgResult<Long> {
        val builder = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart("chat_id", chatId)
            .addFormDataPart(
                "photo",
                photo.fileName,
                photo.bytes.toRequestBody(photo.mimeType.toMediaType())
            )
        if (!caption.isNullOrBlank()) {
            builder.addFormDataPart("caption", caption.take(1024))
        }
        val request = Request.Builder().url(base + "sendPhoto").post(builder.build()).build()
        return when (val r = execute(request)) {
            is TgResult.Err -> r
            is TgResult.Ok -> TgResult.Ok(
                r.value.optJSONObject("result")?.optLong("message_id") ?: 0L
            )
        }
    }

    suspend fun sendVideo(chatId: String, video: PreparedVideo, caption: String?): TgResult<Long> {
        val builder = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart("chat_id", chatId)
            .addFormDataPart(
                "video",
                video.fileName,
                video.file.asRequestBody(video.mimeType.toMediaType())
            )
            .addFormDataPart("supports_streaming", "true")
        if (!caption.isNullOrBlank()) {
            builder.addFormDataPart("caption", caption.take(1024))
        }
        val request = Request.Builder().url(base + "sendVideo").post(builder.build()).build()
        return when (val r = execute(request)) {
            is TgResult.Err -> r
            is TgResult.Ok -> TgResult.Ok(
                r.value.optJSONObject("result")?.optLong("message_id") ?: 0L
            )
        }
    }

    /**
     * Hapus pesan di Telegram. Bot API hanya mengizinkan pesan berumur < 48 jam
     * dan bot harus punya akses ke chat tersebut (di chat pribadi: pesan keluar
     * dan pesan masuk).
     */
    suspend fun deleteMessage(chatId: String, messageId: Long): TgResult<Boolean> {
        val form = FormBody.Builder()
            .add("chat_id", chatId)
            .add("message_id", messageId.toString())
            .build()
        val request = Request.Builder().url(base + "deleteMessage").post(form).build()
        return when (val r = execute(request)) {
            is TgResult.Err -> r
            is TgResult.Ok -> TgResult.Ok(r.value.optBoolean("result", true))
        }
    }

    /**
     * Long polling getUpdates. [timeoutSec] = 0 untuk mengambil update yang tersedia segera.
     */
    suspend fun getUpdates(offset: Long, timeoutSec: Int = 20): TgResult<List<TgIncoming>> {
        val form = FormBody.Builder()
            .add("offset", offset.toString())
            .add("timeout", timeoutSec.toString())
            .add("limit", "100")
            .add("allowed_updates", ALLOWED_UPDATES)
            .build()
        val request = Request.Builder().url(base + "getUpdates").post(form).build()
        return when (val r = execute(request)) {
            is TgResult.Err -> r
            is TgResult.Ok -> TgResult.Ok(parseUpdates(r.value.optJSONArray("result")))
        }
    }

    /**
     * Mengambil daftar chat unik dari update terakhir (tanpa mengonfirmasi offset),
     * dipakai untuk fitur "Deteksi Chat ID". Hasil: (chatId, nama tampilan).
     */
    suspend fun getRecentChats(): TgResult<List<Pair<String, String>>> {
        val form = FormBody.Builder()
            .add("timeout", "0")
            .add("limit", "100")
            .add("allowed_updates", ALLOWED_UPDATES)
            .build()
        val request = Request.Builder().url(base + "getUpdates").post(form).build()
        return when (val r = execute(request)) {
            is TgResult.Err -> r
            is TgResult.Ok -> {
                val arr = r.value.optJSONArray("result")
                val chats = LinkedHashMap<String, String>()
                if (arr != null) {
                    for (i in arr.length() - 1 downTo 0) {
                        val update = arr.optJSONObject(i) ?: continue
                        val msg = messageOf(update) ?: continue
                        val chat = msg.optJSONObject("chat") ?: continue
                        val id = chat.optLong("id", 0L).toString()
                        if (id == "0") continue
                        if (chats.containsKey(id)) continue
                        val title = str(chat, "title")
                        val username = str(chat, "username")
                        val fullName = listOfNotNull(str(chat, "first_name"), str(chat, "last_name"))
                            .joinToString(" ")
                            .trim()
                            .ifBlank { null }
                        val name = title ?: username?.let { "@$it" } ?: fullName ?: "Chat"
                        chats[id] = name
                    }
                }
                TgResult.Ok(chats.map { it.key to it.value })
            }
        }
    }

    // --------------------------------------------------------------- Parsing

    private fun parseUpdates(arr: JSONArray?): List<TgIncoming> {
        val out = ArrayList<TgIncoming>()
        if (arr == null) return out
        for (i in 0 until arr.length()) {
            val update = arr.optJSONObject(i) ?: continue
            val updateId = update.optLong("update_id", -1L)
            if (updateId < 0) continue
            val msg = messageOf(update) ?: continue
            val chat = msg.optJSONObject("chat") ?: continue
            val chatId = chat.optLong("id", 0L)
            if (chatId == 0L) continue

            val from = msg.optJSONObject("from")
            val title = str(chat, "title")
            val fullName = listOfNotNull(str(from, "first_name"), str(from, "last_name"))
                .joinToString(" ")
                .trim()
                .ifBlank { null }
            val sender = title
                ?: str(from, "username")?.let { "@$it" }
                ?: fullName
                ?: str(chat, "username")?.let { "@$it" }
                ?: "Pengguna"

            val dateSec = msg.optLong("date", System.currentTimeMillis() / 1000L)
            out.add(
                TgIncoming(
                    updateId = updateId,
                    chatId = chatId.toString(),
                    sender = sender,
                    text = extractText(msg),
                    dateMillis = dateSec * 1000L,
                    messageId = msg.optLong("message_id", 0L)
                )
            )
        }
        return out
    }

    private fun messageOf(update: JSONObject): JSONObject? =
        update.optJSONObject("message") ?: update.optJSONObject("channel_post")

    private fun extractText(msg: JSONObject): String {
        str(msg, "text")?.let { return it }
        val caption = str(msg, "caption")
        return when {
            msg.has("photo") -> if (caption != null) "🖼 $caption" else "🖼 [Foto]"
            msg.has("sticker") -> "🌟 [Stiker]"
            msg.has("voice") -> "🎤 [Pesan suara]"
            msg.has("audio") -> "🎵 [Audio]"
            msg.has("document") -> if (caption != null) "📎 $caption" else "📎 [Dokumen]"
            msg.has("video") -> if (caption != null) "🎬 $caption" else "🎬 [Video]"
            msg.has("animation") -> "🎞 [GIF]"
            msg.has("location") -> "📍 [Lokasi]"
            msg.has("contact") -> "👤 [Kontak]"
            msg.has("video_note") -> "⭕ [Video bulat]"
            msg.has("poll") -> "📊 [Polling]"
            else -> "📩 [Pesan media]"
        }
    }

    /** org.json mengembalikan "null" untuk JSON null; normalkan menjadi null. */
    private fun str(obj: JSONObject?, key: String): String? {
        if (obj == null || !obj.has(key) || obj.isNull(key)) return null
        return obj.optString(key).takeIf { it.isNotBlank() && it != "null" }
    }

    companion object {
        private const val ALLOWED_UPDATES = "[\"message\",\"channel_post\"]"
    }
}
