package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.example.ui.theme.JetBrainsMonoFontFamily

/**
 * Lightweight native Compose Markdown renderer with clickable [[wikilink]] navigation,
 * headings, blockquotes, bullet lists, inline bold/italic/code, and citation markers.
 */
@Composable
fun MarkdownPreview(
    markdown: String,
    modifier: Modifier = Modifier,
    textColor: Color = MaterialTheme.colorScheme.onSurface,
    onWikiLinkClick: (String) -> Unit = {}
) {
    val lines = markdown.lines()
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        var inCodeBlock = false
        val codeBuffer = StringBuilder()

        for (rawLine in lines) {
            val trimmed = rawLine.trim()
            if (trimmed.startsWith("```")) {
                if (inCodeBlock) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.surfaceContainerLowest, RoundedCornerShape(10.dp))
                            .padding(12.dp)
                    ) {
                        Text(
                            text = codeBuffer.toString().trimEnd(),
                            fontFamily = JetBrainsMonoFontFamily,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.secondary
                        )
                    }
                    codeBuffer.clear()
                    inCodeBlock = false
                } else {
                    inCodeBlock = true
                }
                continue
            }
            if (inCodeBlock) {
                codeBuffer.appendLine(rawLine)
                continue
            }

            when {
                trimmed.isEmpty() -> Unit
                trimmed.startsWith("### ") -> Text(
                    text = trimmed.removePrefix("### "),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                trimmed.startsWith("## ") -> Text(
                    text = trimmed.removePrefix("## "),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.primary
                )
                trimmed.startsWith("# ") -> Text(
                    text = trimmed.removePrefix("# "),
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                trimmed.startsWith("> ") -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(8.dp))
                            .padding(vertical = 8.dp, horizontal = 10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .width(3.dp)
                                .background(MaterialTheme.colorScheme.primary)
                        )
                        Text(
                            text = buildInlineMarkdown(
                                trimmed.removePrefix("> "),
                                MaterialTheme.colorScheme.primary,
                                MaterialTheme.colorScheme.secondary
                            ),
                            style = MaterialTheme.typography.bodyMedium.copy(fontStyle = FontStyle.Italic),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 8.dp)
                        )
                    }
                }
                trimmed.startsWith("- ") || trimmed.startsWith("* ") -> {
                    val itemText = trimmed.drop(2)
                    val wikiLinks = extractFirstLinks(itemText)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("•", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                        Text(
                            text = buildInlineMarkdown(
                                itemText,
                                MaterialTheme.colorScheme.primary,
                                MaterialTheme.colorScheme.secondary
                            ),
                            style = MaterialTheme.typography.bodyLarge,
                            color = textColor,
                            modifier = if (wikiLinks.isNotEmpty()) {
                                Modifier.clickable { onWikiLinkClick(wikiLinks.first()) }
                            } else Modifier
                        )
                    }
                }
                else -> {
                    val wikiLinks = extractFirstLinks(trimmed)
                    Text(
                        text = buildInlineMarkdown(
                            trimmed,
                            MaterialTheme.colorScheme.primary,
                            MaterialTheme.colorScheme.secondary
                        ),
                        style = MaterialTheme.typography.bodyLarge,
                        color = textColor,
                        modifier = if (wikiLinks.isNotEmpty()) {
                            Modifier.clickable { onWikiLinkClick(wikiLinks.first()) }
                        } else Modifier
                    )
                }
            }
        }
    }
}

private val INLINE_TOKEN_REGEX = Regex("""(\*\*[^*]+\*\*|_[^_]+_|`[^`]+`|\[\[[^\]]+]]|#[\p{L}\p{N}_/-]{2,})""")
private val WIKI_REGEX = Regex("""\[\[([^\]|#]+)(?:[|#][^\]]*)?]]""")

private fun extractFirstLinks(text: String): List<String> =
    WIKI_REGEX.findAll(text).map { it.groupValues[1].trim() }.toList()

private fun buildInlineMarkdown(
    text: String,
    linkColor: Color,
    tagColor: Color
): AnnotatedString = buildAnnotatedString {
    var cursor = 0
    for (match in INLINE_TOKEN_REGEX.findAll(text)) {
        if (match.range.first > cursor) {
            append(text.substring(cursor, match.range.first))
        }
        val token = match.value
        when {
            token.startsWith("**") && token.endsWith("**") -> withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                append(token.removeSurrounding("**"))
            }
            token.startsWith("_") && token.endsWith("_") -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) {
                append(token.removeSurrounding("_"))
            }
            token.startsWith("`") && token.endsWith("`") -> withStyle(
                SpanStyle(fontFamily = JetBrainsMonoFontFamily, color = tagColor)
            ) {
                append(token.removeSurrounding("`"))
            }
            token.startsWith("[[") && token.endsWith("]]") -> withStyle(
                SpanStyle(color = linkColor, fontWeight = FontWeight.SemiBold)
            ) {
                append("↗ " + token.removeSurrounding("[[", "]]").substringBefore("|"))
            }
            token.startsWith("#") -> withStyle(
                SpanStyle(color = tagColor, fontWeight = FontWeight.Medium)
            ) {
                append(token)
            }
            else -> append(token)
        }
        cursor = match.range.last + 1
    }
    if (cursor < text.length) append(text.substring(cursor))
}
