package com.example.data.repository

import android.content.Context
import android.net.Uri
import com.example.data.db.VaultDao
import com.example.data.importexport.DocumentImporter
import com.example.data.importexport.ImportResult
import com.example.data.importexport.VaultExporter
import com.example.data.importexport.VaultMediaStore
import com.example.data.model.ChatMessageEntity
import com.example.data.model.ChatMessageRecord
import com.example.data.model.Citation
import com.example.data.model.DocumentChunkEntity
import com.example.data.model.FolderEntity
import com.example.data.model.GraphEdge
import com.example.data.model.GraphNode
import com.example.data.model.GraphSnapshot
import com.example.data.model.LinkEntity
import com.example.data.model.LinkOrigin
import com.example.data.model.NoteEntity
import com.example.data.model.NoteFtsEntity
import com.example.data.model.NoteRecord
import com.example.data.model.SearchHit
import com.example.data.model.SourceType
import com.example.data.model.VaultStats
import com.example.data.preferences.VaultPreferences
import com.example.data.search.HybridSearchEngine
import com.example.security.VaultCrypto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

class VaultRepository(
    private val dao: VaultDao,
    private val preferences: VaultPreferences
) {
    val folders: Flow<List<FolderEntity>> = dao.observeFolders()

    val notes: Flow<List<NoteRecord>> = combine(
        dao.observeAllNotes(),
        dao.observeFolders()
    ) { entities, folderList ->
        val folderNames = folderList.associateBy({ it.id }, { it.name })
        entities.map { it.toDomain(folderNames[it.folderId]) }
    }

    val activeLinks: Flow<List<LinkEntity>> = dao.observeActiveLinks()

    val graphSnapshot: Flow<GraphSnapshot> = combine(notes, activeLinks) { noteList, linkList ->
        val validIds = noteList.map { it.id }.toSet()
        val edges = linkList
            .filter { it.sourceNoteId in validIds && it.targetNoteId in validIds && it.sourceNoteId != it.targetNoteId }
            .map {
                GraphEdge(
                    id = it.id,
                    sourceId = it.sourceNoteId,
                    targetId = it.targetNoteId,
                    origin = LinkOrigin.from(it.origin),
                    confidence = it.confidence,
                    reason = it.reason
                )
            }
        val degreeMap = mutableMapOf<Long, Int>()
        edges.forEach { edge ->
            degreeMap[edge.sourceId] = (degreeMap[edge.sourceId] ?: 0) + 1
            degreeMap[edge.targetId] = (degreeMap[edge.targetId] ?: 0) + 1
        }
        val nodes = noteList.map { note ->
            GraphNode(
                noteId = note.id,
                title = note.title,
                sourceType = note.sourceType,
                folderId = note.folderId,
                connectionCount = degreeMap[note.id] ?: 0,
                isFavorite = note.isFavorite
            )
        }
        GraphSnapshot(nodes, edges)
    }

    val vaultStats: Flow<VaultStats> = combine(
        notes,
        folders,
        activeLinks,
        dao.observeChunkCount()
    ) { noteList, folderList, linkList, chunkCount ->
        val docCount = noteList.count { it.sourceType != SourceType.NOTE }
        val confirmed = linkList.count { it.origin == LinkOrigin.EXPLICIT.storageValue }
        val suggested = linkList.count { it.origin == LinkOrigin.AI_SUGGESTED.storageValue }
        VaultStats(
            noteCount = noteList.size - docCount,
            documentCount = docCount,
            folderCount = folderList.size,
            confirmedLinkCount = confirmed,
            suggestedLinkCount = suggested,
            indexedChunkCount = chunkCount,
            favoriteCount = noteList.count { it.isFavorite }
        )
    }

    val chatMessages: Flow<List<ChatMessageRecord>> = dao.observeChatMessages().map { list ->
        list.map { it.toDomain() }
    }

    suspend fun getAllDecryptedNotes(): List<NoteRecord> = withContext(Dispatchers.IO) {
        val folderNames = dao.getAllFolders().associateBy({ it.id }, { it.name })
        dao.getAllNotes().map { it.toDomain(folderNames[it.folderId]) }
    }

    suspend fun getNoteById(id: Long): NoteRecord? = withContext(Dispatchers.IO) {
        val entity = dao.getNoteById(id) ?: return@withContext null
        val folderName = entity.folderId?.let { fId ->
            dao.getAllFolders().firstOrNull { it.id == fId }?.name
        }
        entity.toDomain(folderName)
    }

    suspend fun createFolder(name: String, colorKey: String = "copper"): Long = withContext(Dispatchers.IO) {
        val clean = name.trim().trim('/').replace(Regex("/+"), "/")
        require(clean.isNotBlank()) { "Folder name cannot be empty." }
        val existing = dao.getAllFolders().firstOrNull { it.name.equals(clean, ignoreCase = true) }
        existing?.id ?: dao.insertFolder(FolderEntity(name = clean, colorKey = colorKey))
    }

    suspend fun renameFolder(folderId: Long, newDisplayName: String) = withContext(Dispatchers.IO) {
        val all = dao.getAllFolders()
        val target = all.firstOrNull { it.id == folderId } ?: return@withContext
        val cleanSegment = newDisplayName.trim().trim('/').replace("/", "-")
        require(cleanSegment.isNotBlank()) { "Folder name cannot be empty." }
        val oldPath = target.name
        val parent = oldPath.substringBeforeLast('/', missingDelimiterValue = "")
        val newPath = if (parent.isBlank()) cleanSegment else "$parent/$cleanSegment"
        if (newPath.equals(oldPath, ignoreCase = true)) return@withContext
        dao.renameFolder(folderId, newPath)
        val oldPrefix = "$oldPath/"
        val newPrefix = "$newPath/"
        dao.renameSubfoldersPrefix(oldPrefix, newPrefix, "$oldPrefix%")
    }

    suspend fun deleteFolder(folderId: Long) = withContext(Dispatchers.IO) {
        dao.deleteFolderById(folderId)
    }

    suspend fun saveNote(
        id: Long? = null,
        title: String,
        content: String,
        folderId: Long?,
        tags: List<String>,
        sourceType: SourceType = SourceType.NOTE,
        sourceDisplayName: String = "",
        isFavorite: Boolean = false,
        mediaPath: String = "",
        clearMedia: Boolean = false
    ): Long = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val inlineTags = HybridSearchEngine.extractHashtags(content)
        val mergedTags = (tags.map { it.trim().lowercase().removePrefix("#") } + inlineTags)
            .filter { it.isNotBlank() }
            .distinct()
        val tagsCsv = mergedTags.joinToString(",")
        val encrypted = VaultCrypto.encryptText(content)
        val wordCount = content.trim().split(Regex("\\s+")).count { it.isNotBlank() }

        val finalId = if (id == null || id <= 0L) {
            dao.insertNote(
                NoteEntity(
                    title = title.trim().ifBlank { "Untitled" },
                    encryptedContent = encrypted,
                    folderId = folderId,
                    tagsCsv = tagsCsv,
                    sourceType = sourceType.storageValue,
                    sourceDisplayName = sourceDisplayName,
                    isFavorite = isFavorite,
                    mediaPath = if (clearMedia) "" else mediaPath,
                    charCount = content.length,
                    wordCount = wordCount,
                    createdAt = now,
                    updatedAt = now,
                    indexedAt = 0L
                )
            )
        } else {
            val existing = dao.getNoteById(id)
            val resolvedMedia = when {
                clearMedia -> ""
                mediaPath.isNotBlank() -> mediaPath
                else -> existing?.mediaPath.orEmpty()
            }
            dao.updateNote(
                NoteEntity(
                    id = id,
                    title = title.trim().ifBlank { "Untitled" },
                    encryptedContent = encrypted,
                    folderId = folderId,
                    tagsCsv = tagsCsv,
                    sourceType = sourceType.storageValue,
                    sourceDisplayName = sourceDisplayName.ifBlank { existing?.sourceDisplayName.orEmpty() },
                    isFavorite = isFavorite,
                    mediaPath = resolvedMedia,
                    charCount = content.length,
                    wordCount = wordCount,
                    createdAt = existing?.createdAt ?: now,
                    updatedAt = now,
                    indexedAt = 0L
                )
            )
            id
        }

        indexSingleNote(finalId, title.trim().ifBlank { "Untitled" }, content, mergedTags, now)
        finalId
    }

    suspend fun openOrCreateDailyNote(isDutch: Boolean): Long = withContext(Dispatchers.IO) {
        val dateKey = com.example.data.daily.DailyVaultEngine.todayDateKey()
        val existing = dao.getNoteByTitleIgnoreCase(dateKey)
        if (existing != null) return@withContext existing.id
        val folderId = createFolder(com.example.data.daily.DailyVaultEngine.dailyNoteFolderName(isDutch), "teal")
        saveNote(
            title = dateKey,
            content = com.example.data.daily.DailyVaultEngine.dailyNoteTemplate(isDutch),
            folderId = folderId,
            tags = listOf(if (isDutch) "dagboek" else "daily", "focus"),
            sourceType = SourceType.NOTE
        )
    }

    suspend fun toggleTaskInNote(noteId: Long, lineIndex: Int): Boolean = withContext(Dispatchers.IO) {
        val note = getNoteById(noteId) ?: return@withContext false
        val updatedContent = com.example.data.daily.DailyVaultEngine.toggleTaskLine(note.content, lineIndex)
            ?: return@withContext false
        saveNote(
            id = note.id,
            title = note.title,
            content = updatedContent,
            folderId = note.folderId,
            tags = note.tags,
            sourceType = note.sourceType,
            sourceDisplayName = note.sourceDisplayName,
            isFavorite = note.isFavorite,
            mediaPath = note.mediaPath
        )
        true
    }

    suspend fun toggleFavorite(id: Long, favorite: Boolean) = withContext(Dispatchers.IO) {
        dao.setFavorite(id, favorite)
    }

    suspend fun deleteNote(id: Long, context: Context? = null) = withContext(Dispatchers.IO) {
        val existing = dao.getNoteById(id)
        if (context != null && existing != null && existing.mediaPath.isNotBlank()) {
            VaultMediaStore.deleteMedia(context, existing.mediaPath)
        }
        dao.deleteFts(id)
        dao.deleteChunksForNote(id)
        dao.deleteNoteById(id)
    }

    suspend fun confirmLink(linkId: Long) = withContext(Dispatchers.IO) {
        val all = dao.getAllLinks()
        val link = all.firstOrNull { it.id == linkId } ?: return@withContext
        dao.updateLinkOrigin(linkId, LinkOrigin.EXPLICIT.storageValue, 1.0f, link.reason)
    }

    suspend fun dismissLink(linkId: Long) = withContext(Dispatchers.IO) {
        val all = dao.getAllLinks()
        val link = all.firstOrNull { it.id == linkId } ?: return@withContext
        dao.updateLinkOrigin(linkId, LinkOrigin.DISMISSED.storageValue, link.confidence, link.reason)
    }

    suspend fun createExplicitLink(sourceId: Long, targetId: Long, reason: String = "Manual link") =
        withContext(Dispatchers.IO) {
            if (sourceId == targetId) return@withContext
            val existing = dao.findLink(sourceId, targetId)
            if (existing != null) {
                dao.updateLinkOrigin(existing.id, LinkOrigin.EXPLICIT.storageValue, 1.0f, reason)
            } else {
                dao.insertLink(
                    LinkEntity(
                        sourceNoteId = sourceId,
                        targetNoteId = targetId,
                        origin = LinkOrigin.EXPLICIT.storageValue,
                        confidence = 1.0f,
                        reason = reason
                    )
                )
            }
        }

    suspend fun hybridSearch(
        query: String,
        useSemantic: Boolean = true,
        folderFilter: Long? = null,
        tagFilter: String? = null,
        sourceFilter: SourceType? = null
    ): List<SearchHit> = withContext(Dispatchers.IO) {
        val allNotes = getAllDecryptedNotes().filter { note ->
            val sourceMatch = when (sourceFilter) {
                null -> true
                SourceType.IMAGE -> note.sourceType == SourceType.IMAGE || note.mediaPath.isNotBlank()
                else -> note.sourceType == sourceFilter
            }
            (folderFilter == null || note.folderId == folderFilter) &&
                (tagFilter.isNullOrBlank() || note.tags.any { it.equals(tagFilter, ignoreCase = true) }) &&
                sourceMatch
        }
        if (allNotes.isEmpty()) return@withContext emptyList()
        if (query.isBlank()) {
            return@withContext allNotes.take(40).map { note ->
                SearchHit(
                    noteId = note.id,
                    title = note.title,
                    snippet = note.preview,
                    matchedTerms = emptyList(),
                    score = if (note.isFavorite) 1f else 0.5f,
                    lexicalScore = 0f,
                    semanticScore = 0f,
                    sourceType = note.sourceType,
                    folderId = note.folderId,
                    folderName = note.folderName,
                    tags = note.tags,
                    isFavorite = note.isFavorite,
                    updatedAt = note.updatedAt,
                    mediaPath = note.mediaPath
                )
            }
        }

        val ftsQuery = HybridSearchEngine.buildFtsQuery(query)
        val ftsMatches = if (ftsQuery.isNotBlank()) {
            try {
                dao.searchFtsIds(ftsQuery).toSet()
            } catch (_: Exception) {
                emptySet()
            }
        } else emptySet()

        val semanticScores = if (useSemantic) {
            HybridSearchEngine.computeSemanticScores(
                query,
                allNotes.associate { it.id to "${it.title} ${it.tags.joinToString(" ")} ${it.content}" }
            )
        } else emptyMap()

        val terms = HybridSearchEngine.tokenize(query)
        allNotes.mapNotNull { note ->
            val lexScore = HybridSearchEngine.computeLexicalScore(query, note.title, note.content, note.tags)
            val ftsBoost = if (note.id in ftsMatches) 0.25f else 0f
            val semScore = semanticScores[note.id] ?: 0f
            val combined = if (useSemantic) {
                (lexScore * 0.5f + ftsBoost + semScore * 0.5f).coerceIn(0f, 1f)
            } else {
                (lexScore + ftsBoost).coerceIn(0f, 1f)
            }
            if (combined < 0.06f && note.id !in ftsMatches) return@mapNotNull null

            val matched = terms.filter { term ->
                note.title.contains(term, true) ||
                    note.content.contains(term, true) ||
                    note.tags.any { it.contains(term, true) }
            }
            SearchHit(
                noteId = note.id,
                title = note.title,
                snippet = HybridSearchEngine.extractBestSnippet(note.content, query),
                matchedTerms = matched,
                score = combined,
                lexicalScore = (lexScore + ftsBoost).coerceIn(0f, 1f),
                semanticScore = semScore,
                sourceType = note.sourceType,
                folderId = note.folderId,
                folderName = note.folderName,
                tags = note.tags,
                isFavorite = note.isFavorite,
                updatedAt = note.updatedAt,
                mediaPath = note.mediaPath
            )
        }.sortedByDescending { it.score }
    }

    suspend fun retrieveTopChunks(query: String, limit: Int = 5): List<Citation> = withContext(Dispatchers.IO) {
        val notesMap = getAllDecryptedNotes().associateBy { it.id }
        val chunks = dao.getAllChunks()
        if (chunks.isEmpty() || notesMap.isEmpty()) return@withContext emptyList()

        val chunkTexts = chunks.associate { chunk ->
            chunk.id to VaultCrypto.decryptText(chunk.encryptedText)
        }
        val semanticScores = HybridSearchEngine.computeSemanticScores(query, chunkTexts)

        chunks.mapNotNull { chunk ->
            val note = notesMap[chunk.noteId] ?: return@mapNotNull null
            val text = chunkTexts[chunk.id].orEmpty()
            val lex = HybridSearchEngine.computeLexicalScore(query, note.title + " " + chunk.heading, text, note.tags)
            val sem = semanticScores[chunk.id] ?: 0f
            val combined = (lex * 0.55f + sem * 0.55f).coerceIn(0f, 1f)
            if (combined < 0.14f) return@mapNotNull null
            Citation(
                noteId = note.id,
                noteTitle = note.title,
                snippet = HybridSearchEngine.extractBestSnippet(text, query, 220),
                chunkIndex = chunk.chunkIndex,
                score = combined,
                sourceType = note.sourceType
            )
        }.sortedByDescending { it.score }
            .take(limit)
    }

    suspend fun indexSingleNote(
        noteId: Long,
        title: String,
        content: String,
        tags: List<String>,
        indexedAt: Long = System.currentTimeMillis()
    ) = withContext(Dispatchers.IO) {
        dao.deleteFts(noteId)
        dao.upsertFts(NoteFtsEntity(rowId = noteId, title = title, body = content, tags = tags.joinToString(" ")))

        dao.deleteChunksForNote(noteId)
        val chunks = HybridSearchEngine.chunkDocument(content).map { chunk ->
            DocumentChunkEntity(
                noteId = noteId,
                chunkIndex = chunk.index,
                heading = chunk.heading,
                encryptedText = VaultCrypto.encryptText(chunk.text),
                keywordsCsv = chunk.keywords.joinToString(","),
                startOffset = chunk.startOffset,
                endOffset = chunk.endOffset
            )
        }
        if (chunks.isNotEmpty()) dao.insertChunks(chunks)

        // Rebuild explicit [[wikilinks]]
        dao.deleteExplicitLinksFrom(noteId)
        val wikiTargets = HybridSearchEngine.extractWikiLinks(content)
        for (targetTitle in wikiTargets) {
            val targetNote = dao.getNoteByTitleIgnoreCase(targetTitle)
            if (targetNote != null && targetNote.id != noteId) {
                val existing = dao.findLink(noteId, targetNote.id)
                if (existing != null) {
                    dao.updateLinkOrigin(existing.id, LinkOrigin.EXPLICIT.storageValue, 1.0f, "[[$targetTitle]]")
                } else {
                    dao.insertLink(
                        LinkEntity(
                            sourceNoteId = noteId,
                            targetNoteId = targetNote.id,
                            origin = LinkOrigin.EXPLICIT.storageValue,
                            confidence = 1.0f,
                            reason = "[[$targetTitle]]"
                        )
                    )
                }
            }
        }
        dao.markIndexed(noteId, indexedAt)
    }

    suspend fun runIncrementalIndexing() = withContext(Dispatchers.IO) {
        val unindexed = dao.getUnindexedNotes()
        val now = System.currentTimeMillis()
        for (note in unindexed) {
            val content = VaultCrypto.decryptText(note.encryptedContent)
            val tags = note.tagsCsv.split(",").filter { it.isNotBlank() }
            indexSingleNote(note.id, note.title, content, tags, now)
        }
        recomputeSuggestedLinks()
    }

    suspend fun recomputeSuggestedLinks() = withContext(Dispatchers.IO) {
        val allNotes = getAllDecryptedNotes()
        if (allNotes.size < 2) return@withContext
        val docs = allNotes.associate { it.id to "${it.title} ${it.tags.joinToString(" ")} ${it.content}" }

        for (note in allNotes) {
            val query = "${note.title} ${note.tags.joinToString(" ")} ${HybridSearchEngine.extractTopKeywords(note.content, 8).joinToString(" ")}"
            val others = docs.filterKeys { it != note.id }
            val sims = HybridSearchEngine.computeSemanticScores(query, others)
            val sharedTagMatches = allNotes.filter { it.id != note.id }.associate { candidate ->
                candidate.id to note.tags.intersect(candidate.tags.toSet())
            }
            for ((targetId, sim) in sims.entries.sortedByDescending { it.value }.take(3)) {
                val sharedTags = sharedTagMatches[targetId].orEmpty()
                val boosted = (sim + (sharedTags.size * 0.14f)).coerceIn(0f, 1f)
                if (boosted < 0.28f) continue
                val existingForward = dao.findLink(note.id, targetId)
                val existingReverse = dao.findLink(targetId, note.id)
                if (existingForward != null || existingReverse != null) continue
                val reason = if (sharedTags.isNotEmpty()) {
                    "Shared tags: #${sharedTags.take(2).joinToString(", #")}"
                } else {
                    "Semantic overlap (${(boosted * 100).toInt()}%)"
                }
                dao.insertLink(
                    LinkEntity(
                        sourceNoteId = note.id,
                        targetNoteId = targetId,
                        origin = LinkOrigin.AI_SUGGESTED.storageValue,
                        confidence = boosted,
                        reason = reason
                    )
                )
            }
        }
    }

    suspend fun importSingleFile(context: Context, uri: Uri, folderId: Long? = null): ImportResult = withContext(Dispatchers.IO) {
        val result = DocumentImporter.importSingleUri(context, uri)
        if (result is ImportResult.SingleSuccess) {
            val doc = result.document
            saveNote(
                title = doc.title,
                content = doc.content,
                folderId = folderId,
                tags = emptyList(),
                sourceType = doc.sourceType,
                sourceDisplayName = doc.displayName
            )
            recomputeSuggestedLinks()
        }
        result
    }

    suspend fun importPhoto(context: Context, uri: Uri, folderId: Long? = null): Result<Long> = withContext(Dispatchers.IO) {
        VaultMediaStore.saveImageFromUri(context, uri).map { saved ->
            val title = saved.displayName.substringBeforeLast('.').ifBlank { "Photo" }
            val noteId = saveNote(
                title = title,
                content = "",
                folderId = folderId,
                tags = listOf("foto"),
                sourceType = SourceType.IMAGE,
                sourceDisplayName = saved.displayName,
                mediaPath = saved.relativePath
            )
            noteId
        }
    }

    suspend fun importFolderArchive(context: Context, treeUri: Uri): ImportResult = withContext(Dispatchers.IO) {
        val result = DocumentImporter.importFolderArchiveTree(context, treeUri)
        if (result is ImportResult.ArchiveSuccess) {
            val folderCache = mutableMapOf<String, Long>()

            // Ensure every ancestor folder path exists so the nested tree renders cleanly
            suspend fun ensureFolderHierarchy(path: String): Long? {
                val clean = path.trim('/')
                if (clean.isBlank()) return null
                folderCache[clean]?.let { return it }
                val parts = clean.split('/').filter { it.isNotBlank() }
                var running = ""
                var lastId: Long? = null
                for (part in parts) {
                    running = if (running.isBlank()) part else "$running/$part"
                    lastId = folderCache.getOrPut(running) { createFolder(running, "teal") }
                }
                return lastId
            }

            for (doc in result.documents) {
                val folderId = ensureFolderHierarchy(doc.folderPath)
                saveNote(
                    title = doc.title,
                    content = doc.content,
                    folderId = folderId,
                    tags = if (doc.sourceType == SourceType.IMAGE) listOf("foto") else emptyList(),
                    sourceType = doc.sourceType,
                    sourceDisplayName = doc.displayName,
                    mediaPath = doc.mediaPath
                )
            }
            // Re-resolve cross-links after all imported notes exist
            runIncrementalIndexing()
        }
        result
    }

    suspend fun exportMarkdownZip(context: Context, destUri: Uri): Result<Int> = withContext(Dispatchers.IO) {
        VaultExporter.exportMarkdownZip(context, destUri, getAllDecryptedNotes())
    }

    suspend fun exportEncryptedBackup(context: Context, destUri: Uri, passphrase: String): Result<Int> =
        withContext(Dispatchers.IO) {
            val result = VaultExporter.exportEncryptedBackup(
                context = context,
                destinationUri = destUri,
                folders = dao.getAllFolders(),
                notes = getAllDecryptedNotes(),
                links = dao.getAllLinks(),
                passphrase = passphrase
            )
            if (result.isSuccess) {
                preferences.setLastBackupAt(System.currentTimeMillis())
            }
            result
        }

    suspend fun restoreEncryptedBackup(context: Context, srcUri: Uri, passphrase: String): Result<Int> =
        withContext(Dispatchers.IO) {
            val parsed = VaultExporter.restoreEncryptedBackup(context, srcUri, passphrase)
            parsed.map { restored ->
                val folderIdMap = mutableMapOf<String, Long>()
                for (f in restored.folders) {
                    val newId = createFolder(f.name, f.colorKey)
                    folderIdMap[f.name] = newId
                }
                val noteIdMap = mutableMapOf<Long, Long>()
                for (n in restored.notes) {
                    val newId = saveNote(
                        title = n.title,
                        content = n.content,
                        folderId = n.folderName?.let { folderIdMap[it] },
                        tags = n.tags,
                        sourceType = SourceType.from(n.sourceType),
                        sourceDisplayName = n.sourceDisplayName,
                        isFavorite = n.isFavorite,
                        mediaPath = n.mediaPath
                    )
                    noteIdMap[n.oldId] = newId
                }
                for (l in restored.links) {
                    val src = noteIdMap[l.sourceOldId] ?: continue
                    val dst = noteIdMap[l.targetOldId] ?: continue
                    if (src != dst) {
                        dao.insertLink(
                            LinkEntity(
                                sourceNoteId = src,
                                targetNoteId = dst,
                                origin = l.origin,
                                confidence = l.confidence,
                                reason = l.reason
                            )
                        )
                    }
                }
                runIncrementalIndexing()
                restored.notes.size
            }
        }

    suspend fun saveChatMessage(
        role: String,
        text: String,
        engineLabel: String,
        citations: List<Citation> = emptyList(),
        missingEvidence: Boolean = false
    ) = withContext(Dispatchers.IO) {
        val citationsJson = JSONArray().apply {
            citations.forEach { c ->
                put(JSONObject().apply {
                    put("noteId", c.noteId)
                    put("noteTitle", c.noteTitle)
                    put("snippet", c.snippet)
                    put("chunkIndex", c.chunkIndex)
                    put("score", c.score.toDouble())
                    put("sourceType", c.sourceType.storageValue)
                })
            }
        }.toString()
        dao.insertChatMessage(
            ChatMessageEntity(
                role = role,
                encryptedText = VaultCrypto.encryptText(text),
                engineLabel = engineLabel,
                citationsJson = citationsJson,
                missingEvidence = missingEvidence
            )
        )
    }

    suspend fun clearChat() = withContext(Dispatchers.IO) { dao.clearChatMessages() }

    suspend fun wipeEntireVault(context: Context? = null) = withContext(Dispatchers.IO) {
        if (context != null) VaultMediaStore.wipeAllMedia(context)
        dao.wipeChat()
        dao.wipeLinks()
        dao.wipeChunks()
        dao.wipeFts()
        dao.wipeNotes()
        dao.wipeFolders()
        preferences.clearAll()
        VaultCrypto.destroyMasterKey()
    }

    /** Seeds a minimal, honest first-run privacy & quick-start guide (NOT mock user data). */
    suspend fun ensureWelcomeNoteIfFirstRun(isDutch: Boolean) = withContext(Dispatchers.IO) {
        val settings = preferences.settings.first()
        if (settings.hasSeededWelcome) return@withContext
        val existingNotes = dao.getAllNotes()
        if (existingNotes.isNotEmpty()) {
            preferences.markWelcomeSeeded()
            return@withContext
        }

        val guideFolder = createFolder(if (isDutch) "Handleiding" else "Getting Started", "sage")
        val title1 = if (isDutch) "Welkom bij je Second Brain" else "Welcome to Your Second Brain"
        val body1 = if (isDutch) {
            """
            # Welkom bij HustleLab Second Brain

            Dit is jouw **privé, offline-first kenniskluis**. Alle notities en geïmporteerde documenten worden lokaal versleuteld opgeslagen met Android Keystore (AES-256-GCM).

            ## Belangrijkste functies
            - Schrijf Markdown-notities met automatische opslag en ongedaan maken.
            - Verbind ideeën met **kruisverwijzingen**, zoals [[Privacy & Offline Werking]].
            - Upload **PDF’s, foto’s (via Photo Picker), TXT, Markdown** of importeer een volledig **mappenarchief** met behoud van de volledige mappenstructuur.
            - Gebruik **hybride zoeken** (FTS4 + TF-IDF semantische overeenkomst) zonder internet.
            - Schakel optioneel **Gemini Deep Thinking** in voor complexe vragen over je eigen bronnen — alleen na jouw expliciete toestemming.

            #welkom #handleiding #privé
            """.trimIndent()
        } else {
            """
            # Welcome to HustleLab Second Brain

            This is your **private, offline-first knowledge vault**. All notes, PDFs, and photos are stored securely on your device using Android Keystore (AES-256-GCM).

            ## Key Capabilities
            - Write Markdown notes with autosave and undo/redo history.
            - Connect ideas with **cross-links**, like [[Privacy & Offline Design]].
            - Upload **PDFs, photos (via Photo Picker), TXT, Markdown**, or import a full **folder archive** while keeping its nested folder structure.
            - Use **hybrid search** (FTS4 + TF-IDF semantic matching) completely offline.
            - Optionally enable **Gemini Deep Thinking** for complex reasoning over your own sources — only after your explicit consent.

            #welcome #guide #privacy
            """.trimIndent()
        }

        val title2 = if (isDutch) "Privacy & Offline Werking" else "Privacy & Offline Design"
        val body2 = if (isDutch) {
            """
            # Privacy & Offline Werking

            - **Geen verplichte account** of cloudopslag.
            - **Geen trackers, advertenties of telemetrie.**
            - **Automatische cloud-back-up staat uit** (`allowBackup="false"`).
            - **Lokale AI eerst**: samenvattingen, tags, link-suggesties en basis-RAG draaien volledig offline.
            - **Opt-in Cloud AI**: pas als je toestemming geeft stuurt de app geselecteerde bronpassages of gekozen foto’s naar Gemini via Firebase AI Logic.
            - **Volledige controle**: exporteer altijd als draagbare Markdown ZIP, maak een versleutelde `.hlvault`-back-up of wis je hele kluis met één actie.

            Terug naar [[Welkom bij je Second Brain]].

            #privacy #beveiliging #offline
            """.trimIndent()
        } else {
            """
            # Privacy & Offline Design

            - **No mandatory account** or cloud storage.
            - **No trackers, ads, or telemetry.**
            - **Automatic cloud backup is disabled** (`allowBackup="false"`).
            - **Local AI first**: summaries, tags, link suggestions, and baseline RAG run completely offline.
            - **Opt-in Cloud AI**: only after your explicit consent are selected source passages or chosen photos sent to Gemini via Firebase AI Logic.
            - **Full ownership**: export as portable Markdown ZIP, create an encrypted `.hlvault` backup, or wipe your entire vault anytime.

            Back to [[Welcome to Your Second Brain]].

            #privacy #security #offline
            """.trimIndent()
        }

        saveNote(title = title1, content = body1, folderId = guideFolder, tags = listOf("guide", "privacy"), isFavorite = true)
        saveNote(title = title2, content = body2, folderId = guideFolder, tags = listOf("privacy", "offline"))
        runIncrementalIndexing()
        preferences.markWelcomeSeeded()
    }

    private fun NoteEntity.toDomain(folderName: String?): NoteRecord = NoteRecord(
        id = id,
        title = title,
        content = VaultCrypto.decryptText(encryptedContent),
        folderId = folderId,
        folderName = folderName,
        tags = tagsCsv.split(",").map { it.trim() }.filter { it.isNotBlank() },
        sourceType = SourceType.from(sourceType),
        sourceDisplayName = sourceDisplayName,
        isFavorite = isFavorite,
        mediaPath = mediaPath,
        charCount = charCount,
        wordCount = wordCount,
        createdAt = createdAt,
        updatedAt = updatedAt,
        indexedAt = indexedAt
    )

    private fun ChatMessageEntity.toDomain(): ChatMessageRecord {
        val citations = try {
            val arr = JSONArray(citationsJson)
            (0 until arr.length()).mapNotNull { i ->
                val obj = arr.optJSONObject(i) ?: return@mapNotNull null
                Citation(
                    noteId = obj.optLong("noteId"),
                    noteTitle = obj.optString("noteTitle"),
                    snippet = obj.optString("snippet"),
                    chunkIndex = obj.optInt("chunkIndex", 0),
                    score = obj.optDouble("score", 0.0).toFloat(),
                    sourceType = SourceType.from(obj.optString("sourceType", "NOTE"))
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
        return ChatMessageRecord(
            id = id,
            role = role,
            text = VaultCrypto.decryptText(encryptedText),
            engineLabel = engineLabel,
            citations = citations,
            missingEvidence = missingEvidence,
            createdAt = createdAt
        )
    }
}
