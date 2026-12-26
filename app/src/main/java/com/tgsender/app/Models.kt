package com.tgsender.app

import android.net.Uri
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** Gambar yang dipilih pengguna dari galeri (belum diproses). */
data class PickedImage(
    val uri: Uri,
    val name: String,
    val mime: String
)

/** Gambar siap unggah (sudah dikonversi/dikompres bila perlu). */
class PreparedPhoto(
    val bytes: ByteArray,
    val fileName: String,
    val mimeType: String
)

/** Lampiran foto/video yang dipilih di tab Chat. */
data class ChatAttachment(
    val uri: Uri,
    val name: String,
    val mime: String,
    val isVideo: Boolean
)

/** Video siap unggah; byte disimpan di file cache agar tidak memenuhi RAM. */
class PreparedVideo(
    val file: File,
    val fileName: String,
    val mimeType: String
)

data class TgUser(
    val id: Long,
    val username: String?,
    val firstName: String?
)

/** Pesan masuk hasil parsing getUpdates. */
data class TgIncoming(
    val updateId: Long,
    val chatId: String,
    val sender: String,
    val text: String,
    val dateMillis: Long,
    val messageId: Long = 0L
)

sealed class TgResult<out T> {
    data class Ok<T>(val value: T) : TgResult<T>()
    data class Err(
        val code: Int,
        val description: String,
        val retryAfter: Int? = null
    ) : TgResult<Nothing>()
}

enum class LogLevel { INFO, OK, WARN, ERROR }

data class LogEntry(
    val id: Long,
    val time: Long,
    val level: LogLevel,
    val text: String
)

data class ChatMessage(
    val id: String,
    val chatId: String,
    val outgoing: Boolean,
    val sender: String,
    val text: String,
    val time: Long,
    val isImage: Boolean = false,
    val messageId: Long? = null
)

object Format {
    fun clock(ms: Long): String {
        val cal = Calendar.getInstance().apply { timeInMillis = ms }
        val now = Calendar.getInstance()
        val sameDay = cal.get(Calendar.YEAR) == now.get(Calendar.YEAR) &&
            cal.get(Calendar.DAY_OF_YEAR) == now.get(Calendar.DAY_OF_YEAR)
        val pattern = if (sameDay) "HH:mm" else "dd/MM HH:mm"
        return SimpleDateFormat(pattern, Locale.getDefault()).format(Date(ms))
    }

    fun logTime(ms: Long): String =
        SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(ms))

    fun seconds(value: Double): String =
        if (value == value.toLong().toDouble()) value.toLong().toString() else value.toString()
}
