package com.example.data.importexport

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.provider.OpenableColumns
import com.example.security.SafeImportValidator
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

data class SavedMediaResult(
    val relativePath: String,
    val displayName: String,
    val width: Int,
    val height: Int
)

/**
 * Stores uploaded photos privately inside filesDir/vault_media/ (excluded from cloud backup).
 * Downscales large images cleanly, respects EXIF orientation, and deletes safely on wipe/delete.
 */
object VaultMediaStore {
    private const val MEDIA_DIR = "vault_media"
    private const val MAX_DIMENSION = 1600
    private const val MAX_INPUT_BYTES = 15L * 1024L * 1024L

    private fun mediaRoot(context: Context): File =
        File(context.filesDir, MEDIA_DIR).apply { if (!exists()) mkdirs() }

    fun saveImageFromUri(context: Context, uri: Uri): Result<SavedMediaResult> = runCatching {
        val resolver = context.contentResolver
        var displayName = "photo.jpg"
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0 && !cursor.isNull(idx)) {
                    displayName = SafeImportValidator.sanitizeFileName(cursor.getString(idx), "photo.jpg")
                }
            }
        }

        val rawBytes = resolver.openInputStream(uri)?.use { stream ->
            val out = java.io.ByteArrayOutputStream()
            val buf = ByteArray(8192)
            var total = 0L
            while (true) {
                val read = stream.read(buf)
                if (read <= 0) break
                total += read
                require(total <= MAX_INPUT_BYTES) { "Photo exceeds the 15 MB safety limit." }
                out.write(buf, 0, read)
            }
            out.toByteArray()
        } ?: error("Could not read selected photo.")

        val decoded = decodeDownscaled(rawBytes, MAX_DIMENSION)
            ?: error("Unsupported or corrupted image format.")
        val rotated = applyExifRotation(rawBytes, decoded)

        val fileName = "${UUID.randomUUID()}.jpg"
        val destFile = File(mediaRoot(context), fileName)
        FileOutputStream(destFile).use { fos ->
            rotated.compress(Bitmap.CompressFormat.JPEG, 86, fos)
        }
        val width = rotated.width
        val height = rotated.height
        if (rotated !== decoded) decoded.recycle()
        rotated.recycle()

        SavedMediaResult(
            relativePath = "$MEDIA_DIR/$fileName",
            displayName = displayName,
            width = width,
            height = height
        )
    }

    fun resolveFile(context: Context, relativePath: String): File? {
        if (relativePath.isBlank()) return null
        if (relativePath.contains("..")) return null
        val root = mediaRoot(context).canonicalFile
        val target = File(context.filesDir, relativePath).canonicalFile
        val rootPrefix = if (root.path.endsWith(File.separator)) root.path else "${root.path}${File.separator}"
        if (!target.path.startsWith(rootPrefix)) return null
        return target.takeIf { it.exists() && it.isFile }
    }

    fun readMediaBytes(context: Context, relativePath: String, maxBytes: Long = 4L * 1024L * 1024L): ByteArray? {
        val file = resolveFile(context, relativePath) ?: return null
        if (file.length() <= 0L || file.length() > maxBytes) return null
        return try {
            file.readBytes()
        } catch (_: Exception) {
            null
        }
    }

    fun restoreMediaBytes(context: Context, bytes: ByteArray, maxBytes: Long = 4L * 1024L * 1024L): String? {
        if (bytes.isEmpty() || bytes.size.toLong() > maxBytes) return null
        return try {
            val decoded = decodeDownscaled(bytes, MAX_DIMENSION) ?: return null
            val fileName = "${UUID.randomUUID()}.jpg"
            val destFile = File(mediaRoot(context), fileName)
            FileOutputStream(destFile).use { fos ->
                decoded.compress(Bitmap.CompressFormat.JPEG, 86, fos)
            }
            decoded.recycle()
            "$MEDIA_DIR/$fileName"
        } catch (_: Exception) {
            null
        }
    }

    fun loadBitmap(context: Context, relativePath: String, maxDimension: Int = 1280): Bitmap? {
        val file = resolveFile(context, relativePath) ?: return null
        return try {
            val bytes = file.readBytes()
            decodeDownscaled(bytes, maxDimension)
        } catch (_: Exception) {
            null
        }
    }

    fun deleteMedia(context: Context, relativePath: String) {
        resolveFile(context, relativePath)?.delete()
    }

    fun wipeAllMedia(context: Context) {
        val root = File(context.filesDir, MEDIA_DIR)
        if (root.exists()) {
            root.deleteRecursively()
        }
    }

    private fun decodeDownscaled(bytes: ByteArray, maxDim: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        var sample = 1
        while (bounds.outWidth / sample > maxDim || bounds.outHeight / sample > maxDim) {
            sample *= 2
        }
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
    }

    private fun applyExifRotation(bytes: ByteArray, bitmap: Bitmap): Bitmap {
        return try {
            val exif = ExifInterface(ByteArrayInputStream(bytes))
            val orientation = exif.getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            )
            val degrees = when (orientation) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }
            if (degrees == 0f) bitmap
            else {
                val matrix = Matrix().apply { postRotate(degrees) }
                Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
            }
        } catch (_: Exception) {
            bitmap
        }
    }
}
