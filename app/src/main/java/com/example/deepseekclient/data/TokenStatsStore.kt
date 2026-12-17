package com.example.deepseekclient.data

import android.content.Context
import org.json.JSONArray
import java.time.LocalDate
import java.time.format.DateTimeFormatter

data class TokenDayStats(
    val dayKey: String,
    val inputTokens: Long = 0L,
    val outputTokens: Long = 0L,
    val requests: Int = 0,
    val savedTokens: Long = 0L
) {
    val totalTokens: Long get() = inputTokens + outputTokens
}

data class TokenStatsSnapshot(
    val totalInputTokens: Long = 0L,
    val totalOutputTokens: Long = 0L,
    val totalRequests: Int = 0,
    val agentRequests: Int = 0,
    val totalAgentInputTokens: Long = 0L,
    val totalAgentOutputTokens: Long = 0L,
    val totalToolOutputTokens: Long = 0L,
    val totalToolCalls: Int = 0,
    val savedTokens: Long = 0L,
    val last5hTokens: Long = 0L,
    val monthTokens: Long = 0L,
    val todayKey: String = "",
    val days: List<TokenDayStats> = emptyList()
) {
    val totalTokens: Long get() = totalInputTokens + totalOutputTokens
    val totalAgentTokens: Long get() = totalAgentInputTokens + totalAgentOutputTokens
    val today: TokenDayStats
        get() = days.lastOrNull { it.dayKey == todayKey } ?: TokenDayStats(todayKey)
    val todayTokens: Long get() = today.totalTokens
    val weekTokens: Long get() = days.sumOf { it.totalTokens }
    val avgTokensPerRequest: Long
        get() = if (totalRequests > 0) totalTokens / totalRequests else 0L
    val hasAnyData: Boolean
        get() = totalRequests > 0 || totalTokens > 0L || savedTokens > 0L || totalToolCalls > 0
}

/**
 * Local, private token usage ledger persisted in SharedPreferences.
 * Keeps lifetime totals, per-day buckets, rolling 5-hour events, tool usage,
 * and current-month totals for optional user budget limits.
 */
class TokenStatsStore(context: Context) {
    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val lock = Any()

    fun record(
        inputTokens: Long,
        outputTokens: Long,
        isAgent: Boolean,
        savedTokens: Long = 0L,
        nowMs: Long = System.currentTimeMillis()
    ) {
        val input = inputTokens.coerceAtLeast(0L)
        val output = outputTokens.coerceAtLeast(0L)
        val saved = savedTokens.coerceAtLeast(0L)
        if (input == 0L && output == 0L && saved == 0L) return
        synchronized(lock) {
            val dayKey = LocalDate.now().format(DAY_FORMAT)
            val editor = prefs.edit()
            editor.putLong(KEY_TOTAL_INPUT, prefs.getLong(KEY_TOTAL_INPUT, 0L) + input)
            editor.putLong(KEY_TOTAL_OUTPUT, prefs.getLong(KEY_TOTAL_OUTPUT, 0L) + output)
            editor.putInt(KEY_TOTAL_REQUESTS, prefs.getInt(KEY_TOTAL_REQUESTS, 0) + 1)
            if (isAgent) {
                editor.putInt(KEY_AGENT_REQUESTS, prefs.getInt(KEY_AGENT_REQUESTS, 0) + 1)
                editor.putLong(KEY_AGENT_INPUT, prefs.getLong(KEY_AGENT_INPUT, 0L) + input)
                editor.putLong(KEY_AGENT_OUTPUT, prefs.getLong(KEY_AGENT_OUTPUT, 0L) + output)
            }
            if (saved > 0L) {
                editor.putLong(KEY_TOTAL_SAVED, prefs.getLong(KEY_TOTAL_SAVED, 0L) + saved)
            }
            addToDay(editor, dayKey, input, output, 1, saved)
            val totalForWindow = input + output
            if (totalForWindow > 0L) {
                saveRecentEvents(editor, nowMs, totalForWindow)
            }
            editor.apply()
        }
    }

    fun recordToolOutput(toolOutputTokens: Long, calls: Int = 1) {
        val tokens = toolOutputTokens.coerceAtLeast(0L)
        val callCount = calls.coerceAtLeast(0)
        if (tokens == 0L && callCount == 0) return
        synchronized(lock) {
            val editor = prefs.edit()
            if (tokens > 0L) {
                editor.putLong(KEY_TOOL_OUTPUT_TOKENS, prefs.getLong(KEY_TOOL_OUTPUT_TOKENS, 0L) + tokens)
            }
            if (callCount > 0) {
                editor.putInt(KEY_TOOL_CALLS, prefs.getInt(KEY_TOOL_CALLS, 0) + callCount)
            }
            editor.apply()
        }
    }

    fun addSavedTokens(savedTokens: Long) {
        if (savedTokens <= 0L) return
        synchronized(lock) {
            val dayKey = LocalDate.now().format(DAY_FORMAT)
            val editor = prefs.edit()
            editor.putLong(KEY_TOTAL_SAVED, prefs.getLong(KEY_TOTAL_SAVED, 0L) + savedTokens)
            addToDay(editor, dayKey, 0L, 0L, 0, savedTokens)
            editor.apply()
        }
    }

    fun snapshot(
        today: LocalDate = LocalDate.now(),
        nowMs: Long = System.currentTimeMillis()
    ): TokenStatsSnapshot = synchronized(lock) {
        val todayKey = today.format(DAY_FORMAT)
        val days = (6 downTo 0).map { offset ->
            val key = today.minusDays(offset.toLong()).format(DAY_FORMAT)
            TokenDayStats(
                dayKey = key,
                inputTokens = prefs.getLong(dayInputKey(key), 0L),
                outputTokens = prefs.getLong(dayOutputKey(key), 0L),
                requests = prefs.getInt(dayRequestsKey(key), 0),
                savedTokens = prefs.getLong(daySavedKey(key), 0L)
            )
        }
        val monthKey = todayKey.substring(0, 7)
        TokenStatsSnapshot(
            totalInputTokens = prefs.getLong(KEY_TOTAL_INPUT, 0L),
            totalOutputTokens = prefs.getLong(KEY_TOTAL_OUTPUT, 0L),
            totalRequests = prefs.getInt(KEY_TOTAL_REQUESTS, 0),
            agentRequests = prefs.getInt(KEY_AGENT_REQUESTS, 0),
            totalAgentInputTokens = prefs.getLong(KEY_AGENT_INPUT, 0L),
            totalAgentOutputTokens = prefs.getLong(KEY_AGENT_OUTPUT, 0L),
            totalToolOutputTokens = prefs.getLong(KEY_TOOL_OUTPUT_TOKENS, 0L),
            totalToolCalls = prefs.getInt(KEY_TOOL_CALLS, 0),
            savedTokens = prefs.getLong(KEY_TOTAL_SAVED, 0L),
            last5hTokens = loadRecentEvents(nowMs).sumOf { it.second },
            monthTokens = sumMonthTokens(monthKey),
            todayKey = todayKey,
            days = days
        )
    }

    fun reset() {
        synchronized(lock) {
            prefs.edit().clear().apply()
        }
    }

    private fun loadRecentEvents(nowMs: Long): List<Pair<Long, Long>> {
        val raw = prefs.getString(KEY_RECENT_EVENTS, null) ?: return emptyList()
        val cutoff = nowMs - FIVE_HOURS_MS
        val result = ArrayList<Pair<Long, Long>>()
        runCatching {
            val array = JSONArray(raw)
            for (i in 0 until array.length()) {
                val row = array.optJSONArray(i) ?: continue
                val ts = row.optLong(0)
                val tokens = row.optLong(1)
                if (ts >= cutoff && tokens > 0L) result += ts to tokens
            }
        }
        return result
    }

    private fun saveRecentEvents(
        editor: android.content.SharedPreferences.Editor,
        nowMs: Long,
        newTokens: Long
    ) {
        val events = loadRecentEvents(nowMs).toMutableList()
        events += nowMs to newTokens
        val array = JSONArray()
        events.forEach { (ts, tokens) ->
            val row = JSONArray()
            row.put(ts)
            row.put(tokens)
            array.put(row)
        }
        editor.putString(KEY_RECENT_EVENTS, array.toString())
    }

    private fun sumMonthTokens(monthKey: String): Long {
        val prefix = "day_${monthKey}-"
        var sum = 0L
        prefs.all.forEach { (key, value) ->
            if (key.startsWith(prefix) && (key.endsWith("_in") || key.endsWith("_out"))) {
                sum += (value as? Long) ?: 0L
            }
        }
        return sum
    }

    private fun addToDay(
        editor: android.content.SharedPreferences.Editor,
        dayKey: String,
        input: Long,
        output: Long,
        requests: Int,
        saved: Long
    ) {
        if (input > 0L) {
            val key = dayInputKey(dayKey)
            editor.putLong(key, prefs.getLong(key, 0L) + input)
        }
        if (output > 0L) {
            val key = dayOutputKey(dayKey)
            editor.putLong(key, prefs.getLong(key, 0L) + output)
        }
        if (requests > 0) {
            val key = dayRequestsKey(dayKey)
            editor.putInt(key, prefs.getInt(key, 0) + requests)
        }
        if (saved > 0L) {
            val key = daySavedKey(dayKey)
            editor.putLong(key, prefs.getLong(key, 0L) + saved)
        }
    }

    private fun dayInputKey(dayKey: String) = "day_${dayKey}_in"
    private fun dayOutputKey(dayKey: String) = "day_${dayKey}_out"
    private fun dayRequestsKey(dayKey: String) = "day_${dayKey}_req"
    private fun daySavedKey(dayKey: String) = "day_${dayKey}_saved"

    companion object {
        private const val PREFS_NAME = "deepseek_token_stats"
        private const val KEY_TOTAL_INPUT = "total_input"
        private const val KEY_TOTAL_OUTPUT = "total_output"
        private const val KEY_TOTAL_REQUESTS = "total_requests"
        private const val KEY_AGENT_REQUESTS = "agent_requests"
        private const val KEY_AGENT_INPUT = "agent_input"
        private const val KEY_AGENT_OUTPUT = "agent_output"
        private const val KEY_TOOL_OUTPUT_TOKENS = "tool_output_tokens"
        private const val KEY_TOOL_CALLS = "tool_calls"
        private const val KEY_TOTAL_SAVED = "total_saved"
        private const val KEY_RECENT_EVENTS = "recent_events"
        private const val FIVE_HOURS_MS = 5L * 60L * 60L * 1000L
        private val DAY_FORMAT: DateTimeFormatter = DateTimeFormatter.ISO_LOCAL_DATE
    }
}
