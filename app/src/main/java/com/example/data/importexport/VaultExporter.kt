package com.example.data.importexport

import android.content.Context
import android.net.Uri
import com.example.data.model.FolderEntity
import com.example.data.model.LinkEntity
import com.example.data.model.NoteRecord
import com.example.security.SafeImportValidator
import com.example.security.VaultCrypto
import org.json.JSONArray
import org.json.JSONObject
import java.nio.charset.StandardCharsets
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

data class RestoredVaultData(
    val folders: List<FolderEntity>,
    val notes: List<RestoredNote>,
    val links: List<RestoredLink>
)

data class RestoredNote(
    val oldId: Long,
    val title: String,
    val content: String,
    val folderName: String?,
    val tags: List<String>,
    val sourceType: String,
    val sourceDisplayName: String,
    val isFavorite: Boolean,
    val createdAt: Long,
    val updatedAt: Long,
    val mediaPath: String = ""
)

data class RestoredLink(
    val sourceOldId: Long,
    val targetOldId: Long,
    val origin: String,
    val confidence: Float,
    val reason: String
)

/**
 * Handles portable Markdown ZIP export and password-encrypted .hlvault backup/restore.
 * Uses Android Keystore-independent PBKDF2 + AES-256-GCM so backups restore cleanly on new devices.
 * Backup schema v2 bundles attached photos safely inside the encrypted archive (with per-file size caps).
 */
object VaultExporter {
    private const val MAX_TOTAL_BACKUP_MEDIA_BYTES = 18L * 1024L * 1024L

    fun escapeYamlDoubleQuoted(value: String): String =
        value
            .replace("\\", "\\\\")
            .replace("\"", "\\\"")
            .replace("\r", " ")
            .replace("\n", " ")

    fun exportMarkdownZip(context: Context, destinationUri: Uri, notes: List<NoteRecord>): Result<Int> =
        runCatching {
            val usedPaths = mutableSetOf<String>()
            context.contentResolver.openOutputStream(destinationUri)?.use { out ->
                ZipOutputStream(out).use { zip ->
                    for (note in notes) {
                        val folderPart = note.folderName?.let {
                            SafeImportValidator.sanitizeFolderName(it).trim('/')
                        }.orEmpty()
                        val baseFile = SafeImportValidator.sanitizeFileName(note.title, "note_${note.id}")
                        var entryPath = if (folderPart.isNotEmpty()) "$folderPart/$baseFile.md" else "$baseFile.md"
                        var suffix = 2
                        while (!usedPaths.add(entryPath.lowercase())) {
                            entryPath = if (folderPart.isNotEmpty()) {
                                "$folderPart/${baseFile}_$suffix.md"
                            } else {
                                "${baseFile}_$suffix.md"
                            }
                            suffix++
                        }

                        val frontmatter = buildString {
                            appendLine("---")
                            appendLine("title: \"${escapeYamlDoubleQuoted(note.title)}\"")
                            if (note.tags.isNotEmpty()) {
                                val safeTags = note.tags.joinToString(", ") { "\"${escapeYamlDoubleQuoted(it)}\"" }
                                appendLine("tags: [$safeTags]")
                            }
                            if (!note.folderName.isNullOrBlank()) {
                                appendLine("folder: \"${escapeYamlDoubleQuoted(note.folderName)}\"")
                            }
                            appendLine("favorite: ${note.isFavorite}")
                            appendLine("source: ${note.sourceType.storageValue}")
                            appendLine("---")
                            appendLine()
                            append(note.content)
                        }

                        zip.putNextEntry(ZipEntry(entryPath))
                        zip.write(frontmatter.toByteArray(StandardCharsets.UTF_8))
                        zip.closeEntry()
                    }
                }
            } ?: error("Cannot write to selected destination.")
            notes.size
        }

    fun exportEncryptedBackup(
        context: Context,
        destinationUri: Uri,
        folders: List<FolderEntity>,
        notes: List<NoteRecord>,
        links: List<LinkEntity>,
        passphrase: String
    ): Result<Int> = runCatching {
        require(passphrase.length >= 6) { "Passphrase must be at least 6 characters." }
        var totalMediaBytes = 0L

        val payload = JSONObject().apply {
            put("schemaVersion", 2)
            put("exportedAt", System.currentTimeMillis())
            put("appId", "nl.hustlelab.secondbrain")

            val foldersJson = JSONArray()
            folders.forEach { f ->
                foldersJson.put(JSONObject().apply {
                    put("name", f.name)
                    put("colorKey", f.colorKey)
                    put("createdAt", f.createdAt)
                })
            }
            put("folders", foldersJson)

            val notesJson = JSONArray()
            notes.forEach { n ->
                var mediaBase64 = ""
                if (n.mediaPath.isNotBlank() && totalMediaBytes < MAX_TOTAL_BACKUP_MEDIA_BYTES) {
                    val mediaBytes = VaultMediaStore.readMediaBytes(context, n.mediaPath)
                    if (mediaBytes != null && totalMediaBytes + mediaBytes.size <= MAX_TOTAL_BACKUP_MEDIA_BYTES) {
                        mediaBase64 = android.util.Base64.encodeToString(mediaBytes, android.util.Base64.NO_WRAP)
                        totalMediaBytes += mediaBytes.size
                    }
                }
                notesJson.put(JSONObject().apply {
                    put("id", n.id)
                    put("title", n.title)
                    put("content", n.content)
                    put("folderName", n.folderName ?: JSONObject.NULL)
                    put("tags", JSONArray(n.tags))
                    put("sourceType", n.sourceType.storageValue)
                    put("sourceDisplayName", n.sourceDisplayName)
                    put("isFavorite", n.isFavorite)
                    put("createdAt", n.createdAt)
                    put("updatedAt", n.updatedAt)
                    if (mediaBase64.isNotEmpty()) {
                        put("mediaBase64", mediaBase64)
                    }
                })
            }
            put("notes", notesJson)

            val linksJson = JSONArray()
            links.forEach { l ->
                linksJson.put(JSONObject().apply {
                    put("sourceNoteId", l.sourceNoteId)
                    put("targetNoteId", l.targetNoteId)
                    put("origin", l.origin)
                    put("confidence", l.confidence.toDouble())
                    put("reason", l.reason)
                })
            }
            put("links", linksJson)
        }

        val encryptedBytes = VaultCrypto.encryptBackup(
            payload.toString().toByteArray(StandardCharsets.UTF_8),
            passphrase.toCharArray()
        )
        context.contentResolver.openOutputStream(destinationUri)?.use { out ->
            out.write(encryptedBytes)
        } ?: error("Cannot write encrypted backup file.")
        notes.size
    }

    fun restoreEncryptedBackup(
        context: Context,
        sourceUri: Uri,
        passphrase: String
    ): Result<RestoredVaultData> = runCatching {
        val bytes = context.contentResolver.openInputStream(sourceUri)?.use { it.readBytes() }
            ?: error("Cannot read backup file.")
        val plainBytes = VaultCrypto.decryptBackup(bytes, passphrase.toCharArray())
        val root = JSONObject(String(plainBytes, StandardCharsets.UTF_8))

        val foldersArr = root.optJSONArray("folders") ?: JSONArray()
        val folders = (0 until foldersArr.length()).mapNotNull { i ->
            val obj = foldersArr.optJSONObject(i) ?: return@mapNotNull null
            FolderEntity(
                name = SafeImportValidator.sanitizeFolderName(obj.optString("name")),
                colorKey = obj.optString("colorKey", "copper"),
                createdAt = obj.optLong("createdAt", System.currentTimeMillis())
            )
        }

        val notesArr = root.optJSONArray("notes") ?: JSONArray()
        val notes = (0 until notesArr.length()).mapNotNull { i ->
            val obj = notesArr.optJSONObject(i) ?: return@mapNotNull null
            val tagsArr = obj.optJSONArray("tags") ?: JSONArray()
            val tags = (0 until tagsArr.length()).mapNotNull { t -> tagsArr.optString(t).takeIf { it.isNotBlank() } }
            val folderVal = if (obj.isNull("folderName")) null else obj.optString("folderName").takeIf { it.isNotBlank() }
            val mediaBase64 = obj.optString("mediaBase64", "")
            val restoredMediaPath = if (mediaBase64.isNotBlank()) {
                try {
                    val mediaBytes = android.util.Base64.decode(mediaBase64, android.util.Base64.DEFAULT)
                    VaultMediaStore.restoreMediaBytes(context, mediaBytes).orEmpty()
                } catch (_: Exception) {
                    ""
                }
            } else ""
            RestoredNote(
                oldId = obj.optLong("id", 0L),
                title = obj.optString("title", "Untitled"),
                content = obj.optString("content", ""),
                folderName = folderVal,
                tags = tags,
                sourceType = obj.optString("sourceType", "NOTE"),
                sourceDisplayName = obj.optString("sourceDisplayName", ""),
                isFavorite = obj.optBoolean("isFavorite", false),
                createdAt = obj.optLong("createdAt", System.currentTimeMillis()),
                updatedAt = obj.optLong("updatedAt", System.currentTimeMillis()),
                mediaPath = restoredMediaPath
            )
        }

        val linksArr = root.optJSONArray("links") ?: JSONArray()
        val links = (0 until linksArr.length()).mapNotNull { i ->
            val obj = linksArr.optJSONObject(i) ?: return@mapNotNull null
            RestoredLink(
                sourceOldId = obj.optLong("sourceNoteId"),
                targetOldId = obj.optLong("targetNoteId"),
                origin = obj.optString("origin", "EXPLICIT"),
                confidence = obj.optDouble("confidence", 1.0).toFloat(),
                reason = obj.optString("reason", "")
            )
        }

        RestoredVaultData(folders, notes, links)
    }
}
