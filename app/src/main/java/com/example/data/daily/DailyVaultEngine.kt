package com.example.data.daily

import com.example.data.model.FlashcardItem
import com.example.data.model.NoteRecord
import com.example.data.model.VaultTaskItem
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Pure Kotlin offline engine powering the three daily Second Brain workflows:
 * 1. Daily Note creation & structured template
 * 2. Cross-vault Markdown checklist aggregation & toggle (- [ ] <-> - [x])
 * 3. Active-recall flashcard extraction directly from user notes
 */
object DailyVaultEngine {

    private val TASK_LINE_REGEX = Regex("^(\\s*[-*]\\s+)\\[([ xX])]\\s+(.+)$")
    private val HEADING_REGEX = Regex("^#{1,3}\\s+(.+)$")
    private val DEFINITION_REGEX = Regex("^\\*\\*([^*]{2,60})\\*\\*\\s*[:\\-]\\s+(.{8,})$")

    fun todayDateKey(nowMs: Long = System.currentTimeMillis()): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(nowMs))

    fun todayDisplayDate(isDutch: Boolean, nowMs: Long = System.currentTimeMillis()): String {
        val locale = if (isDutch) Locale.forLanguageTag("nl-NL") else Locale.US
        return SimpleDateFormat("EEEE d MMMM", locale).format(Date(nowMs))
            .replaceFirstChar { if (it.isLowerCase()) it.titlecase(locale) else it.toString() }
    }

    fun dailyNoteFolderName(isDutch: Boolean): String = if (isDutch) "Dagboek" else "Daily"

    fun dailyNoteTemplate(isDutch: Boolean, nowMs: Long = System.currentTimeMillis()): String {
        val dateLabel = todayDisplayDate(isDutch, nowMs)
        return if (isDutch) {
            """
            # $dateLabel

            ## Top 3 prioriteiten
            - [ ] 
            - [ ] 
            - [ ] 

            ## Snelle gedachten & ideeën
            - 

            ## Einde van de dag
            **Wat ging goed:** 

            #dagboek #focus
            """.trimIndent()
        } else {
            """
            # $dateLabel

            ## Top 3 priorities
            - [ ] 
            - [ ] 
            - [ ] 

            ## Quick thoughts & ideas
            - 

            ## End of day reflection
            **What went well:** 

            #daily #focus
            """.trimIndent()
        }
    }

    fun extractTasks(notes: List<NoteRecord>, includeCompleted: Boolean = false): List<VaultTaskItem> {
        val tasks = mutableListOf<VaultTaskItem>()
        for (note in notes) {
            val lines = note.content.split('\n')
            lines.forEachIndexed { idx, rawLine ->
                val match = TASK_LINE_REGEX.matchEntire(rawLine) ?: return@forEachIndexed
                val checked = match.groupValues[2].equals("x", ignoreCase = true)
                val text = match.groupValues[3].trim()
                if (text.isBlank()) return@forEachIndexed
                if (!checked || includeCompleted) {
                    tasks.add(
                        VaultTaskItem(
                            noteId = note.id,
                            noteTitle = note.title,
                            lineIndex = idx,
                            text = text,
                            isCompleted = checked
                        )
                    )
                }
            }
        }
        return tasks
    }

    fun toggleTaskLine(content: String, lineIndex: Int): String? {
        val lines = content.split('\n').toMutableList()
        if (lineIndex !in lines.indices) return null
        val match = TASK_LINE_REGEX.matchEntire(lines[lineIndex]) ?: return null
        val prefix = match.groupValues[1]
        val wasDone = match.groupValues[2].equals("x", ignoreCase = true)
        val taskText = match.groupValues[3]
        lines[lineIndex] = "$prefix[${if (wasDone) " " else "x"}] $taskText"
        return lines.joinToString("\n")
    }

    fun buildFlashcards(notes: List<NoteRecord>, isDutch: Boolean, limit: Int = 16): List<FlashcardItem> {
        val cards = mutableListOf<FlashcardItem>()
        val seenIds = mutableSetOf<String>()

        fun push(card: FlashcardItem) {
            if (card.prompt.length >= 6 && card.answer.length >= 8 && seenIds.add(card.id)) {
                cards.add(card)
            }
        }

        for (note in notes) {
            if (note.content.isBlank()) continue
            val lines = note.content.lines()
            val primaryTag = note.tags.firstOrNull().orEmpty()

            // Strategy 1: Bold term definitions (**Term**: explanation)
            lines.forEachIndexed { idx, line ->
                val def = DEFINITION_REGEX.matchEntire(line.trim()) ?: return@forEachIndexed
                val term = def.groupValues[1].trim()
                val explanation = def.groupValues[2].trim()
                push(
                    FlashcardItem(
                        id = "${note.id}_def_$idx",
                        noteId = note.id,
                        noteTitle = note.title,
                        prompt = if (isDutch) "Wat betekent '$term' in \"${note.title}\"?" else "What is '$term' in \"${note.title}\"?",
                        answer = explanation,
                        tag = primaryTag
                    )
                )
            }

            // Strategy 2: Heading + first substantive block beneath it
            for (i in lines.indices) {
                val heading = HEADING_REGEX.matchEntire(lines[i].trim())?.groupValues?.get(1)?.trim() ?: continue
                if (heading.equals(note.title, ignoreCase = true)) continue
                val bodyLines = mutableListOf<String>()
                for (j in i + 1 until lines.size) {
                    val l = lines[j].trim()
                    if (l.startsWith("#")) break
                    if (l.isNotBlank() && !l.matches(Regex("^[-*]\\s+\\[\\s?].*$"))) {
                        bodyLines.add(l.removePrefix("- ").removePrefix("* "))
                    }
                    if (bodyLines.size >= 3) break
                }
                val answer = bodyLines.joinToString("\n").replace("**", "").trim()
                if (answer.length >= 16) {
                    push(
                        FlashcardItem(
                            id = "${note.id}_hd_$i",
                            noteId = note.id,
                            noteTitle = note.title,
                            prompt = if (isDutch) "Vat het onderdeel \"$heading\" samen (${note.title})" else "Summarize \"$heading\" (${note.title})",
                            answer = answer.take(280),
                            tag = primaryTag
                        )
                    )
                }
            }

            // Strategy 3: Fallback overview card per substantial note
            if (note.wordCount >= 18) {
                push(
                    FlashcardItem(
                        id = "${note.id}_sum",
                        noteId = note.id,
                        noteTitle = note.title,
                        prompt = if (isDutch) "Wat is de kern van \"${note.title}\"?" else "What is the key takeaway of \"${note.title}\"?",
                        answer = note.preview.take(220),
                        tag = primaryTag
                    )
                )
            }
        }

        return cards.take(limit)
    }

    fun pickRecallNote(notes: List<NoteRecord>, excludeNoteId: Long? = null): NoteRecord? {
        if (notes.isEmpty()) return null
        val candidates = notes.filter { it.id != excludeNoteId && (it.content.isNotBlank() || it.mediaPath.isNotBlank()) }
        val pool = candidates.ifEmpty { notes }
        // Prioritize older notes so forgotten knowledge resurfaces
        val sortedByAge = pool.sortedBy { it.updatedAt }
        return sortedByAge.firstOrNull()
    }
}
