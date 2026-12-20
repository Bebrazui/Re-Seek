package com.example.deepseekclient.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Local offline archive of all chats stored under `filesDir/chats`, which PRoot mounts
 * directly at `/app_files/chats/` inside Alpine so both the UI (offline) and the agent
 * can read past conversations.
 */
class LocalChatCacheStore(
    private val chatsDir: File
) {
    constructor(context: Context) : this(File(context.applicationContext.filesDir, "chats"))

    private val rawDir = File(chatsDir, "raw")
    private val sessionsFile = File(chatsDir, "sessions.json")
    private val indexFile = File(chatsDir, "index.tsv")
    private val lock = Any()

    fun saveSessions(sessions: List<ChatSession>) {
        synchronized(lock) {
            chatsDir.mkdirs()
            val merged = LinkedHashMap<String, ChatSession>()
            loadSessionsUnlocked().forEach { merged[it.id] = it }
            sessions.forEach { incoming ->
                if (incoming.id.isBlank()) return@forEach
                val prev = merged[incoming.id]
                merged[incoming.id] = if (prev != null && incoming.title.isNullOrBlank() && !prev.title.isNullOrBlank()) {
                    incoming.copy(title = prev.title)
                } else {
                    incoming
                }
            }
            val ordered = merged.values.sortedWith(
                compareByDescending<ChatSession> { it.pinned }
                    .thenByDescending { it.updatedAt ?: 0.0 }
            )
            writeSessionsUnlocked(ordered)
            rebuildIndexUnlocked(ordered)
        }
    }

    fun replaceSessions(sessions: List<ChatSession>) {
        synchronized(lock) {
            chatsDir.mkdirs()
            val ordered = sessions.filter { it.id.isNotBlank() }.sortedWith(
                compareByDescending<ChatSession> { it.pinned }
                    .thenByDescending { it.updatedAt ?: 0.0 }
            )
            writeSessionsUnlocked(ordered)
            rebuildIndexUnlocked(ordered)
        }
    }

    fun loadSessions(): List<ChatSession> = synchronized(lock) { loadSessionsUnlocked() }

    fun saveRawHistory(
        session: ChatSession,
        rawJson: String,
        markdownTurns: List<IndexedMessageSnippet>
    ) {
        val id = session.id.trim()
        if (id.isEmpty() || rawJson.isBlank()) return
        synchronized(lock) {
            chatsDir.mkdirs()
            rawDir.mkdirs()
            val safe = safeFileName(id)
            writeAtomic(File(rawDir, "$safe.json"), rawJson)
            writeAtomic(File(chatsDir, "$safe.md"), buildMarkdown(session, markdownTurns))
            val existing = loadSessionsUnlocked().toMutableList()
            val idx = existing.indexOfFirst { it.id == id }
            if (idx >= 0) {
                val prev = existing[idx]
                existing[idx] = session.copy(
                    title = session.title ?: prev.title,
                    updatedAt = session.updatedAt ?: prev.updatedAt,
                    pinned = session.pinned || prev.pinned
                )
            } else {
                existing.add(0, session)
            }
            writeSessionsUnlocked(existing)
            rebuildIndexUnlocked(existing)
        }
    }

    fun saveUiSnapshot(
        session: ChatSession,
        turns: List<IndexedMessageSnippet>
    ) {
        val id = session.id.trim()
        if (id.isEmpty() || turns.isEmpty()) return
        synchronized(lock) {
            chatsDir.mkdirs()
            rawDir.mkdirs()
            val safe = safeFileName(id)
            writeAtomic(File(chatsDir, "$safe.md"), buildMarkdown(session, turns))
            val rawFile = File(rawDir, "$safe.json")
            // Keep existing lossless server JSON intact; synthesize only for brand-new chats not yet fetched.
            if (!rawFile.isFile) {
                writeAtomic(rawFile, buildCompatibleHistoryJson(session, turns))
            }
            val existing = loadSessionsUnlocked().toMutableList()
            val idx = existing.indexOfFirst { it.id == id }
            if (idx >= 0) {
                val prev = existing[idx]
                existing[idx] = session.copy(
                    title = session.title ?: prev.title,
                    updatedAt = session.updatedAt ?: prev.updatedAt,
                    pinned = session.pinned || prev.pinned
                )
            } else {
                existing.add(0, session)
            }
            writeSessionsUnlocked(existing)
            rebuildIndexUnlocked(existing)
        }
    }

    fun loadRawHistory(sessionId: String): String? {
        val id = sessionId.trim()
        if (id.isEmpty()) return null
        synchronized(lock) {
            val file = File(rawDir, "${safeFileName(id)}.json")
            if (!file.isFile) return null
            return runCatching { file.readText(Charsets.UTF_8) }.getOrNull()?.takeIf { it.isNotBlank() }
        }
    }

    fun loadHistory(sessionId: String): ChatHistoryResult? {
        val raw = loadRawHistory(sessionId) ?: return null
        return runCatching { ChatHistoryParser.parse(raw) }.getOrNull()
    }

    fun hasFreshRaw(session: ChatSession): Boolean {
        val id = session.id.trim()
        if (id.isEmpty()) return false
        synchronized(lock) {
            val file = File(rawDir, "${safeFileName(id)}.json")
            if (!file.isFile || file.length() <= 0L) return false
            val remoteUpdated = session.updatedAt ?: return true
            val cached = runCatching {
                val root = JSONObject(file.readText(Charsets.UTF_8))
                val data = root.optJSONObject("data")?.let { it.optJSONObject("biz_data") ?: it }
                    ?: root.optJSONObject("biz_data")
                    ?: root
                val sess = data.optJSONObject("chat_session") ?: return@runCatching null
                val ts = if (sess.has("updated_at") && !sess.isNull("updated_at")) sess.optDouble("updated_at") else Double.NaN
                val msgId = if (sess.has("current_message_id") && !sess.isNull("current_message_id")) sess.optInt("current_message_id") else null
                ts to msgId
            }.getOrNull() ?: return false
            val cachedTs = cached.first
            val cachedMsgId = cached.second
            val remoteMsgId = session.currentMessageId
            if (remoteMsgId != null && cachedMsgId != null && remoteMsgId != cachedMsgId) return false
            return !cachedTs.isNaN() && cachedTs >= remoteUpdated - 0.001
        }
    }

    fun removeSession(sessionId: String) {
        val id = sessionId.trim()
        if (id.isEmpty()) return
        synchronized(lock) {
            val safe = safeFileName(id)
            runCatching { File(rawDir, "$safe.json").delete() }
            runCatching { File(chatsDir, "$safe.md").delete() }
            val updated = loadSessionsUnlocked().filterNot { it.id == id }
            writeSessionsUnlocked(updated)
            rebuildIndexUnlocked(updated)
        }
    }

    fun clearAll() {
        synchronized(lock) {
            runCatching { chatsDir.deleteRecursively() }
        }
    }

    private fun loadSessionsUnlocked(): List<ChatSession> {
        if (!sessionsFile.isFile) return emptyList()
        return runCatching {
            val arr = JSONArray(sessionsFile.readText(Charsets.UTF_8))
            buildList(arr.length()) {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    runCatching { ChatSessionParser.parseObject(obj, ttlSeconds = null) }.getOrNull()?.let(::add)
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun writeSessionsUnlocked(sessions: List<ChatSession>) {
        val arr = JSONArray()
        sessions.forEach { s ->
            arr.put(
                JSONObject()
                    .put("id", s.id)
                    .put("title", s.title ?: JSONObject.NULL)
                    .put("current_message_id", s.currentMessageId ?: JSONObject.NULL)
                    .put("model_type", s.modelType ?: JSONObject.NULL)
                    .put("pinned", s.pinned)
                    .put("updated_at", s.updatedAt ?: JSONObject.NULL)
            )
        }
        writeAtomic(sessionsFile, arr.toString())
    }

    private fun rebuildIndexUnlocked(sessions: List<ChatSession>) {
        val sb = StringBuilder()
        sb.appendLine("id\tupdated_at\tpinned\ttitle\tfile")
        sessions.forEach { s ->
            val safe = safeFileName(s.id)
            val mdFile = File(chatsDir, "$safe.md")
            if (!mdFile.isFile) return@forEach
            val cleanTitle = (s.title ?: "Без названия").replace(Regex("[\\t\\r\\n]+"), " ").trim().take(120)
            val ts = s.updatedAt?.let { "%.0f".format(java.util.Locale.ROOT, it) } ?: ""
            sb.append(s.id).append('\t')
                .append(ts).append('\t')
                .append(if (s.pinned) "1" else "0").append('\t')
                .append(cleanTitle).append('\t')
                .append(safe).append(".md\n")
        }
        writeAtomic(indexFile, sb.toString())
    }

    private fun writeAtomic(target: File, content: String) {
        target.parentFile?.mkdirs()
        val tmp = File(target.parentFile, "${target.name}.tmp")
        tmp.writeText(content, Charsets.UTF_8)
        if (!tmp.renameTo(target)) {
            target.writeText(content, Charsets.UTF_8)
            tmp.delete()
        }
    }

    companion object {
        private const val MAX_MD_CHARS = 512_000
        private val SAFE_ID_RE = Regex("[^A-Za-z0-9_-]")

        fun safeFileName(sessionId: String): String =
            SAFE_ID_RE.replace(sessionId.trim(), "_").take(96).ifEmpty { "chat" }

        fun buildMarkdown(session: ChatSession, turns: List<IndexedMessageSnippet>): String {
            val sb = StringBuilder()
            sb.append("# ").append(session.title?.takeIf { it.isNotBlank() } ?: "Без названия").append('\n')
            sb.append("id: ").append(session.id).append('\n')
            session.updatedAt?.let {
                sb.append("updated_at: ").append("%.0f".format(java.util.Locale.ROOT, it)).append('\n')
            }
            if (session.pinned) sb.append("pinned: true\n")
            sb.append('\n')
            for (turn in turns) {
                if (sb.length >= MAX_MD_CHARS) {
                    sb.append("\n...[обрезано]\n")
                    break
                }
                sb.append(if (turn.fromUser) "## User\n" else "## Assistant\n")
                sb.append(turn.text.trim()).append("\n\n")
            }
            return sb.toString().trimEnd() + "\n"
        }

        private fun buildCompatibleHistoryJson(session: ChatSession, turns: List<IndexedMessageSnippet>): String {
            val sessObj = JSONObject()
                .put("id", session.id)
                .put("title", session.title ?: JSONObject.NULL)
                .put("current_message_id", session.currentMessageId ?: turns.size)
                .put("model_type", session.modelType ?: JSONObject.NULL)
                .put("pinned", session.pinned)
                .put("updated_at", session.updatedAt ?: JSONObject.NULL)
            val msgs = JSONArray()
            turns.forEachIndexed { i, turn ->
                val msgId = i + 1
                msgs.put(
                    JSONObject()
                        .put("message_id", msgId)
                        .put("parent_id", if (i == 0) JSONObject.NULL else i)
                        .put("role", if (turn.fromUser) "USER" else "ASSISTANT")
                        .put("content", turn.text)
                        .put("status", "FINISHED")
                )
            }
            return JSONObject()
                .put("chat_session", sessObj)
                .put("chat_messages", msgs)
                .toString()
        }
    }
}
