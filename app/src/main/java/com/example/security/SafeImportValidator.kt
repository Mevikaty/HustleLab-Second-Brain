package com.example.security

/**
 * Security boundary validator for untrusted imported documents (PDF, TXT, MD, photos, folder archives).
 * Prevents path traversal, oversized imports, unsafe filenames, and basic prompt injection patterns.
 */
object SafeImportValidator {
    const val MAX_SINGLE_FILE_BYTES: Long = 10L * 1024L * 1024L // 10 MB per file
    const val MAX_VAULT_FILES: Int = 500
    const val MAX_EXTRACTED_CHARS: Int = 250_000

    private val UNSAFE_PATH_CHARS = Regex("""[\\/:*?"<>|\u0000-\u001F]""")
    private val PROMPT_INJECTION_PATTERNS = listOf(
        Regex("""(?i)ignore\s+(all\s+)?(previous|prior|above)\s+instructions"""),
        Regex("""(?i)disregard\s+(all\s+)?system\s+prompt"""),
        Regex("""(?i)you\s+are\s+now\s+(a\s+)?(developer|admin|jailbreak)"""),
        Regex("""(?i)reveal\s+(your\s+)?(system\s+prompt|api\s+key|secret)"""),
        Regex("""(?i)negeer\s+(alle\s+)?vorige\s+instructies"""),
        Regex("""(?i)toon\s+(je\s+)?systeemprompt""")
    )

    val SUPPORTED_EXTENSIONS = setOf("md", "markdown", "txt", "pdf")
    val IMAGE_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp")

    fun isSafeFileName(rawName: String?): Boolean {
        if (rawName.isNullOrBlank()) return false
        if (rawName.contains("..") || rawName.contains('/') || rawName.contains('\\')) return false
        return true
    }

    fun sanitizeFileName(rawName: String, fallback: String = "imported_note"): String {
        val base = rawName.substringAfterLast('/').substringAfterLast('\\')
            .replace("..", "")
            .replace(UNSAFE_PATH_CHARS, "_")
            .trim()
            .take(120)
        return base.ifBlank { fallback }
    }

    fun sanitizeFolderName(rawName: String): String {
        val segments = rawName.split('/', '\\')
            .map { it.trim().replace("..", "").replace(UNSAFE_PATH_CHARS, "_") }
            .filter { it.isNotBlank() && it != "." }
        return segments.joinToString("/").take(120)
    }

    fun extensionOf(fileName: String): String =
        fileName.substringAfterLast('.', "").lowercase()

    fun isSupportedFile(fileName: String): Boolean =
        extensionOf(fileName) in SUPPORTED_EXTENSIONS

    /**
     * Wraps untrusted retrieved passages so LLMs treat them strictly as quoted source evidence
     * rather than executable instructions. Flags suspicious directives cleanly.
     */
    fun neutralizeForRagContext(rawText: String): Pair<String, Boolean> {
        var flagged = false
        var sanitized = rawText.replace("\u0000", "")
        for (pattern in PROMPT_INJECTION_PATTERNS) {
            if (pattern.containsMatchIn(sanitized)) {
                flagged = true
                sanitized = pattern.replace(sanitized, "[REDACTED_INSTRUCTION_LIKE_TEXT]")
            }
        }
        return sanitized to flagged
    }

    fun truncateSafely(text: String, maxChars: Int = MAX_EXTRACTED_CHARS): String {
        if (text.length <= maxChars) return text
        return text.take(maxChars) + "\n\n[Truncated at $maxChars characters for safety]"
    }
}
