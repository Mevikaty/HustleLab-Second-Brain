package com.example

import android.app.Activity
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.model.AiMode
import com.example.data.model.LanguageMode
import com.example.data.model.ThemeMode
import com.example.security.VaultLockManager
import com.example.security.configureAppCheck
import com.example.ui.VaultViewModel
import com.example.ui.components.CloudAiConsentDialog
import com.example.ui.components.VaultLockScreen
import com.example.ui.navigation.AppScreen
import com.example.ui.navigation.VaultTab
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.runtime.rememberCoroutineScope
import com.example.ui.screens.AssistantScreen
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.GraphScreen
import com.example.ui.screens.LibraryScreen
import com.example.ui.screens.NoteEditorScreen
import com.example.ui.screens.ReviewScreen
import com.example.ui.screens.SearchScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.SecondBrainTheme
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // REQUIRED: Configure Firebase App Check with launch intent before any UI, ViewModel, or Firebase call.
        configureAppCheck(this, intent)

        enableEdgeToEdge()

        setContent {
            val viewModel: VaultViewModel = viewModel()
            val settings by viewModel.settings.collectAsStateWithLifecycle()
            val isDark = when (settings.themeMode) {
                ThemeMode.DARK -> true
                ThemeMode.LIGHT -> false
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
            }

            // Apply per-app locale changes smoothly
            LaunchedEffect(settings.languageMode) {
                val targetLocales = when (settings.languageMode) {
                    LanguageMode.NL -> LocaleListCompat.forLanguageTags("nl-NL")
                    LanguageMode.EN -> LocaleListCompat.forLanguageTags("en-US")
                    LanguageMode.SYSTEM -> LocaleListCompat.getEmptyLocaleList()
                }
                if (AppCompatDelegate.getApplicationLocales() != targetLocales) {
                    AppCompatDelegate.setApplicationLocales(targetLocales)
                }
            }

            SecondBrainTheme(darkTheme = isDark) {
                SecondBrainApp(activity = this, viewModel = viewModel)
            }
        }
    }
}

@Composable
private fun SecondBrainApp(
    activity: AppCompatActivity,
    viewModel: VaultViewModel
) {
    val context = LocalContext.current
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val notes by viewModel.notes.collectAsStateWithLifecycle()
    val folders by viewModel.folders.collectAsStateWithLifecycle()
    val graphSnapshot by viewModel.graphSnapshot.collectAsStateWithLifecycle()
    val vaultStats by viewModel.vaultStats.collectAsStateWithLifecycle()
    val chatMessages by viewModel.chatMessages.collectAsStateWithLifecycle()
    val activeTab by viewModel.activeTab.collectAsStateWithLifecycle()
    val screen by viewModel.screen.collectAsStateWithLifecycle()
    val editorState by viewModel.editorState.collectAsStateWithLifecycle()
    val searchState by viewModel.searchState.collectAsStateWithLifecycle()
    val assistantState by viewModel.assistantState.collectAsStateWithLifecycle()
    val isLocked by viewModel.isLocked.collectAsStateWithLifecycle()
    val lockError by viewModel.lockError.collectAsStateWithLifecycle()
    val banner by viewModel.banner.collectAsStateWithLifecycle()
    val showCloudConsent by viewModel.showCloudConsentDialog.collectAsStateWithLifecycle()

    val reviewState by viewModel.reviewState.collectAsStateWithLifecycle()

    var pendingBackupPassphrase by remember { mutableStateOf("") }
    var pendingRestorePassphrase by remember { mutableStateOf("") }
    var pendingUploadFolderId by remember { mutableStateOf<Long?>(null) }
    var showQuickCapture by remember { mutableStateOf(false) }
    var captureTitle by remember { mutableStateOf("") }
    var captureBody by remember { mutableStateOf("") }
    var captureTag by remember { mutableStateOf("idee") }
    var voiceForQuickCapture by remember { mutableStateOf(false) }

    val availableTags = remember(notes) {
        notes.flatMap { it.tags }.map { it.lowercase() }.distinct().sorted()
    }
    val isDutchLocale = remember(settings.languageMode) {
        when (settings.languageMode) {
            LanguageMode.NL -> true
            LanguageMode.EN -> false
            LanguageMode.SYSTEM -> java.util.Locale.getDefault().language.lowercase().startsWith("nl")
        }
    }

    val biometricAvailable = remember { VaultLockManager.isBiometricAvailable(context) }
    val snackbarHostState = remember { SnackbarHostState() }
    val uiScope = rememberCoroutineScope()
    val voiceUnavailableText = stringResource(R.string.voice_unavailable)
    val clipboardEmptyText = stringResource(R.string.quick_capture_clipboard_empty)

    LaunchedEffect(banner) {
        banner?.let {
            snackbarHostState.showSnackbar(it.message)
            viewModel.dismissBanner()
        }
    }

    // Zero-permission Android Storage Access Framework (SAF) & Photo Picker launchers
    // Fix: always reset pendingUploadFolderId even when user cancels the picker
    val importFileLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val targetFolder = pendingUploadFolderId
        pendingUploadFolderId = null
        uri?.let { viewModel.importSingleFile(it, targetFolder) }
    }
    val importPhotoLauncher = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        val targetFolder = pendingUploadFolderId
        pendingUploadFolderId = null
        uri?.let { viewModel.importPhoto(it, targetFolder) }
    }
    val attachEditorPhotoLauncher = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        uri?.let { viewModel.attachPhotoToEditor(it) }
    }
    val importArchiveLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        uri?.let { viewModel.importFolderArchive(it) }
    }
    val exportZipLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        uri?.let { viewModel.exportMarkdownZip(it) }
    }
    val exportBackupLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri != null && pendingBackupPassphrase.length >= 6) {
            viewModel.exportEncryptedBackup(uri, pendingBackupPassphrase)
        }
        pendingBackupPassphrase = ""
    }
    val restoreBackupLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && pendingRestorePassphrase.length >= 6) {
            viewModel.restoreEncryptedBackup(uri, pendingRestorePassphrase)
        }
        pendingRestorePassphrase = ""
    }

    // Zero-permission system speech recognition (does NOT require RECORD_AUDIO permission)
    val voiceLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val spoken = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull().orEmpty()
            if (spoken.isNotBlank()) {
                if (voiceForQuickCapture) {
                    captureBody = if (captureBody.isBlank()) spoken else "$captureBody\n$spoken"
                } else {
                    viewModel.appendDictatedTextToEditor(spoken)
                }
            }
        }
    }

    fun launchVoiceInput(forQuickCapture: Boolean) {
        voiceForQuickCapture = forQuickCapture
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, if (isDutchLocale) "nl-NL" else "en-US")
            putExtra(RecognizerIntent.EXTRA_PROMPT, context.getString(R.string.quick_capture_voice))
        }
        try {
            voiceLauncher.launch(intent)
        } catch (_: Exception) {
            uiScope.launch { snackbarHostState.showSnackbar(voiceUnavailableText) }
        }
    }

    val biometricTitle = stringResource(R.string.vault_locked_title)
    val biometricSubtitle = stringResource(R.string.vault_locked_subtitle)
    val cancelText = stringResource(R.string.cancel)

    if (isLocked) {
        VaultLockScreen(
            biometricAvailable = biometricAvailable && settings.biometricEnabled,
            errorMessage = lockError,
            onUnlockPin = { viewModel.unlockWithPin(it) },
            onPromptBiometric = {
                VaultLockManager.promptBiometric(
                    activity = activity,
                    title = biometricTitle,
                    subtitle = biometricSubtitle,
                    negativeButtonText = cancelText,
                    onSuccess = { viewModel.unlockViaBiometricSuccess() },
                    onError = {}
                )
            }
        )
        return
    }

    val isCloudActive = settings.cloudAiConsentGranted && settings.aiMode != AiMode.OFFLINE_LOCAL

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp && screen is AppScreen.MainTabs

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = {
                SnackbarHost(snackbarHostState) { data ->
                    Snackbar(
                        snackbarData = data,
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        contentColor = MaterialTheme.colorScheme.onSurface
                    )
                }
            },
            bottomBar = {
                if (screen is AppScreen.MainTabs && !useRail) {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        windowInsets = WindowInsets.navigationBars
                    ) {
                        VaultTab.entries.forEach { tab ->
                            val selected = activeTab == tab
                            NavigationBarItem(
                                selected = selected,
                                onClick = { viewModel.selectTab(tab) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = stringResource(tab.labelRes)
                                    )
                                },
                                label = { Text(stringResource(tab.labelRes)) },
                                modifier = Modifier.testTag(tab.testTag)
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useRail) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars)
                    ) {
                        VaultTab.entries.forEach { tab ->
                            val selected = activeTab == tab
                            NavigationRailItem(
                                selected = selected,
                                onClick = { viewModel.selectTab(tab) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = stringResource(tab.labelRes)
                                    )
                                },
                                label = { Text(stringResource(tab.labelRes)) },
                                modifier = Modifier.testTag("${tab.testTag}_rail")
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                    when (val current = screen) {
                        is AppScreen.Editor -> NoteEditorScreen(
                            state = editorState,
                            folders = folders,
                            onBack = { viewModel.closeSubScreen() },
                            onTitleChange = { viewModel.updateEditorTitle(it) },
                            onContentChange = { viewModel.updateEditorContent(it) },
                            onUndo = { viewModel.undoEditor() },
                            onRedo = { viewModel.redoEditor() },
                            onTogglePreview = { viewModel.toggleEditorPreview() },
                            onToggleFavorite = { viewModel.toggleEditorFavorite() },
                            onSelectFolder = { viewModel.setEditorFolder(it) },
                            onAddTag = { viewModel.addTagToEditor(it) },
                            onRemoveTag = { viewModel.removeTagFromEditor(it) },
                            onAttachPhoto = {
                                attachEditorPhotoLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            onRemovePhoto = { viewModel.removePhotoFromEditor() },
                            onDictate = { launchVoiceInput(forQuickCapture = false) },
                            onInsertMarkdown = { prefix, suffix -> viewModel.insertMarkdownSnippet(prefix, suffix) },
                            onAnalyze = { viewModel.analyzeCurrentNote() },
                            onInsertWikiLink = { viewModel.insertWikiLinkIntoEditor(it) },
                            onWikiLinkClick = { viewModel.openNoteByTitleOrCreate(it) },
                            onDelete = { viewModel.deleteCurrentNote() }
                        )

                        AppScreen.Settings -> SettingsScreen(
                            settings = settings,
                            capabilities = viewModel.capabilities,
                            biometricAvailable = biometricAvailable,
                            onBack = { viewModel.closeSubScreen() },
                            onToggleCloudConsent = { granted ->
                                if (granted) viewModel.requestAiMode(AiMode.GEMINI_STANDARD)
                                else viewModel.revokeCloudAiConsent()
                            },
                            onSetPinLock = { pin, bio -> viewModel.enablePinLock(pin, bio) },
                            onDisableLock = { viewModel.disableLock() },
                            onToggleBiometric = { viewModel.setBiometricEnabled(it) },
                            onLockNow = { viewModel.lockNow() },
                            onExportMarkdownZip = {
                                exportZipLauncher.launch("hustlelab-second-brain-export.zip")
                            },
                            onRequestEncryptedBackup = { pass ->
                                pendingBackupPassphrase = pass
                                exportBackupLauncher.launch("hustlelab-backup.hlvault")
                            },
                            onRequestRestoreBackup = { pass ->
                                pendingRestorePassphrase = pass
                                restoreBackupLauncher.launch(arrayOf("*/*"))
                            },
                            onSetTheme = { viewModel.setThemeMode(it) },
                            onSetLanguage = { viewModel.setLanguageMode(it) },
                            onWipeAllData = { viewModel.wipeAllData() }
                        )

                        AppScreen.Review -> ReviewScreen(
                            state = reviewState,
                            totalReviewed = settings.reviewReviewedCount,
                            totalMastered = settings.reviewMasteredCount,
                            onBack = { viewModel.closeSubScreen() },
                            onOpenNote = { viewModel.openNoteById(it) },
                            onNextRecallNote = { viewModel.nextRecallNote() },
                            onRevealAnswer = { viewModel.revealReviewAnswer() },
                            onAnswerCard = { viewModel.answerReviewCard(it) }
                        )

                        AppScreen.MainTabs -> when (activeTab) {
                            VaultTab.DASHBOARD -> DashboardScreen(
                                stats = vaultStats,
                                recentNotes = notes,
                                isCloudAiActive = isCloudActive,
                                isDutch = isDutchLocale,
                                onNewNote = { viewModel.openNewNote() },
                                onOpenDailyNote = { viewModel.openDailyNote() },
                                onOpenQuickCapture = {
                                    captureTitle = ""
                                    captureBody = ""
                                    captureTag = if (isDutchLocale) "idee" else "idea"
                                    showQuickCapture = true
                                },
                                onOpenReview = { viewModel.openReview() },
                                onToggleTask = { viewModel.toggleVaultTask(it) },
                                onUploadPdf = {
                                    pendingUploadFolderId = null
                                    importFileLauncher.launch(arrayOf("application/pdf"))
                                },
                                onUploadPhoto = {
                                    pendingUploadFolderId = null
                                    importPhotoLauncher.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                },
                                onImportArchive = { importArchiveLauncher.launch(null) },
                                onAskVault = { viewModel.selectTab(VaultTab.ASSISTANT) },
                                onOpenLibrary = { viewModel.selectTab(VaultTab.LIBRARY) },
                                onOpenSearch = { viewModel.selectTab(VaultTab.SEARCH) },
                                onOpenGraph = { viewModel.selectTab(VaultTab.GRAPH) },
                                onOpenNote = { viewModel.openNoteById(it) },
                                onOpenSettings = { viewModel.openSettings() }
                            )

                            VaultTab.LIBRARY -> LibraryScreen(
                                notes = notes,
                                folders = folders,
                                onOpenNote = { viewModel.openNoteById(it) },
                                onNewNote = { folderId -> viewModel.openNewNote(folderId) },
                                onToggleFavorite = { id, fav -> viewModel.toggleFavoriteNote(id, fav) },
                                onCreateFolder = { name, parentPath -> viewModel.createFolder(name, parentPath) },
                                onRenameFolder = { id, newName -> viewModel.renameFolder(id, newName) },
                                onDeleteFolder = { id -> viewModel.deleteFolder(id) },
                                onImportPdf = { folderId ->
                                    pendingUploadFolderId = folderId
                                    importFileLauncher.launch(arrayOf("application/pdf"))
                                },
                                onImportFile = { folderId ->
                                    pendingUploadFolderId = folderId
                                    importFileLauncher.launch(arrayOf("text/plain", "text/markdown", "application/pdf", "*/*"))
                                },
                                onImportPhoto = { folderId ->
                                    pendingUploadFolderId = folderId
                                    importPhotoLauncher.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                },
                                onImportArchive = { importArchiveLauncher.launch(null) }
                            )

                            VaultTab.SEARCH -> SearchScreen(
                                state = searchState,
                                folders = folders,
                                availableTags = availableTags,
                                onQueryChange = { viewModel.updateSearchQuery(it) },
                                onToggleSemantic = { viewModel.toggleSemanticSearch() },
                                onFilterChange = { f, t, s -> viewModel.setSearchFilters(f, t, s) },
                                onClearFilters = { viewModel.clearSearchFilters() },
                                onOpenNote = { viewModel.openNoteById(it) }
                            )

                            VaultTab.ASSISTANT -> AssistantScreen(
                                messages = chatMessages,
                                assistantState = assistantState,
                                aiMode = settings.aiMode,
                                cloudConsentGranted = settings.cloudAiConsentGranted,
                                onSelectAiMode = { viewModel.requestAiMode(it) },
                                onAsk = { viewModel.askAssistant(it) },
                                onOpenCitation = { viewModel.openNoteById(it) },
                                onWikiLinkClick = { viewModel.openNoteByTitleOrCreate(it) },
                                onClearChat = { viewModel.clearChatHistory() }
                            )

                            VaultTab.GRAPH -> GraphScreen(
                                snapshot = graphSnapshot,
                                onOpenNote = { viewModel.openNoteById(it) },
                                onConfirmLink = { viewModel.confirmSuggestedLink(it) },
                                onDismissLink = { viewModel.dismissSuggestedLink(it) },
                                onRefreshIndex = { viewModel.reindexVault() }
                            )
                        }
                    }
                }
            }
        }
    }

    if (showQuickCapture) {
        AlertDialog(
            onDismissRequest = { showQuickCapture = false },
            title = { Text(stringResource(R.string.quick_capture_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { launchVoiceInput(forQuickCapture = true) },
                            modifier = Modifier.weight(1f).testTag("quick_capture_voice_button")
                        ) {
                            Icon(Icons.Filled.Mic, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(stringResource(R.string.quick_capture_voice), maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                val clipText = cm?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()?.trim().orEmpty()
                                if (clipText.isNotBlank()) {
                                    captureBody = if (captureBody.isBlank()) clipText else "$captureBody\n$clipText"
                                } else {
                                    uiScope.launch { snackbarHostState.showSnackbar(clipboardEmptyText) }
                                }
                            },
                            modifier = Modifier.weight(1f).testTag("quick_capture_clipboard_button")
                        ) {
                            Icon(Icons.Filled.ContentPaste, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(stringResource(R.string.quick_capture_clipboard), maxLines = 1)
                        }
                    }
                    OutlinedTextField(
                        value = captureTitle,
                        onValueChange = { captureTitle = it },
                        label = { Text(stringResource(R.string.editor_title_hint)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("quick_capture_title_input")
                    )
                    OutlinedTextField(
                        value = captureBody,
                        onValueChange = { captureBody = it },
                        label = { Text(stringResource(R.string.quick_capture_body_hint)) },
                        minLines = 3,
                        maxLines = 6,
                        modifier = Modifier.fillMaxWidth().testTag("quick_capture_body_input")
                    )
                    OutlinedTextField(
                        value = captureTag,
                        onValueChange = { captureTag = it },
                        label = { Text(stringResource(R.string.quick_capture_tag_hint)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = captureTitle.isNotBlank() || captureBody.isNotBlank(),
                    onClick = {
                        viewModel.saveQuickCapture(captureTitle, captureBody, captureTag)
                        showQuickCapture = false
                        captureTitle = ""
                        captureBody = ""
                    },
                    modifier = Modifier.testTag("quick_capture_save_button")
                ) {
                    Text(stringResource(R.string.save))
                }
            },
            dismissButton = {
                TextButton(onClick = { showQuickCapture = false }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }

    if (showCloudConsent) {
        CloudAiConsentDialog(
            onGrant = { viewModel.grantCloudAiConsent() },
            onDismiss = { viewModel.revokeCloudAiConsent() }
        )
    }
}
