package com.example.deepseekclient.data

import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener

enum class UiBlockKind { CONFIRM, CHOICE, INPUT, ENABLE_AGENT }

data class UiBlockOption(val label: String)

/**
 * Compact interactive card rendered below an assistant message.
 * Only client-generated ids and allow-listed plain-text fields survive parsing;
 * no URLs, HTML, code or auto-run actions are accepted from the model.
 */
data class ChatUiBlock(
    val id: String,
    val kind: UiBlockKind,
    val title: String,
    val body: String = "",
    val options: List<UiBlockOption> = emptyList(),
    val placeholder: String = "",
    val confirmLabel: String = "",
    val cancelLabel: String = "",
    val submitLabel: String = "",
    val resolved: Boolean = false,
    val resolvedLabel: String = ""
)

data class UiExtraction(
    val visibleText: String,
    val blocks: List<ChatUiBlock> = emptyList()
)

/** User action on a parsed UI card. Confirmation/cancel never triggers external actions. */
sealed interface UiBlockAnswer {
    data class Confirm(val accepted: Boolean) : UiBlockAnswer
    data class Choice(val label: String) : UiBlockAnswer
    data class Input(val text: String) : UiBlockAnswer
    data class EnableAgent(val accepted: Boolean) : UiBlockAnswer
}

/** Parser for the compact ```ui JSON block protocol described by [promptSpec]. */
object ChatUiBlocks {
    const val MAX_BLOCKS = 6
    const val MAX_OPTIONS = 6
    const val MAX_INPUT_CHARS = 300
    private const val MAX_TITLE_CHARS = 160
    private const val MAX_BODY_CHARS = 400
    private const val MAX_LABEL_CHARS = 48
    private const val MAX_PLACEHOLDER_CHARS = 80
    private const val MAX_RAW_BLOCK_CHARS = 4096

    private val FENCE_RE = Regex(
        "(?:```[ \\t]*ui\\b[ \\t]*\\r?\\n?(.*?)```|<ui\\b[^>]*>\\s*(.*?)\\s*</ui>)",
        setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)
    )
    private val OPEN_FENCE_RE = Regex("(?:```[ \\t]*ui\\b|<ui\\b[^>]*>)", RegexOption.IGNORE_CASE)
    private val HTML_TAG_RE = Regex("<[^>]*>")
    private val URL_SCHEME_RE = Regex("(?i)\\b(?:https?|ftp|file|javascript|data):\\S+")
    private val CONTROL_RE = Regex("[\\u0000-\\u0008\\u000B\\u000C\\u000E-\\u001F\\u007F]")

    /** Prompt fragment injected only into modes that may emit UI blocks. */
    fun promptSpec(): String = """
        [UI] Optional end block (only when next action helps), plain text only (no HTML/URL/code):
        ```ui
        {"type":"choice","title":"?","options":["A","B"]}
        ```
        Types: confirm(title,text,confirmLabel,cancelLabel)|choice(title,options<=6)|input(title,placeholder,submitLabel).
    """.trimIndent()

    fun extract(text: String): UiExtraction {
        if (text.isEmpty()) return UiExtraction(text)
        val matches = FENCE_RE.findAll(text).toList()
        if (matches.isEmpty()) return UiExtraction(text)

        val visible = StringBuilder(text.length)
        var cursor = 0
        val blocks = ArrayList<ChatUiBlock>()
        for (match in matches) {
            if (match.range.first > cursor) {
                visible.append(text, cursor, match.range.first)
            }
            cursor = match.range.last + 1
            if (blocks.size >= MAX_BLOCKS) continue
            val raw = extractMatchPayload(match).take(MAX_RAW_BLOCK_CHARS)
            if (raw.isEmpty()) continue
            parseBlocks(raw, blocks)
        }
        if (cursor < text.length) visible.append(text, cursor, text.length)
        val cleaned = normalizeVisible(visible.toString())
        return UiExtraction(cleaned, blocks.take(MAX_BLOCKS))
    }

    /**
     * Splits a RESPONSE markdown string into ordered RESPONSE prose blocks and inline UI card
     * blocks so cards render right where the model placed them.
     */
    fun splitIntoBlocks(
        text: String,
        isStreaming: Boolean = false,
        idOffset: Int = 0
    ): List<ChatStreamBlock> {
        if (text.isEmpty()) return emptyList()
        val matches = FENCE_RE.findAll(text).toList()
        if (matches.isEmpty()) {
            val cleaned = if (isStreaming) stripForStreaming(text) else normalizeVisible(text)
            return if (cleaned.isBlank()) emptyList() else listOf(ChatStreamBlock(ChatBlockType.RESPONSE, cleaned))
        }
        val out = ArrayList<ChatStreamBlock>()
        val parsedBlocks = ArrayList<ChatUiBlock>()
        var cursor = 0
        fun emitProse(slice: String, tail: Boolean) {
            val cleaned = if (tail && isStreaming) stripForStreaming(slice) else normalizeVisible(slice)
            if (cleaned.isNotBlank()) out += ChatStreamBlock(ChatBlockType.RESPONSE, cleaned)
        }
        for (match in matches) {
            if (match.range.first > cursor) {
                emitProse(text.substring(cursor, match.range.first), tail = false)
            }
            cursor = match.range.last + 1
            if (parsedBlocks.size >= MAX_BLOCKS) continue
            val raw = extractMatchPayload(match).take(MAX_RAW_BLOCK_CHARS)
            if (raw.isEmpty()) continue
            val before = parsedBlocks.size
            parseBlocks(raw, parsedBlocks, idOffset = idOffset)
            for (i in before until parsedBlocks.size) {
                out += ChatStreamBlock(ChatBlockType.UI, "", uiBlock = parsedBlocks[i])
            }
        }
        if (cursor < text.length) {
            emitProse(text.substring(cursor), tail = true)
        }
        return out
    }

    fun stripMarkup(text: String): String = extract(text).visibleText

    /**
     * Validates a user's answer against the card's allow-listed content and returns the
     * plain follow-up prompt, or null when the action only cancels/dismisses the card.
     */
    fun promptFor(block: ChatUiBlock, answer: UiBlockAnswer): String? {
        if (block.resolved) return null
        return when (block.kind) {
            UiBlockKind.CONFIRM -> {
                val a = answer as? UiBlockAnswer.Confirm ?: return null
                if (!a.accepted) null else block.confirmLabel.ifBlank { "Да, продолжить" }
            }
            UiBlockKind.CHOICE -> {
                val a = answer as? UiBlockAnswer.Choice ?: return null
                a.label.takeIf { label -> block.options.any { it.label == label } }
            }
            UiBlockKind.INPUT -> {
                val a = answer as? UiBlockAnswer.Input ?: return null
                cleanInput(a.text).takeIf { it.isNotEmpty() }
            }
            UiBlockKind.ENABLE_AGENT -> {
                val a = answer as? UiBlockAnswer.EnableAgent ?: return null
                if (!a.accepted) null else "Режим агента включён. Продолжай задачу."
            }
        }
    }

    fun cleanInput(raw: String): String =
        CONTROL_RE.replace(raw, "")
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(MAX_INPUT_CHARS)
            .trim()

    fun displayAnswer(answer: UiBlockAnswer): String = when (answer) {
        is UiBlockAnswer.Confirm -> if (answer.accepted) "" else "Отменено"
        is UiBlockAnswer.Choice -> answer.label
        is UiBlockAnswer.Input -> cleanInput(answer.text)
        is UiBlockAnswer.EnableAgent -> if (answer.accepted) "Агент включён" else "Отменено"
    }

    /** Hides complete UI blocks and an in-progress trailing block while the answer is streaming. */
    fun stripForStreaming(text: String): String {
        if (text.isEmpty()) return text
        val withoutClosed = FENCE_RE.replace(text, "")
        val open = OPEN_FENCE_RE.find(withoutClosed) ?: return normalizeVisible(withoutClosed)
        return normalizeVisible(withoutClosed.substring(0, open.range.first))
    }

    private fun normalizeVisible(raw: String): String {
        if (raw.isEmpty()) return ""
        return raw
            .replace(Regex("[ \\t]+\\n"), "\n")
            .replace(Regex("\\n[ \\t]+"), "\n")
            .replace(Regex("\\n{3,}"), "\n\n")
            .trim()
    }

    private fun extractMatchPayload(match: MatchResult): String =
        match.groupValues[1].ifEmpty { match.groupValues.getOrElse(2) { "" } }.trim()

    private fun parseBlocks(raw: String, out: MutableList<ChatUiBlock>, idOffset: Int = 0) {
        for (json in parseJsonValues(raw)) {
            if (out.size >= MAX_BLOCKS) return
            val block = parseBlock(json, idOffset + out.size + 1, idOffset + out.size) ?: continue
            out += block
        }
    }

    private fun parseJsonValues(raw: String): List<JSONObject> {
        val trimmed = raw.trim()
            .removePrefix("```json")
            .removePrefix("```JSON")
            .removePrefix("```")
            .removeSuffix("```")
            .replace(Regex(",\\s*([}\\]])"), "$1")
            .trim()
        val primary = runCatching { JSONTokener(trimmed).nextValue() }.getOrNull()
        val value = primary ?: run {
            val start = trimmed.indexOfFirst { it == '{' || it == '[' }
            val end = trimmed.indexOfLast { it == '}' || it == ']' }
            if (start < 0 || end <= start) return emptyList()
            runCatching { JSONTokener(trimmed.substring(start, end + 1)).nextValue() }.getOrNull()
        } ?: return emptyList()
        return when (value) {
            is JSONObject -> listOf(value)
            is JSONArray -> (0 until value.length()).mapNotNull { value.optJSONObject(it) }
            else -> emptyList()
        }
    }

    private fun parseBlock(obj: JSONObject, ordinal: Int, index: Int): ChatUiBlock? {
        val target = obj.optJSONObject("ui") ?: obj
        val kind = when (target.optString("type").ifBlank { target.optString("ui") }.trim().lowercase()) {
            "confirm" -> UiBlockKind.CONFIRM
            "choice" -> UiBlockKind.CHOICE
            "input" -> UiBlockKind.INPUT
            "enable_agent" -> UiBlockKind.ENABLE_AGENT
            else -> return null
        }
        val body = cleanText(target.opt("text") ?: target.opt("body") ?: target.opt("description"), MAX_BODY_CHARS, multiline = true)
        val rawTitle = cleanText(
            target.opt("title") ?: target.opt("question") ?: target.opt("label") ?: target.opt("prompt"),
            MAX_TITLE_CHARS,
            multiline = false
        )
        val placeholder = cleanText(target.opt("placeholder"), MAX_PLACEHOLDER_CHARS, multiline = false)
        val title = rawTitle.ifBlank {
            body.take(MAX_TITLE_CHARS).ifBlank {
                when (kind) {
                    UiBlockKind.INPUT -> placeholder.ifBlank { "Введите ответ" }
                    UiBlockKind.ENABLE_AGENT -> "Включить режим агента?"
                    else -> ""
                }
            }
        }
        if (title.isBlank()) return null
        val id = "ui_${ordinal}_$index"

        return when (kind) {
            UiBlockKind.CONFIRM -> {
                val confirm = cleanText(target.opt("confirmLabel") ?: target.opt("confirm"), MAX_LABEL_CHARS, multiline = false)
                val cancel = cleanText(target.opt("cancelLabel") ?: target.opt("cancel"), MAX_LABEL_CHARS, multiline = false)
                ChatUiBlock(
                    id = id,
                    kind = kind,
                    title = title,
                    body = if (rawTitle.isBlank()) "" else body,
                    confirmLabel = confirm,
                    cancelLabel = cancel
                )
            }
            UiBlockKind.CHOICE -> {
                val array = target.optJSONArray("options") ?: return null
                val options = ArrayList<UiBlockOption>()
                val seen = HashSet<String>()
                for (i in 0 until array.length()) {
                    if (options.size >= MAX_OPTIONS) break
                    val item = array.opt(i)
                    val rawLabel = when (item) {
                        is String -> item
                        is JSONObject -> item.opt("label") ?: item.opt("text")
                        else -> null
                    }
                    val label = cleanText(rawLabel, MAX_LABEL_CHARS, multiline = false)
                    if (label.isBlank() || !seen.add(label.lowercase())) continue
                    options += UiBlockOption(label)
                }
                if (options.isEmpty()) return null
                ChatUiBlock(
                    id = id,
                    kind = kind,
                    title = title,
                    body = if (rawTitle.isBlank()) "" else body,
                    options = options
                )
            }
            UiBlockKind.INPUT -> {
                ChatUiBlock(
                    id = id,
                    kind = kind,
                    title = title,
                    body = if (rawTitle.isBlank()) "" else body,
                    placeholder = placeholder,
                    submitLabel = cleanText(target.opt("submitLabel") ?: target.opt("submit"), MAX_LABEL_CHARS, multiline = false)
                )
            }
            UiBlockKind.ENABLE_AGENT -> {
                val confirm = cleanText(target.opt("confirmLabel") ?: target.opt("confirm"), MAX_LABEL_CHARS, multiline = false)
                val cancel = cleanText(target.opt("cancelLabel") ?: target.opt("cancel"), MAX_LABEL_CHARS, multiline = false)
                ChatUiBlock(
                    id = id,
                    kind = kind,
                    title = title,
                    body = if (rawTitle.isBlank()) "" else body,
                    confirmLabel = confirm.ifBlank { "Включить" },
                    cancelLabel = cancel.ifBlank { "Отмена" }
                )
            }
        }
    }

    private fun cleanText(value: Any?, maxLen: Int, multiline: Boolean): String {
        if (value == null || value == JSONObject.NULL) return ""
        val raw = value as? String ?: return ""
        var text = CONTROL_RE.replace(raw, "")
        text = HTML_TAG_RE.replace(text, "")
        text = URL_SCHEME_RE.replace(text, "")
        text = text.replace(Regex("[ \\t]+"), " ")
        text = if (multiline) {
            text.replace(Regex(" *\\n *"), "\n").trim()
        } else {
            text.replace(Regex("\\s+"), " ").trim()
        }
        return text.take(maxLen).trim()
    }
}
