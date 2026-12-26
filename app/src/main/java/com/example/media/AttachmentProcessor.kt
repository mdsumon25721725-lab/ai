package com.example.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import com.example.data.model.AttachmentKind
import com.example.data.model.PendingAttachment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import kotlin.math.max

object AttachmentProcessor {
    private const val MAX_IMAGE_DIMENSION = 1600
    private const val MAX_INLINE_FILE_BYTES = 18L * 1024L * 1024L // Safe under Gemini's 20MB limit
    private const val MAX_TEXT_CHARS = 80_000

    private val TEXT_EXTENSIONS = setOf(
        "txt", "md", "csv", "tsv", "json", "xml", "html", "htm", "css", "js", "ts", "jsx", "tsx",
        "kt", "kts", "java", "py", "c", "cpp", "h", "hpp", "cs", "go", "rs", "rb", "php", "sql",
        "yaml", "yml", "toml", "ini", "cfg", "conf", "log", "sh", "bat", "gradle", "properties",
    )

    suspend fun processUri(context: Context, uri: Uri): Result<PendingAttachment> = withContext(Dispatchers.IO) {
        runCatching {
            val resolver = context.contentResolver
            val name = queryDisplayName(context, uri) ?: "attachment_${System.currentTimeMillis()}"
            val extension = name.substringAfterLast('.', "").lowercase()
            val detectedMime = resolver.getType(uri)
                ?: MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension)
                ?: guessMimeByExtension(extension)
                ?: "application/octet-stream"

            val kind = classifyAttachment(detectedMime, extension)

            when (kind) {
                AttachmentKind.IMAGE -> {
                    val bitmap = decodeScaledBitmap(context, uri, MAX_IMAGE_DIMENSION)
                        ?: error("ছবিটি পড়া যায়নি। অনুগ্রহ করে অন্য একটি ছবি নির্বাচন করুন।")
                    val cachedUri = cacheBitmapForHistory(context, bitmap, name)
                    val compressedBytes = compressToJpeg(bitmap)
                    PendingAttachment(
                        id = UUID.randomUUID().toString(),
                        name = name,
                        mimeType = "image/jpeg",
                        sizeBytes = compressedBytes.size.toLong(),
                        kind = AttachmentKind.IMAGE,
                        uri = cachedUri ?: uri,
                        bitmap = bitmap,
                        inlineBytes = compressedBytes,
                    )
                }
                AttachmentKind.TEXT_FILE -> {
                    val rawBytes = readBytesSafely(context, uri, MAX_INLINE_FILE_BYTES)
                    val fullText = rawBytes.toString(Charsets.UTF_8)
                    val truncated = if (fullText.length > MAX_TEXT_CHARS) {
                        fullText.take(MAX_TEXT_CHARS) + "\n\n... [ফাইলের বাকি অংশ সংক্ষিপ্ত করা হয়েছে]"
                    } else {
                        fullText
                    }
                    PendingAttachment(
                        id = UUID.randomUUID().toString(),
                        name = name,
                        mimeType = detectedMime,
                        sizeBytes = rawBytes.size.toLong(),
                        kind = AttachmentKind.TEXT_FILE,
                        uri = uri,
                        extractedText = truncated,
                    )
                }
                AttachmentKind.PDF, AttachmentKind.AUDIO, AttachmentKind.BINARY_DOCUMENT -> {
                    val bytes = readBytesSafely(context, uri, MAX_INLINE_FILE_BYTES)
                    PendingAttachment(
                        id = UUID.randomUUID().toString(),
                        name = name,
                        mimeType = detectedMime,
                        sizeBytes = bytes.size.toLong(),
                        kind = kind,
                        uri = uri,
                        inlineBytes = bytes,
                    )
                }
            }
        }
    }

    suspend fun processCameraBitmap(context: Context, bitmap: Bitmap): Result<PendingAttachment> =
        withContext(Dispatchers.IO) {
            runCatching {
                val scaled = scaleBitmapIfNeeded(bitmap, MAX_IMAGE_DIMENSION)
                val name = "camera_${System.currentTimeMillis()}.jpg"
                val cachedUri = cacheBitmapForHistory(context, scaled, name)
                val bytes = compressToJpeg(scaled)
                PendingAttachment(
                    id = UUID.randomUUID().toString(),
                    name = name,
                    mimeType = "image/jpeg",
                    sizeBytes = bytes.size.toLong(),
                    kind = AttachmentKind.IMAGE,
                    uri = cachedUri,
                    bitmap = scaled,
                    inlineBytes = bytes,
                )
            }
        }

    private fun classifyAttachment(mime: String, extension: String): AttachmentKind = when {
        mime.startsWith("image/") -> AttachmentKind.IMAGE
        mime == "application/pdf" || extension == "pdf" -> AttachmentKind.PDF
        mime.startsWith("audio/") -> AttachmentKind.AUDIO
        mime.startsWith("text/") ||
            mime == "application/json" ||
            mime == "application/xml" ||
            mime == "application/javascript" ||
            extension in TEXT_EXTENSIONS -> AttachmentKind.TEXT_FILE
        else -> AttachmentKind.BINARY_DOCUMENT
    }

    private fun guessMimeByExtension(ext: String): String? = when (ext) {
        "md" -> "text/markdown"
        "kt", "kts" -> "text/x-kotlin"
        "py" -> "text/x-python"
        "json" -> "application/json"
        "csv" -> "text/csv"
        "yaml", "yml" -> "text/yaml"
        "pdf" -> "application/pdf"
        "txt", "log" -> "text/plain"
        else -> null
    }

    private fun queryDisplayName(context: Context, uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) cursor.getString(idx) else null
            } else {
                null
            }
        }
    }.getOrNull()

    private fun readBytesSafely(context: Context, uri: Uri, maxBytes: Long): ByteArray {
        val stream = context.contentResolver.openInputStream(uri)
            ?: error("ফাইলটি খোলা যায়নি।")
        return stream.use { input ->
            val output = ByteArrayOutputStream()
            val buffer = ByteArray(16 * 1024)
            var total = 0L
            while (true) {
                val read = input.read(buffer)
                if (read == -1) break
                total += read
                if (total > maxBytes) {
                    error("ফাইলের আকার ১৮ MB এর বেশি। অনুগ্রহ করে ছোট ফাইল দিন।")
                }
                output.write(buffer, 0, read)
            }
            output.toByteArray()
        }
    }

    private fun decodeScaledBitmap(context: Context, uri: Uri, maxDim: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, bounds)
        }
        val largest = max(bounds.outWidth, bounds.outHeight)
        var sampleSize = 1
        while (largest / sampleSize > maxDim * 2) {
            sampleSize *= 2
        }
        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        val decoded = context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, decodeOpts)
        } ?: return null
        return scaleBitmapIfNeeded(decoded, maxDim)
    }

    private fun scaleBitmapIfNeeded(bitmap: Bitmap, maxDim: Int): Bitmap {
        val largest = max(bitmap.width, bitmap.height)
        if (largest <= maxDim) return bitmap
        val ratio = maxDim.toFloat() / largest.toFloat()
        val width = (bitmap.width * ratio).toInt().coerceAtLeast(1)
        val height = (bitmap.height * ratio).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bitmap, width, height, true)
    }

    private fun compressToJpeg(bitmap: Bitmap): ByteArray {
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, 85, out)
        return out.toByteArray()
    }

    private fun cacheBitmapForHistory(context: Context, bitmap: Bitmap, originalName: String): Uri? = runCatching {
        val dir = File(context.filesDir, "attachments").apply { mkdirs() }
        val safeName = "${UUID.randomUUID()}_${originalName.replace(Regex("[^a-zA-Z0-9._-]"), "_")}.jpg"
        val outFile = File(dir, safeName)
        FileOutputStream(outFile).use { fos ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, 80, fos)
        }
        Uri.fromFile(outFile)
    }.getOrNull()
}
