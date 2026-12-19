package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.FolderEntity
import com.example.data.model.SourceType
import com.example.ui.SearchUiState
import com.example.ui.components.EmptyVaultState
import com.example.ui.components.HighlightedText
import com.example.ui.components.SourceTypeTag
import com.example.ui.components.VaultMediaThumbnail

@Composable
fun SearchScreen(
    state: SearchUiState,
    folders: List<FolderEntity>,
    availableTags: List<String>,
    onQueryChange: (String) -> Unit,
    onToggleSemantic: () -> Unit,
    onFilterChange: (Long?, String?, SourceType?) -> Unit,
    onClearFilters: () -> Unit,
    onOpenNote: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val hasActiveFilters = state.query.isNotBlank() || state.selectedFolderId != null || state.selectedTag != null || state.selectedSourceType != null
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 760.dp)
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = stringResource(R.string.search_title),
                    style = MaterialTheme.typography.headlineLarge,
                    color = MaterialTheme.colorScheme.onBackground
                )

                OutlinedTextField(
                    value = state.query,
                    onValueChange = onQueryChange,
                    placeholder = { Text(stringResource(R.string.search_hint)) },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    trailingIcon = {
                        if (state.query.isNotEmpty()) {
                            IconButton(onClick = { onQueryChange("") }) {
                                Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.cancel))
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("search_query_input")
                )

                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        FilterChip(
                            selected = state.useSemantic,
                            onClick = onToggleSemantic,
                            label = {
                                Text(
                                    stringResource(
                                        if (state.useSemantic) R.string.search_semantic_toggle
                                        else R.string.search_lexical_only
                                    )
                                )
                            },
                            modifier = Modifier.testTag("search_semantic_toggle")
                        )
                    }
                    item {
                        FilterChip(
                            selected = state.selectedSourceType == SourceType.PDF,
                            onClick = {
                                onFilterChange(
                                    state.selectedFolderId,
                                    state.selectedTag,
                                    if (state.selectedSourceType == SourceType.PDF) null else SourceType.PDF
                                )
                            },
                            label = { Text("PDF") }
                        )
                    }
                    item {
                        FilterChip(
                            selected = state.selectedSourceType == SourceType.IMAGE,
                            onClick = {
                                onFilterChange(
                                    state.selectedFolderId,
                                    state.selectedTag,
                                    if (state.selectedSourceType == SourceType.IMAGE) null else SourceType.IMAGE
                                )
                            },
                            label = { Text(stringResource(R.string.filter_photos)) }
                        )
                    }
                    item {
                        FilterChip(
                            selected = state.selectedSourceType == SourceType.ARCHIVE,
                            onClick = {
                                onFilterChange(
                                    state.selectedFolderId,
                                    state.selectedTag,
                                    if (state.selectedSourceType == SourceType.ARCHIVE) null else SourceType.ARCHIVE
                                )
                            },
                            label = { Text(stringResource(R.string.action_import_archive)) }
                        )
                    }
                    items(folders, key = { it.id }) { folder ->
                        FilterChip(
                            selected = state.selectedFolderId == folder.id,
                            onClick = {
                                onFilterChange(
                                    if (state.selectedFolderId == folder.id) null else folder.id,
                                    state.selectedTag,
                                    state.selectedSourceType
                                )
                            },
                            label = { Text(folder.name) }
                        )
                    }
                    items(availableTags.take(12), key = { "tag_$it" }) { tag ->
                        FilterChip(
                            selected = state.selectedTag.equals(tag, ignoreCase = true),
                            onClick = {
                                onFilterChange(
                                    state.selectedFolderId,
                                    if (state.selectedTag.equals(tag, ignoreCase = true)) null else tag,
                                    state.selectedSourceType
                                )
                            },
                            label = { Text("#$tag") }
                        )
                    }
                }

                if (state.isSearching) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.search_results_count, state.results.size),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (hasActiveFilters) {
                            TextButton(
                                onClick = onClearFilters,
                                modifier = Modifier.testTag("search_clear_filters_button")
                            ) {
                                Text(stringResource(R.string.search_clear_filters))
                            }
                        }
                    }
                }
            }

            if (state.results.isEmpty() && !state.isSearching) {
                EmptyVaultState(
                    icon = Icons.Outlined.SearchOff,
                    title = stringResource(R.string.search_empty_title),
                    description = stringResource(R.string.search_empty_desc),
                    modifier = Modifier.weight(1f)
                )
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(state.results, key = { it.noteId }) { hit ->
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onOpenNote(hit.noteId) }
                                .testTag("search_result_${hit.noteId}"),
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (hit.mediaPath.isNotBlank()) {
                                    VaultMediaThumbnail(
                                        mediaPath = hit.mediaPath,
                                        contentDescription = hit.title,
                                        modifier = Modifier
                                            .size(50.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                    )
                                    Spacer(Modifier.size(12.dp))
                                }
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = hit.title,
                                            style = MaterialTheme.typography.titleMedium,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Spacer(Modifier.size(8.dp))
                                        SourceTypeTag(
                                            label = "${(hit.score * 100).toInt()}%",
                                            color = MaterialTheme.colorScheme.primaryContainer
                                        )
                                    }
                                    HighlightedText(
                                        text = hit.snippet,
                                        terms = hit.matchedTerms,
                                        maxLines = 3
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                        SourceTypeTag(hit.sourceType.storageValue)
                                        hit.folderName?.let { SourceTypeTag(it) }
                                        if (state.useSemantic && hit.semanticScore > 0.05f) {
                                            SourceTypeTag("sem ${(hit.semanticScore * 100).toInt()}%")
                                        }
                                        hit.tags.take(2).forEach { tag ->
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
                            }
                        }
                    }
                }
            }
        }
    }
}
