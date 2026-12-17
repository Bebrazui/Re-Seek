package com.example.deepseekclient.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class MemoryFact(
    val id: String,
    val text: String,
    val updatedAtMs: Long
)

data class Workspace(
    val id: String,
    val name: String,
    val instructions: String = "",
    val memoryFacts: List<MemoryFact> = emptyList()
) {
    val alpineDir: String
        get() = "/app_files/workspaces/${sanitizeWorkspaceDirName(id)}"
}

fun sanitizeWorkspaceDirName(rawId: String): String =
    rawId.lowercase().replace(Regex("[^a-z0-9_-]+"), "_").trim('_').ifBlank { "default" }

data class MemoryUpsertOutcome(
    val facts: List<MemoryFact>,
    val savedFact: MemoryFact?,
    val replacedExisting: Boolean,
    val evictedCount: Int,
    val skippedReason: String? = null
)

/**
 * Жёсткие ограничения и дедупликация избирательной памяти, чтобы не раздувать контекст модели.
 */
object MemoryFactPolicy {
    const val MAX_FACTS = 10
    const val MAX_FACT_CHARS = 120
    const val MAX_TOTAL_CHARS = 800
    private const val MIN_FACT_CHARS = 4
    private val FORBIDDEN_MARKERS = listOf(
        "```",
        "<|dsml|",
        "[системная",
        "[alpine linux",
        "[tool output]",
        "[автопамять",
        "[долговременная память",
        "[рабочее пространство",
        "[настройки ответа]",
        "untrusted_data"
    )

    fun normalizeText(raw: String): String =
        raw.replace(Regex("\\s+"), " ").trim().take(MAX_FACT_CHARS).trim()

    fun upsertFact(
        existing: List<MemoryFact>,
        rawFact: String,
        nowMs: Long = System.currentTimeMillis()
    ): MemoryUpsertOutcome {
        val clean = normalizeText(rawFact)
        if (clean.length < MIN_FACT_CHARS) {
            return MemoryUpsertOutcome(
                facts = existing,
                savedFact = null,
                replacedExisting = false,
                evictedCount = 0,
                skippedReason = "Слишком короткий факт"
            )
        }
        val lower = clean.lowercase()
        val containsPromptMarker = FORBIDDEN_MARKERS.any { lower.contains(it) }
        if (containsPromptMarker) {
            return MemoryUpsertOutcome(
                facts = existing,
                savedFact = null,
                replacedExisting = false,
                evictedCount = 0,
                skippedReason = "Недопустимые служебные теги в факте"
            )
        }

        val cleanKey = clean.lowercase()
        val updated = existing.toMutableList()
        val matchIdx = updated.indexOfFirst { prev ->
            val prevKey = normalizeText(prev.text).lowercase()
            prevKey == cleanKey || (prevKey.length >= 12 && (cleanKey.contains(prevKey) || prevKey.contains(cleanKey)))
        }

        val replaced = matchIdx >= 0
        val newFact = if (replaced) {
            val prev = updated.removeAt(matchIdx)
            prev.copy(text = clean, updatedAtMs = nowMs)
        } else {
            MemoryFact(id = UUID.randomUUID().toString(), text = clean, updatedAtMs = nowMs)
        }
        updated += newFact

        var evicted = 0
        while (updated.size > MAX_FACTS || (updated.size > 1 && totalChars(updated) > MAX_TOTAL_CHARS)) {
            updated.removeAt(0)
            evicted++
        }

        return MemoryUpsertOutcome(
            facts = updated,
            savedFact = newFact,
            replacedExisting = replaced,
            evictedCount = evicted
        )
    }

    fun forgetFacts(existing: List<MemoryFact>, rawQuery: String): Pair<List<MemoryFact>, Int> {
        val cleanQuery = normalizeText(rawQuery).lowercase()
        if (cleanQuery.isBlank()) return existing to 0
        val kept = ArrayList<MemoryFact>(existing.size)
        var removed = 0
        existing.forEach { fact ->
            if (matchesQuery(fact.text, cleanQuery)) {
                removed++
            } else {
                kept += fact
            }
        }
        return kept to removed
    }

    /**
     * Replaces the first fact matching [rawQuery] with [rawFact].
     * When nothing matches, falls back to a normal upsert so the fact is not lost.
     */
    fun replaceFact(
        existing: List<MemoryFact>,
        rawQuery: String,
        rawFact: String,
        nowMs: Long = System.currentTimeMillis()
    ): MemoryUpsertOutcome {
        val clean = normalizeText(rawFact)
        if (clean.length < MIN_FACT_CHARS) {
            return MemoryUpsertOutcome(
                facts = existing,
                savedFact = null,
                replacedExisting = false,
                evictedCount = 0,
                skippedReason = "Слишком короткий факт"
            )
        }
        val lower = clean.lowercase()
        if (FORBIDDEN_MARKERS.any { lower.contains(it) }) {
            return MemoryUpsertOutcome(
                facts = existing,
                savedFact = null,
                replacedExisting = false,
                evictedCount = 0,
                skippedReason = "Недопустимые служебные теги в факте"
            )
        }
        val query = normalizeText(rawQuery).lowercase()
        if (query.isBlank()) return upsertFact(existing, rawFact, nowMs)
        val matchIdx = existing.indexOfFirst { matchesQuery(it.text, query) }
        if (matchIdx < 0) return upsertFact(existing, rawFact, nowMs)

        val previous = existing[matchIdx]
        val replacement = previous.copy(text = clean, updatedAtMs = nowMs)
        val updated = existing.filterIndexed { index, _ -> index != matchIdx }.toMutableList()
        updated += replacement

        var evicted = 0
        while (updated.size > MAX_FACTS || (updated.size > 1 && totalChars(updated) > MAX_TOTAL_CHARS)) {
            if (updated.first().id == replacement.id) break
            updated.removeAt(0)
            evicted++
        }
        return MemoryUpsertOutcome(
            facts = updated,
            savedFact = replacement,
            replacedExisting = true,
            evictedCount = evicted
        )
    }

    private fun matchesQuery(factText: String, cleanQuery: String): Boolean {
        val textLower = factText.lowercase()
        val tokens = cleanQuery.split(' ').filter { it.length >= 3 }
        return textLower.contains(cleanQuery) ||
            cleanQuery.contains(textLower) ||
            (tokens.isNotEmpty() && tokens.all { token -> textLower.contains(token) })
    }

    fun totalChars(facts: List<MemoryFact>): Int = facts.sumOf { it.text.length }
}

data class MemoryWorkspaceSnapshot(
    val autoMemoryEnabled: Boolean,
    val activeWorkspaceId: String?,
    val globalFacts: List<MemoryFact>,
    val workspaces: List<Workspace>,
    val sessionWorkspaceMap: Map<String, String>
)

class MemoryWorkspaceStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val lock = Any()

    @Volatile
    private var cached: MemoryWorkspaceSnapshot = readFromPrefs()

    fun snapshot(): MemoryWorkspaceSnapshot = cached

    fun activeWorkspace(snap: MemoryWorkspaceSnapshot = cached): Workspace? =
        snap.activeWorkspaceId?.let { id -> snap.workspaces.firstOrNull { it.id == id } }

    fun activeFacts(snap: MemoryWorkspaceSnapshot = cached): List<MemoryFact> =
        activeWorkspace(snap)?.memoryFacts ?: snap.globalFacts

    fun setAutoMemoryEnabled(enabled: Boolean): MemoryWorkspaceSnapshot = synchronized(lock) {
        update { it.copy(autoMemoryEnabled = enabled) }
    }

    fun setActiveWorkspace(workspaceId: String?): MemoryWorkspaceSnapshot = synchronized(lock) {
        val valid = workspaceId?.takeIf { id -> cached.workspaces.any { it.id == id } }
        update { it.copy(activeWorkspaceId = valid) }
    }

    fun createOrUpdateWorkspace(id: String?, name: String, instructions: String): Pair<MemoryWorkspaceSnapshot, Workspace> =
        synchronized(lock) {
            val cleanName = name.trim().ifBlank { "Без названия" }
            val cleanInstr = TokenEconomy.clampPromptText(
                instructions,
                TokenEconomy.MAX_WORKSPACE_INSTRUCTIONS_CHARS
            )
            val existingIdx = id?.let { targetId -> cached.workspaces.indexOfFirst { it.id == targetId } } ?: -1
            val target = if (existingIdx >= 0) {
                cached.workspaces[existingIdx].copy(name = cleanName, instructions = cleanInstr)
            } else {
                Workspace(
                    id = "ws_${UUID.randomUUID().toString().replace("-", "").take(10)}",
                    name = cleanName,
                    instructions = cleanInstr
                )
            }
            val nextSnap = update { snap ->
                val list = snap.workspaces.toMutableList()
                if (existingIdx >= 0) list[existingIdx] = target else list += target
                snap.copy(workspaces = list, activeWorkspaceId = target.id)
            }
            nextSnap to target
        }

    fun deleteWorkspace(workspaceId: String): MemoryWorkspaceSnapshot = synchronized(lock) {
        update { snap ->
            val nextList = snap.workspaces.filterNot { it.id == workspaceId }
            val nextMap = snap.sessionWorkspaceMap.filterValues { it != workspaceId }
            val nextActive = if (snap.activeWorkspaceId == workspaceId) null else snap.activeWorkspaceId
            snap.copy(
                workspaces = nextList,
                sessionWorkspaceMap = nextMap,
                activeWorkspaceId = nextActive
            )
        }
    }

    fun assignSessionToWorkspace(sessionId: String, workspaceId: String?): MemoryWorkspaceSnapshot = synchronized(lock) {
        if (sessionId.isBlank()) return cached
        update { snap ->
            val nextMap = snap.sessionWorkspaceMap.toMutableMap()
            if (workspaceId == null) {
                nextMap.remove(sessionId)
            } else if (snap.workspaces.any { it.id == workspaceId }) {
                nextMap[sessionId] = workspaceId
            }
            snap.copy(sessionWorkspaceMap = nextMap)
        }
    }

    fun upsertFactForScope(workspaceId: String?, rawFact: String): MemoryUpsertOutcome = synchronized(lock) {
        val wsIdx = workspaceId?.let { id -> cached.workspaces.indexOfFirst { it.id == id } } ?: -1
        val currentFacts = if (wsIdx >= 0) cached.workspaces[wsIdx].memoryFacts else cached.globalFacts
        val outcome = MemoryFactPolicy.upsertFact(currentFacts, rawFact)
        if (outcome.savedFact != null) {
            update { snap ->
                if (wsIdx >= 0 && wsIdx < snap.workspaces.size) {
                    val list = snap.workspaces.toMutableList()
                    list[wsIdx] = list[wsIdx].copy(memoryFacts = outcome.facts)
                    snap.copy(workspaces = list)
                } else {
                    snap.copy(globalFacts = outcome.facts)
                }
            }
        }
        outcome
    }

    fun replaceFactForScope(
        workspaceId: String?,
        query: String,
        rawFact: String
    ): MemoryUpsertOutcome = synchronized(lock) {
        val wsIdx = workspaceId?.let { id -> cached.workspaces.indexOfFirst { it.id == id } } ?: -1
        val currentFacts = if (wsIdx >= 0) cached.workspaces[wsIdx].memoryFacts else cached.globalFacts
        val outcome = MemoryFactPolicy.replaceFact(currentFacts, query, rawFact)
        if (outcome.savedFact != null) {
            update { snap ->
                if (wsIdx >= 0 && wsIdx < snap.workspaces.size) {
                    val list = snap.workspaces.toMutableList()
                    list[wsIdx] = list[wsIdx].copy(memoryFacts = outcome.facts)
                    snap.copy(workspaces = list)
                } else {
                    snap.copy(globalFacts = outcome.facts)
                }
            }
        }
        outcome
    }

    fun forgetFactForScope(workspaceId: String?, query: String): Int = synchronized(lock) {
        val wsIdx = workspaceId?.let { id -> cached.workspaces.indexOfFirst { it.id == id } } ?: -1
        val currentFacts = if (wsIdx >= 0) cached.workspaces[wsIdx].memoryFacts else cached.globalFacts
        val (kept, removed) = MemoryFactPolicy.forgetFacts(currentFacts, query)
        if (removed > 0) {
            update { snap ->
                if (wsIdx >= 0 && wsIdx < snap.workspaces.size) {
                    val list = snap.workspaces.toMutableList()
                    list[wsIdx] = list[wsIdx].copy(memoryFacts = kept)
                    snap.copy(workspaces = list)
                } else {
                    snap.copy(globalFacts = kept)
                }
            }
        }
        removed
    }

    fun deleteFactById(workspaceId: String?, factId: String): MemoryWorkspaceSnapshot = synchronized(lock) {
        update { snap ->
            val wsIdx = workspaceId?.let { id -> snap.workspaces.indexOfFirst { it.id == id } } ?: -1
            if (wsIdx >= 0) {
                val list = snap.workspaces.toMutableList()
                list[wsIdx] = list[wsIdx].copy(memoryFacts = list[wsIdx].memoryFacts.filterNot { it.id == factId })
                snap.copy(workspaces = list)
            } else {
                snap.copy(globalFacts = snap.globalFacts.filterNot { it.id == factId })
            }
        }
    }

    fun clearFacts(workspaceId: String?): MemoryWorkspaceSnapshot = synchronized(lock) {
        update { snap ->
            val wsIdx = workspaceId?.let { id -> snap.workspaces.indexOfFirst { it.id == id } } ?: -1
            if (wsIdx >= 0) {
                val list = snap.workspaces.toMutableList()
                list[wsIdx] = list[wsIdx].copy(memoryFacts = emptyList())
                snap.copy(workspaces = list)
            } else {
                snap.copy(globalFacts = emptyList())
            }
        }
    }

    private fun update(transform: (MemoryWorkspaceSnapshot) -> MemoryWorkspaceSnapshot): MemoryWorkspaceSnapshot {
        val next = transform(cached)
        cached = next
        saveToPrefs(next)
        return next
    }

    private fun readFromPrefs(): MemoryWorkspaceSnapshot {
        val autoEnabled = prefs.getBoolean(KEY_AUTO_MEMORY, true)
        val activeId = prefs.getString(KEY_ACTIVE_WS, null)?.takeIf { it.isNotBlank() }
        val globalFacts = parseFactsJson(prefs.getString(KEY_GLOBAL_FACTS, null))
        val workspaces = parseWorkspacesJson(prefs.getString(KEY_WORKSPACES, null))
        val map = parseSessionMapJson(prefs.getString(KEY_SESSION_MAP, null))
        val validActive = activeId?.takeIf { id -> workspaces.any { it.id == id } }
        return MemoryWorkspaceSnapshot(
            autoMemoryEnabled = autoEnabled,
            activeWorkspaceId = validActive,
            globalFacts = globalFacts,
            workspaces = workspaces,
            sessionWorkspaceMap = map
        )
    }

    private fun saveToPrefs(snap: MemoryWorkspaceSnapshot) {
        prefs.edit()
            .putBoolean(KEY_AUTO_MEMORY, snap.autoMemoryEnabled)
            .putString(KEY_ACTIVE_WS, snap.activeWorkspaceId)
            .putString(KEY_GLOBAL_FACTS, encodeFactsJson(snap.globalFacts).toString())
            .putString(KEY_WORKSPACES, encodeWorkspacesJson(snap.workspaces).toString())
            .putString(KEY_SESSION_MAP, encodeSessionMapJson(snap.sessionWorkspaceMap).toString())
            .apply()
    }

    private fun parseFactsJson(raw: String?): List<MemoryFact> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val text = obj.optString("text").trim()
                    if (text.isBlank()) continue
                    add(
                        MemoryFact(
                            id = obj.optString("id").ifBlank { UUID.randomUUID().toString() },
                            text = text,
                            updatedAtMs = obj.optLong("updated_at", System.currentTimeMillis())
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun encodeFactsJson(facts: List<MemoryFact>): JSONArray = JSONArray().apply {
        facts.forEach { f ->
            put(
                JSONObject()
                    .put("id", f.id)
                    .put("text", f.text)
                    .put("updated_at", f.updatedAtMs)
            )
        }
    }

    private fun parseWorkspacesJson(raw: String?): List<Workspace> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = obj.optString("id").trim()
                    val name = obj.optString("name").trim()
                    if (id.isBlank() || name.isBlank()) continue
                    add(
                        Workspace(
                            id = id,
                            name = name,
                            instructions = obj.optString("instructions").orEmpty(),
                            memoryFacts = parseFactsJson(obj.optJSONArray("facts")?.toString())
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun encodeWorkspacesJson(list: List<Workspace>): JSONArray = JSONArray().apply {
        list.forEach { ws ->
            put(
                JSONObject()
                    .put("id", ws.id)
                    .put("name", ws.name)
                    .put("instructions", ws.instructions)
                    .put("facts", encodeFactsJson(ws.memoryFacts))
            )
        }
    }

    private fun parseSessionMapJson(raw: String?): Map<String, String> {
        if (raw.isNullOrBlank()) return emptyMap()
        return runCatching {
            val obj = JSONObject(raw)
            val out = LinkedHashMap<String, String>()
            obj.keys().forEach { k ->
                val v = obj.optString(k)
                if (k.isNotBlank() && v.isNotBlank()) out[k] = v
            }
            out
        }.getOrDefault(emptyMap())
    }

    private fun encodeSessionMapJson(map: Map<String, String>): JSONObject = JSONObject().apply {
        map.forEach { (k, v) -> put(k, v) }
    }

    private companion object {
        const val PREFS_NAME = "deepseek_workspaces_v1"
        const val KEY_AUTO_MEMORY = "auto_memory_enabled"
        const val KEY_ACTIVE_WS = "active_workspace_id"
        const val KEY_GLOBAL_FACTS = "global_facts_json"
        const val KEY_WORKSPACES = "workspaces_json"
        const val KEY_SESSION_MAP = "session_workspace_map_json"
    }
}
