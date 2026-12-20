package com.example.deepseekclient.ui

import com.example.deepseekclient.data.AgentToolEvent
import com.example.deepseekclient.data.ChatBlockType
import com.example.deepseekclient.data.ChatHistoryMessage
import com.example.deepseekclient.data.ChatStreamBlock
import com.example.deepseekclient.data.ChatUiBlocks
import com.example.deepseekclient.data.DeepSeekToolParser
import com.example.deepseekclient.data.ResearchPrompts
import com.example.deepseekclient.data.ResearchUserTurn

private val USER_REQUEST_MARKERS = listOf(
    "\n\n[Запрос пользователя]\n",
    "\n\n[Речь пользователя]\n"
)
private val DIRECTIVE_PREFIXES = listOf(
    "[СИСТЕМНАЯ СРЕДА:",
    "[ALPINE LINUX PROOT]",
    "[ENV]",
    "[КОННЕКТОРЫ]",
    "[CONNECTORS]",
    "[SKILLS]",
    "[SKILL INSTALL]",
    "[SKILL ",
    "[AUTOMATION]",
    "[РАБОЧЕЕ ПРОСТРАНСТВО:",
    "[WS:",
    "[ДОЛГОВРЕМЕННАЯ ПАМЯТЬ О ПОЛЬЗОВАТЕЛЕ]",
    "[USER MEM]",
    "[АВТОПАМЯТЬ",
    "[FACTS]",
    "[MEM]",
    "[НАСТРОЙКИ ОТВЕТА]",
    "[LANG]",
    "[СТИЛЬ ОТВЕТА]",
    "[STYLE]",
    "[УРОВЕНЬ РАССУЖДЕНИЯ:",
    "[ГОЛОСОВОЙ LIVE-РЕЖИМ]",
    "[RESEARCH ·",
    "[UI-БЛОКИ]",
    "[UI]"
)
private const val TOOL_OUTPUT_MARKER = "[TOOL OUTPUT]\n"

/** Converts raw server chat history into clean UI messages, hiding synthetic [TOOL OUTPUT] turns. */
object ChatHistoryMapper {
    fun toUiMessages(
        raw: List<ChatHistoryMessage>,
        iconSvgForTool: (String) -> String? = { null }
    ): List<ChatMessage> {
        val result = ArrayList<ChatMessage>(raw.size)
        var pendingToolTurnMerge = false
        var pendingResearchTurn: ResearchUserTurn? = null
        var researchBubbleIndex = -1

        for (item in raw) {
            val isUser = item.role.equals("USER", ignoreCase = true)
            if (isUser) {
                val parsedOutputs = parseToolOutputReply(item.content)
                if (parsedOutputs != null) {
                    val lastIdx = result.indexOfLast { !it.fromUser }
                    if (lastIdx >= 0) {
                        val prev = result[lastIdx]
                        val updatedEvents = mergeEventsWithOutputs(prev.toolEvents, parsedOutputs)
                        val updatedBlocks = syncToolBlocksWithEvents(prev.blocks, updatedEvents)
                        result[lastIdx] = prev.copy(
                            toolEvents = updatedEvents,
                            blocks = updatedBlocks
                        )
                        pendingToolTurnMerge = true
                    }
                    continue
                }

                val researchTurn = ResearchPrompts.classifyUserTurn(item.content)
                if (researchTurn != null) {
                    pendingResearchTurn = researchTurn
                    pendingToolTurnMerge = false
                    continue
                }

                val trimmedUser = item.content.trimStart()
                if (trimmedUser.startsWith("[СИСТЕМА] Вы не в режиме агента") ||
                    trimmedUser.startsWith("[СИСТЕМА] Ты использовал ```json")
                ) {
                    pendingToolTurnMerge = true
                    continue
                }

                pendingResearchTurn = null
                researchBubbleIndex = -1
                pendingToolTurnMerge = false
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
                    allowedTools = DeepSeekToolParser.ALLOWED_TOOLS +
                        DeepSeekToolParser.MEMORY_TOOLS +
                        DeepSeekToolParser.SKILL_TOOLS +
                        LEGACY_FILE_TOOLS,
                    allowDottedTools = true
                )
                val placeholderEvents = calls.map { call ->
                    AgentToolEvent(
                        tool = call.tool,
                        title = describeCall(call.tool, call.args),
                        summary = AppI18n.s("Выполнено", "Done"),
                        detail = "",
                        ok = true,
                        running = false,
                        iconSvg = iconSvgForTool(call.tool)
                    )
                }
                val rawCleanedText = DeepSeekToolParser.stripMarkup(item.content, isStreaming = false)
                val uiExtraction = ChatUiBlocks.extract(rawCleanedText)
                val cleanedText = uiExtraction.visibleText
                val extractedFallbackUi = uiExtraction.blocks
                val baseBlocks = if (item.blocks.isNotEmpty()) {
                    item.blocks
                } else {
                    buildList {
                        if (item.thinking.isNotBlank()) add(ChatStreamBlock(ChatBlockType.THINK, item.thinking))
                        if (item.searchSummary.isNotBlank()) add(ChatStreamBlock(ChatBlockType.SEARCH, item.searchSummary))
                        if (rawCleanedText.isNotBlank()) add(ChatStreamBlock(ChatBlockType.RESPONSE, rawCleanedText))
                    }
                }
                var uiIdOffset = 0
                val cleanedContentBlocks = baseBlocks.flatMap { block ->
                    if (block.type == ChatBlockType.RESPONSE) {
                        val toolStripped = DeepSeekToolParser.stripMarkup(block.text, isStreaming = false)
                        val split = ChatUiBlocks.splitIntoBlocks(toolStripped, isStreaming = false, idOffset = uiIdOffset)
                        uiIdOffset += split.count { it.type == ChatBlockType.UI }
                        split
                    } else {
                        listOf(block)
                    }
                }
                val inlineUiBlocks = cleanedContentBlocks.mapNotNull { it.uiBlock }
                val uiBlocks = if (inlineUiBlocks.isNotEmpty()) inlineUiBlocks else extractedFallbackUi
                val toolBlocks = placeholderEvents.map { ev ->
                    ChatStreamBlock(type = ChatBlockType.TOOL, text = "", toolEvent = ev)
                }
                val stepBlocks = cleanedContentBlocks + toolBlocks

                val researchTurn = pendingResearchTurn
                pendingResearchTurn = null
                if (researchTurn != null) {
                    when (researchTurn) {
                        ResearchUserTurn.PLAN -> Unit
                        ResearchUserTurn.ROUND -> {
                            val existingIdx = researchBubbleIndex
                            if (existingIdx in result.indices && !result[existingIdx].fromUser) {
                                val prev = result[existingIdx]
                                result[existingIdx] = prev.copy(
                                    blocks = prev.blocks + stepBlocks,
                                    messageId = item.messageId,
                                    regenerateMessageId = prev.regenerateMessageId ?: prev.messageId,
                                    status = item.status
                                )
                            } else {
                                researchBubbleIndex = result.size
                                result += ChatMessage(
                                    text = "",
                                    fromUser = false,
                                    thinking = item.thinking,
                                    searchSummary = item.searchSummary,
                                    messageId = item.messageId,
                                    parentId = item.parentId,
                                    feedback = item.feedback,
                                    status = item.status,
                                    toolEvents = placeholderEvents,
                                    blocks = stepBlocks,
                                    citations = item.citations
                                )
                            }
                        }
                        ResearchUserTurn.SYNTHESIS -> {
                            val existingIdx = researchBubbleIndex
                            if (existingIdx in result.indices && !result[existingIdx].fromUser) {
                                val prev = result[existingIdx]
                                result[existingIdx] = prev.copy(
                                    text = cleanedText,
                                    thinking = item.thinking.ifBlank { prev.thinking },
                                    messageId = item.messageId,
                                    regenerateMessageId = prev.regenerateMessageId ?: prev.messageId,
                                    feedback = item.feedback ?: prev.feedback,
                                    status = item.status,
                                    toolEvents = prev.toolEvents + placeholderEvents,
                                    blocks = prev.blocks + stepBlocks,
                                    citations = if (item.citations.isNotEmpty()) item.citations else prev.citations,
                                    uiBlocks = prev.uiBlocks + uiBlocks
                                )
                            } else {
                                result += ChatMessage(
                                    text = cleanedText,
                                    fromUser = false,
                                    thinking = item.thinking,
                                    searchSummary = item.searchSummary,
                                    messageId = item.messageId,
                                    parentId = item.parentId,
                                    feedback = item.feedback,
                                    status = item.status,
                                    toolEvents = placeholderEvents,
                                    blocks = stepBlocks,
                                    citations = item.citations,
                                    uiBlocks = uiBlocks
                                )
                            }
                            researchBubbleIndex = -1
                        }
                    }
                    pendingToolTurnMerge = false
                    continue
                }

                val prevIdx = if (pendingToolTurnMerge) result.lastIndex else -1
                pendingToolTurnMerge = false
                if (prevIdx >= 0 && !result[prevIdx].fromUser) {
                    val prev = result[prevIdx]
                    val combinedText = listOf(prev.text, cleanedText).filter { it.isNotBlank() }.joinToString("\n\n")
                    val combinedThinking = listOf(prev.thinking, item.thinking).filter { it.isNotBlank() }.joinToString("\n\n")
                    val combinedSearch = listOf(prev.searchSummary, item.searchSummary).filter { it.isNotBlank() }.joinToString("\n\n")
                    result[prevIdx] = prev.copy(
                        text = combinedText,
                        thinking = combinedThinking,
                        searchSummary = combinedSearch,
                        messageId = item.messageId,
                        regenerateMessageId = prev.regenerateMessageId ?: prev.messageId,
                        feedback = item.feedback ?: prev.feedback,
                        status = item.status,
                        toolEvents = prev.toolEvents + placeholderEvents,
                        blocks = prev.blocks + stepBlocks,
                        citations = (prev.citations + item.citations).distinctBy { "${it.index}|${it.url}" },
                        uiBlocks = prev.uiBlocks + uiBlocks
                    )
                } else {
                    result += ChatMessage(
                        text = cleanedText,
                        fromUser = false,
                        thinking = item.thinking,
                        searchSummary = item.searchSummary,
                        messageId = item.messageId,
                        parentId = item.parentId,
                        feedback = item.feedback,
                        status = item.status,
                        toolEvents = placeholderEvents,
                        blocks = stepBlocks,
                        citations = item.citations,
                        uiBlocks = uiBlocks
                    )
                }
            }
        }
        return result
    }

    private fun insertToolBlocksBeforeResponse(
        blocks: List<ChatStreamBlock>,
        toolBlocks: List<ChatStreamBlock>
    ): List<ChatStreamBlock> {
        if (toolBlocks.isEmpty()) return blocks
        val firstRespIdx = blocks.indexOfFirst { it.type == ChatBlockType.RESPONSE }
        return if (firstRespIdx < 0) {
            blocks + toolBlocks
        } else {
            blocks.subList(0, firstRespIdx) + toolBlocks + blocks.subList(firstRespIdx, blocks.size)
        }
    }

    private fun syncToolBlocksWithEvents(
        blocks: List<ChatStreamBlock>,
        updatedEvents: List<AgentToolEvent>
    ): List<ChatStreamBlock> {
        if (blocks.none { it.type == ChatBlockType.TOOL }) {
            return insertToolBlocksBeforeResponse(
                blocks,
                updatedEvents.map { ChatStreamBlock(ChatBlockType.TOOL, "", toolEvent = it) }
            )
        }
        var evCursor = 0
        return blocks.map { block ->
            if (block.type == ChatBlockType.TOOL) {
                val updated = updatedEvents.getOrNull(evCursor++)
                if (updated != null) block.copy(toolEvent = updated) else block
            } else {
                block
            }
        }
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
        if (match != null) return trimmed.substring(match.first + match.second)
        if (trimmed.startsWith("[УРОВЕНЬ РАССУЖДЕНИЯ:")) {
            val sep = trimmed.indexOf("\n\n")
            if (sep >= 0 && sep + 2 < trimmed.length) {
                return trimmed.substring(sep + 2)
            }
        }
        return content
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
        status == "OK" -> AppI18n.s("Готово", "Done")
        status == "DENIED" -> AppI18n.s("Отклонено", "Denied")
        status.startsWith("EXIT_") -> AppI18n.s("Код ", "Exit ") + status.removePrefix("EXIT_")
        else -> status
    }

    private fun describeCall(tool: String, args: org.json.JSONObject): String = when (tool.lowercase()) {
        "shell" -> args.optString("command").ifBlank { "shell" }.take(72)
        "bg" -> {
            val action = args.optString("action").trim().lowercase().ifEmpty {
                if (args.has("command") || args.has("cmd")) "start" else "list"
            }
            val cmd = args.optString("command").ifBlank { args.optString("cmd") }.trim()
            val id = args.optString("id").trim()
            when (action) {
                "start" -> "bg start: ${cmd.ifBlank { "?" }}".take(72)
                "stop", "kill" -> "bg stop: ${id.ifBlank { "?" }}"
                "status", "logs", "log" -> "bg $action: ${id.ifBlank { "?" }}"
                else -> "bg list"
            }
        }
        "analys" -> {
            val path = args.optString("path").ifBlank { args.optString("file") }.trim()
            "analys: ${path.substringAfterLast('/').ifBlank { path.ifBlank { "?" } }}"
        }
        "read" -> "${AppI18n.s("Чтение", "Read")}: ${args.optString("path").ifBlank { "?" }}"
        "write" -> "${AppI18n.s("Запись", "Write")}: ${args.optString("path").ifBlank { "?" }}"
        "edit" -> "${AppI18n.s("Правка", "Edit")}: ${args.optString("path").ifBlank { "?" }}"
        else -> tool
    }

    private val LEGACY_FILE_TOOLS = setOf("read", "write", "edit")
}
