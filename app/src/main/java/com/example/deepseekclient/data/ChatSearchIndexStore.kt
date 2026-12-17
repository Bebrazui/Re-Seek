package com.example.deepseekclient.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class IndexedMessageSnippet(
    val fromUser: Boolean,
    val text: String
)

data class ChatMessageSearchMatch(
    val sessionId: String,
    val fromUser: Boolean,
    val snippet: String,
    val matchCount: Int
)

/**
 * Компактный локальный индекс текстов сообщений для поиска упоминаний по диалогам.
 * Хранит до 80 последних реплик (по 600 симв.) на сессию, чтобы не раздувать диск.
 */
class ChatSearchIndexStore(context: Context) {
    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val lock = Any()

    @Volatile
    private var cache: MutableMap<String, List<IndexedMessageSnippet>> = loadAllFromPrefs()

    fun hasSession(sessionId: String): Boolean = cache.containsKey(sessionId)

    fun putMessages(sessionId: String, messages: List<IndexedMessageSnippet>) {
        if (sessionId.isBlank()) return
        val compacted = messages.asSequence()
            .map { msg ->
                val clean = msg.text.replace(Regex("\\s+"), " ").trim().take(MAX_MSG_CHARS)
                msg.copy(text = clean)
            }
            .filter { it.text.isNotEmpty() }
            .toList()
            .takeLast(MAX_MESSAGES_PER_SESSION)

        val arr = JSONArray()
        compacted.forEach { msg ->
            arr.put(
                JSONObject()
                    .put("u", msg.fromUser)
                    .put("t", msg.text)
            )
        }
        synchronized(lock) {
            cache[sessionId] = compacted
            prefs.edit().putString(KEY_PREFIX + sessionId, arr.toString()).apply()
        }
    }

    fun removeSession(sessionId: String) {
        if (sessionId.isBlank()) return
        synchronized(lock) {
            cache.remove(sessionId)
            prefs.edit().remove(KEY_PREFIX + sessionId).apply()
        }
    }

    fun clearAll() {
        synchronized(lock) {
            cache.clear()
            prefs.edit().clear().apply()
        }
    }

    fun search(query: String, candidateSessionIds: Collection<String>? = null): Map<String, ChatMessageSearchMatch> {
        val clean = query.trim()
        if (clean.length < 2) return emptyMap()
        val snapshot = synchronized(lock) { cache.toMap() }
        return searchInEntries(snapshot, clean, candidateSessionIds)
    }

    private fun loadAllFromPrefs(): MutableMap<String, List<IndexedMessageSnippet>> {
        val out = LinkedHashMap<String, List<IndexedMessageSnippet>>()
        prefs.all.forEach { (key, rawVal) ->
            if (!key.startsWith(KEY_PREFIX)) return@forEach
            val sessionId = key.removePrefix(KEY_PREFIX)
            val json = rawVal as? String ?: return@forEach
            val parsed = runCatching {
                val arr = JSONArray(json)
                buildList {
                    for (i in 0 until arr.length()) {
                        val item = arr.optJSONObject(i) ?: continue
                        val text = item.optString("t").trim()
                        if (text.isNotEmpty()) {
                            add(IndexedMessageSnippet(fromUser = item.optBoolean("u", false), text = text))
                        }
                    }
                }
            }.getOrNull() ?: return@forEach
            if (parsed.isNotEmpty()) out[sessionId] = parsed
        }
        return out
    }

    companion object {
        private const val PREFS_NAME = "deepseek_chat_search_index_v1"
        private const val KEY_PREFIX = "s_"
        private const val MAX_MESSAGES_PER_SESSION = 80
        private const val MAX_MSG_CHARS = 600
        private const val SNIPPET_RADIUS = 44

        fun searchInEntries(
            entries: Map<String, List<IndexedMessageSnippet>>,
            query: String,
            candidateSessionIds: Collection<String>? = null
        ): Map<String, ChatMessageSearchMatch> {
            val clean = query.trim()
            if (clean.length < 2) return emptyMap()
            val tokens = clean.split(Regex("\\s+")).filter { it.length >= 2 }
            val result = LinkedHashMap<String, ChatMessageSearchMatch>()
            val filterSet = candidateSessionIds?.toSet()

            entries.forEach { (sessionId, messages) ->
                if (filterSet != null && sessionId !in filterSet) return@forEach
                var count = 0
                var firstMatch: IndexedMessageSnippet? = null
                var firstIdx = -1

                for (msg in messages) {
                    val exactIdx = msg.text.indexOf(clean, ignoreCase = true)
                    val matchedIdx = when {
                        exactIdx >= 0 -> exactIdx
                        tokens.size > 1 && tokens.all { msg.text.contains(it, ignoreCase = true) } ->
                            msg.text.indexOf(tokens.first(), ignoreCase = true).coerceAtLeast(0)
                        else -> -1
                    }
                    if (matchedIdx >= 0) {
                        count++
                        if (firstMatch == null) {
                            firstMatch = msg
                            firstIdx = matchedIdx
                        }
                    }
                }

                if (count > 0 && firstMatch != null) {
                    result[sessionId] = ChatMessageSearchMatch(
                        sessionId = sessionId,
                        fromUser = firstMatch.fromUser,
                        snippet = extractSnippet(firstMatch.text, firstIdx),
                        matchCount = count
                    )
                }
            }
            return result
        }

        private fun extractSnippet(text: String, matchIdx: Int): String {
            if (text.length <= SNIPPET_RADIUS * 2) return text
            val start = (matchIdx - SNIPPET_RADIUS / 2).coerceAtLeast(0)
            val end = (start + SNIPPET_RADIUS * 2).coerceAtMost(text.length)
            return buildString {
                if (start > 0) append('…')
                append(text.substring(start, end).trim())
                if (end < text.length) append('…')
            }
        }
    }
}
