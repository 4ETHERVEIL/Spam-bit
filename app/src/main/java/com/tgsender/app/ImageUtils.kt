package com.tgsender.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import java.io.ByteArrayOutputStream
import java.util.Locale

object ImageUtils {
    /** Batas aman di bawah limit 10 MB milik Telegram sendPhoto. */
    private const val MAX_PHOTO_BYTES = 9 * 1024 * 1024
    private const val MAX_DIMENSION = 2560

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
        else -> "image/jpeg"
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
