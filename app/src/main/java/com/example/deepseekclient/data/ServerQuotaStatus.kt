package com.example.deepseekclient.data

import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

data class ServerQuotaItem(
    val modelType: String?,
    val isExhausted: Boolean,
    val resetAtSec: Double?,
    val message: String? = null,
    val alertTitle: String? = null,
    val alertDescription: String? = null
) {
    fun isResetPending(nowMs: Long = System.currentTimeMillis()): Boolean {
        val reset = resetAtSec ?: return isExhausted
        return isExhausted && reset * 1000.0 > nowMs.toDouble()
    }

    /** Остаток квоты в процентах из текста сервера вида "You have 13% of today's quota remaining." */
    val remainingPercent: Int?
        get() {
            if (isExhausted) return 0
            val text = message ?: return null
            if (!REMAINING_HINT.containsMatchIn(text)) return null
            val value = PERCENT.find(text)?.groupValues?.get(1)?.toDoubleOrNull() ?: return null
            return value.toInt().coerceIn(0, 100)
        }

    private companion object {
        val PERCENT = Regex("""(\d{1,3}(?:\.\d+)?)\s*%""")
        val REMAINING_HINT = Regex("remain|left|остал", RegexOption.IGNORE_CASE)
    }
}

data class ServerMuteStatus(
    val muteUntilSec: Double?,
    val message: String? = null
) {
    fun isActive(nowMs: Long = System.currentTimeMillis()): Boolean {
        val until = muteUntilSec
        return if (until != null) until * 1000.0 > nowMs.toDouble() else !message.isNullOrBlank()
    }
}

data class ServerChatStatus(
    val generatedAtSec: Double? = null,
    val mute: ServerMuteStatus? = null,
    val quotas: List<ServerQuotaItem> = emptyList(),
    val fetchedAtMs: Long = 0L,
    val callProbeSummary: String? = null
) {
    val exhaustedQuotas: List<ServerQuotaItem>
        get() = quotas.filter { it.isExhausted }

    fun hasActiveLimit(nowMs: Long = System.currentTimeMillis()): Boolean =
        (mute?.isActive(nowMs) == true) || quotas.any { it.isExhausted }

    fun nearestResetAtSec(nowMs: Long = System.currentTimeMillis()): Double? {
        val candidates = buildList {
            mute?.muteUntilSec?.takeIf { it * 1000.0 > nowMs.toDouble() }?.let(::add)
            quotas.filter { it.isExhausted }.mapNotNull { it.resetAtSec }
                .filter { it * 1000.0 > nowMs.toDouble() }
                .forEach(::add)
        }
        return candidates.minOrNull()
    }
}

enum class ServerLimitErrorKind {
    USAGE_LIMIT_REACHED,
    RATE_LIMITED,
    MUTED,
    SESSION_MESSAGE_LIMIT,
    SESSION_FILE_LIMIT,
    LOCAL_TOKEN_BUDGET
}

data class ChatLimitError(
    val kind: ServerLimitErrorKind,
    val titleRu: String,
    val titleEn: String,
    val detailRu: String,
    val detailEn: String,
    val resetAtSec: Double? = null,
    val modelType: String? = null,
    val bizCode: Int? = null,
    val httpCode: Int? = null,
    val serverMessage: String? = null
)

class DeepSeekBizException(
    val bizCode: Int?,
    val bizMessage: String?,
    val path: String? = null,
    val rawBody: String? = null
) : IOException(
    buildString {
        if (!bizMessage.isNullOrBlank()) {
            append(bizMessage)
        } else {
            append("DeepSeek API error")
        }
        if (bizCode != null) append(" (code ").append(bizCode).append(')')
    }
)

object ServerQuotaParser {
    fun parseChatStatus(
        responseBody: String,
        nowMs: Long = System.currentTimeMillis()
    ): ServerChatStatus {
        val root = JSONObject(responseBody)
        val data = unwrapBizData(root)
        val generatedAt = data.optDoubleOrNull("generated_at")
        val muteObj = data.optJSONObject("mute")
        val mute = muteObj?.let { obj ->
            val until = obj.optDoubleOrNull("mute_until")
            val msg = obj.optStringOrNull("msg") ?: obj.optStringOrNull("server_banner_text")
            if (until != null || !msg.isNullOrBlank()) ServerMuteStatus(until, msg) else null
        }
        val quotasArray = data.optJSONArray("quotas") ?: JSONArray()
        val quotas = ArrayList<ServerQuotaItem>(quotasArray.length())
        for (i in 0 until quotasArray.length()) {
            val item = quotasArray.optJSONObject(i) ?: continue
            val alertContent = item.optJSONObject("alert")?.optJSONObject("content")
            quotas.add(
                ServerQuotaItem(
                    modelType = item.optStringOrNull("model_type"),
                    isExhausted = item.optBoolean("is_exhausted", false),
                    resetAtSec = item.optDoubleOrNull("reset_at"),
                    message = item.optStringOrNull("msg"),
                    alertTitle = alertContent?.optStringOrNull("title"),
                    alertDescription = alertContent?.optStringOrNull("description")
                )
            )
        }
        return ServerChatStatus(
            generatedAtSec = generatedAt,
            mute = mute,
            quotas = quotas,
            fetchedAtMs = nowMs
        )
    }

    internal fun unwrapBizData(root: JSONObject): JSONObject =
        root.optJSONObject("data")?.let { it.optJSONObject("biz_data") ?: it }
            ?: root.optJSONObject("biz_data")
            ?: root

    private fun JSONObject.optDoubleOrNull(name: String): Double? {
        if (!has(name) || isNull(name)) return null
        val v = optDouble(name, Double.NaN)
        return if (v.isNaN() || v.isInfinite()) null else v
    }

    private fun JSONObject.optStringOrNull(name: String): String? {
        if (!has(name) || isNull(name)) return null
        return optString(name).trim().takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
    }
}

object ServerLimitErrorParser {
    private val timeFormatter = DateTimeFormatter.ofPattern("HH:mm", Locale.getDefault())
    private val dateTimeFormatter = DateTimeFormatter.ofPattern("dd.MM HH:mm", Locale.getDefault())

    data class ExtractedBizError(
        val bizCode: Int?,
        val message: String?,
        val resetAtSec: Double?
    )

    fun extractBizError(rawJson: String?): ExtractedBizError? {
        val text = rawJson?.trim().orEmpty()
        if (!text.startsWith("{")) return null
        return runCatching {
            val root = JSONObject(text)
            val data = root.optJSONObject("data")
            val bizData = data?.optJSONObject("biz_data") ?: root.optJSONObject("biz_data")
            val bizCode = data?.optIntOrNull("biz_code")
                ?: root.optIntOrNull("biz_code")
                ?: root.optIntOrNull("code")?.takeIf { it != 0 }
            val msg = listOfNotNull(
                data?.optStringOrNull("biz_msg"),
                root.optStringOrNull("biz_msg"),
                root.optStringOrNull("msg"),
                root.optStringOrNull("message"),
                bizData?.optStringOrNull("msg")
            ).firstOrNull()
            val resetAt = bizData?.optDoubleOrNull("reset_at")
                ?: data?.optDoubleOrNull("reset_at")
                ?: root.optDoubleOrNull("reset_at")
            if (bizCode == null && msg == null && resetAt == null) null
            else ExtractedBizError(bizCode = bizCode, message = msg, resetAtSec = resetAt)
        }.getOrNull()
    }

    fun parseException(
        throwable: Throwable,
        status: ServerChatStatus? = null
    ): ChatLimitError? {
        val httpCode = (throwable as? HttpStatusException)?.statusCode
        val extracted = when (throwable) {
            is DeepSeekBizException -> ExtractedBizError(
                bizCode = throwable.bizCode,
                message = throwable.bizMessage,
                resetAtSec = extractBizError(throwable.rawBody)?.resetAtSec
            )
            is HttpStatusException -> extractBizError(throwable.detail)
            else -> extractBizError(throwable.message)
        }
        val bizCode = extracted?.bizCode
        val rawMsg = extracted?.message ?: throwable.message
        val lower = rawMsg.orEmpty().lowercase(Locale.ROOT)
        val resetAt = extracted?.resetAtSec ?: status?.nearestResetAtSec()
        val exhaustedModel = status?.exhaustedQuotas?.firstOrNull()?.modelType

        return when {
            bizCode == 29 ||
                lower.contains("usage_limit_reached") ||
                lower.contains("usage limit") ||
                lower.contains("quota") -> ChatLimitError(
                kind = ServerLimitErrorKind.USAGE_LIMIT_REACHED,
                titleRu = "Исчерпан серверный лимит",
                titleEn = "Server usage limit reached",
                detailRu = "DeepSeek временно ограничил запросы. Подождите сброса квоты и повторите попытку.",
                detailEn = "DeepSeek temporarily limited requests. Wait for the quota reset and try again.",
                resetAtSec = resetAt,
                modelType = exhaustedModel,
                bizCode = bizCode ?: 29,
                httpCode = httpCode,
                serverMessage = extracted?.message
            )

            bizCode == 3 ||
                lower.contains("max_message_count") ||
                lower.contains("message limit") -> ChatLimitError(
                kind = ServerLimitErrorKind.SESSION_MESSAGE_LIMIT,
                titleRu = "Лимит сообщений в диалоге",
                titleEn = "Chat message limit reached",
                detailRu = "Этот диалог достиг максимальной длины на сервере. Начните новый чат, чтобы продолжить.",
                detailEn = "This chat reached the maximum length on the server. Start a new chat to continue.",
                bizCode = bizCode ?: 3,
                httpCode = httpCode,
                serverMessage = extracted?.message
            )

            bizCode == 10 ||
                lower.contains("session_file_limit_exceeded") ||
                lower.contains("file_count_limit_exceeded") ||
                lower.contains("file limit") -> ChatLimitError(
                kind = ServerLimitErrorKind.SESSION_FILE_LIMIT,
                titleRu = "Лимит файлов в диалоге",
                titleEn = "Chat file limit reached",
                detailRu = "Превышено максимальное количество файлов для этой сессии. Удалите часть вложений или откройте новый чат.",
                detailEn = "Maximum number of files for this session exceeded. Remove attachments or start a new chat.",
                bizCode = bizCode ?: 10,
                httpCode = httpCode,
                serverMessage = extracted?.message
            )

            httpCode == 429 ||
                lower.contains("too many requests") ||
                lower.contains("rate limit") ||
                lower.contains("too fast") ||
                lower.contains("frequently") -> ChatLimitError(
                kind = ServerLimitErrorKind.RATE_LIMITED,
                titleRu = "Слишком частые запросы",
                titleEn = "Too many requests",
                detailRu = "Сервер просит немного снизить частоту отправки. Попробуйте снова через несколько секунд.",
                detailEn = "The server asked to slow down. Please try again in a few seconds.",
                resetAtSec = resetAt,
                bizCode = bizCode,
                httpCode = httpCode ?: 429,
                serverMessage = extracted?.message
            )

            status?.mute?.isActive() == true || lower.contains("mute") -> ChatLimitError(
                kind = ServerLimitErrorKind.MUTED,
                titleRu = "Отправка временно ограничена",
                titleEn = "Account temporarily muted",
                detailRu = status?.mute?.message ?: "Сервер временно ограничил отправку сообщений для аккаунта.",
                detailEn = status?.mute?.message ?: "The server temporarily restricted sending messages for this account.",
                resetAtSec = status?.mute?.muteUntilSec ?: resetAt,
                bizCode = bizCode,
                httpCode = httpCode,
                serverMessage = status?.mute?.message ?: extracted?.message
            )

            else -> null
        }
    }

    fun parseToast(
        content: String,
        finishReason: String? = null,
        status: ServerChatStatus? = null
    ): ChatLimitError? {
        val combined = "$content ${finishReason.orEmpty()}".lowercase(Locale.ROOT)
        return when {
            combined.contains("usage_limit") ||
                combined.contains("usage limit") ||
                combined.contains("quota") ||
                combined.contains("лимит использования") -> ChatLimitError(
                kind = ServerLimitErrorKind.USAGE_LIMIT_REACHED,
                titleRu = "Исчерпан серверный лимит",
                titleEn = "Server usage limit reached",
                detailRu = content,
                detailEn = content,
                resetAtSec = status?.nearestResetAtSec(),
                modelType = status?.exhaustedQuotas?.firstOrNull()?.modelType,
                serverMessage = content
            )

            combined.contains("too fast") ||
                combined.contains("rate limit") ||
                combined.contains("too many") ||
                combined.contains("too frequently") -> ChatLimitError(
                kind = ServerLimitErrorKind.RATE_LIMITED,
                titleRu = "Слишком частые запросы",
                titleEn = "Too many requests",
                detailRu = content,
                detailEn = content,
                resetAtSec = status?.nearestResetAtSec(),
                serverMessage = content
            )

            combined.contains("file") && combined.contains("limit") -> ChatLimitError(
                kind = ServerLimitErrorKind.SESSION_FILE_LIMIT,
                titleRu = "Лимит файлов в диалоге",
                titleEn = "Chat file limit reached",
                detailRu = content,
                detailEn = content,
                serverMessage = content
            )

            combined.contains("message") && combined.contains("limit") -> ChatLimitError(
                kind = ServerLimitErrorKind.SESSION_MESSAGE_LIMIT,
                titleRu = "Лимит сообщений в диалоге",
                titleEn = "Chat message limit reached",
                detailRu = content,
                detailEn = content,
                serverMessage = content
            )

            else -> null
        }
    }

    fun formatRemainingTime(
        resetAtSec: Double,
        nowMs: Long = System.currentTimeMillis(),
        isRussian: Boolean = true
    ): String? {
        val diffSec = ((resetAtSec * 1000.0).toLong() - nowMs) / 1000L
        if (diffSec <= 0L) return null
        val days = diffSec / 86_400L
        val hours = (diffSec % 86_400L) / 3_600L
        val minutes = (diffSec % 3_600L) / 60L
        val seconds = diffSec % 60L
        return when {
            days > 0L -> if (isRussian) "${days}д ${hours}ч" else "${days}d ${hours}h"
            hours > 0L -> if (isRussian) "${hours}ч ${minutes}м" else "${hours}h ${minutes}m"
            minutes > 0L -> if (isRussian) "${minutes}м" else "${minutes}m"
            else -> if (isRussian) "${seconds}с" else "${seconds}s"
        }
    }

    fun formatResetClock(resetAtSec: Double, nowMs: Long = System.currentTimeMillis()): String {
        val zone = ZoneId.systemDefault()
        val resetInstant = Instant.ofEpochMilli((resetAtSec * 1000.0).toLong())
        val resetZdt = resetInstant.atZone(zone)
        val nowZdt = Instant.ofEpochMilli(nowMs).atZone(zone)
        return if (resetZdt.toLocalDate() == nowZdt.toLocalDate()) {
            timeFormatter.format(resetZdt)
        } else {
            dateTimeFormatter.format(resetZdt)
        }
    }

    private fun JSONObject.optIntOrNull(name: String): Int? =
        if (!has(name) || isNull(name)) null else opt(name)?.toString()?.toIntOrNull()

    private fun JSONObject.optDoubleOrNull(name: String): Double? {
        if (!has(name) || isNull(name)) return null
        val v = optDouble(name, Double.NaN)
        return if (v.isNaN() || v.isInfinite()) null else v
    }

    private fun JSONObject.optStringOrNull(name: String): String? {
        if (!has(name) || isNull(name)) return null
        return optString(name).trim().takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
    }
}
