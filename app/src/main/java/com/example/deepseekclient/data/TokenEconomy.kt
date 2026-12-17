package com.example.deepseekclient.data

/** Result of shrinking text before it is sent back to the model. */
data class CompactedText(
    val text: String,
    val savedChars: Int,
    val truncated: Boolean
)

/**
 * Helpers that reduce the amount of text (and therefore tokens) sent to the model
 * without losing the important head/tail of tool output.
 */
object TokenEconomy {
    const val DEFAULT_MAX_TOOL_OUTPUT_CHARS = 16_000
    const val ECONOMY_MAX_TOOL_OUTPUT_CHARS = 3_600
    const val ECONOMY_MAX_CONNECTOR_OUTPUT_CHARS = 3_200
    const val MAX_USER_MEMORY_CHARS = 1_500
    const val MAX_WORKSPACE_INSTRUCTIONS_CHARS = 1_500
    const val MAX_PROMPT_TEXT_CHARS = 1_500
    const val DEFAULT_TOKEN_LIMIT_5H = 300_000L
    const val DEFAULT_TOKEN_LIMIT_DAILY = 1_000_000L
    const val DEFAULT_TOKEN_LIMIT_MONTHLY = 10_000_000L
    const val MIN_TOKEN_LIMIT = 1_000L
    const val MAX_TOKEN_LIMIT = 10_000_000_000L
    const val DEFAULT_TOOL_RESULT_DELAY_MS = 1_000
    const val MAX_TOOL_RESULT_DELAY_MS = 30_000

    /** Trims prompt text and softly caps its length so user fields cannot bloat every chat. */
    fun clampPromptText(raw: String, maxChars: Int): String {
        val clean = raw.trim()
        if (maxChars <= 0 || clean.length <= maxChars) return clean
        return clean.take(maxChars).trimEnd() + "…"
    }

    private val ANSI_ESCAPE_RE = Regex("\u001B\\[[0-9;?]*[ -/]*[@-~]")
    private val EXTRA_BLANK_LINES_RE = Regex("\n{3,}")

    /**
     * Strips ANSI control sequences, normalizes line endings and squeezes runs of blank lines.
     * When the text is still longer than [maxChars], keeps the beginning and the tail and
     * replaces the middle with a short marker so error messages at the end survive.
     */
    fun compactText(raw: String, maxChars: Int): CompactedText {
        val limit = maxChars.coerceAtLeast(128)
        val sanitized = sanitize(raw)
        if (sanitized.length <= limit) {
            return CompactedText(
                text = sanitized,
                savedChars = (raw.length - sanitized.length).coerceAtLeast(0),
                truncated = false
            )
        }
        val headLen = (limit * 0.62f).toInt().coerceAtLeast(1)
        val tailLen = (limit - headLen).coerceAtLeast(1)
        val head = sanitized.substring(0, headLen).trimEnd()
        val tail = sanitized.substring(sanitized.length - tailLen).trimStart()
        val omitted = (sanitized.length - head.length - tail.length).coerceAtLeast(0)
        val marker = "\n...[сокращено $omitted симв.]...\n"
        val compacted = head + marker + tail
        return CompactedText(
            text = compacted,
            savedChars = (raw.length - compacted.length).coerceAtLeast(0),
            truncated = true
        )
    }

    fun sanitize(raw: String): String {
        val noAnsi = ANSI_ESCAPE_RE.replace(raw, "")
        val normalized = noAnsi.replace("\r\n", "\n").replace('\r', '\n').trimEnd()
        return EXTRA_BLANK_LINES_RE.replace(normalized, "\n\n")
    }
}
