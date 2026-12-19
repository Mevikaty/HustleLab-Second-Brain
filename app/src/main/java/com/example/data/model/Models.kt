package com.example.data.model

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Fts4
import androidx.room.Index
import androidx.room.PrimaryKey

enum class SourceType(val storageValue: String) {
    NOTE("NOTE"),
    MARKDOWN("MARKDOWN"),
    TXT("TXT"),
    PDF("PDF"),
    ARCHIVE("ARCHIVE"),
    IMAGE("IMAGE");

    companion object {
        fun from(value: String): SourceType = when (value) {
            "OBSIDIAN" -> ARCHIVE // Backward compatibility for earlier v1 local entries
            else -> entries.firstOrNull { it.storageValue == value } ?: NOTE
        }
    }
}

enum class LinkOrigin(val storageValue: String) {
    EXPLICIT("EXPLICIT"),
    AI_SUGGESTED("AI_SUGGESTED"),
    DISMISSED("DISMISSED");

    companion object {
        fun from(value: String): LinkOrigin = entries.firstOrNull { it.storageValue == value } ?: EXPLICIT
    }
}

enum class ThemeMode(val storageValue: String) {
    SYSTEM("SYSTEM"),
    DARK("DARK"),
    LIGHT("LIGHT");

    companion object {
        fun from(value: String): ThemeMode = entries.firstOrNull { it.storageValue == value } ?: DARK
    }
}

enum class LanguageMode(val storageValue: String) {
    SYSTEM("SYSTEM"),
    NL("nl"),
    EN("en");

    companion object {
        fun from(value: String): LanguageMode = entries.firstOrNull { it.storageValue == value } ?: SYSTEM
    }
}

enum class AiMode(val storageValue: String) {
    OFFLINE_LOCAL("OFFLINE_LOCAL"),
    GEMINI_STANDARD("GEMINI_STANDARD"),
    GEMINI_DEEP_THINKING("GEMINI_DEEP_THINKING");

    companion object {
        fun from(value: String): AiMode = entries.firstOrNull { it.storageValue == value } ?: OFFLINE_LOCAL
    }
}

@Entity(tableName = "folders")
data class FolderEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val colorKey: String = "copper",
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "notes",
    foreignKeys = [
        ForeignKey(
            entity = FolderEntity::class,
            parentColumns = ["id"],
            childColumns = ["folderId"],
            onDelete = ForeignKey.SET_NULL
        )
    ],
    indices = [
        Index(value = ["folderId"]),
        Index(value = ["updatedAt"]),
        Index(value = ["isFavorite"])
    ]
)
data class NoteEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    /** AES-256-GCM encrypted Markdown/text body stored via Android Keystore */
    val encryptedContent: String,
    val folderId: Long? = null,
    val tagsCsv: String = "",
    val sourceType: String = SourceType.NOTE.storageValue,
    val sourceDisplayName: String = "",
    val isFavorite: Boolean = false,
    /** App-private relative media path inside filesDir/vault_media/ for uploaded photos */
    val mediaPath: String = "",
    val charCount: Int = 0,
    val wordCount: Int = 0,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val indexedAt: Long = 0L
)

/**
 * App-private FTS4 virtual index for fast offline lexical search.
 * Stored inside internal app storage excluded from Android auto-backup.
 */
@Fts4
@Entity(tableName = "notes_fts")
data class NoteFtsEntity(
    @PrimaryKey @ColumnInfo(name = "rowid") val rowId: Long,
    val title: String,
    val body: String,
    val tags: String
)

@Entity(
    tableName = "document_chunks",
    foreignKeys = [
        ForeignKey(
            entity = NoteEntity::class,
            parentColumns = ["id"],
            childColumns = ["noteId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["noteId"])]
)
data class DocumentChunkEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val noteId: Long,
    val chunkIndex: Int,
    val heading: String = "",
    val encryptedText: String,
    val keywordsCsv: String = "",
    val startOffset: Int = 0,
    val endOffset: Int = 0
)

@Entity(
    tableName = "links",
    foreignKeys = [
        ForeignKey(
            entity = NoteEntity::class,
            parentColumns = ["id"],
            childColumns = ["sourceNoteId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = NoteEntity::class,
            parentColumns = ["id"],
            childColumns = ["targetNoteId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["sourceNoteId", "targetNoteId"], unique = true),
        Index(value = ["targetNoteId"])
    ]
)
data class LinkEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sourceNoteId: Long,
    val targetNoteId: Long,
    val origin: String = LinkOrigin.EXPLICIT.storageValue,
    val confidence: Float = 1.0f,
    val reason: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "chat_messages")
data class ChatMessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val role: String, // "user" | "assistant"
    val encryptedText: String,
    val engineLabel: String = "",
    val citationsJson: String = "[]",
    val missingEvidence: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
)

// Domain models exposed to ViewModel & UI (decrypted in memory only)
data class NoteRecord(
    val id: Long,
    val title: String,
    val content: String,
    val folderId: Long?,
    val folderName: String?,
    val tags: List<String>,
    val sourceType: SourceType,
    val sourceDisplayName: String,
    val isFavorite: Boolean,
    val mediaPath: String = "",
    val charCount: Int,
    val wordCount: Int,
    val createdAt: Long,
    val updatedAt: Long,
    val indexedAt: Long
) {
    val preview: String
        get() = content
            .replace(Regex("[#*_`>\\[\\]]"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(160)
}

data class Citation(
    val noteId: Long,
    val noteTitle: String,
    val snippet: String,
    val chunkIndex: Int = 0,
    val score: Float = 0f,
    val sourceType: SourceType = SourceType.NOTE
)

data class SearchHit(
    val noteId: Long,
    val title: String,
    val snippet: String,
    val matchedTerms: List<String>,
    val score: Float,
    val lexicalScore: Float,
    val semanticScore: Float,
    val sourceType: SourceType,
    val folderId: Long?,
    val folderName: String? = null,
    val tags: List<String>,
    val isFavorite: Boolean,
    val updatedAt: Long,
    val mediaPath: String = ""
)

data class ChatMessageRecord(
    val id: Long,
    val role: String,
    val text: String,
    val engineLabel: String,
    val citations: List<Citation>,
    val missingEvidence: Boolean,
    val createdAt: Long
)

data class GraphNode(
    val noteId: Long,
    val title: String,
    val sourceType: SourceType,
    val folderId: Long?,
    val connectionCount: Int,
    val isFavorite: Boolean
)

data class GraphEdge(
    val id: Long,
    val sourceId: Long,
    val targetId: Long,
    val origin: LinkOrigin,
    val confidence: Float,
    val reason: String
)

data class GraphSnapshot(
    val nodes: List<GraphNode> = emptyList(),
    val edges: List<GraphEdge> = emptyList()
)

data class VaultStats(
    val noteCount: Int = 0,
    val documentCount: Int = 0,
    val folderCount: Int = 0,
    val confirmedLinkCount: Int = 0,
    val suggestedLinkCount: Int = 0,
    val indexedChunkCount: Int = 0,
    val favoriteCount: Int = 0
)

data class VaultSettingsState(
    val themeMode: ThemeMode = ThemeMode.DARK,
    val languageMode: LanguageMode = LanguageMode.SYSTEM,
    val aiMode: AiMode = AiMode.OFFLINE_LOCAL,
    val cloudAiConsentGranted: Boolean = false,
    val lockEnabled: Boolean = false,
    val biometricEnabled: Boolean = false,
    val pinHash: String = "",
    val pinSalt: String = "",
    val lastBackupAt: Long = 0L,
    val lastIndexedAt: Long = 0L,
    val hasSeededWelcome: Boolean = false,
    val reviewReviewedCount: Int = 0,
    val reviewMasteredCount: Int = 0
)

data class VaultTaskItem(
    val noteId: Long,
    val noteTitle: String,
    val lineIndex: Int,
    val text: String,
    val isCompleted: Boolean
)

data class FlashcardItem(
    val id: String,
    val noteId: Long,
    val noteTitle: String,
    val prompt: String,
    val answer: String,
    val tag: String = ""
)
