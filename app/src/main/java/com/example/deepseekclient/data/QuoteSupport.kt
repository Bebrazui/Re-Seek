package com.example.deepseekclient.data

object QuoteSupport {
    const val MAX_QUOTE_CHARS = 1200

    /** Splits a message into quotable paragraphs while keeping fenced code blocks intact. */
    fun extractSegments(rawText: String): List<String> {
        val text = rawText.replace("\r\n", "\n").trim()
        if (text.isEmpty()) return emptyList()

        val result = mutableListOf<String>()
        val lines = text.split('\n')
        val buffer = StringBuilder()
        var inFence = false

        fun flush() {
            val chunk = buffer.toString().trim()
            buffer.clear()
            if (chunk.isNotEmpty()) {
                result += chunk.take(MAX_QUOTE_CHARS)
            }
        }

        for (line in lines) {
            val trimmed = line.trimStart()
            if (trimmed.startsWith("```")) {
                if (!inFence) {
                    flush()
                    inFence = true
                    buffer.append(line)
                } else {
                    if (buffer.isNotEmpty()) buffer.append('\n')
                    buffer.append(line)
                    inFence = false
                    flush()
                }
                continue
            }
            if (!inFence && line.isBlank()) {
                flush()
            } else {
                if (buffer.isNotEmpty()) buffer.append('\n')
                buffer.append(line)
            }
        }
        flush()
        return result
    }

    /** Formats a selected quote and user follow-up as a clean markdown blockquote prompt. */
    fun formatQuotedPrompt(quote: String, userPrompt: String): String {
        val cleanQuote = quote.replace("\r\n", "\n").trim().take(MAX_QUOTE_CHARS)
        val cleanPrompt = userPrompt.trim()
        if (cleanQuote.isEmpty()) return cleanPrompt
        val quotedBlock = cleanQuote.lines().joinToString("\n") { line ->
            if (line.isBlank()) ">" else "> $line"
        }
        return if (cleanPrompt.isEmpty()) quotedBlock else "$quotedBlock\n\n$cleanPrompt"
    }
}
