package com.example.deepseekclient.ui

import com.example.deepseekclient.data.AgentToolEvent
import com.example.deepseekclient.data.ChatBlockType
import com.example.deepseekclient.data.ChatHistoryMessage
import com.example.deepseekclient.data.DeepSeekToolParser

private val USER_REQUEST_MARKERS = listOf(
    "\n\n[Запрос пользователя]\n",
    "\n\n[Речь пользователя]\n"
)
private val DIRECTIVE_PREFIXES = listOf(
    "[СИСТЕМНАЯ СРЕДА:",
    "[КОННЕКТОРЫ]",
    "[РАБОЧЕЕ ПРОСТРАНСТВО:",
    "[ДОЛГОВРЕМЕННАЯ ПАМЯТЬ О ПОЛЬЗОВАТЕЛЕ]",
    "[АВТОПАМЯТЬ",
    "[НАСТРОЙКИ ОТВЕТА]",
    "[ГОЛОСОВОЙ LIVE-РЕЖИМ]"
)
private const val TOOL_OUTPUT_MARKER = "[TOOL OUTPUT]\n"

/** Converts raw server chat history into clean UI messages, hiding synthetic [TOOL OUTPUT] turns. */
object ChatHistoryMapper {
    fun toUiMessages(raw: List<ChatHistoryMessage>): List<ChatMessage> {
        val result = ArrayList<ChatMessage>(raw.size)

        for (item in raw) {
            val isUser = item.role.equals("USER", ignoreCase = true)
            if (isUser) {
                val parsedOutputs = parseToolOutputReply(item.content)
                if (parsedOutputs != null) {
                    val lastIdx = result.indexOfLast { !it.fromUser }
                    if (lastIdx >= 0) {
                        val prev = result[lastIdx]
                        val updatedEvents = mergeEventsWithOutputs(prev.toolEvents, parsedOutputs)
                        result[lastIdx] = prev.copy(toolEvents = updatedEvents)
                    }
                    continue
                }

                val cleanedUserText = stripAgentDirective(item.content)
                result += ChatMessage(
                    text = cleanedUserText,
                    fromUser = true,
                    messageId = item.messageId,
                    parentId = item.parentId
                )
            } else {
                val calls = DeepSeekToolParser.extractToolCalls(
                    raw = item.content,
                    allowedTools = DeepSeekToolParser.ALLOWED_TOOLS + DeepSeekToolParser.MEMORY_TOOLS,
                    allowDottedTools = true
                )
                val placeholderEvents = calls.map { call ->
                    AgentToolEvent(
                        tool = call.tool,
                        title = describeCall(call.tool, call.args),
                        summary = "Выполнено",
                        detail = "",
                        ok = true,
                        running = false
                    )
                }
                val cleanedBlocks = item.blocks.mapNotNull { block ->
                    if (block.type == ChatBlockType.RESPONSE) {
                        val stripped = DeepSeekToolParser.stripMarkup(block.text, isStreaming = false)
                        if (stripped.isBlank()) null else block.copy(text = stripped)
                    } else {
                        block
                    }
                }
                result += ChatMessage(
                    text = DeepSeekToolParser.stripMarkup(item.content, isStreaming = false),
                    fromUser = false,
                    thinking = item.thinking,
                    searchSummary = item.searchSummary,
                    messageId = item.messageId,
                    parentId = item.parentId,
                    feedback = item.feedback,
                    status = item.status,
                    toolEvents = placeholderEvents,
                    blocks = cleanedBlocks
                )
            }
        }
        return result
    }

    private fun stripAgentDirective(content: String): String {
        val trimmed = content.trimStart()
        if (DIRECTIVE_PREFIXES.none { trimmed.startsWith(it) }) return content
        val match = USER_REQUEST_MARKERS
            .mapNotNull { marker ->
                val idx = trimmed.indexOf(marker)
                if (idx >= 0) idx to marker.length else null
            }
            .minByOrNull { it.first }
        return if (match != null) trimmed.substring(match.first + match.second) else content
    }

    private data class ParsedToolOutput(
        val tool: String,
        val status: String,
        val detail: String
    )

    private fun parseToolOutputReply(content: String): List<ParsedToolOutput>? {
        val trimmed = content.trimStart()
        val body = when {
            trimmed.startsWith(TOOL_OUTPUT_MARKER) -> trimmed.removePrefix(TOOL_OUTPUT_MARKER)
            trimmed.startsWith("[шаг ") && trimmed.contains("\n$TOOL_OUTPUT_MARKER") -> {
                val idx = trimmed.indexOf("\n$TOOL_OUTPUT_MARKER")
                trimmed.substring(idx + 1 + TOOL_OUTPUT_MARKER.length)
            }
            else -> return null
        }

        val sections = Regex("(?=^TOOL=\\S+\\s+STATUS=\\S+)", RegexOption.MULTILINE)
            .split(body)
            .map { it.trim() }
            .filter { it.startsWith("TOOL=") }

        if (sections.isEmpty()) {
            return listOf(ParsedToolOutput(tool = "shell", status = "OK", detail = body.trim()))
        }

        return sections.map { block ->
            val firstLineEnd = block.indexOf('\n')
            val header = if (firstLineEnd >= 0) block.substring(0, firstLineEnd) else block
            val detail = if (firstLineEnd >= 0) block.substring(firstLineEnd + 1).trim() else ""
            val tool = Regex("TOOL=(\\S+)").find(header)?.groupValues?.get(1) ?: "shell"
            val status = Regex("STATUS=(\\S+)").find(header)?.groupValues?.get(1) ?: "OK"
            ParsedToolOutput(tool = tool, status = status, detail = detail)
        }
    }

    private fun mergeEventsWithOutputs(
        existing: List<AgentToolEvent>,
        outputs: List<ParsedToolOutput>
    ): List<AgentToolEvent> {
        if (existing.isEmpty()) {
            return outputs.map { out ->
                val ok = out.status == "OK"
                AgentToolEvent(
                    tool = out.tool,
                    title = out.tool,
                    summary = statusLabel(out.status),
                    detail = out.detail,
                    ok = ok,
                    running = false
                )
            }
        }
        return existing.mapIndexed { idx, event ->
            val out = outputs.getOrNull(idx) ?: return@mapIndexed event
            val ok = out.status == "OK"
            event.copy(
                summary = statusLabel(out.status),
                detail = out.detail,
                ok = ok,
                running = false
            )
        }
    }

    private fun statusLabel(status: String): String = when {
        status == "OK" -> "Готово"
        status == "DENIED" -> "Отклонено"
        status.startsWith("EXIT_") -> "Код ${status.removePrefix("EXIT_")}"
        else -> status
    }

    private fun describeCall(tool: String, args: org.json.JSONObject): String = when (tool.lowercase()) {
        "shell" -> args.optString("command").ifBlank { "shell" }.take(72)
        "read" -> "Чтение: ${args.optString("path").ifBlank { "?" }}"
        "write" -> "Запись: ${args.optString("path").ifBlank { "?" }}"
        "edit" -> "Правка: ${args.optString("path").ifBlank { "?" }}"
        else -> tool
    }
}
