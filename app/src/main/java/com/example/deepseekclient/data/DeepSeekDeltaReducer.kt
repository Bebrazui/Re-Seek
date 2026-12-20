package com.example.deepseekclient.data

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** Applies server JSON patch delta commands (SET, APPEND, BATCH) with path/operation inheritance. */
class DeepSeekDeltaReducer(initialState: JSONObject = newResponseState()) {
    private val state = JSONObject(initialState.toString())
    private var inheritedPath = ""
    private var inheritedOperation = "SET"
    private var filterLocked = false
    private var filterNotice: String? = null

    @Synchronized
    fun apply(delta: DeepSeekChatEvent.Delta): Boolean {
        val path = delta.path ?: inheritedPath
        val operation = when {
            delta.operation != null -> delta.operation
            !isAppendablePath(path) -> "SET"
            else -> inheritedOperation
        }
        inheritedPath = path
        if (delta.operation != null) inheritedOperation = delta.operation

        if (filterLocked) {
            if (isResponseContentPath(path)) {
                val incoming = extractRawIncomingText(delta.value)
                if (filterNotice == null && incoming.isNotBlank() && isCannedScopeRefusal(incoming)) {
                    filterNotice = incoming.trim()
                }
                return true
            }
            return applyCommand(state, path, operation, delta.value)
        }

        val shouldGuard = operation != "APPEND" && isGuardedResponsePath(path)
        if (!shouldGuard) {
            return applyCommand(state, path, operation, delta.value)
        }

        val prevResponseObj = state.optJSONObject("response")
        val prevFragments = prevResponseObj?.optJSONArray("fragments")
        val prevExtracted = if (prevFragments != null) extractFragments(prevFragments) else null
        val prevLen = (prevExtracted?.responseText?.length ?: 0) + (prevExtracted?.thinkingText?.length ?: 0)
        val prevBackup = if (prevResponseObj != null && prevLen >= MIN_PRESERVE_ON_REFUSAL_CHARS) {
            prevResponseObj.toString()
        } else {
            null
        }

        val applied = applyCommand(state, path, operation, delta.value)
        if (!applied || prevBackup == null) return applied

        val nextResponseObj = state.optJSONObject("response")
        val nextFragments = nextResponseObj?.optJSONArray("fragments")
        val nextExtracted = if (nextFragments != null) extractFragments(nextFragments) else ExtractedFragments("", "", "")
        val nextText = nextExtracted.responseText
        val nextLen = nextText.length + nextExtracted.thinkingText.length
        val nextStatus = nextResponseObj?.optString("status").orEmpty()
        val wipedToEmpty = prevLen >= MIN_PRESERVE_ON_WIPE_CHARS && nextLen == 0
        val replacedWithRefusal = isCannedScopeRefusal(nextText) &&
            (nextExtracted.responseText != prevExtracted?.responseText)
        val contentFilterStatus = nextStatus.equals("CONTENT_FILTER", ignoreCase = true) && nextLen < prevLen

        if (wipedToEmpty || replacedWithRefusal || contentFilterStatus) {
            state.put("response", JSONObject(prevBackup))
            filterLocked = true
            filterNotice = nextText.trim().takeIf { it.isNotBlank() && isCannedScopeRefusal(it) }
            runCatching {
                android.util.Log.w(
                    "DeepSeekDelta",
                    "filterLocked path=$path op=$operation prevLen=$prevLen nextLen=$nextLen status=$nextStatus"
                )
            }
        } else if (nextLen + 20 <= prevLen && isResponseContentPath(path)) {
            runCatching {
                android.util.Log.w(
                    "DeepSeekDelta",
                    "content shrunk path=$path op=$operation rawOp=${delta.operation ?: "null"} prevLen=$prevLen nextLen=$nextLen"
                )
            }
        }
        return applied
    }

    @Synchronized
    fun snapshot(): DeepSeekChatSnapshot {
        val response = state.optJSONObject("response")
        val fragments = response?.optJSONArray("fragments") ?: JSONArray()
        val extracted = extractFragments(fragments)
        val status = response?.optString("status")
            ?.takeIf { it.isNotBlank() && it != "null" }
        val stats = UsageBreakdownParser.extract(state, response)
        return DeepSeekChatSnapshot(
            responseText = extracted.responseText,
            thinkingText = extracted.thinkingText,
            searchSummary = extracted.searchSummary,
            fragmentCount = fragments.length(),
            rawState = state,
            responseStatus = status,
            tokenStats = stats,
            blocks = extracted.blocks,
            citations = extracted.citations,
            replacedByFilter = filterLocked,
            filterNotice = filterNotice
        )
    }

    private fun isGuardedResponsePath(path: String): Boolean =
        path.isEmpty() ||
            path == "response" ||
            path.startsWith("response/fragments") ||
            path == "response/status"

    private fun isResponseContentPath(path: String): Boolean =
        path.isEmpty() || path == "response" || path.startsWith("response/fragments")

    // Matches APK j9d.s / aad.H: omitted `o` inherits APPEND on appendable paths instead of resetting to SET.
    private fun isAppendablePath(path: String): Boolean =
        path == "response/fragments" ||
            path == "fragments" ||
            path.endsWith("/content") ||
            path.endsWith("/extra_search_providers") ||
            path.endsWith("/tips")

    private fun extractRawIncomingText(value: Any): String = when (value) {
        is String -> value
        is JSONObject -> value.optString("content")
        is JSONArray -> buildString {
            for (i in 0 until value.length()) {
                val item = value.optJSONObject(i) ?: continue
                append(item.optString("content"))
            }
        }
        else -> ""
    }

    companion object {
        private const val MIN_PRESERVE_ON_REFUSAL_CHARS = 10
        private const val MIN_PRESERVE_ON_WIPE_CHARS = 20
        private val CANNED_REFUSAL_SNIPPETS = listOf(
            "beyond my current scope",
            "let's talk about something else",
            "that's beyond my current scope",
            "cannot discuss this topic",
            "这个问题我暂时无法回答",
            "超出我当前的能力范围",
            "我们聊点别的吧"
        )

        fun isCannedScopeRefusal(text: String): Boolean {
            val cleaned = text.trim().lowercase()
            if (cleaned.isEmpty() || cleaned.length > 260) return false
            return CANNED_REFUSAL_SNIPPETS.any { cleaned.contains(it) }
        }

        fun newResponseState(): JSONObject = JSONObject().put("response", JSONObject().put("fragments", JSONArray()))

        internal data class ExtractedFragments(
            val responseText: String,
            val thinkingText: String,
            val searchSummary: String,
            val blocks: List<ChatStreamBlock> = emptyList(),
            val citations: List<SearchCitation> = emptyList()
        )

        private class BlockBuilder(val type: ChatBlockType) {
            val text = StringBuilder()
        }

        internal fun extractFragments(fragments: JSONArray): ExtractedFragments {
            val answer = StringBuilder()
            val thinking = StringBuilder()
            val search = StringBuilder()
            val blocks = ArrayList<BlockBuilder>()
            val citations = ArrayList<SearchCitation>()
            val seenCiteKeys = HashSet<String>()

            fun pushBlock(type: ChatBlockType, chunk: String) {
                if (chunk.isEmpty()) return
                val last = blocks.lastOrNull()
                if (last != null && last.type == type) {
                    if (type == ChatBlockType.SEARCH &&
                        last.text.isNotEmpty() &&
                        last.text[last.text.length - 1] != '\n' &&
                        chunk[0] != '\n'
                    ) {
                        last.text.append('\n')
                    }
                    last.text.append(chunk)
                } else {
                    blocks += BlockBuilder(type).apply { text.append(chunk) }
                }
            }

            for (index in 0 until fragments.length()) {
                val fragment = fragments.optJSONObject(index) ?: continue
                when (fragment.optString("type")) {
                    "REQUEST" -> answer.append(fragment.optString("content"))
                    "RESPONSE", "TEMPLATE_RESPONSE" -> {
                        val content = fragment.optString("content")
                        answer.append(content)
                        pushBlock(ChatBlockType.RESPONSE, content)
                    }
                    "THINK" -> {
                        val content = fragment.optString("content")
                        thinking.append(content)
                        pushBlock(ChatBlockType.THINK, content)
                    }
                    "SEARCH", "TOOL_SEARCH" -> {
                        val single = StringBuilder()
                        appendSearchFragment(fragment, single, citations, seenCiteKeys)
                        val chunk = single.toString()
                        if (chunk.isNotEmpty()) {
                            search.append(chunk)
                            pushBlock(ChatBlockType.SEARCH, chunk)
                        }
                    }
                }
            }
            val normalizedBlocks = blocks.mapNotNull { block ->
                val text = block.text.toString().let { if (block.type == ChatBlockType.SEARCH) it.trim() else it }
                if (text.isEmpty()) null else ChatStreamBlock(type = block.type, text = text)
            }
            return ExtractedFragments(
                responseText = answer.toString(),
                thinkingText = thinking.toString(),
                searchSummary = search.toString().trim(),
                blocks = normalizedBlocks,
                citations = citations
            )
        }

        private fun appendSearchFragment(
            fragment: JSONObject,
            out: StringBuilder,
            citationsOut: MutableList<SearchCitation>,
            seenCiteKeys: MutableSet<String>
        ) {
            val queries = fragment.optJSONArray("queries")
            if (queries != null && queries.length() > 0) {
                for (i in 0 until queries.length()) {
                    val item = queries.opt(i)
                    val q = (item as? JSONObject)?.optString("query") ?: item?.toString().orEmpty()
                    if (q.isNotBlank() && q != "null") out.append("Запрос: ").append(q).append('\n')
                }
            }
            val results = fragment.optJSONArray("results")
            if (results != null && results.length() > 0) {
                for (i in 0 until results.length()) {
                    val item = results.optJSONObject(i) ?: continue
                    val title = item.optString("title").takeIf { it.isNotBlank() && it != "null" }
                    val url = item.optString("url").takeIf { it.isNotBlank() && it != "null" }
                    val siteName = item.optString("site_name").takeIf { it.isNotBlank() && it != "null" }
                        ?: url?.let { extractDomain(it) }
                        ?: ""
                    if (title != null || url != null) {
                        out.append("• ").append(title ?: url)
                        if (title != null && url != null) out.append(" — ").append(url)
                        out.append('\n')
                    }
                    if (url != null) {
                        val rawIdx = if (item.has("cite_index") && !item.isNull("cite_index")) {
                            item.optInt("cite_index", citationsOut.size + 1)
                        } else {
                            citationsOut.size + 1
                        }
                        val key = "$rawIdx|$url"
                        if (seenCiteKeys.add(key)) {
                            citationsOut.add(
                                SearchCitation(
                                    index = rawIdx,
                                    title = title ?: siteName.ifBlank { url },
                                    url = url,
                                    siteName = siteName
                                )
                            )
                        }
                    }
                }
            }
            val content = fragment.optString("content").takeIf { it.isNotBlank() && it != "null" }
            if (content != null) out.append(content).append('\n')
        }

        private fun extractDomain(url: String): String =
            url.substringAfter("://", url)
                .substringBefore('/')
                .removePrefix("www.")
                .trim()
    }

    private fun applyCommand(root: Any, rawPath: String, operation: String, value: Any): Boolean {
        val segments = rawPath.split('/').filter(String::isNotEmpty)
        if (segments.isEmpty()) {
            return when (operation) {
                "SET" -> {
                    val source = value as? JSONObject ?: return false
                    val dest = root as? JSONObject ?: return false
                    val keys = source.keys()
                    while (keys.hasNext()) {
                        val key = keys.next()
                        dest.put(key, source.get(key))
                    }
                    true
                }
                "BATCH" -> {
                    val commands = value as? JSONArray ?: return false
                    applyBatch(root, commands)
                }
                else -> false
            }
        }
        var target = root
        for (segment in segments.dropLast(1)) target = childAt(target, segment) ?: return false
        val leaf = segments.last()
        return when (operation) {
            "SET" -> setChild(target, leaf, value)
            "APPEND" -> appendChild(target, leaf, value)
            "BATCH" -> {
                val batchTarget = childAt(target, leaf) ?: return false
                val commands = value as? JSONArray ?: return false
                applyBatch(batchTarget, commands)
            }
            else -> false
        }
    }

    /** Missing p/o values inherit the previous command, exactly as the recovered dispatcher does. */
    private fun applyBatch(target: Any, commands: JSONArray): Boolean {
        var inheritedPath = ""
        var inheritedOperation = "SET"
        var allApplied = true
        for (index in 0 until commands.length()) {
            val command = commands.optJSONObject(index) ?: return false
            val hasPath = command.has("p") && !command.isNull("p")
            val hasOp = command.has("o") && !command.isNull("o")
            if (hasPath) inheritedPath = command.getString("p")
            val commandOp = when {
                hasOp -> command.getString("o").also { inheritedOperation = it }
                hasPath && !isAppendablePath(inheritedPath) -> "SET"
                else -> inheritedOperation
            }
            if (!command.has("v")) return false
            if (!applyCommand(target, inheritedPath, commandOp, command.get("v"))) allApplied = false
        }
        return allApplied
    }

    /**
     * Mirrors `f12.b` in the APK: an array segment accepts `-size..size-1`, so `-1` addresses the
     * last fragment while the server streams `response/fragments/-1/content`.
     */
    private fun childAt(parent: Any, key: String): Any? = when (parent) {
        is JSONObject -> if (parent.has(key) && !parent.isNull(key)) parent.get(key) else null
        is JSONArray -> parent.resolveIndex(key)?.let { index ->
            if (!parent.isNull(index)) parent.get(index) else null
        }
        else -> null
    }

    private fun setChild(parent: Any, key: String, value: Any): Boolean {
        return try {
            when (parent) {
                is JSONObject -> parent.put(key, value)
                is JSONArray -> {
                    val index = parent.resolveIndex(key) ?: return false
                    parent.put(index, value)
                }
                else -> return false
            }
            true
        } catch (_: JSONException) {
            false
        }
    }

    private fun JSONArray.resolveIndex(key: String): Int? {
        val index = key.toIntOrNull() ?: return null
        val resolved = if (index < 0) index + length() else index
        return resolved.takeIf { it in 0 until length() }
    }

    private fun appendChild(parent: Any, key: String, value: Any): Boolean {
        return try {
            when (val current = childAt(parent, key)) {
                is JSONArray -> {
                    if (value is JSONArray) {
                        for (index in 0 until value.length()) current.put(value.get(index))
                    } else current.put(value)
                }
                is String -> {
                    if (value !is String) return false
                    setChild(parent, key, current + value)
                }
                else -> return false
            }
            true
        } catch (_: JSONException) {
            false
        }
    }

}

data class TokenUsageStats(
    val accumulatedTokens: Long = 0L,
    val inputTokens: Long = 0L,
    val outputTokens: Long = 0L,
    val contextProgress: Float? = null
)

object UsageBreakdownParser {
    fun extract(root: JSONObject, nestedResponse: JSONObject? = null): TokenUsageStats {
        val accumulated = maxOf(
            root.optLong("accumulated_token_usage", 0L),
            nestedResponse?.optLong("accumulated_token_usage", 0L) ?: 0L
        )
        val breakdown = root.optJSONObject("usage_breakdown")
            ?: nestedResponse?.optJSONObject("usage_breakdown")
            ?: return TokenUsageStats(accumulatedTokens = accumulated)

        var input = 0L
        var output = 0L
        val sections = breakdown.optJSONArray("sections")
        if (sections != null) {
            for (s in 0 until sections.length()) {
                val items = sections.optJSONObject(s)?.optJSONArray("items") ?: continue
                for (i in 0 until items.length()) {
                    val item = items.optJSONObject(i) ?: continue
                    val title = item.optString("title")
                    val rawQty = (item.opt("quantity") ?: item.opt("value"))?.toString().orEmpty()
                    val qty = parseDigits(rawQty)
                    when {
                        title.equals("Input", ignoreCase = true) -> input = qty
                        title.equals("Output", ignoreCase = true) -> output = qty
                    }
                }
            }
        }
        val progress = breakdown.optJSONObject("footer")
            ?.takeIf { it.has("progress") && !it.isNull("progress") }
            ?.optDouble("progress", Double.NaN)
            ?.takeIf { !it.isNaN() && it >= 0.0 }
            ?.toFloat()

        return TokenUsageStats(
            accumulatedTokens = accumulated,
            inputTokens = input,
            outputTokens = output,
            contextProgress = progress
        )
    }

    private fun parseDigits(text: String): Long {
        val digits = text.filter { it.isDigit() }
        return digits.toLongOrNull() ?: 0L
    }
}

enum class ChatBlockType {
    THINK,
    SEARCH,
    TOOL,
    RESPONSE,
    UI
}

data class SearchCitation(
    val index: Int,
    val title: String,
    val url: String,
    val siteName: String = ""
)

data class ChatStreamBlock(
    val type: ChatBlockType,
    val text: String,
    val toolEvent: AgentToolEvent? = null,
    val uiBlock: ChatUiBlock? = null
)

data class DeepSeekChatSnapshot(
    val responseText: String,
    val thinkingText: String,
    val fragmentCount: Int,
    val rawState: JSONObject,
    val searchSummary: String = "",
    val responseStatus: String? = null,
    val tokenStats: TokenUsageStats = TokenUsageStats(),
    val blocks: List<ChatStreamBlock> = emptyList(),
    val citations: List<SearchCitation> = emptyList(),
    val replacedByFilter: Boolean = false,
    val filterNotice: String? = null
)
