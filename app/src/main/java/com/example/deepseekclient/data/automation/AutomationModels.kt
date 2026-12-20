package com.example.deepseekclient.data.automation

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.UUID

enum class AutomationScheduleType {
    PERIODIC,
    DAILY_TIME
}

data class AutomationRule(
    val id: String = UUID.randomUUID().toString().take(8),
    val title: String,
    val prompt: String,
    val enabled: Boolean = true,
    val scheduleType: AutomationScheduleType = AutomationScheduleType.PERIODIC,
    val intervalMinutes: Int = 60,
    val hour: Int = 8,
    val minute: Int = 0,
    val thinkingEnabled: Boolean = false,
    val searchEnabled: Boolean = false,
    val agentEnabled: Boolean = false,
    val checkUrl: String = "",
    val checkKeyword: String = "",
    val lastCheckHash: String = "",
    val lastRunAtMs: Long = 0L,
    val lastStatus: String = "",
    val lastSessionId: String = ""
) {
    fun normalized(): AutomationRule = copy(
        id = id.trim().ifBlank { UUID.randomUUID().toString().take(8) },
        title = title.trim().ifBlank { prompt.trim().take(36) },
        prompt = prompt.trim(),
        intervalMinutes = intervalMinutes.coerceIn(15, 7 * 24 * 60),
        hour = hour.coerceIn(0, 23),
        minute = minute.coerceIn(0, 59),
        checkUrl = checkUrl.trim(),
        checkKeyword = checkKeyword.trim()
    )

    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("title", title)
        .put("prompt", prompt)
        .put("enabled", enabled)
        .put("scheduleType", scheduleType.name)
        .put("intervalMinutes", intervalMinutes)
        .put("hour", hour)
        .put("minute", minute)
        .put("thinkingEnabled", thinkingEnabled)
        .put("searchEnabled", searchEnabled)
        .put("agentEnabled", agentEnabled)
        .put("checkUrl", checkUrl)
        .put("checkKeyword", checkKeyword)
        .put("lastCheckHash", lastCheckHash)
        .put("lastRunAtMs", lastRunAtMs)
        .put("lastStatus", lastStatus)
        .put("lastSessionId", lastSessionId)

    companion object {
        fun fromJson(obj: JSONObject): AutomationRule? {
            val prompt = obj.optString("prompt").trim()
            if (prompt.isEmpty()) return null
            val schedule = runCatching {
                AutomationScheduleType.valueOf(obj.optString("scheduleType"))
            }.getOrDefault(AutomationScheduleType.PERIODIC)
            return AutomationRule(
                id = obj.optString("id").trim().ifBlank { UUID.randomUUID().toString().take(8) },
                title = obj.optString("title").trim().ifBlank { prompt.take(36) },
                prompt = prompt,
                enabled = obj.optBoolean("enabled", true),
                scheduleType = schedule,
                intervalMinutes = obj.optInt("intervalMinutes", 60),
                hour = obj.optInt("hour", 8),
                minute = obj.optInt("minute", 0),
                thinkingEnabled = obj.optBoolean("thinkingEnabled", false),
                searchEnabled = obj.optBoolean("searchEnabled", false),
                agentEnabled = obj.optBoolean("agentEnabled", false),
                checkUrl = obj.optString("checkUrl"),
                checkKeyword = obj.optString("checkKeyword"),
                lastCheckHash = obj.optString("lastCheckHash"),
                lastRunAtMs = obj.optLong("lastRunAtMs", 0L),
                lastStatus = obj.optString("lastStatus"),
                lastSessionId = obj.optString("lastSessionId")
            ).normalized()
        }
    }
}

sealed interface PreCheckOutcome {
    data class Run(val newHash: String) : PreCheckOutcome
    data class Skip(val status: String, val newHash: String = "") : PreCheckOutcome
}

object AutomationPreCheck {
    fun evaluate(
        rule: AutomationRule,
        httpCode: Int,
        body: String
    ): PreCheckOutcome {
        if (httpCode !in 200..299) {
            return PreCheckOutcome.Skip("CHECK_HTTP_$httpCode", rule.lastCheckHash)
        }
        val hash = sha256(body)
        if (rule.checkKeyword.isNotBlank() && !body.contains(rule.checkKeyword, ignoreCase = true)) {
            return PreCheckOutcome.Skip("SKIPPED_NO_MATCH", hash)
        }
        if (rule.lastCheckHash.isNotBlank() && rule.lastCheckHash == hash) {
            return PreCheckOutcome.Skip("SKIPPED_UNCHANGED", hash)
        }
        return PreCheckOutcome.Run(hash)
    }

    fun isSafeHttpsUrl(raw: String): Boolean {
        val trimmed = raw.trim()
        return trimmed.startsWith("https://", ignoreCase = true) && trimmed.length > 10
    }

    private fun sha256(text: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }
}

object AutomationScheduleMath {
    fun nextDailyTriggerMillis(
        hour: Int,
        minute: Int,
        nowMs: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): Long {
        val now = ZonedDateTime.ofInstant(Instant.ofEpochMilli(nowMs), zoneId)
        var target = now
            .withHour(hour.coerceIn(0, 23))
            .withMinute(minute.coerceIn(0, 59))
            .withSecond(0)
            .withNano(0)
        if (!target.isAfter(now)) {
            target = target.plusDays(1)
        }
        return target.toInstant().toEpochMilli()
    }
}

/** Stored in noBackupFilesDir so Alpine PRoot scripts cannot tamper with scheduled rules. */
class AutomationStore(context: Context) {
    private val file = File(context.noBackupFilesDir, "automations.json")
    private val lock = Any()

    fun loadAll(): List<AutomationRule> = synchronized(lock) {
        if (!file.isFile) return emptyList()
        val raw = runCatching { file.readText() }.getOrNull().orEmpty()
        if (raw.isBlank()) return emptyList()
        val arr = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        buildList(arr.length()) {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                AutomationRule.fromJson(obj)?.let(::add)
            }
        }
    }

    fun findById(id: String): AutomationRule? = loadAll().firstOrNull { it.id == id }

    fun upsert(rule: AutomationRule): List<AutomationRule> = synchronized(lock) {
        val normalized = rule.normalized()
        val current = loadAll().toMutableList()
        val idx = current.indexOfFirst { it.id == normalized.id }
        if (idx >= 0) current[idx] = normalized else current.add(0, normalized)
        persist(current)
        current
    }

    fun delete(id: String): List<AutomationRule> = synchronized(lock) {
        val next = loadAll().filterNot { it.id == id }
        persist(next)
        next
    }

    fun updateStatus(
        id: String,
        status: String,
        runAtMs: Long = System.currentTimeMillis(),
        sessionId: String? = null,
        checkHash: String? = null
    ) = synchronized(lock) {
        val current = loadAll().toMutableList()
        val idx = current.indexOfFirst { it.id == id }
        if (idx < 0) return@synchronized
        val prev = current[idx]
        current[idx] = prev.copy(
            lastRunAtMs = runAtMs,
            lastStatus = status,
            lastSessionId = sessionId ?: prev.lastSessionId,
            lastCheckHash = checkHash ?: prev.lastCheckHash
        )
        persist(current)
    }

    private fun persist(rules: List<AutomationRule>) {
        file.parentFile?.mkdirs()
        val arr = JSONArray()
        rules.forEach { arr.put(it.toJson()) }
        val tmp = File(file.parentFile, "${file.name}.tmp")
        tmp.writeText(arr.toString())
        if (!tmp.renameTo(file)) {
            file.writeText(arr.toString())
            tmp.delete()
        }
    }
}
