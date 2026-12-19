package com.example.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.example.data.model.ChatMessageEntity
import com.example.data.model.DocumentChunkEntity
import com.example.data.model.FolderEntity
import com.example.data.model.LinkEntity
import com.example.data.model.NoteEntity
import com.example.data.model.NoteFtsEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface VaultDao {
    // Folders
    @Query("SELECT * FROM folders ORDER BY name COLLATE NOCASE ASC")
    fun observeFolders(): Flow<List<FolderEntity>>

    @Query("SELECT * FROM folders ORDER BY name COLLATE NOCASE ASC")
    suspend fun getAllFolders(): List<FolderEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertFolder(folder: FolderEntity): Long

    @Query("DELETE FROM folders WHERE id = :folderId")
    suspend fun deleteFolderById(folderId: Long)

    @Query("UPDATE folders SET name = :newName WHERE id = :folderId")
    suspend fun renameFolder(folderId: Long, newName: String)

    @Query("UPDATE folders SET name = REPLACE(name, :oldPrefix, :newPrefix) WHERE name LIKE :likePattern")
    suspend fun renameSubfoldersPrefix(oldPrefix: String, newPrefix: String, likePattern: String)

    // Notes
    @Query("SELECT * FROM notes ORDER BY isFavorite DESC, updatedAt DESC")
    fun observeAllNotes(): Flow<List<NoteEntity>>

    @Query("SELECT * FROM notes ORDER BY updatedAt DESC")
    suspend fun getAllNotes(): List<NoteEntity>

    @Query("SELECT * FROM notes WHERE id = :id LIMIT 1")
    suspend fun getNoteById(id: Long): NoteEntity?

    @Query("SELECT * FROM notes WHERE LOWER(title) = LOWER(:title) LIMIT 1")
    suspend fun getNoteByTitleIgnoreCase(title: String): NoteEntity?

    @Query("SELECT * FROM notes WHERE indexedAt < updatedAt OR indexedAt = 0")
    suspend fun getUnindexedNotes(): List<NoteEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertNote(note: NoteEntity): Long

    @Update
    suspend fun updateNote(note: NoteEntity)

    @Query("DELETE FROM notes WHERE id = :id")
    suspend fun deleteNoteById(id: Long)

    @Query("UPDATE notes SET isFavorite = :favorite WHERE id = :id")
    suspend fun setFavorite(id: Long, favorite: Boolean)

    @Query("UPDATE notes SET indexedAt = :indexedAt WHERE id = :id")
    suspend fun markIndexed(id: Long, indexedAt: Long)

    // FTS4 search index
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertFts(entry: NoteFtsEntity)

    @Query("DELETE FROM notes_fts WHERE rowid = :noteId")
    suspend fun deleteFts(noteId: Long)

    @Query("SELECT rowid FROM notes_fts WHERE notes_fts MATCH :ftsQuery")
    suspend fun searchFtsIds(ftsQuery: String): List<Long>

    // Chunks
    @Query("SELECT * FROM document_chunks ORDER BY noteId, chunkIndex")
    suspend fun getAllChunks(): List<DocumentChunkEntity>

    @Query("SELECT * FROM document_chunks WHERE noteId = :noteId ORDER BY chunkIndex")
    suspend fun getChunksForNote(noteId: Long): List<DocumentChunkEntity>

    @Query("SELECT COUNT(*) FROM document_chunks")
    fun observeChunkCount(): Flow<Int>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertChunks(chunks: List<DocumentChunkEntity>)

    @Query("DELETE FROM document_chunks WHERE noteId = :noteId")
    suspend fun deleteChunksForNote(noteId: Long)

    // Links
    @Query("SELECT * FROM links WHERE origin != 'DISMISSED' ORDER BY confidence DESC")
    fun observeActiveLinks(): Flow<List<LinkEntity>>

    @Query("SELECT * FROM links")
    suspend fun getAllLinks(): List<LinkEntity>

    @Query("SELECT * FROM links WHERE (sourceNoteId = :noteId OR targetNoteId = :noteId) AND origin != 'DISMISSED'")
    fun observeLinksForNote(noteId: Long): Flow<List<LinkEntity>>

    @Query("SELECT * FROM links WHERE sourceNoteId = :sourceId AND targetNoteId = :targetId LIMIT 1")
    suspend fun findLink(sourceId: Long, targetId: Long): LinkEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertLink(link: LinkEntity): Long

    @Query("UPDATE links SET origin = :origin, confidence = :confidence, reason = :reason WHERE id = :id")
    suspend fun updateLinkOrigin(id: Long, origin: String, confidence: Float, reason: String)

    @Query("DELETE FROM links WHERE id = :id")
    suspend fun deleteLinkById(id: Long)

    @Query("DELETE FROM links WHERE sourceNoteId = :sourceId AND origin = 'EXPLICIT'")
    suspend fun deleteExplicitLinksFrom(sourceId: Long)

    // Chat
    @Query("SELECT * FROM chat_messages ORDER BY createdAt ASC")
    fun observeChatMessages(): Flow<List<ChatMessageEntity>>

    @Query("SELECT * FROM chat_messages ORDER BY createdAt ASC")
    suspend fun getAllChatMessages(): List<ChatMessageEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertChatMessage(message: ChatMessageEntity): Long

    @Query("DELETE FROM chat_messages")
    suspend fun clearChatMessages()

    // Full vault wipe
    @Query("DELETE FROM chat_messages")
    suspend fun wipeChat()

    @Query("DELETE FROM links")
    suspend fun wipeLinks()

    @Query("DELETE FROM document_chunks")
    suspend fun wipeChunks()

    @Query("DELETE FROM notes_fts")
    suspend fun wipeFts()

    @Query("DELETE FROM notes")
    suspend fun wipeNotes()

    @Query("DELETE FROM folders")
    suspend fun wipeFolders()
}
