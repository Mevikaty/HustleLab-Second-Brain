package com.example.data.importexport

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.documentfile.provider.DocumentFile
import com.example.data.model.SourceType
import com.example.security.SafeImportValidator
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.util.zip.InflaterInputStream

data class ImportedDocument(
    val title: String,
    val content: String,
    val sourceType: SourceType,
    val displayName: String,
    val folderPath: String = "",
    val mediaPath: String = "",
    val warnings: List<String> = emptyList()
)

sealed interface ImportResult {
    data class SingleSuccess(val document: ImportedDocument) : ImportResult
    data class ArchiveSuccess(val documents: List<ImportedDocument>, val folderCount: Int, val skippedCount: Int, val warnings: List<String>) : ImportResult
    data class Failure(val reason: String) : ImportResult
}

/**
 * Imports PDF, TXT, Markdown files, photos, and nested folder archives strictly via Android SAF.
 * Never requests broad storage permissions and never modifies original source files.
 */
object DocumentImporter {

    fun importSingleUri(context: Context, uri: Uri): ImportResult {
        val resolver = context.contentResolver
        var displayName = "document.txt"
        var declaredSize = -1L

        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (nameIdx >= 0 && !cursor.isNull(nameIdx)) {
                    displayName = SafeImportValidator.sanitizeFileName(cursor.getString(nameIdx))
                }
                if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                    declaredSize = cursor.getLong(sizeIdx)
                }
            }
        }

        if (declaredSize > SafeImportValidator.MAX_SINGLE_FILE_BYTES) {
            return ImportResult.Failure("File exceeds the 10 MB safety limit.")
        }
        if (!SafeImportValidator.isSupportedFile(displayName)) {
            return ImportResult.Failure("Unsupported file type. Choose a PDF, TXT, or Markdown file.")
        }

        return try {
            val bytes = resolver.openInputStream(uri)?.use { readBoundedBytes(it, SafeImportValidator.MAX_SINGLE_FILE_BYTES) }
                ?: return ImportResult.Failure("Could not open selected file.")

            val ext = SafeImportValidator.extensionOf(displayName)
            val title = displayName.substringBeforeLast('.').ifBlank { displayName }
            val warnings = mutableListOf<String>()

            val (rawText, sourceType) = when (ext) {
                "pdf" -> {
                    val extracted = extractTextFromPdfBytes(bytes)
                    if (extracted.isEncrypted) {
                        return ImportResult.Failure("This PDF appears to be password-protected and cannot be indexed locally.")
                    }
                    if (extracted.text.isBlank()) {
                        return ImportResult.Failure("No selectable text found in PDF (it may be scanned images). Export or OCR the PDF first.")
                    }
                    if (extracted.warning != null) warnings.add(extracted.warning)
                    extracted.text to SourceType.PDF
                }
                "md", "markdown" -> decodeUtf8(bytes) to SourceType.MARKDOWN
                else -> decodeUtf8(bytes) to SourceType.TXT
            }

            val safeText = SafeImportValidator.truncateSafely(rawText.trim())
            if (safeText.isBlank()) {
                return ImportResult.Failure("The selected file is empty.")
            }

            ImportResult.SingleSuccess(
                ImportedDocument(
                    title = title,
                    content = safeText,
                    sourceType = sourceType,
                    displayName = displayName,
                    warnings = warnings
                )
            )
        } catch (e: TooLargeException) {
            ImportResult.Failure("File exceeds the 10 MB safety limit.")
        } catch (e: Exception) {
            ImportResult.Failure("Import failed: ${e.localizedMessage ?: "unknown error"}")
        }
    }

    fun importFolderArchiveTree(context: Context, treeUri: Uri): ImportResult {
        val root = DocumentFile.fromTreeUri(context, treeUri)
            ?: return ImportResult.Failure("Could not access selected folder.")
        if (!root.isDirectory) {
            return ImportResult.Failure("Selected location is not a folder.")
        }

        val collected = mutableListOf<ImportedDocument>()
        val warnings = mutableListOf<String>()
        val discoveredFolders = mutableSetOf<String>()
        var skipped = 0
        val rootName = SafeImportValidator.sanitizeFolderName(root.name ?: "").takeIf { it.isNotBlank() }

        fun walk(dir: DocumentFile, relativePath: String) {
            if (collected.size >= SafeImportValidator.MAX_VAULT_FILES) return
            val children = dir.listFiles()
            for (child in children) {
                if (collected.size >= SafeImportValidator.MAX_VAULT_FILES) {
                    warnings.add("Stopped at ${SafeImportValidator.MAX_VAULT_FILES} files safety cap.")
                    return
                }
                val rawName = child.name ?: continue
                if (rawName.startsWith(".")) continue // skip hidden config folders
                if (child.isDirectory) {
                    val nextPath = SafeImportValidator.sanitizeFolderName(
                        if (relativePath.isBlank()) rawName else "$relativePath/$rawName"
                    )
                    if (nextPath.isNotBlank()) discoveredFolders.add(nextPath)
                    walk(child, nextPath)
                } else if (child.isFile) {
                    val safeName = SafeImportValidator.sanitizeFileName(rawName)
                    val ext = SafeImportValidator.extensionOf(safeName)
                    val title = safeName.substringBeforeLast('.').ifBlank { safeName }
                    try {
                        when {
                            ext in SafeImportValidator.IMAGE_EXTENSIONS -> {
                                val saved = VaultMediaStore.saveImageFromUri(context, child.uri)
                                saved.onSuccess { media ->
                                    if (relativePath.isNotBlank()) discoveredFolders.add(relativePath)
                                    collected.add(
                                        ImportedDocument(
                                            title = title,
                                            content = "",
                                            sourceType = SourceType.IMAGE,
                                            displayName = media.displayName,
                                            folderPath = relativePath,
                                            mediaPath = media.relativePath
                                        )
                                    )
                                }.onFailure { skipped++ }
                            }
                            ext == "pdf" -> {
                                val bytes = context.contentResolver.openInputStream(child.uri)
                                    ?.use { readBoundedBytes(it, SafeImportValidator.MAX_SINGLE_FILE_BYTES) }
                                if (bytes == null) {
                                    skipped++
                                    continue
                                }
                                val extracted = extractTextFromPdfBytes(bytes)
                                if (extracted.isEncrypted || extracted.text.isBlank()) {
                                    skipped++
                                    continue
                                }
                                if (relativePath.isNotBlank()) discoveredFolders.add(relativePath)
                                collected.add(
                                    ImportedDocument(
                                        title = title,
                                        content = SafeImportValidator.truncateSafely(extracted.text.trim()),
                                        sourceType = SourceType.PDF,
                                        displayName = safeName,
                                        folderPath = relativePath
                                    )
                                )
                            }
                            ext in setOf("md", "markdown", "txt") -> {
                                val bytes = context.contentResolver.openInputStream(child.uri)
                                    ?.use { readBoundedBytes(it, SafeImportValidator.MAX_SINGLE_FILE_BYTES) }
                                if (bytes == null) {
                                    skipped++
                                    continue
                                }
                                val text = SafeImportValidator.truncateSafely(decodeUtf8(bytes).trim())
                                if (text.isBlank()) {
                                    skipped++
                                    continue
                                }
                                if (relativePath.isNotBlank()) discoveredFolders.add(relativePath)
                                collected.add(
                                    ImportedDocument(
                                        title = title,
                                        content = text,
                                        sourceType = SourceType.ARCHIVE,
                                        displayName = safeName,
                                        folderPath = relativePath
                                    )
                                )
                            }
                            else -> skipped++
                        }
                    } catch (_: Exception) {
                        skipped++
                    }
                }
            }
        }

        walk(root, rootName.orEmpty())
        if (collected.isEmpty()) {
            return ImportResult.Failure("No Markdown, TXT, PDF, or photo files found in this folder.")
        }
        return ImportResult.ArchiveSuccess(collected, discoveredFolders.size, skipped, warnings)
    }

    private class TooLargeException : Exception()

    private fun readBoundedBytes(stream: java.io.InputStream, maxBytes: Long): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var total = 0L
        while (true) {
            val read = stream.read(buf)
            if (read <= 0) break
            total += read
            if (total > maxBytes) throw TooLargeException()
            out.write(buf, 0, read)
        }
        return out.toByteArray()
    }

    private fun decodeUtf8(bytes: ByteArray): String {
        val raw = String(bytes, StandardCharsets.UTF_8)
        return raw.removePrefix("\uFEFF").replace("\u0000", "")
    }

    data class PdfExtraction(val text: String, val isEncrypted: Boolean = false, val warning: String? = null)

    /**
     * Dependency-free pure-Kotlin PDF text extractor (100% 16 KB page-size safe, zero native libs).
     * Decodes FlateDecode content streams and extracts BT/ET text operators (`Tj`, `TJ`).
     */
    internal fun extractTextFromPdfBytes(bytes: ByteArray): PdfExtraction {
        val rawLatin = String(bytes, StandardCharsets.ISO_8859_1)
        if (!rawLatin.startsWith("%PDF-")) {
            return PdfExtraction("", warning = "File does not have a valid PDF header.")
        }
        if (rawLatin.contains("/Encrypt")) {
            return PdfExtraction("", isEncrypted = true)
        }

        val extracted = StringBuilder()
        var pos = 0
        var streamCount = 0

        while (pos < bytes.size && extracted.length < SafeImportValidator.MAX_EXTRACTED_CHARS) {
            val streamMarker = rawLatin.indexOf("stream", pos)
            if (streamMarker < 0) break
            val endStream = rawLatin.indexOf("endstream", streamMarker + 6)
            if (endStream < 0) break

            var dataStart = streamMarker + 6
            if (dataStart < bytes.size && bytes[dataStart] == '\r'.code.toByte()) dataStart++
            if (dataStart < bytes.size && bytes[dataStart] == '\n'.code.toByte()) dataStart++
            var dataEnd = endStream
            if (dataEnd > dataStart && bytes[dataEnd - 1] == '\n'.code.toByte()) dataEnd--
            if (dataEnd > dataStart && bytes[dataEnd - 1] == '\r'.code.toByte()) dataEnd--

            val headerStart = (streamMarker - 300).coerceAtLeast(0)
            val dictHeader = rawLatin.substring(headerStart, streamMarker)
            val isFlate = dictHeader.contains("/FlateDecode")
            val isImage = dictHeader.contains("/Subtype /Image") || dictHeader.contains("/Subtype/Image")

            if (!isImage && dataEnd > dataStart) {
                val slice = bytes.copyOfRange(dataStart, dataEnd)
                val decodedStream = if (isFlate) tryInflate(slice) else slice
                if (decodedStream != null) {
                    val streamText = parsePdfContentStream(String(decodedStream, StandardCharsets.ISO_8859_1))
                    if (streamText.isNotBlank()) {
                        if (extracted.isNotEmpty()) extracted.append("\n\n")
                        extracted.append(streamText)
                        streamCount++
                    }
                }
            }
            pos = endStream + 9
        }

        val cleaned = extracted.toString()
            .replace(Regex("[ \t]{2,}"), " ")
            .replace(Regex("\n{3,}"), "\n\n")
            .trim()
        val warning = if (cleaned.isNotBlank() && streamCount > 0) {
            "Extracted with built-in local PDF parser. Complex table layouts or custom font encodings may need review."
        } else null
        return PdfExtraction(cleaned, isEncrypted = false, warning = warning)
    }

    private fun tryInflate(data: ByteArray): ByteArray? {
        return try {
            InflaterInputStream(ByteArrayInputStream(data)).use { inflater ->
                readBoundedBytes(inflater, 4L * 1024L * 1024L)
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun parsePdfContentStream(stream: String): String {
        val sb = StringBuilder()
        val btRegex = Regex("""BT(.*?)ET""", RegexOption.DOT_MATCHES_ALL)
        val tjRegex = Regex("""\(([^()\\]*(?:\\.[^()\\]*)*)\)\s*Tj""")
        val arrayTjRegex = Regex("""\[(.*?)]\s*TJ""", RegexOption.DOT_MATCHES_ALL)
        val parenRegex = Regex("""\(([^()\\]*(?:\\.[^()\\]*)*)\)""")

        for (btMatch in btRegex.findAll(stream)) {
            val block = btMatch.groupValues[1]
            for (tjMatch in tjRegex.findAll(block)) {
                sb.append(unescapePdfString(tjMatch.groupValues[1])).append(' ')
            }
            for (arrMatch in arrayTjRegex.findAll(block)) {
                val inner = arrMatch.groupValues[1]
                for (pMatch in parenRegex.findAll(inner)) {
                    sb.append(unescapePdfString(pMatch.groupValues[1]))
                }
                sb.append(' ')
            }
            if (block.contains("T*") || block.contains("Td") || block.contains("TD")) {
                sb.append('\n')
            }
        }
        return sb.toString().trim()
    }

    private fun unescapePdfString(s: String): String =
        s.replace("\\n", "\n")
            .replace("\\r", "\r")
            .replace("\\t", "\t")
            .replace("\\(", "(")
            .replace("\\)", ")")
            .replace("\\\\", "\\")
}
