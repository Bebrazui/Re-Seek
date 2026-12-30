package com.example.deepseekclient.data

import org.json.JSONObject

/** Server response shape for `data.chat_session` / `chat_sessions` items. */
data class ChatSession(
    val id: String,
    val title: String?,
    val currentMessageId: Int?,
    val modelType: String?,
    val ttlSeconds: Int?,
    val pinned: Boolean = false,
    val updatedAt: Double? = null
)

data class ChatSessionPage(
    val sessions: List<ChatSession>,
    val hasMore: Boolean
)

object ChatSessionParser {
    fun parse(responseBody: String): ChatSession {
        val root = JSONObject(responseBody)
        val data = root.optJSONObject("data")?.let { it.optJSONObject("biz_data") ?: it }
            ?: root.optJSONObject("biz_data")
            ?: root
        val session = data.optJSONObject("chat_session")
            ?: run {
                val biz = root.optJSONObject("data")
                val bizCode = biz?.optInt("biz_code", 0) ?: root.optInt("biz_code", 0)
                val bizMsg = biz?.optString("biz_msg").orEmpty().ifBlank { root.optString("biz_msg") }
                val code = root.optInt("code", 0)
                val msg = root.optString("msg").orEmpty()
                val detail = buildString {
                    if (bizCode in setOf(40002, 40003, 40005, 40306) || code in setOf(40002, 40003, 40005, 40306)) {
                        append("Сессия истекла (INVALID_TOKEN). Выйдите и войдите заново.")
                    } else if (bizCode != 0 || bizMsg.isNotBlank()) append("biz_code=$bizCode $bizMsg".trim())
                    else if (code != 0 || msg.isNotBlank()) append("code=$code $msg".trim())
                    else append(responseBody.trim().take(240))
                }
                throw IllegalArgumentException("No data.chat_session: $detail")
            }
        val ttl = data.optInt("ttl_seconds").takeIf { data.has("ttl_seconds") && !data.isNull("ttl_seconds") }
        return parseObject(session, ttl)
    }

    fun parsePage(responseBody: String): ChatSessionPage {
        val root = JSONObject(responseBody)
        val data = root.optJSONObject("data")?.let { it.optJSONObject("biz_data") ?: it }
            ?: root.optJSONObject("biz_data")
            ?: root
        val array = data.optJSONArray("chat_sessions") ?: org.json.JSONArray()
        val list = ArrayList<ChatSession>(array.length())
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            if (!item.optString("id").isNullOrBlank()) {
                list.add(parseObject(item, ttlSeconds = null))
            }
        }
        return ChatSessionPage(sessions = list, hasMore = data.optBoolean("has_more", false))
    }

    internal fun parseObject(session: JSONObject, ttlSeconds: Int?): ChatSession {
        val id = session.optString("id").takeIf { it.isNotBlank() }
            ?: throw IllegalArgumentException("Chat session response has no id")
        val updatedAt = if (session.has("updated_at") && !session.isNull("updated_at")) {
            session.optDouble("updated_at").takeIf { !it.isNaN() }
        } else null
        return ChatSession(
            id = id,
            title = session.optString("title").takeIf { it.isNotBlank() && it != "null" },
            currentMessageId = session.optInt("current_message_id")
                .takeIf { session.has("current_message_id") && !session.isNull("current_message_id") },
            modelType = session.optString("model_type").takeIf { it.isNotBlank() && it != "null" },
            ttlSeconds = ttlSeconds,
            pinned = session.optBoolean("pinned", false),
            updatedAt = updatedAt
        )
    }
}
