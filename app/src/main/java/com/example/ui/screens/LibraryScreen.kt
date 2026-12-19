package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AccountTree
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.outlined.FolderCopy
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.FolderEntity
import com.example.data.model.NoteRecord
import com.example.data.model.SourceType
import com.example.ui.components.EmptyVaultState
import com.example.ui.components.SourceTypeTag
import com.example.ui.components.VaultMediaThumbnail

private enum class LibraryFilter { ALL, FAVORITES, DOCUMENTS, PHOTOS }
private enum class LibraryViewMode { TREE, LIST }

private class FolderTreeBuilder(
    val fullPath: String,
    val displayName: String,
    val depth: Int,
    var folderId: Long? = null
) {
    val children = linkedMapOf<String, FolderTreeBuilder>()
    val directNotes = mutableListOf<NoteRecord>()
}

private data class FlatTreeRow(
    val key: String,
    val fullPath: String,
    val displayName: String,
    val depth: Int,
    val folderId: Long?,
    val directNotes: List<NoteRecord>,
    val totalCount: Int,
    val hasChildren: Boolean
)

private fun buildFolderTreeRows(
    folders: List<FolderEntity>,
    notes: List<NoteRecord>,
    expandedPaths: Map<String, Boolean>
): Pair<List<FlatTreeRow>, List<NoteRecord>> {
    val rootMap = linkedMapOf<String, FolderTreeBuilder>()

    fun ensureNode(path: String, folderId: Long? = null): FolderTreeBuilder {
        val segments = path.split('/').map { it.trim() }.filter { it.isNotBlank() }
        var currentMap = rootMap
        var runningPath = ""
        var currentNode: FolderTreeBuilder? = null
        segments.forEachIndexed { idx, segment ->
            runningPath = if (runningPath.isBlank()) segment else "$runningPath/$segment"
            val existing = currentMap.getOrPut(segment.lowercase()) {
                FolderTreeBuilder(
                    fullPath = runningPath,
                    displayName = segment,
                    depth = idx
                )
            }
            if (idx == segments.lastIndex && folderId != null) {
                existing.folderId = folderId
            }
            currentNode = existing
            currentMap = existing.children
        }
        return currentNode!!
    }

    val folderById = folders.associateBy { it.id }
    folders.sortedBy { it.name.lowercase() }.forEach { folder ->
        ensureNode(folder.name, folder.id)
    }

    val unfiled = mutableListOf<NoteRecord>()
    for (note in notes) {
        val folderPath = note.folderId?.let { folderById[it]?.name } ?: note.folderName
        if (!folderPath.isNullOrBlank()) {
            val node = ensureNode(folderPath, note.folderId)
            node.directNotes.add(note)
        } else {
            unfiled.add(note)
        }
    }

    fun countSubtree(node: FolderTreeBuilder): Int =
        node.directNotes.size + node.children.values.sumOf { countSubtree(it) }

    val result = mutableListOf<FlatTreeRow>()
    fun flatten(map: Map<String, FolderTreeBuilder>) {
        for (node in map.values.sortedBy { it.displayName.lowercase() }) {
            val total = countSubtree(node)
            val isExpanded = expandedPaths[node.fullPath] ?: true
            result.add(
                FlatTreeRow(
                    key = "folder:${node.fullPath}",
                    fullPath = node.fullPath,
                    displayName = node.displayName,
                    depth = node.depth,
                    folderId = node.folderId,
                    directNotes = node.directNotes,
                    totalCount = total,
                    hasChildren = node.children.isNotEmpty()
                )
            )
            if (isExpanded) {
                flatten(node.children)
            }
        }
    }

    flatten(rootMap)
    return result to unfiled
}

@Composable
fun LibraryScreen(
    notes: List<NoteRecord>,
    folders: List<FolderEntity>,
    onOpenNote: (Long) -> Unit,
    onNewNote: (Long?) -> Unit,
    onToggleFavorite: (Long, Boolean) -> Unit,
    onCreateFolder: (String, String?) -> Unit,
    onRenameFolder: (Long, String) -> Unit,
    onDeleteFolder: (Long) -> Unit,
    onImportPdf: (Long?) -> Unit,
    onImportFile: (Long?) -> Unit,
    onImportPhoto: (Long?) -> Unit,
    onImportArchive: () -> Unit,
    modifier: Modifier = Modifier
) {
    var activeFilter by remember { mutableStateOf(LibraryFilter.ALL) }
    var viewMode by remember { mutableStateOf(LibraryViewMode.TREE) }
    var selectedFolderId by remember { mutableStateOf<Long?>(null) }
    var showImportMenu by remember { mutableStateOf(false) }
    var showNewFolderDialog by remember { mutableStateOf(false) }
    var newFolderName by remember { mutableStateOf("") }
    var newFolderParent by remember { mutableStateOf<String?>(null) }
    var renameTarget by remember { mutableStateOf<Pair<Long, String>?>(null) }
    var renameInput by remember { mutableStateOf("") }
    var deleteTarget by remember { mutableStateOf<Pair<Long, String>?>(null) }
    val expandedPaths = remember { mutableStateMapOf<String, Boolean>() }

    val filteredNotes = remember(notes, activeFilter, selectedFolderId) {
        notes.filter { note ->
            val filterOk = when (activeFilter) {
                LibraryFilter.ALL -> true
                LibraryFilter.FAVORITES -> note.isFavorite
                LibraryFilter.DOCUMENTS -> note.sourceType == SourceType.PDF || note.sourceType == SourceType.TXT || note.sourceType == SourceType.MARKDOWN || note.sourceType == SourceType.ARCHIVE
                LibraryFilter.PHOTOS -> note.sourceType == SourceType.IMAGE || note.mediaPath.isNotBlank()
            }
            val folderOk = viewMode == LibraryViewMode.TREE || selectedFolderId == null || note.folderId == selectedFolderId
            filterOk && folderOk
        }
    }

    val (treeRows, unfiledNotes) = remember(folders, filteredNotes, expandedPaths.toMap()) {
        buildFolderTreeRows(folders, filteredNotes, expandedPaths)
    }

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 760.dp)
        ) {
            // Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.library_title),
                    style = MaterialTheme.typography.headlineLarge,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Row {
                    IconButton(
                        onClick = {
                            viewMode = if (viewMode == LibraryViewMode.TREE) LibraryViewMode.LIST else LibraryViewMode.TREE
                        },
                        modifier = Modifier.testTag("library_view_mode_toggle")
                    ) {
                        Icon(
                            imageVector = if (viewMode == LibraryViewMode.TREE) Icons.AutoMirrored.Filled.ViewList else Icons.Filled.AccountTree,
                            contentDescription = stringResource(
                                if (viewMode == LibraryViewMode.TREE) R.string.library_view_list else R.string.library_view_tree
                            ),
                            tint = MaterialTheme.colorScheme.onBackground
                        )
                    }
                    IconButton(
                        onClick = {
                            newFolderParent = null
                            newFolderName = ""
                            showNewFolderDialog = true
                        },
                        modifier = Modifier.testTag("create_folder_button")
                    ) {
                        Icon(
                            Icons.Filled.CreateNewFolder,
                            contentDescription = stringResource(R.string.new_folder_title),
                            tint = MaterialTheme.colorScheme.onBackground
                        )
                    }
                    Box {
                        IconButton(
                            onClick = { showImportMenu = true },
                            modifier = Modifier.testTag("library_import_menu_button")
                        ) {
                            Icon(
                                Icons.Filled.UploadFile,
                                contentDescription = stringResource(R.string.action_import_file),
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                        DropdownMenu(
                            expanded = showImportMenu,
                            onDismissRequest = { showImportMenu = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.action_upload_pdf)) },
                                leadingIcon = { Icon(Icons.Filled.PictureAsPdf, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                                onClick = {
                                    showImportMenu = false
                                    onImportPdf(selectedFolderId)
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.action_upload_photo)) },
                                leadingIcon = { Icon(Icons.Filled.Image, contentDescription = null, tint = MaterialTheme.colorScheme.secondary) },
                                onClick = {
                                    showImportMenu = false
                                    onImportPhoto(selectedFolderId)
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.action_import_file)) },
                                leadingIcon = { Icon(Icons.Filled.UploadFile, contentDescription = null) },
                                onClick = {
                                    showImportMenu = false
                                    onImportFile(selectedFolderId)
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.action_import_archive)) },
                                leadingIcon = { Icon(Icons.Filled.FolderOpen, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                                onClick = {
                                    showImportMenu = false
                                    onImportArchive()
                                }
                            )
                        }
                    }
                }
            }

            // Primary filters
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item {
                    FilterChip(
                        selected = activeFilter == LibraryFilter.ALL && selectedFolderId == null,
                        onClick = {
                            activeFilter = LibraryFilter.ALL
                            selectedFolderId = null
                        },
                        label = { Text(stringResource(R.string.filter_all)) }
                    )
                }
                item {
                    FilterChip(
                        selected = activeFilter == LibraryFilter.FAVORITES,
                        onClick = {
                            activeFilter = if (activeFilter == LibraryFilter.FAVORITES) LibraryFilter.ALL else LibraryFilter.FAVORITES
                        },
                        label = { Text(stringResource(R.string.filter_favorites)) }
                    )
                }
                item {
                    FilterChip(
                        selected = activeFilter == LibraryFilter.DOCUMENTS,
                        onClick = {
                            activeFilter = if (activeFilter == LibraryFilter.DOCUMENTS) LibraryFilter.ALL else LibraryFilter.DOCUMENTS
                        },
                        label = { Text(stringResource(R.string.filter_documents)) }
                    )
                }
                item {
                    FilterChip(
                        selected = activeFilter == LibraryFilter.PHOTOS,
                        onClick = {
                            activeFilter = if (activeFilter == LibraryFilter.PHOTOS) LibraryFilter.ALL else LibraryFilter.PHOTOS
                        },
                        label = { Text(stringResource(R.string.filter_photos)) }
                    )
                }
                if (viewMode == LibraryViewMode.LIST) {
                    items(folders, key = { it.id }) { folder ->
                        FilterChip(
                            selected = selectedFolderId == folder.id,
                            onClick = {
                                selectedFolderId = if (selectedFolderId == folder.id) null else folder.id
                            },
                            label = { Text(folder.name) }
                        )
                    }
                }
            }

            Spacer(Modifier.height(8.dp))

            if (filteredNotes.isEmpty() && (viewMode == LibraryViewMode.LIST || folders.isEmpty())) {
                EmptyVaultState(
                    icon = Icons.Outlined.FolderCopy,
                    title = stringResource(R.string.empty_library_title),
                    description = stringResource(R.string.empty_library_desc),
                    actionLabel = stringResource(R.string.action_new_note),
                    onAction = { onNewNote(selectedFolderId) },
                    modifier = Modifier.weight(1f)
                )
            } else if (viewMode == LibraryViewMode.TREE) {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 92.dp, top = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(treeRows, key = { it.key }) { row ->
                        val isExpanded = expandedPaths[row.fullPath] ?: true
                        FolderTreeSection(
                            row = row,
                            isExpanded = isExpanded,
                            onToggleExpand = {
                                expandedPaths[row.fullPath] = !isExpanded
                            },
                            onAddSubfolder = {
                                newFolderParent = row.fullPath
                                newFolderName = ""
                                showNewFolderDialog = true
                            },
                            onRenameFolder = row.folderId?.let { id ->
                                {
                                    renameTarget = id to row.displayName
                                    renameInput = row.displayName
                                }
                            },
                            onDeleteFolder = row.folderId?.let { id ->
                                { deleteTarget = id to row.displayName }
                            },
                            onNewNoteInFolder = {
                                onNewNote(row.folderId)
                            },
                            onOpenNote = onOpenNote,
                            onToggleFavorite = onToggleFavorite
                        )
                    }

                    if (unfiledNotes.isNotEmpty()) {
                        item(key = "unfiled_header") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 8.dp, bottom = 2.dp, start = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    Icons.Filled.Description,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = stringResource(R.string.library_unfiled_section, unfiledNotes.size),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        items(unfiledNotes, key = { "unfiled_${it.id}" }) { note ->
                            LibraryNoteCard(
                                note = note,
                                onOpen = { onOpenNote(note.id) },
                                onToggleFavorite = { onToggleFavorite(note.id, !note.isFavorite) }
                            )
                        }
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 92.dp, top = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(filteredNotes, key = { it.id }) { note ->
                        LibraryNoteCard(
                            note = note,
                            onOpen = { onOpenNote(note.id) },
                            onToggleFavorite = { onToggleFavorite(note.id, !note.isFavorite) }
                        )
                    }
                }
            }
        }

        FloatingActionButton(
            onClick = { onNewNote(selectedFolderId) },
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(20.dp)
                .testTag("fab_new_note")
        ) {
            Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.cd_new_note))
        }
    }

    if (showNewFolderDialog) {
        AlertDialog(
            onDismissRequest = {
                newFolderName = ""
                showNewFolderDialog = false
            },
            title = {
                Text(
                    if (newFolderParent.isNullOrBlank()) stringResource(R.string.new_folder_title)
                    else stringResource(R.string.new_subfolder_title, newFolderParent!!)
                )
            },
            text = {
                OutlinedTextField(
                    value = newFolderName,
                    onValueChange = { newFolderName = it },
                    label = { Text(stringResource(R.string.folder_name_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    enabled = newFolderName.isNotBlank(),
                    onClick = {
                        onCreateFolder(newFolderName.trim(), newFolderParent)
                        newFolderName = ""
                        showNewFolderDialog = false
                    }
                ) {
                    Text(stringResource(R.string.create))
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    newFolderName = ""
                    showNewFolderDialog = false
                }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }

    renameTarget?.let { (folderId, _) ->
        AlertDialog(
            onDismissRequest = {
                renameTarget = null
                renameInput = ""
            },
            title = { Text(stringResource(R.string.rename_folder_title)) },
            text = {
                OutlinedTextField(
                    value = renameInput,
                    onValueChange = { renameInput = it },
                    label = { Text(stringResource(R.string.folder_name_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    enabled = renameInput.isNotBlank(),
                    onClick = {
                        onRenameFolder(folderId, renameInput.trim())
                        renameTarget = null
                        renameInput = ""
                    }
                ) { Text(stringResource(R.string.rename)) }
            },
            dismissButton = {
                TextButton(onClick = {
                    renameTarget = null
                    renameInput = ""
                }) { Text(stringResource(R.string.cancel)) }
            }
        )
    }

    deleteTarget?.let { (folderId, folderName) ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("${stringResource(R.string.delete_folder_title)} ($folderName)") },
            text = { Text(stringResource(R.string.delete_folder_body)) },
            confirmButton = {
                Button(
                    onClick = {
                        if (selectedFolderId == folderId) selectedFolderId = null
                        onDeleteFolder(folderId)
                        deleteTarget = null
                    },
                    colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error
                    )
                ) { Text(stringResource(R.string.delete)) }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text(stringResource(R.string.cancel)) }
            }
        )
    }
}

@Composable
private fun FolderTreeSection(
    row: FlatTreeRow,
    isExpanded: Boolean,
    onToggleExpand: () -> Unit,
    onAddSubfolder: () -> Unit,
    onRenameFolder: (() -> Unit)?,
    onDeleteFolder: (() -> Unit)?,
    onNewNoteInFolder: () -> Unit,
    onOpenNote: (Long) -> Unit,
    onToggleFavorite: (Long, Boolean) -> Unit
) {
    var showMoreMenu by remember { mutableStateOf(false) }
    val indentDp = (row.depth * 16).dp
    Column(modifier = Modifier.fillMaxWidth().padding(start = indentDp)) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .clickable(onClick = onToggleExpand)
                .testTag("folder_row_${row.fullPath}"),
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Row(
                modifier = Modifier.padding(start = 6.dp, end = 2.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (row.depth > 0) {
                    Box(
                        modifier = Modifier
                            .width(2.dp)
                            .height(22.dp)
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.4f))
                    )
                    Spacer(Modifier.width(6.dp))
                }
                Icon(
                    imageVector = if (isExpanded) Icons.Filled.KeyboardArrowDown else Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.width(4.dp))
                Icon(
                    imageVector = if (isExpanded) Icons.Filled.FolderOpen else Icons.Filled.Folder,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                    tint = MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = row.displayName,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                SourceTypeTag(row.totalCount.toString())
                IconButton(
                    onClick = onAddSubfolder,
                    modifier = Modifier.testTag("add_subfolder_${row.fullPath}")
                ) {
                    Icon(
                        Icons.Filled.CreateNewFolder,
                        contentDescription = stringResource(R.string.new_folder_title),
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = onNewNoteInFolder,
                    modifier = Modifier.testTag("add_note_in_${row.fullPath}")
                ) {
                    Icon(
                        Icons.Filled.Add,
                        contentDescription = stringResource(R.string.cd_new_note),
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
                Box {
                    IconButton(
                        onClick = { showMoreMenu = true },
                        modifier = Modifier.testTag("folder_menu_${row.fullPath}")
                    ) {
                        Icon(
                            Icons.Filled.MoreVert,
                            contentDescription = row.displayName,
                            modifier = Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    DropdownMenu(
                        expanded = showMoreMenu,
                        onDismissRequest = { showMoreMenu = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.new_subfolder_title, row.displayName)) },
                            leadingIcon = { Icon(Icons.Filled.CreateNewFolder, contentDescription = null) },
                            onClick = {
                                showMoreMenu = false
                                onAddSubfolder()
                            }
                        )
                        onRenameFolder?.let { renameAction ->
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.rename)) },
                                leadingIcon = { Icon(Icons.Filled.Edit, contentDescription = null) },
                                onClick = {
                                    showMoreMenu = false
                                    renameAction()
                                }
                            )
                        }
                        onDeleteFolder?.let { deleteAction ->
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error) },
                                leadingIcon = { Icon(Icons.Filled.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                                onClick = {
                                    showMoreMenu = false
                                    deleteAction()
                                }
                            )
                        }
                    }
                }
            }
        }

        AnimatedVisibility(visible = isExpanded && row.directNotes.isNotEmpty()) {
            Column(
                modifier = Modifier.padding(start = 14.dp, top = 6.dp, bottom = 2.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                row.directNotes.forEach { note ->
                    LibraryNoteCard(
                        note = note,
                        onOpen = { onOpenNote(note.id) },
                        onToggleFavorite = { onToggleFavorite(note.id, !note.isFavorite) }
                    )
                }
            }
        }
    }
}

@Composable
private fun LibraryNoteCard(
    note: NoteRecord,
    onOpen: () -> Unit,
    onToggleFavorite: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen)
            .testTag("library_note_${note.id}"),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            modifier = Modifier.padding(start = 12.dp, top = 10.dp, bottom = 10.dp, end = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (note.mediaPath.isNotBlank()) {
                VaultMediaThumbnail(
                    mediaPath = note.mediaPath,
                    contentDescription = note.title,
                    modifier = Modifier
                        .size(54.dp)
                        .clip(RoundedCornerShape(10.dp))
                )
                Spacer(Modifier.width(12.dp))
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val typeIcon = when (note.sourceType) {
                        SourceType.PDF -> Icons.Filled.PictureAsPdf
                        SourceType.IMAGE -> Icons.Filled.Image
                        else -> Icons.Filled.Description
                    }
                    val iconTint = when (note.sourceType) {
                        SourceType.PDF -> MaterialTheme.colorScheme.error
                        SourceType.IMAGE -> MaterialTheme.colorScheme.secondary
                        else -> MaterialTheme.colorScheme.primary
                    }
                    Icon(typeIcon, contentDescription = null, modifier = Modifier.size(16.dp), tint = iconTint)
                    Text(
                        text = note.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (note.preview.isNotBlank()) {
                    Text(
                        text = note.preview,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SourceTypeTag(note.sourceType.storageValue)
                    if (note.wordCount > 0) {
                        Text(
                            text = "${note.wordCount} w",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    note.tags.take(2).forEach { tag ->
                        Text(
                            text = "#$tag",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.secondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
            IconButton(
                onClick = onToggleFavorite,
                modifier = Modifier.testTag("fav_toggle_${note.id}")
            ) {
                Icon(
                    imageVector = if (note.isFavorite) Icons.Filled.Star else Icons.Filled.StarBorder,
                    contentDescription = stringResource(R.string.filter_favorites),
                    tint = if (note.isFavorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
