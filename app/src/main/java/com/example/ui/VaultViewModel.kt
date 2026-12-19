package com.example.ui

import android.app.Application
import android.net.Uri
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.AiCapabilityStatus
import com.example.ai.GeminiAssistantService
import com.example.ai.LocalRagEngine
import com.example.ai.NoteSuggestions
import com.example.data.daily.DailyVaultEngine
import com.example.data.db.VaultDatabase
import com.example.data.importexport.ImportResult
import com.example.data.importexport.VaultMediaStore
import com.example.data.model.AiMode
import com.example.data.model.ChatMessageRecord
import com.example.data.model.Citation
import com.example.data.model.FlashcardItem
import com.example.data.model.FolderEntity
import com.example.data.model.GraphSnapshot
import com.example.data.model.LanguageMode
import com.example.data.model.NoteRecord
import com.example.data.model.SearchHit
import com.example.data.model.SourceType
import com.example.data.model.ThemeMode
import com.example.data.model.VaultSettingsState
import com.example.data.model.VaultStats
import com.example.data.model.VaultTaskItem
import com.example.data.preferences.VaultPreferences
import com.example.data.repository.VaultRepository
import com.example.data.workers.VaultIndexWorker
import com.example.security.VaultLockManager
import com.example.ui.navigation.AppScreen
import com.example.ui.navigation.VaultTab
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Locale

private const val TAG = "VaultViewModel"

sealed interface AssistantUiState {
    data object Idle : AssistantUiState
    data object Thinking : AssistantUiState
    data class Streaming(val partialText: String, val citations: List<Citation>, val engineLabel: String) : AssistantUiState
    data class Error(val message: String) : AssistantUiState
}

data class EditorUiState(
    val noteId: Long? = null,
    val title: String = "",
    val content: String = "",
    val folderId: Long? = null,
    val tags: List<String> = emptyList(),
    val isFavorite: Boolean = false,
    val sourceType: SourceType = SourceType.NOTE,
    val mediaPath: String = "",
    val clearMediaRequested: Boolean = false,
    val isPreviewMode: Boolean = false,
    val isDirty: Boolean = false,
    val isSaving: Boolean = false,
    val lastSavedAt: Long = 0L,
    val undoStack: List<Pair<String, String>> = emptyList(),
    val redoStack: List<Pair<String, String>> = emptyList(),
    val suggestions: NoteSuggestions? = null,
    val isAnalyzing: Boolean = false,
    val analysisError: String? = null
)

data class ReviewUiState(
    val recallNote: NoteRecord? = null,
    val flashcards: List<FlashcardItem> = emptyList(),
    val currentCardIndex: Int = 0,
    val showAnswer: Boolean = false,
    val sessionReviewed: Int = 0,
    val sessionMastered: Int = 0
)

data class SearchUiState(
    val query: String = "",
    val useSemantic: Boolean = true,
    val selectedFolderId: Long? = null,
    val selectedTag: String? = null,
    val selectedSourceType: SourceType? = null,
    val isSearching: Boolean = false,
    val results: List<SearchHit> = emptyList()
)

data class StatusBanner(
    val message: String,
    val isError: Boolean = false
)

class VaultViewModel(application: Application) : AndroidViewModel(application) {
    private val db = VaultDatabase.getInstance(application)
    val preferences = VaultPreferences(application)
    val repository = VaultRepository(db.vaultDao(), preferences)
    private val geminiService = GeminiAssistantService()

    val settings: StateFlow<VaultSettingsState> = preferences.settings
        .stateIn(viewModelScope, SharingStarted.Eagerly, VaultSettingsState())

    val notes: StateFlow<List<NoteRecord>> = repository.notes
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val folders: StateFlow<List<FolderEntity>> = repository.folders
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val graphSnapshot: StateFlow<GraphSnapshot> = repository.graphSnapshot
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), GraphSnapshot())

    val vaultStats: StateFlow<VaultStats> = repository.vaultStats
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), VaultStats())

    val chatMessages: StateFlow<List<ChatMessageRecord>> = repository.chatMessages
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _activeTab = MutableStateFlow(VaultTab.DASHBOARD)
    val activeTab: StateFlow<VaultTab> = _activeTab.asStateFlow()

    private val _screen = MutableStateFlow<AppScreen>(AppScreen.MainTabs)
    val screen: StateFlow<AppScreen> = _screen.asStateFlow()

    private val _editorState = MutableStateFlow(EditorUiState())
    val editorState: StateFlow<EditorUiState> = _editorState.asStateFlow()

    private val _searchState = MutableStateFlow(SearchUiState())
    val searchState: StateFlow<SearchUiState> = _searchState.asStateFlow()

    private val _assistantState = MutableStateFlow<AssistantUiState>(AssistantUiState.Idle)
    val assistantState: StateFlow<AssistantUiState> = _assistantState.asStateFlow()

    private val _isLocked = MutableStateFlow(false)
    val isLocked: StateFlow<Boolean> = _isLocked.asStateFlow()

    private val _lockError = MutableStateFlow<String?>(null)
    val lockError: StateFlow<String?> = _lockError.asStateFlow()

    private val _banner = MutableStateFlow<StatusBanner?>(null)
    val banner: StateFlow<StatusBanner?> = _banner.asStateFlow()

    private val _showCloudConsentDialog = MutableStateFlow(false)
    val showCloudConsentDialog: StateFlow<Boolean> = _showCloudConsentDialog.asStateFlow()

    private val _reviewState = MutableStateFlow(ReviewUiState())
    val reviewState: StateFlow<ReviewUiState> = _reviewState.asStateFlow()

    private var pendingCloudAiMode: AiMode? = null
    private var autosaveJob: Job? = null
    private var searchJob: Job? = null
    private var assistantJob: Job? = null

    val capabilities: AiCapabilityStatus = LocalRagEngine.detectCapabilities(application)

    init {
        viewModelScope.launch {
            val initialSettings = preferences.settings.first()
            _isLocked.value = initialSettings.lockEnabled && initialSettings.pinHash.isNotBlank()
            val dutch = isDutchActive(initialSettings.languageMode)
            repository.ensureWelcomeNoteIfFirstRun(dutch)
            runSearch()
            VaultIndexWorker.enqueue(application)
        }
    }

    private fun isDutchActive(mode: LanguageMode = settings.value.languageMode): Boolean = when (mode) {
        LanguageMode.NL -> true
        LanguageMode.EN -> false
        LanguageMode.SYSTEM -> Locale.getDefault().language.lowercase().startsWith("nl")
    }

    fun selectTab(tab: VaultTab) {
        _activeTab.value = tab
        _screen.value = AppScreen.MainTabs
        if (tab == VaultTab.SEARCH) runSearch()
    }

    fun openSettings() {
        _screen.value = AppScreen.Settings
    }

    fun openReview() {
        val currentNotes = notes.value
        val dutch = isDutchActive()
        val cards = DailyVaultEngine.buildFlashcards(currentNotes, isDutch = dutch)
        val recall = DailyVaultEngine.pickRecallNote(currentNotes)
        _reviewState.value = ReviewUiState(
            recallNote = recall,
            flashcards = cards,
            currentCardIndex = 0,
            showAnswer = false
        )
        _screen.value = AppScreen.Review
    }

    fun revealReviewAnswer() {
        _reviewState.update { it.copy(showAnswer = true) }
    }

    fun answerReviewCard(mastered: Boolean) {
        viewModelScope.launch { preferences.recordReviewAnswer(mastered) }
        _reviewState.update { state ->
            if (state.flashcards.isEmpty()) return@update state
            val nextIdx = (state.currentCardIndex + 1) % state.flashcards.size
            state.copy(
                currentCardIndex = nextIdx,
                showAnswer = false,
                sessionReviewed = state.sessionReviewed + 1,
                sessionMastered = state.sessionMastered + if (mastered) 1 else 0
            )
        }
    }

    fun nextRecallNote() {
        _reviewState.update { state ->
            val next = DailyVaultEngine.pickRecallNote(notes.value, excludeNoteId = state.recallNote?.id)
            state.copy(recallNote = next)
        }
    }

    fun openDailyNote() {
        viewModelScope.launch {
            val id = repository.openOrCreateDailyNote(isDutchActive())
            openNoteById(id)
        }
    }

    fun toggleVaultTask(task: VaultTaskItem) {
        viewModelScope.launch {
            val ok = repository.toggleTaskInNote(task.noteId, task.lineIndex)
            if (ok) {
                showMessage(if (isDutchActive()) "Taak bijgewerkt." else "Task updated.")
            }
        }
    }

    fun saveQuickCapture(rawTitle: String, rawBody: String, tag: String = "snelvangst", folderId: Long? = null) {
        val cleanBody = rawBody.trim()
        val cleanTitle = rawTitle.trim().ifBlank {
            cleanBody.lineSequence().firstOrNull()?.take(48)?.trim().orEmpty()
                .ifBlank { if (isDutchActive()) "Snelle notitie" else "Quick Capture" }
        }
        if (cleanBody.isBlank() && rawTitle.isBlank()) return
        viewModelScope.launch {
            val normalizedTag = tag.trim().lowercase().removePrefix("#").replace(" ", "-")
            val tags = if (normalizedTag.isNotBlank()) listOf(normalizedTag) else emptyList()
            val id = repository.saveNote(
                title = cleanTitle,
                content = cleanBody,
                folderId = folderId,
                tags = tags,
                sourceType = SourceType.NOTE
            )
            VaultIndexWorker.enqueue(getApplication())
            showMessage(if (isDutchActive()) "Opgeslagen in kluis." else "Saved to vault.")
            runSearch()
            openNoteById(id)
        }
    }

    fun closeSubScreen() {
        if (_screen.value is AppScreen.Editor) {
            flushAutosaveNow()
        }
        _screen.value = AppScreen.MainTabs
    }

    fun dismissBanner() {
        _banner.value = null
    }

    private fun showMessage(msg: String, isError: Boolean = false) {
        _banner.value = StatusBanner(msg, isError)
    }

    // --- Vault Lock ---
    fun unlockWithPin(pin: String): Boolean {
        val s = settings.value
        val ok = VaultLockManager.verifyPin(pin, s.pinHash, s.pinSalt)
        if (ok) {
            _isLocked.value = false
            _lockError.value = null
        } else {
            _lockError.value = if (isDutchActive()) "Onjuiste pincode." else "Incorrect PIN."
        }
        return ok
    }

    fun unlockViaBiometricSuccess() {
        _isLocked.value = false
        _lockError.value = null
    }

    fun lockNow() {
        if (settings.value.lockEnabled && settings.value.pinHash.isNotBlank()) {
            _isLocked.value = true
            _lockError.value = null
        }
    }

    fun enablePinLock(pin: String, enableBiometric: Boolean) {
        viewModelScope.launch {
            val (hash, salt) = VaultLockManager.hashPin(pin)
            preferences.savePinLock(hash, salt, enableBiometric)
            showMessage(if (isDutchActive()) "Kluisslot ingeschakeld." else "Vault lock enabled.")
        }
    }

    fun setBiometricEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferences.setBiometricEnabled(enabled)
        }
    }

    fun disableLock() {
        viewModelScope.launch {
            preferences.disableLock()
            _isLocked.value = false
            showMessage(if (isDutchActive()) "Kluisslot uitgeschakeld." else "Vault lock disabled.")
        }
    }

    // --- Notes & Editor (with autosave & undo/redo) ---
    fun openNewNote(folderId: Long? = null, initialTitle: String = "") {
        autosaveJob?.cancel()
        _editorState.value = EditorUiState(
            noteId = null,
            title = initialTitle,
            content = "",
            folderId = folderId,
            tags = emptyList(),
            isPreviewMode = false
        )
        _screen.value = AppScreen.Editor(null)
    }

    fun openNoteById(noteId: Long) {
        autosaveJob?.cancel()
        viewModelScope.launch {
            val note = repository.getNoteById(noteId)
            if (note != null) {
                _editorState.value = EditorUiState(
                    noteId = note.id,
                    title = note.title,
                    content = note.content,
                    folderId = note.folderId,
                    tags = note.tags,
                    isFavorite = note.isFavorite,
                    sourceType = note.sourceType,
                    mediaPath = note.mediaPath,
                    lastSavedAt = note.updatedAt
                )
                _screen.value = AppScreen.Editor(note.id)
            } else {
                showMessage(if (isDutchActive()) "Notitie niet gevonden." else "Note not found.", isError = true)
            }
        }
    }

    fun openNoteByTitleOrCreate(title: String) {
        viewModelScope.launch {
            val all = repository.getAllDecryptedNotes()
            val existing = all.firstOrNull { it.title.equals(title, ignoreCase = true) }
            if (existing != null) openNoteById(existing.id) else openNewNote(initialTitle = title)
        }
    }

    fun updateEditorTitle(newTitle: String) {
        _editorState.update { state ->
            val snapshot = state.title to state.content
            state.copy(
                title = newTitle,
                isDirty = true,
                undoStack = (state.undoStack + snapshot).takeLast(30),
                redoStack = emptyList()
            )
        }
        scheduleAutosave()
    }

    fun updateEditorContent(newContent: String) {
        _editorState.update { state ->
            val snapshot = state.title to state.content
            val shouldPushUndo = state.content.length == 0 || kotlin.math.abs(newContent.length - state.content.length) >= 4
            state.copy(
                content = newContent,
                isDirty = true,
                undoStack = if (shouldPushUndo) (state.undoStack + snapshot).takeLast(30) else state.undoStack,
                redoStack = emptyList()
            )
        }
        scheduleAutosave()
    }

    fun undoEditor() {
        _editorState.update { state ->
            val previous = state.undoStack.lastOrNull() ?: return@update state
            val current = state.title to state.content
            state.copy(
                title = previous.first,
                content = previous.second,
                isDirty = true,
                undoStack = state.undoStack.dropLast(1),
                redoStack = (state.redoStack + current).takeLast(30)
            )
        }
        scheduleAutosave()
    }

    fun redoEditor() {
        _editorState.update { state ->
            val next = state.redoStack.lastOrNull() ?: return@update state
            val current = state.title to state.content
            state.copy(
                title = next.first,
                content = next.second,
                isDirty = true,
                undoStack = (state.undoStack + current).takeLast(30),
                redoStack = state.redoStack.dropLast(1)
            )
        }
        scheduleAutosave()
    }

    fun toggleEditorPreview() {
        _editorState.update { it.copy(isPreviewMode = !it.isPreviewMode) }
    }

    fun setEditorFolder(folderId: Long?) {
        _editorState.update { it.copy(folderId = folderId, isDirty = true) }
        scheduleAutosave()
    }

    fun addTagToEditor(rawTag: String) {
        val tag = rawTag.trim().lowercase().removePrefix("#").replace(" ", "-")
        if (tag.isBlank()) return
        _editorState.update { state ->
            if (tag in state.tags) state else state.copy(tags = state.tags + tag, isDirty = true)
        }
        scheduleAutosave()
    }

    fun removeTagFromEditor(tag: String) {
        _editorState.update { it.copy(tags = it.tags - tag, isDirty = true) }
        scheduleAutosave()
    }

    fun insertWikiLinkIntoEditor(targetTitle: String) {
        val addition = if (_editorState.value.content.endsWith("\n") || _editorState.value.content.isBlank()) {
            "[[$targetTitle]]"
        } else {
            " [[$targetTitle]]"
        }
        updateEditorContent(_editorState.value.content + addition)
        flushAutosaveNow()
        viewModelScope.launch {
            val srcId = _editorState.value.noteId ?: return@launch
            val dst = notes.value.firstOrNull { it.title.equals(targetTitle, ignoreCase = true) } ?: return@launch
            repository.createExplicitLink(srcId, dst.id, "[[${dst.title}]]")
        }
    }

    private fun scheduleAutosave() {
        autosaveJob?.cancel()
        autosaveJob = viewModelScope.launch {
            delay(850L)
            persistEditorState()
        }
    }

    fun flushAutosaveNow() {
        autosaveJob?.cancel()
        viewModelScope.launch { persistEditorState() }
    }

    private suspend fun persistEditorState() {
        val state = _editorState.value
        if (!state.isDirty && state.noteId != null) return
        // Fix: allow saving photo-only notes even when title & content are still blank
        if (state.title.isBlank() && state.content.isBlank() && state.mediaPath.isBlank()) return
        _editorState.update { it.copy(isSaving = true) }
        val fallbackTitle = when {
            state.mediaPath.isNotBlank() && state.title.isBlank() -> if (isDutchActive()) "Fotonotitie" else "Photo Note"
            else -> if (isDutchActive()) "Naamloze notitie" else "Untitled Note"
        }
        val savedId = repository.saveNote(
            id = state.noteId,
            title = state.title.ifBlank { fallbackTitle },
            content = state.content,
            folderId = state.folderId,
            tags = state.tags,
            sourceType = state.sourceType,
            isFavorite = state.isFavorite,
            mediaPath = state.mediaPath,
            clearMedia = state.clearMediaRequested
        )
        _editorState.update {
            it.copy(
                noteId = savedId,
                isDirty = false,
                isSaving = false,
                clearMediaRequested = false,
                lastSavedAt = System.currentTimeMillis()
            )
        }
        VaultIndexWorker.enqueue(getApplication())
    }

    fun toggleEditorFavorite() {
        val current = _editorState.value
        val nextFav = !current.isFavorite
        _editorState.update { it.copy(isFavorite = nextFav, isDirty = true) }
        val id = current.noteId
        if (id != null) {
            viewModelScope.launch { repository.toggleFavorite(id, nextFav) }
        } else {
            scheduleAutosave()
        }
    }

    fun toggleFavoriteNote(noteId: Long, favorite: Boolean) {
        viewModelScope.launch {
            repository.toggleFavorite(noteId, favorite)
            if (_editorState.value.noteId == noteId) {
                _editorState.update { it.copy(isFavorite = favorite) }
            }
        }
    }

    fun deleteCurrentNote() {
        val id = _editorState.value.noteId ?: run {
            _screen.value = AppScreen.MainTabs
            return
        }
        viewModelScope.launch {
            repository.deleteNote(id, getApplication())
            _screen.value = AppScreen.MainTabs
            showMessage(if (isDutchActive()) "Notitie verwijderd." else "Note deleted.")
        }
    }

    fun attachPhotoToEditor(uri: Uri) {
        viewModelScope.launch {
            val oldPath = _editorState.value.mediaPath
            VaultMediaStore.saveImageFromUri(getApplication(), uri)
                .onSuccess { saved ->
                    if (oldPath.isNotBlank() && oldPath != saved.relativePath) {
                        VaultMediaStore.deleteMedia(getApplication(), oldPath)
                    }
                    _editorState.update { state ->
                        state.copy(
                            mediaPath = saved.relativePath,
                            clearMediaRequested = false,
                            sourceType = if (state.content.isBlank()) SourceType.IMAGE else state.sourceType,
                            isDirty = true
                        )
                    }
                    flushAutosaveNow()
                    showMessage(if (isDutchActive()) "Foto toegevoegd aan kluis." else "Photo attached to vault.")
                }
                .onFailure { e ->
                    showMessage(e.localizedMessage ?: "Failed to attach photo.", isError = true)
                }
        }
    }

    fun removePhotoFromEditor() {
        val oldPath = _editorState.value.mediaPath
        if (oldPath.isBlank()) return
        viewModelScope.launch {
            VaultMediaStore.deleteMedia(getApplication(), oldPath)
            _editorState.update { state ->
                state.copy(
                    mediaPath = "",
                    clearMediaRequested = true,
                    sourceType = if (state.sourceType == SourceType.IMAGE) SourceType.NOTE else state.sourceType,
                    isDirty = true
                )
            }
            flushAutosaveNow()
            showMessage(if (isDutchActive()) "Foto verwijderd uit notitie." else "Photo removed from note.")
        }
    }

    fun appendDictatedTextToEditor(text: String) {
        val clean = text.trim()
        if (clean.isBlank()) return
        val current = _editorState.value.content
        val updated = if (current.isBlank()) clean else "$current\n$clean"
        updateEditorContent(updated)
    }

    fun insertMarkdownSnippet(prefix: String, suffix: String = "") {
        val current = _editorState.value.content
        val insertion = "$prefix$suffix"
        val updated = when {
            current.isBlank() -> insertion
            prefix.startsWith("#") || prefix.startsWith("-") || prefix.startsWith("```") -> {
                if (current.endsWith("\n")) "$current$insertion" else "$current\n$insertion"
            }
            current.endsWith(" ") || current.endsWith("\n") -> "$current$insertion"
            else -> "$current $insertion"
        }
        updateEditorContent(updated)
    }

    fun createFolder(name: String, parentPath: String? = null) {
        viewModelScope.launch {
            try {
                val fullPath = if (!parentPath.isNullOrBlank()) {
                    "${parentPath.trim('/')}/${name.trim().trim('/')}"
                } else {
                    name.trim().trim('/')
                }
                repository.createFolder(fullPath)
                showMessage(if (isDutchActive()) "Map aangemaakt: $fullPath" else "Folder created: $fullPath")
            } catch (e: Exception) {
                showMessage(e.localizedMessage ?: "Failed to create folder.", isError = true)
            }
        }
    }

    fun renameFolder(folderId: Long, newDisplayName: String) {
        viewModelScope.launch {
            try {
                repository.renameFolder(folderId, newDisplayName)
                showMessage(if (isDutchActive()) "Map hernoemd." else "Folder renamed.")
            } catch (e: Exception) {
                showMessage(e.localizedMessage ?: "Failed to rename folder.", isError = true)
            }
        }
    }

    fun deleteFolder(folderId: Long) {
        viewModelScope.launch {
            try {
                repository.deleteFolder(folderId)
                if (_searchState.value.selectedFolderId == folderId) {
                    setSearchFilters(null, _searchState.value.selectedTag, _searchState.value.selectedSourceType)
                }
                showMessage(if (isDutchActive()) "Map verwijderd (notities bewaard)." else "Folder deleted (notes kept unfiled).")
            } catch (e: Exception) {
                showMessage(e.localizedMessage ?: "Failed to delete folder.", isError = true)
            }
        }
    }

    fun analyzeCurrentNote() {
        val state = _editorState.value
        val hasPhoto = state.mediaPath.isNotBlank()
        if (state.content.isBlank() && !hasPhoto) {
            _editorState.update {
                it.copy(analysisError = if (isDutchActive()) "Voeg eerst tekst of een foto toe." else "Add some text or a photo first.")
            }
            return
        }
        viewModelScope.launch {
            _editorState.update { it.copy(isAnalyzing = true, analysisError = null) }
            try {
                val related = LocalRagEngine.suggestRelatedNotes(
                    currentNoteId = state.noteId ?: -1L,
                    title = state.title,
                    content = state.content,
                    tags = state.tags,
                    allNotes = notes.value
                )
                val useCloud = settings.value.cloudAiConsentGranted && settings.value.aiMode != AiMode.OFFLINE_LOCAL
                if (hasPhoto && useCloud) {
                    val bitmap = VaultMediaStore.loadBitmap(getApplication(), state.mediaPath, maxDimension = 1280)
                    if (bitmap != null) {
                        val result = geminiService.analyzeImageNote(
                            bitmap = bitmap,
                            title = state.title,
                            caption = state.content,
                            isDutch = isDutchActive()
                        )
                        bitmap.recycle()
                        if (result.extractedText.isNotBlank() && state.content.isBlank()) {
                            updateEditorContent(result.extractedText)
                        }
                        _editorState.update {
                            it.copy(
                                isAnalyzing = false,
                                suggestions = NoteSuggestions(
                                    summary = result.summary + if (result.extractedText.isNotBlank()) "\n\n**OCR:**\n${result.extractedText}" else "",
                                    suggestedTags = result.tags.filter { t -> t !in state.tags },
                                    suggestedLinks = related,
                                    engineLabel = "Gemini Vision · OCR"
                                )
                            )
                        }
                        return@launch
                    }
                } else if (hasPhoto && state.content.isBlank()) {
                    _editorState.update {
                        it.copy(
                            isAnalyzing = false,
                            analysisError = if (isDutchActive()) {
                                "Automatische fotobeschrijving/OCR vereist opt-in Gemini Vision in Instellingen. Voeg lokaal een bijschrift of tags toe."
                            } else {
                                "Automatic photo description/OCR requires opt-in Gemini Vision in Settings. Add captions or tags manually offline."
                            }
                        )
                    }
                    return@launch
                }

                if (useCloud) {
                    val result = geminiService.analyzeNoteStructured(state.title, state.content)
                    _editorState.update {
                        it.copy(
                            isAnalyzing = false,
                            suggestions = NoteSuggestions(
                                summary = result.summary,
                                suggestedTags = result.tags.filter { t -> t !in state.tags },
                                suggestedLinks = related,
                                engineLabel = "Gemini 3.5 Flash-Lite · JSON"
                            )
                        )
                    }
                } else {
                    val summary = LocalRagEngine.summarizeNote(state.content, isDutch = isDutchActive())
                    val tags = LocalRagEngine.suggestTags(state.title, state.content, state.tags)
                    _editorState.update {
                        it.copy(
                            isAnalyzing = false,
                            suggestions = NoteSuggestions(
                                summary = summary,
                                suggestedTags = tags,
                                suggestedLinks = related,
                                engineLabel = "Local Offline Analysis"
                            )
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Note analysis failed", e)
                val localSummary = LocalRagEngine.summarizeNote(state.content, isDutch = isDutchActive())
                val localTags = LocalRagEngine.suggestTags(state.title, state.content, state.tags)
                val related = LocalRagEngine.suggestRelatedNotes(
                    state.noteId ?: -1L, state.title, state.content, state.tags, notes.value
                )
                _editorState.update {
                    it.copy(
                        isAnalyzing = false,
                        analysisError = e.localizedMessage ?: "Cloud analysis unavailable.",
                        suggestions = NoteSuggestions(
                            summary = localSummary,
                            suggestedTags = localTags,
                            suggestedLinks = related,
                            engineLabel = "Local Offline Analysis"
                        )
                    )
                }
            }
        }
    }

    // --- Search ---
    fun updateSearchQuery(query: String) {
        _searchState.update { it.copy(query = query) }
        runSearch()
    }

    fun toggleSemanticSearch() {
        _searchState.update { it.copy(useSemantic = !it.useSemantic) }
        runSearch()
    }

    fun setSearchFilters(folderId: Long?, tag: String?, sourceType: SourceType?) {
        _searchState.update {
            it.copy(selectedFolderId = folderId, selectedTag = tag, selectedSourceType = sourceType)
        }
        runSearch()
    }

    fun clearSearchFilters() {
        _searchState.update {
            it.copy(query = "", selectedFolderId = null, selectedTag = null, selectedSourceType = null)
        }
        runSearch()
    }

    fun runSearch() {
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            _searchState.update { it.copy(isSearching = true) }
            val s = _searchState.value
            val hits = repository.hybridSearch(
                query = s.query,
                useSemantic = s.useSemantic,
                folderFilter = s.selectedFolderId,
                tagFilter = s.selectedTag,
                sourceFilter = s.selectedSourceType
            )
            _searchState.update { it.copy(isSearching = false, results = hits) }
        }
    }

    // --- AI Mode & Explicit Consent ---
    fun requestAiMode(mode: AiMode) {
        if (mode == AiMode.OFFLINE_LOCAL) {
            viewModelScope.launch { preferences.setAiMode(AiMode.OFFLINE_LOCAL) }
            return
        }
        if (settings.value.cloudAiConsentGranted) {
            viewModelScope.launch { preferences.setAiMode(mode) }
        } else {
            pendingCloudAiMode = mode
            _showCloudConsentDialog.value = true
        }
    }

    fun grantCloudAiConsent() {
        _showCloudConsentDialog.value = false
        val target = pendingCloudAiMode ?: AiMode.GEMINI_STANDARD
        pendingCloudAiMode = null
        viewModelScope.launch {
            preferences.setCloudAiConsent(true)
            preferences.setAiMode(target)
        }
    }

    fun revokeCloudAiConsent() {
        _showCloudConsentDialog.value = false
        pendingCloudAiMode = null
        viewModelScope.launch {
            preferences.setCloudAiConsent(false)
        }
    }

    fun askAssistant(question: String) {
        val cleanQ = question.trim()
        if (cleanQ.isBlank()) return
        assistantJob?.cancel()
        assistantJob = viewModelScope.launch {
            repository.saveChatMessage(role = "user", text = cleanQ, engineLabel = "")
            _assistantState.value = AssistantUiState.Thinking

            val currentSettings = settings.value
            val citations = repository.retrieveTopChunks(cleanQ, limit = 5)
            val useCloud = currentSettings.cloudAiConsentGranted && currentSettings.aiMode != AiMode.OFFLINE_LOCAL

            if (!useCloud) {
                val localAnswer = LocalRagEngine.answerLocally(cleanQ, citations, isDutchActive())
                repository.saveChatMessage(
                    role = "assistant",
                    text = localAnswer.answerText,
                    engineLabel = localAnswer.engineLabel,
                    citations = localAnswer.citations,
                    missingEvidence = localAnswer.missingEvidence
                )
                _assistantState.value = AssistantUiState.Idle
                return@launch
            }

            val deepThinking = currentSettings.aiMode == AiMode.GEMINI_DEEP_THINKING
            try {
                val (answer, engineLabel, injectionFlagged) = geminiService.streamRagAnswer(
                    question = cleanQ,
                    citations = citations,
                    useDeepThinking = deepThinking,
                    onDelta = { partial ->
                        _assistantState.value = AssistantUiState.Streaming(
                            partialText = partial,
                            citations = citations,
                            engineLabel = if (deepThinking) "Gemini 4 Carbon · High Thinking" else "Gemini 4 Hydrogen · RAG"
                        )
                    }
                )
                val finalAnswer = if (injectionFlagged) {
                    val notice = if (isDutchActive()) {
                        "🛡️ _Verdachte instructietekst in een bronbestand is geneutraliseerd._\n\n"
                    } else {
                        "🛡️ _Instruction-like text inside a retrieved source was neutralized._\n\n"
                    }
                    notice + answer
                } else answer

                repository.saveChatMessage(
                    role = "assistant",
                    text = finalAnswer,
                    engineLabel = engineLabel,
                    citations = citations,
                    missingEvidence = citations.isEmpty()
                )
                _assistantState.value = AssistantUiState.Idle
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Assistant request timed out", e)
                _assistantState.value = AssistantUiState.Error(
                    if (isDutchActive()) "Time-out bij Gemini. Controleer je verbinding of schakel terug naar Lokale AI."
                    else "Gemini request timed out. Check your connection or switch back to Local AI."
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Assistant failed", e)
                _assistantState.value = AssistantUiState.Error(
                    e.localizedMessage ?: "Gemini request failed."
                )
            }
        }
    }

    fun clearChatHistory() {
        viewModelScope.launch { repository.clearChat() }
    }

    // --- Graph ---
    fun confirmSuggestedLink(edgeId: Long) {
        viewModelScope.launch {
            repository.confirmLink(edgeId)
            showMessage(if (isDutchActive()) "Verbinding bevestigd." else "Link confirmed.")
        }
    }

    fun dismissSuggestedLink(edgeId: Long) {
        viewModelScope.launch { repository.dismissLink(edgeId) }
    }

    fun reindexVault() {
        viewModelScope.launch {
            repository.runIncrementalIndexing()
            preferences.setLastIndexedAt(System.currentTimeMillis())
            showMessage(if (isDutchActive()) "Index & link-suggesties bijgewerkt." else "Index & link suggestions updated.")
        }
    }

    // --- Import / Export / Settings ---
    fun importSingleFile(uri: Uri, folderId: Long? = null) {
        viewModelScope.launch {
            when (val res = repository.importSingleFile(getApplication(), uri, folderId)) {
                is ImportResult.SingleSuccess -> {
                    val warn = if (res.document.warnings.isNotEmpty()) " (${res.document.warnings.first()})" else ""
                    showMessage(
                        if (isDutchActive()) "Geïmporteerd: ${res.document.title}$warn"
                        else "Imported: ${res.document.title}$warn"
                    )
                    runSearch()
                }
                is ImportResult.Failure -> showMessage(res.reason, isError = true)
                else -> Unit
            }
        }
    }

    fun importPhoto(uri: Uri, folderId: Long? = null) {
        viewModelScope.launch {
            repository.importPhoto(getApplication(), uri, folderId)
                .onSuccess { noteId ->
                    showMessage(if (isDutchActive()) "Foto opgeslagen in je kluis." else "Photo saved to your vault.")
                    openNoteById(noteId)
                    runSearch()
                }
                .onFailure { e ->
                    showMessage(e.localizedMessage ?: "Photo import failed.", isError = true)
                }
        }
    }

    fun importFolderArchive(treeUri: Uri) {
        viewModelScope.launch {
            when (val res = repository.importFolderArchive(getApplication(), treeUri)) {
                is ImportResult.ArchiveSuccess -> {
                    showMessage(
                        if (isDutchActive()) "${res.documents.size} bestanden in ${res.folderCount} mappen geïmporteerd (${res.skippedCount} overgeslagen)."
                        else "Imported ${res.documents.size} files across ${res.folderCount} folders (${res.skippedCount} skipped)."
                    )
                    runSearch()
                }
                is ImportResult.Failure -> showMessage(res.reason, isError = true)
                else -> Unit
            }
        }
    }

    fun exportMarkdownZip(destUri: Uri) {
        viewModelScope.launch {
            repository.exportMarkdownZip(getApplication(), destUri)
                .onSuccess { count ->
                    showMessage(if (isDutchActive()) "$count notities geëxporteerd als Markdown ZIP." else "Exported $count notes as Markdown ZIP.")
                }
                .onFailure { e ->
                    showMessage(e.localizedMessage ?: "Export failed.", isError = true)
                }
        }
    }

    fun exportEncryptedBackup(destUri: Uri, passphrase: String) {
        viewModelScope.launch {
            repository.exportEncryptedBackup(getApplication(), destUri, passphrase)
                .onSuccess { count ->
                    showMessage(if (isDutchActive()) "Versleutelde back-up opgeslagen ($count items)." else "Encrypted backup saved ($count items).")
                }
                .onFailure { e ->
                    showMessage(e.localizedMessage ?: "Backup failed.", isError = true)
                }
        }
    }

    fun restoreEncryptedBackup(srcUri: Uri, passphrase: String) {
        viewModelScope.launch {
            repository.restoreEncryptedBackup(getApplication(), srcUri, passphrase)
                .onSuccess { count ->
                    showMessage(if (isDutchActive()) "$count items hersteld uit versleutelde back-up." else "Restored $count items from encrypted backup.")
                    runSearch()
                }
                .onFailure {
                    showMessage(
                        if (isDutchActive()) "Herstel mislukt. Controleer je wachtwoord en bestand."
                        else "Restore failed. Check your passphrase and backup file.",
                        isError = true
                    )
                }
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { preferences.setThemeMode(mode) }
    }

    fun setLanguageMode(mode: LanguageMode) {
        viewModelScope.launch { preferences.setLanguageMode(mode) }
    }

    fun wipeAllData() {
        viewModelScope.launch {
            repository.wipeEntireVault(getApplication())
            _isLocked.value = false
            _screen.value = AppScreen.MainTabs
            _activeTab.value = VaultTab.DASHBOARD
            _editorState.value = EditorUiState()
            _reviewState.value = ReviewUiState()
            _searchState.value = SearchUiState()
            showMessage(if (isDutchActive()) "Alle kluisgegevens en sleutels definitief gewist." else "All vault data and keys permanently erased.")
        }
    }
}
