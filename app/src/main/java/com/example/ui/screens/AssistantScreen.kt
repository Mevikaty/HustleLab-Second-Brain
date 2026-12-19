package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.AiMode
import com.example.data.model.ChatMessageRecord
import com.example.data.model.Citation
import com.example.ui.AssistantUiState
import com.example.ui.components.CitationChip
import com.example.ui.components.EmptyVaultState
import com.example.ui.components.EngineBadge
import com.example.ui.components.MarkdownPreview

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AssistantScreen(
    messages: List<ChatMessageRecord>,
    assistantState: AssistantUiState,
    aiMode: AiMode,
    cloudConsentGranted: Boolean,
    onSelectAiMode: (AiMode) -> Unit,
    onAsk: (String) -> Unit,
    onOpenCitation: (Long) -> Unit,
    onWikiLinkClick: (String) -> Unit,
    onClearChat: () -> Unit,
    modifier: Modifier = Modifier
) {
    var inputText by remember { mutableStateOf("") }
    val listState = rememberLazyListState()

    LaunchedEffect(messages.size, assistantState) {
        if (messages.isNotEmpty() || assistantState is AssistantUiState.Streaming) {
            listState.animateScrollToItem((messages.size).coerceAtLeast(0))
        }
    }

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 800.dp)
                .imePadding()
        ) {
            // Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.assistant_title),
                    style = MaterialTheme.typography.headlineLarge,
                    color = MaterialTheme.colorScheme.onBackground
                )
                if (messages.isNotEmpty()) {
                    IconButton(
                        onClick = onClearChat,
                        modifier = Modifier.testTag("clear_chat_button")
                    ) {
                        Icon(
                            Icons.Filled.DeleteSweep,
                            contentDescription = stringResource(R.string.assistant_clear),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Mode selector (Offline default, Gemini Hydrogen opt-in, Deep Thinking Carbon HIGH)
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item {
                    FilterChip(
                        selected = aiMode == AiMode.OFFLINE_LOCAL || !cloudConsentGranted,
                        onClick = { onSelectAiMode(AiMode.OFFLINE_LOCAL) },
                        leadingIcon = { Icon(Icons.Filled.CloudOff, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        label = { Text(stringResource(R.string.assistant_mode_offline)) },
                        modifier = Modifier.testTag("mode_offline_chip")
                    )
                }
                item {
                    FilterChip(
                        selected = cloudConsentGranted && aiMode == AiMode.GEMINI_STANDARD,
                        onClick = { onSelectAiMode(AiMode.GEMINI_STANDARD) },
                        leadingIcon = { Icon(Icons.Outlined.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        label = { Text(stringResource(R.string.assistant_mode_standard)) },
                        modifier = Modifier.testTag("mode_gemini_standard_chip")
                    )
                }
                item {
                    FilterChip(
                        selected = cloudConsentGranted && aiMode == AiMode.GEMINI_DEEP_THINKING,
                        onClick = { onSelectAiMode(AiMode.GEMINI_DEEP_THINKING) },
                        leadingIcon = { Icon(Icons.Filled.Psychology, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        label = { Text(stringResource(R.string.assistant_mode_deep)) },
                        modifier = Modifier.testTag("mode_gemini_deep_chip")
                    )
                }
            }

            Spacer(Modifier.height(8.dp))

            // Messages list
            if (messages.isEmpty() && assistantState is AssistantUiState.Idle) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    EmptyVaultState(
                        icon = Icons.AutoMirrored.Filled.Chat,
                        title = stringResource(R.string.assistant_empty_title),
                        description = stringResource(R.string.assistant_empty_desc)
                    )
                    Spacer(Modifier.height(12.dp))
                    val s1 = stringResource(R.string.assistant_starter_1)
                    val s2 = stringResource(R.string.assistant_starter_2)
                    val s3 = stringResource(R.string.assistant_starter_3)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(s1, s2, s3).forEachIndexed { idx, prompt ->
                            androidx.compose.material3.AssistChip(
                                onClick = { onAsk(prompt) },
                                label = { Text(prompt) },
                                modifier = Modifier.testTag("assistant_starter_$idx")
                            )
                        }
                    }
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(messages, key = { it.id }) { msg ->
                        if (msg.role == "user") {
                            UserBubble(text = msg.text)
                        } else {
                            AssistantBubble(
                                text = msg.text,
                                engineLabel = msg.engineLabel,
                                citations = msg.citations,
                                missingEvidence = msg.missingEvidence,
                                onOpenCitation = onOpenCitation,
                                onWikiLinkClick = onWikiLinkClick
                            )
                        }
                    }

                    when (assistantState) {
                        is AssistantUiState.Thinking -> item("thinking") {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                modifier = Modifier.fillMaxWidth(0.85f)
                            ) {
                                Row(
                                    modifier = Modifier.padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                    Text(
                                        stringResource(R.string.assistant_thinking),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                        is AssistantUiState.Streaming -> item("streaming") {
                            AssistantBubble(
                                text = assistantState.partialText,
                                engineLabel = assistantState.engineLabel,
                                citations = assistantState.citations,
                                missingEvidence = assistantState.citations.isEmpty(),
                                onOpenCitation = onOpenCitation,
                                onWikiLinkClick = onWikiLinkClick
                            )
                        }
                        is AssistantUiState.Error -> item("error") {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.errorContainer,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(14.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.Top
                                ) {
                                    Icon(
                                        Icons.Filled.WarningAmber,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onErrorContainer,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        assistantState.message,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onErrorContainer
                                    )
                                }
                            }
                        }
                        AssistantUiState.Idle -> Unit
                    }
                }
            }

            // Input bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = inputText,
                    onValueChange = { inputText = it },
                    placeholder = { Text(stringResource(R.string.assistant_input_hint)) },
                    shape = RoundedCornerShape(20.dp),
                    maxLines = 4,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("assistant_input")
                )
                IconButton(
                    onClick = {
                        if (inputText.isNotBlank() && assistantState !is AssistantUiState.Thinking) {
                            onAsk(inputText)
                            inputText = ""
                        }
                    },
                    enabled = inputText.isNotBlank() && assistantState !is AssistantUiState.Thinking,
                    modifier = Modifier
                        .background(
                            color = if (inputText.isNotBlank()) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh,
                            shape = RoundedCornerShape(16.dp)
                        )
                        .testTag("assistant_send_button")
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.Send,
                        contentDescription = stringResource(R.string.assistant_send),
                        tint = if (inputText.isNotBlank()) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun UserBubble(text: String) {
    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
        Surface(
            shape = RoundedCornerShape(18.dp, 18.dp, 4.dp, 18.dp),
            color = MaterialTheme.colorScheme.primaryContainer,
            modifier = Modifier.widthIn(max = 520.dp)
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AssistantBubble(
    text: String,
    engineLabel: String,
    citations: List<Citation>,
    missingEvidence: Boolean,
    onOpenCitation: (Long) -> Unit,
    onWikiLinkClick: (String) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(4.dp, 18.dp, 18.dp, 18.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                EngineBadge(
                    label = engineLabel.ifBlank { "Local Offline RAG" },
                    isDeepThinking = engineLabel.contains("Carbon", ignoreCase = true)
                )
                if (missingEvidence) {
                    Text(
                        stringResource(R.string.assistant_missing_evidence),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
            MarkdownPreview(markdown = text, onWikiLinkClick = onWikiLinkClick)
            if (citations.isNotEmpty()) {
                Text(
                    stringResource(R.string.assistant_sources_label),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    citations.forEachIndexed { idx, citation ->
                        CitationChip(
                            index = idx + 1,
                            citation = citation,
                            onClick = { onOpenCitation(citation.noteId) }
                        )
                    }
                }
            }
        }
    }
}
