package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.model.GraphNode
import com.example.data.model.GraphSnapshot
import com.example.data.model.LinkOrigin
import com.example.ui.components.EmptyVaultState
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

@Composable
fun GraphScreen(
    snapshot: GraphSnapshot,
    onOpenNote: (Long) -> Unit,
    onConfirmLink: (Long) -> Unit,
    onDismissLink: (Long) -> Unit,
    onRefreshIndex: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showConfirmed by remember { mutableStateOf(true) }
    var showSuggested by remember { mutableStateOf(true) }
    var listMode by remember { mutableStateOf(false) }
    var selectedNodeId by remember { mutableStateOf<Long?>(null) }
    var scale by remember { mutableFloatStateOf(1f) }
    var panOffset by remember { mutableStateOf(Offset.Zero) }

    val textMeasurer = rememberTextMeasurer()
    val explicitColor = MaterialTheme.colorScheme.primary
    val suggestedColor = MaterialTheme.colorScheme.secondary
    val nodeSurface = MaterialTheme.colorScheme.surfaceContainerHigh
    val nodeLabelColor = MaterialTheme.colorScheme.onSurface
    val gridColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)

    val visibleEdges = remember(snapshot.edges, showConfirmed, showSuggested) {
        snapshot.edges.filter { edge ->
            (edge.origin == LinkOrigin.EXPLICIT && showConfirmed) ||
                (edge.origin == LinkOrigin.AI_SUGGESTED && showSuggested)
        }
    }

    val selectedNode: GraphNode? = snapshot.nodes.firstOrNull { it.noteId == selectedNodeId }
    val selectedNodeEdges = remember(visibleEdges, selectedNodeId) {
        if (selectedNodeId == null) emptyList()
        else visibleEdges.filter { it.sourceId == selectedNodeId || it.targetId == selectedNodeId }
    }

    // Deterministic circular + layered layout normalized to [-1, 1] space
    val normalizedPositions = remember(snapshot.nodes) {
        val count = snapshot.nodes.size
        if (count == 0) emptyMap()
        else snapshot.nodes.mapIndexed { idx, node ->
            val angle = (2.0 * PI * idx / count) - (PI / 2.0)
            val radius = when {
                count == 1 -> 0f
                node.connectionCount >= 3 -> 0.42f
                idx % 2 == 0 -> 0.78f
                else -> 0.62f
            }
            node.noteId to Offset((cos(angle) * radius).toFloat(), (sin(angle) * radius).toFloat())
        }.toMap()
    }

    Column(modifier = modifier.fillMaxSize()) {
        // Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.graph_title),
                style = MaterialTheme.typography.headlineLarge,
                color = MaterialTheme.colorScheme.onBackground
            )
            Row {
                if (!listMode && snapshot.nodes.isNotEmpty()) {
                    IconButton(
                        onClick = {
                            scale = 1f
                            panOffset = Offset.Zero
                        },
                        modifier = Modifier.testTag("graph_reset_view_button")
                    ) {
                        Icon(
                            Icons.Filled.CenterFocusStrong,
                            contentDescription = stringResource(R.string.graph_reset_view),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                IconButton(
                    onClick = { listMode = !listMode },
                    modifier = Modifier.testTag("graph_list_toggle_button")
                ) {
                    Icon(
                        imageVector = if (listMode) Icons.Filled.Hub else Icons.AutoMirrored.Filled.ViewList,
                        contentDescription = stringResource(if (listMode) R.string.graph_map_view else R.string.graph_list_view),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = onRefreshIndex,
                    modifier = Modifier.testTag("graph_refresh_button")
                ) {
                    Icon(
                        Icons.Filled.Refresh,
                        contentDescription = stringResource(R.string.graph_refresh),
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }

        // Filters & legend
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilterChip(
                selected = showConfirmed,
                onClick = { showConfirmed = !showConfirmed },
                leadingIcon = {
                    Box(Modifier.size(10.dp).background(explicitColor, CircleShape))
                },
                label = { Text(stringResource(R.string.graph_filter_confirmed)) }
            )
            FilterChip(
                selected = showSuggested,
                onClick = { showSuggested = !showSuggested },
                leadingIcon = {
                    Box(Modifier.size(10.dp).background(suggestedColor, CircleShape))
                },
                label = { Text(stringResource(R.string.graph_filter_suggested)) }
            )
        }

        Spacer(Modifier.height(6.dp))

        if (snapshot.nodes.isEmpty()) {
            EmptyVaultState(
                icon = Icons.Filled.Hub,
                title = stringResource(R.string.graph_empty_title),
                description = stringResource(R.string.graph_empty_desc),
                actionLabel = stringResource(R.string.graph_refresh),
                onAction = onRefreshIndex,
                modifier = Modifier.weight(1f)
            )
        } else if (listMode) {
            val nodeTitles = snapshot.nodes.associateBy({ it.noteId }, { it.title })
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(snapshot.nodes, key = { it.noteId }) { node ->
                    val nodeEdges = visibleEdges.filter { it.sourceId == node.noteId || it.targetId == node.noteId }
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpenNote(node.noteId) }
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(node.title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                                Text(
                                    stringResource(R.string.graph_links_count, nodeEdges.size),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            nodeEdges.take(4).forEach { edge ->
                                val otherId = if (edge.sourceId == node.noteId) edge.targetId else edge.sourceId
                                Text(
                                    text = "→ ${nodeTitles[otherId] ?: "Note"} (${edge.reason})",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (edge.origin == LinkOrigin.EXPLICIT) explicitColor else suggestedColor
                                )
                            }
                        }
                    }
                }
            }
        } else {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceContainerLowest)
            ) {
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(snapshot.nodes) {
                            detectTransformGestures { _, pan, zoom, _ ->
                                scale = (scale * zoom).coerceIn(0.6f, 2.6f)
                                panOffset += pan
                            }
                        }
                        .pointerInput(snapshot.nodes, scale, panOffset) {
                            detectTapGestures { tap ->
                                val center = Offset(size.width / 2f, size.height / 2f)
                                val baseRadius = minOf(size.width, size.height) * 0.36f * scale
                                val hit = snapshot.nodes.firstOrNull { node ->
                                    val norm = normalizedPositions[node.noteId] ?: Offset.Zero
                                    val pos = center + panOffset + (norm * baseRadius)
                                    hypot(tap.x - pos.x, tap.y - pos.y) <= 44.dp.toPx()
                                }
                                selectedNodeId = hit?.noteId
                            }
                        }
                ) {
                    val center = Offset(size.width / 2f, size.height / 2f)
                    val baseRadius = minOf(size.width, size.height) * 0.36f * scale

                    // Subtle orbital reference rings
                    drawCircle(
                        color = gridColor,
                        radius = baseRadius * 0.45f,
                        center = center + panOffset,
                        style = Stroke(width = 1.dp.toPx())
                    )
                    drawCircle(
                        color = gridColor,
                        radius = baseRadius * 0.85f,
                        center = center + panOffset,
                        style = Stroke(width = 1.dp.toPx())
                    )

                    fun nodeScreenPos(id: Long): Offset {
                        val norm = normalizedPositions[id] ?: Offset.Zero
                        return center + panOffset + (norm * baseRadius)
                    }

                    // Draw edges
                    val dashEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 10f), 0f)
                    for (edge in visibleEdges) {
                        val from = nodeScreenPos(edge.sourceId)
                        val to = nodeScreenPos(edge.targetId)
                        val isSelectedEdge = selectedNodeId != null &&
                            (edge.sourceId == selectedNodeId || edge.targetId == selectedNodeId)
                        val alpha = when {
                            selectedNodeId == null -> 0.72f
                            isSelectedEdge -> 1f
                            else -> 0.16f
                        }
                        if (edge.origin == LinkOrigin.EXPLICIT) {
                            drawLine(
                                color = explicitColor.copy(alpha = alpha),
                                start = from,
                                end = to,
                                strokeWidth = (if (isSelectedEdge) 3.dp else 2.dp).toPx()
                            )
                        } else {
                            drawLine(
                                color = suggestedColor.copy(alpha = alpha),
                                start = from,
                                end = to,
                                strokeWidth = (if (isSelectedEdge) 2.5.dp else 1.5.dp).toPx(),
                                pathEffect = dashEffect
                            )
                        }
                    }

                    // Draw nodes & labels
                    for (node in snapshot.nodes) {
                        val pos = nodeScreenPos(node.noteId)
                        val isSelected = node.noteId == selectedNodeId
                        val radius = ((16 + (node.connectionCount * 3).coerceAtMost(14)).dp.toPx()) * scale.coerceAtMost(1.3f)
                        val accent = if (node.isFavorite) explicitColor else suggestedColor

                        drawCircle(
                            color = accent.copy(alpha = if (isSelected) 0.35f else 0.14f),
                            radius = radius + 6.dp.toPx(),
                            center = pos
                        )
                        drawCircle(color = nodeSurface, radius = radius, center = pos)
                        drawCircle(
                            color = if (isSelected) explicitColor else accent,
                            radius = radius,
                            center = pos,
                            style = Stroke(width = (if (isSelected) 3.dp else 1.8.dp).toPx())
                        )

                        val shortLabel = node.title.take(18) + if (node.title.length > 18) "…" else ""
                        val measured = textMeasurer.measure(
                            text = shortLabel,
                            style = TextStyle(
                                color = nodeLabelColor,
                                fontSize = 11.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                            )
                        )
                        drawText(
                            textLayoutResult = measured,
                            topLeft = Offset(
                                x = pos.x - measured.size.width / 2f,
                                y = pos.y + radius + 4.dp.toPx()
                            )
                        )
                    }
                }

                // Legend pill
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.9f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(12.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Box(Modifier.width(16.dp).height(2.dp).background(explicitColor))
                            Text(stringResource(R.string.graph_legend_explicit), style = MaterialTheme.typography.labelSmall)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Box(Modifier.width(16.dp).height(2.dp).background(suggestedColor))
                            Text(stringResource(R.string.graph_legend_suggested), style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }

            // Selected node details card
            selectedNode?.let { node ->
                val nodeTitles = snapshot.nodes.associateBy({ it.noteId }, { it.title })
                Surface(
                    shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .widthIn(max = 760.dp)
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    node.title,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    stringResource(R.string.graph_links_count, selectedNodeEdges.size),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Button(onClick = { onOpenNote(node.noteId) }) {
                                Icon(Icons.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.graph_open_note))
                            }
                        }

                        selectedNodeEdges.filter { it.origin == LinkOrigin.AI_SUGGESTED }.take(3).forEach { edge ->
                            val otherId = if (edge.sourceId == node.noteId) edge.targetId else edge.sourceId
                            val otherTitle = nodeTitles[otherId] ?: "Note"
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(otherTitle, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(edge.reason, style = MaterialTheme.typography.labelSmall, color = suggestedColor)
                                    }
                                    IconButton(onClick = { onConfirmLink(edge.id) }) {
                                        Icon(Icons.Filled.Check, contentDescription = stringResource(R.string.graph_confirm_link), tint = MaterialTheme.colorScheme.tertiary)
                                    }
                                    IconButton(onClick = { onDismissLink(edge.id) }) {
                                        Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.graph_dismiss_link), tint = MaterialTheme.colorScheme.onSurfaceVariant)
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
