package com.example.deepseekclient.data

import org.json.JSONObject

/** Server response shape recovered from l6a/n6a: data.chat_session / chat_sessions items. */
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
            ?: throw IllegalArgumentException("Response does not contain data.chat_session")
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
