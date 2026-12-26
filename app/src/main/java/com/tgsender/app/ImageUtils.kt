package com.tgsender.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Locale

object ImageUtils {
    /** Batas aman di bawah limit 10 MB milik Telegram sendPhoto. */
    private const val MAX_PHOTO_BYTES = 9 * 1024 * 1024
    private const val MAX_DIMENSION = 2560

    /** Batas unggah video Bot API Telegram. */
    const val MAX_VIDEO_BYTES = 50L * 1024L * 1024L

    fun queryName(context: Context, uri: Uri): String {
        var name = "foto.jpg"
        try {
            context.contentResolver.query(
                uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) {
                        cursor.getString(idx)?.takeIf { it.isNotBlank() }?.let { name = it }
                    }
                }
            }
        } catch (_: Exception) {
            // pakai nama default
        }
        return name
    }

    fun resolveMime(context: Context, uri: Uri, name: String): String {
        val fromResolver = try {
            context.contentResolver.getType(uri)
        } catch (_: Exception) {
            null
        }
        val candidate = (fromResolver ?: guessMime(name)).lowercase(Locale.ROOT)
        return when {
            candidate.contains("png") -> "image/png"
            candidate.contains("webp") -> "image/webp"
            candidate.contains("jpg") || candidate.contains("jpeg") -> "image/jpeg"
            else -> candidate
        }
    }

    private fun guessMime(name: String): String = when {
        name.endsWith(".png", ignoreCase = true) -> "image/png"
        name.endsWith(".webp", ignoreCase = true) -> "image/webp"
        name.endsWith(".mp4", ignoreCase = true) || name.endsWith(".m4v", ignoreCase = true) -> "video/mp4"
        name.endsWith(".mov", ignoreCase = true) -> "video/quicktime"
        name.endsWith(".webm", ignoreCase = true) -> "video/webm"
        name.endsWith(".mkv", ignoreCase = true) -> "video/x-matroska"
        name.endsWith(".3gp", ignoreCase = true) -> "video/3gpp"
        else -> "image/jpeg"
    }

    /** Ukuran file dari content resolver (null bila tidak tersedia). */
    fun querySize(context: Context, uri: Uri): Long? {
        try {
            context.contentResolver.query(
                uri, arrayOf(OpenableColumns.SIZE), null, null, null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (idx >= 0 && !cursor.isNull(idx)) return cursor.getLong(idx)
                }
            }
        } catch (_: Exception) {
            // abaikan
        }
        return null
    }

    private fun baseName(name: String): String =
        name.substringBeforeLast('.').ifBlank { "foto" }

    private fun readBytes(context: Context, image: PickedImage): ByteArray =
        try {
            context.contentResolver.openInputStream(image.uri)?.use { it.readBytes() }
        } catch (_: Exception) {
            null
        } ?: throw IllegalStateException("Gambar \"${image.name}\" tidak bisa dibaca.")

    /**
     * Membaca gambar menjadi byte siap kirim ke Telegram.
     * - JPEG/PNG/WebP <= 9 MB dikirim apa adanya.
     * - Format lain (mis. HEIC) atau file besar dikonversi ke JPEG dan diperkecil.
     */
    fun preparePhoto(context: Context, image: PickedImage): PreparedPhoto {
        val raw = readBytes(context, image)

        val directMime = when {
            image.mime.equals("image/jpeg", ignoreCase = true) ||
                image.mime.equals("image/jpg", ignoreCase = true) -> "image/jpeg"
            image.mime.equals("image/png", ignoreCase = true) -> "image/png"
            image.mime.equals("image/webp", ignoreCase = true) -> "image/webp"
            else -> null
        }

        if (directMime != null && raw.size <= MAX_PHOTO_BYTES) {
            val ext = when (directMime) {
                "image/png" -> "png"
                "image/webp" -> "webp"
                else -> "jpg"
            }
            return PreparedPhoto(raw, "${baseName(image.name)}.$ext", directMime)
        }

        // Konversi / kompres ke JPEG
        val output = encodeJpeg(raw, image.name)
        return PreparedPhoto(output, "${baseName(image.name)}.jpg", "image/jpeg")
    }

    /**
     * Selalu menghasilkan byte JPEG (dipakai API feedback upload yang mewajibkan
     * gambar JPEG). Kualitas & ukuran mengikuti batas aman yang sama.
     */
    fun prepareJpeg(context: Context, image: PickedImage): ByteArray {
        val raw = readBytes(context, image)
        return encodeJpeg(raw, image.name)
    }

    /**
     * Menyalin video dari content URI ke file cache agar bisa diunggah streaming
     * oleh OkHttp tanpa memuat seluruh video ke RAM. Batas 50 MB (limit Bot API).
     */
    fun prepareVideo(context: Context, attachment: ChatAttachment): PreparedVideo {
        val mime = if (attachment.mime.startsWith("video/")) attachment.mime else guessMime(attachment.name)
        val ext = when {
            mime.contains("webm") -> "webm"
            mime.contains("quicktime") || mime.contains("mov") -> "mov"
            mime.contains("3gpp") -> "3gp"
            mime.contains("matroska") -> "mkv"
            else -> "mp4"
        }
        val base = baseName(attachment.name)
            .take(40)
            .replace(Regex("[^A-Za-z0-9._-]"), "_")
            .ifBlank { "video" }
        val outFile = File(context.cacheDir, "chat_video_${System.currentTimeMillis()}_$base.$ext")
        var total = 0L
        try {
            val input = context.contentResolver.openInputStream(attachment.uri)
                ?: throw IllegalStateException("Video \"${attachment.name}\" tidak bisa dibaca.")
            input.use { ins ->
                outFile.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = ins.read(buf)
                        if (n < 0) break
                        total += n
                        if (total > MAX_VIDEO_BYTES) {
                            throw IllegalStateException("Video terlalu besar (maks 50 MB).")
                        }
                        out.write(buf, 0, n)
                    }
                }
            }
            if (total <= 0L) throw IllegalStateException("Video \"${attachment.name}\" kosong.")
        } catch (e: Exception) {
            outFile.delete()
            throw e
        }
        return PreparedVideo(outFile, "$base.$ext", if (mime.startsWith("video/")) mime else "video/mp4")
    }

    private fun encodeJpeg(raw: ByteArray, name: String): ByteArray {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(raw, 0, raw.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            throw IllegalStateException("Format gambar \"$name\" tidak didukung.")
        }

        var sample = 1
        while (bounds.outWidth / (sample * 2) >= 1280 && bounds.outHeight / (sample * 2) >= 1280) {
            sample *= 2
        }
        val decoded = try {
            BitmapFactory.decodeByteArray(raw, 0, raw.size, BitmapFactory.Options().apply {
                inSampleSize = sample
            })
        } catch (_: OutOfMemoryError) {
            null
        } ?: throw IllegalStateException("Gagal memproses gambar \"$name\" (terlalu besar).")

        val scale = minOf(1f, MAX_DIMENSION.toFloat() / maxOf(decoded.width, decoded.height))
        val bitmap = if (scale < 1f) {
            Bitmap.createScaledBitmap(
                decoded,
                (decoded.width * scale).toInt().coerceAtLeast(1),
                (decoded.height * scale).toInt().coerceAtLeast(1),
                true
            )
        } else {
            decoded
        }

        var quality = 88
        var output: ByteArray
        while (true) {
            val stream = ByteArrayOutputStream()
            bitmap.compress(Bitmap.CompressFormat.JPEG, quality, stream)
            output = stream.toByteArray()
            if (output.size <= MAX_PHOTO_BYTES || quality <= 50) break
            quality -= 10
        }
        if (bitmap !== decoded) decoded.recycle()
        bitmap.recycle()

        if (output.size > MAX_PHOTO_BYTES) {
            throw IllegalStateException("Gambar \"$name\" terlalu besar (maks 10 MB).")
        }
        return output
    }
}
