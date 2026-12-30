package com.example.deepseekclient.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

data class SharedChatItem(
    val shareId: String,
    val title: String,
    val createdAt: Double? = null
) {
    val shareUrl: String get() = "https://chat.deepseek.com/share/$shareId"
}

class DeepSeekShareApi(private val transport: DeepSeekTransport) {
    private val jsonType = "application/json; charset=utf-8".toMediaType()

    suspend fun createShare(sessionId: String, messageIds: List<Int>): SharedChatItem = withContext(Dispatchers.IO) {
        val body = JSONObject().apply {
            put("chat_session_id", sessionId)
            put("message_ids", JSONArray(messageIds))
        }.toString().toRequestBody(jsonType)
        val req = Request.Builder()
            .url("https://chat.deepseek.com/api/v0/share/create")
            .withClientHeaders()
            .post(body)
            .build()
        transport.newCall(req).execute().use { res ->
            if (!res.isSuccessful) throw res.toHttpStatusException()
            val raw = res.body?.string().orEmpty()
            val biz = JSONObject(raw).optJSONObject("data")?.optJSONObject("biz_data")
                ?: JSONObject(raw).optJSONObject("data")
                ?: error("Invalid share/create response")
            val shareId = biz.optString("share_id").ifBlank { biz.optString("id") }
            check(shareId.isNotBlank()) { "Empty share_id" }
            SharedChatItem(
                shareId = shareId,
                title = biz.optString("title"),
                createdAt = if (biz.has("inserted_at")) biz.optDouble("inserted_at") else null
            )
        }
    }

    suspend fun deleteShare(shareId: String) = withContext(Dispatchers.IO) {
        val body = JSONObject().put("share_id", shareId).toString().toRequestBody(jsonType)
        val req = Request.Builder()
            .url("https://chat.deepseek.com/api/v0/share/delete")
            .withClientHeaders()
            .post(body)
            .build()
        transport.newCall(req).execute().use { res ->
            if (!res.isSuccessful) throw res.toHttpStatusException()
        }
    }

    suspend fun forkShare(shareId: String): String = withContext(Dispatchers.IO) {
        val body = JSONObject().put("share_id", shareId).toString().toRequestBody(jsonType)
        val req = Request.Builder()
            .url("https://chat.deepseek.com/api/v0/share/fork")
            .withClientHeaders()
            .post(body)
            .build()
        transport.newCall(req).execute().use { res ->
            if (!res.isSuccessful) throw res.toHttpStatusException()
            val raw = res.body?.string().orEmpty()
            val biz = JSONObject(raw).optJSONObject("data")?.optJSONObject("biz_data")
                ?: JSONObject(raw).optJSONObject("data")
                ?: error("Invalid share/fork response")
            val newSessionId = biz.optString("chat_session_id").ifBlank { biz.optString("id") }
            check(newSessionId.isNotBlank()) { "Empty chat_session_id" }
            newSessionId
        }
    }

    suspend fun getShareContent(shareId: String): JSONObject = withContext(Dispatchers.IO) {
        val req = Request.Builder()
            .url("https://chat.deepseek.com/api/v0/share/content?share_id=$shareId")
            .withClientHeaders()
            .get()
            .build()
        transport.newCall(req).execute().use { res ->
            if (!res.isSuccessful) throw res.toHttpStatusException()
            val raw = res.body?.string().orEmpty()
            JSONObject(raw).optJSONObject("data")?.optJSONObject("biz_data")
                ?: JSONObject(raw).optJSONObject("data")
                ?: JSONObject(raw)
        }
    }

    suspend fun listShares(count: Int = 20, lteDate: Double? = null): List<SharedChatItem> = withContext(Dispatchers.IO) {
        val qs = buildString {
            append("count=").append(count)
            if (lteDate != null) append("&lte_date=").append(String.format(java.util.Locale.US, "%.3f", lteDate))
        }
        val req = Request.Builder()
            .url("https://chat.deepseek.com/api/v0/share/list?$qs")
            .withClientHeaders()
            .get()
            .build()
        transport.newCall(req).execute().use { res ->
            if (!res.isSuccessful) throw res.toHttpStatusException()
            val raw = res.body?.string().orEmpty()
            val biz = JSONObject(raw).optJSONObject("data")?.optJSONObject("biz_data")
                ?: JSONObject(raw).optJSONObject("data")
                ?: return@withContext emptyList()
            val arr = biz.optJSONArray("share_links") ?: biz.optJSONArray("items") ?: biz.optJSONArray("list") ?: return@withContext emptyList()
            buildList(arr.length()) {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = obj.optString("share_id").ifBlank { obj.optString("id") }
                    if (id.isNotBlank()) {
                        add(
                            SharedChatItem(
                                shareId = id,
                                title = obj.optString("title"),
                                createdAt = if (obj.has("inserted_at")) obj.optDouble("inserted_at") else null
                            )
                        )
                    }
                }
            }
        }
    }
}
