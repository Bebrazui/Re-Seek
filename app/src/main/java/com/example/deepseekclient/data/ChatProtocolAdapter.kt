package com.example.deepseekclient.data

import android.os.Build
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.TimeZone

data class ClientHeaderContext(
    val deviceId: String? = null,
    val hif: HifMetadata = HifMetadata()
)

internal fun Request.Builder.withClientHeaders(
    context: ClientHeaderContext = ClientHeaderContext(),
    locale: String = Locale.getDefault().toLanguageTag().ifBlank { "en" },
    timezoneOffsetSeconds: Int = TimeZone.getDefault().getOffset(System.currentTimeMillis()) / 1000,
    deviceModel: String? = safeDeviceModel()
): Request.Builder = apply {
    header("User-Agent", officialUserAgent())
    header("x-client-platform", "android")
    header("x-client-version", "2.11.1")
    header("x-client-locale", locale)
    header("x-client-bundle-id", "com.deepseek.chat")
    header("x-client-timezone-offset", timezoneOffsetSeconds.toString())
    header("x-client-channel", "google-play")
    deviceModel?.takeIf { it.isNotBlank() }?.let { header("x-device-model", it) }
    context.deviceId?.takeIf { it.isNotBlank() }?.let { header("x-device-id", it) }
    context.hif.dliq?.takeIf { it.isNotBlank() }?.let { header("x-hif-dliq", it) }
    context.hif.leim?.takeIf { it.isNotBlank() }?.let { header("x-hif-leim", it) }
    header("Referer", "https://chat.deepseek.com/")
}

private fun officialUserAgent(): String {
    val sdk = try {
        Build.VERSION.SDK_INT
    } catch (_: Throwable) {
        0
    }
    return if (sdk > 0) "DeepSeek/2.11.1 Android/$sdk" else "DeepSeek/2.11.1 Android/34"
}

private fun safeDeviceModel(): String? = try {
    Build.MODEL
} catch (_: Throwable) {
    null
}

/** Completion request payload fields for `/api/v0/chat/completion`. */
data class CompletionPayload(
    val chatSessionId: String,
    val parentMessageId: Int?,
    val prompt: String,
    val preempt: Boolean,
    val shumeiDeviceId: String,
    val refFileIds: List<String> = emptyList(),
    val thinkingEnabled: Boolean = false,
    val searchEnabled: Boolean = false,
    val audioId: String? = null,
    val modelType: String? = null,
    val action: String? = null,
    val clientStreamId: String? = null
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("chat_session_id", chatSessionId)
        put("parent_message_id", parentMessageId ?: JSONObject.NULL)
        put("prompt", prompt)
        put("ref_file_ids", JSONArray(refFileIds))
        put("thinking_enabled", thinkingEnabled)
        put("search_enabled", searchEnabled)
        audioId?.takeIf { it.isNotBlank() }?.let { put("audio_id", it) }
        put("preempt", preempt)
        modelType?.takeIf { it.isNotBlank() }?.let { put("model_type", it) }
        action?.takeIf { it.isNotBlank() }?.let { put("action", it) }
        clientStreamId?.takeIf { it.isNotBlank() }?.let { put("client_stream_id", it) }
        put("shumei_device_id", shumeiDeviceId)
    }
}

/** Exact JSON keys recovered from fi2/hi2 (`ChatRegenerateRequest`). */
data class RegeneratePayload(
    val chatSessionId: String,
    val childMessageId: Int,
    val thinkingEnabled: Boolean = false,
    val searchEnabled: Boolean = false,
    val shumeiDeviceId: String,
    val clientStreamId: String? = null,
    val verbosity: String? = null,
    val searchOption: String? = null
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("chat_session_id", chatSessionId)
        put("child_message_id", childMessageId)
        put("thinking_enabled", thinkingEnabled)
        put("search_enabled", searchEnabled)
        val options = if (verbosity != null || searchOption != null) {
            JSONObject().apply {
                verbosity?.let { put("verbosity", it) }
                searchOption?.let { put("search", it) }
            }
        } else JSONObject.NULL
        put("user_options", options)
        clientStreamId?.let { put("client_stream_id", it) }
        put("shumei_device_id", shumeiDeviceId)
    }
}

/** Exact JSON keys recovered from d02/f02 (`ChatEditMessageRequest`). */
data class EditMessagePayload(
    val chatSessionId: String,
    val messageId: Int,
    val prompt: String,
    val shumeiDeviceId: String,
    val refFileIds: List<String> = emptyList(),
    val thinkingEnabled: Boolean = false,
    val searchEnabled: Boolean = false,
    val clientStreamId: String? = null,
    val action: String? = null
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("chat_session_id", chatSessionId)
        put("message_id", messageId)
        put("prompt", prompt)
        put("ref_file_ids", JSONArray(refFileIds))
        put("thinking_enabled", thinkingEnabled)
        put("search_enabled", searchEnabled)
        put("client_stream_id", clientStreamId ?: JSONObject.NULL)
        put("action", action ?: JSONObject.NULL)
        put("shumei_device_id", shumeiDeviceId)
    }
}

/** Exact JSON keys recovered from vz1/xz1 (`ChatContinueRequest`). */
data class ContinuePayload(
    val chatSessionId: String,
    val messageId: Int,
    val fallbackToResume: Boolean = true,
    val shumeiDeviceId: String
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("chat_session_id", chatSessionId)
        put("message_id", messageId)
        put("fallback_to_resume", fallbackToResume)
        put("shumei_device_id", shumeiDeviceId)
    }
}

/** Exact JSON keys recovered from sh7/uh7 (`MessageFeedbackRequest`). */
data class MessageFeedbackPayload(
    val chatSessionId: String,
    val messageId: Int,
    val feedbackType: String?,
    val feedbackTag: String? = null,
    val description: String? = null
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("chat_session_id", chatSessionId)
        put("message_id", messageId)
        put("feedback_type", feedbackType ?: JSONObject.NULL)
        feedbackTag?.let { put("feedback_tag", it) }
        description?.let { put("description", it) }
    }
}

class ChatProtocolAdapter(
    private val baseUrl: String = "https://chat.deepseek.com",
    private val headerContextProvider: () -> ClientHeaderContext = { ClientHeaderContext() }
) {
    private fun headers() = headerContextProvider()

    fun buildCreateSessionRequest(): Request = Request.Builder()
        .url("${baseUrl.trimEnd('/')}/api/v0/chat_session/create")
        .post("{}".toRequestBody("application/json; charset=utf-8".toMediaType()))
        .withClientHeaders(headers())
        .build()

    fun buildFetchSessionPageRequest(
        cursorPinned: Boolean? = null,
        cursorUpdatedAt: Double? = null
    ): Request {
        val url = buildString {
            append(baseUrl.trimEnd('/')).append("/api/v0/chat_session/fetch_page")
            if (cursorPinned != null && cursorUpdatedAt != null) {
                append("?lte_cursor.pinned=").append(cursorPinned)
                append("&lte_cursor.updated_at=").append(String.format(java.util.Locale.US, "%.3f", cursorUpdatedAt))
            }
        }
        return Request.Builder().url(url).get().withClientHeaders(headers()).build()
    }

    fun buildDeleteSessionRequest(chatSessionId: String): Request {
        require(chatSessionId.isNotBlank()) { "chatSessionId is required" }
        val json = JSONObject().put("chat_session_id", chatSessionId).toString()
        return Request.Builder()
            .url("${baseUrl.trimEnd('/')}/api/v0/chat_session/delete")
            .post(json.toRequestBody("application/json; charset=utf-8".toMediaType()))
            .withClientHeaders(headers())
            .build()
    }

    fun buildDeleteAllSessionsRequest(): Request = Request.Builder()
        .url("${baseUrl.trimEnd('/')}/api/v0/chat_session/delete_all")
        .post(ByteArray(0).toRequestBody(null))
        .withClientHeaders(headers())
        .build()

    fun buildCurrentUserRequest(): Request = Request.Builder()
        .url("${baseUrl.trimEnd('/')}/api/v0/users/current")
        .get()
        .withClientHeaders(headers())
        .build()

    fun buildChatStatusRequest(): Request = Request.Builder()
        .url("${baseUrl.trimEnd('/')}/api/v0/chat/status")
        .get()
        .withClientHeaders(headers())
        .build()

    fun buildCallConfigRequest(): Request = Request.Builder()
        .url("${baseUrl.trimEnd('/')}/api/v0/call/config")
        .get()
        .withClientHeaders(headers())
        .build()

    fun buildClientSettingsRequest(): Request = Request.Builder()
        .url("${baseUrl.trimEnd('/')}/api/v0/client/settings")
        .get()
        .withClientHeaders(headers())
        .build()

    fun buildLogoutRequest(): Request = Request.Builder()
        .url("${baseUrl.trimEnd('/')}/api/v0/users/logout")
        .post(ByteArray(0).toRequestBody(null))
        .withClientHeaders(headers())
        .build()

    fun buildHistoryMessagesRequest(
        chatSessionId: String,
        scenario: String = "default",
        cacheVersion: Int? = null,
        cacheResetAt: Int? = null
    ): Request {
        require(chatSessionId.isNotBlank()) { "chatSessionId is required" }
        val url = buildString {
            append(baseUrl.trimEnd('/')).append("/api/v0/chat/history_messages")
            append("?chat_session_id=").append(java.net.URLEncoder.encode(chatSessionId, "UTF-8"))
            append("&scenario=").append(java.net.URLEncoder.encode(scenario, "UTF-8"))
            if (cacheVersion != null && cacheResetAt != null) {
                append("&cache_version=").append(cacheVersion)
                append("&cache_reset_at=").append(cacheResetAt)
            }
        }
        return Request.Builder().url(url).get().withClientHeaders(headers()).build()
    }

    fun buildStopStreamRequest(chatSessionId: String, messageId: Int): Request {
        require(chatSessionId.isNotBlank()) { "chatSessionId is required" }
        val json = JSONObject().put("chat_session_id", chatSessionId).put("message_id", messageId).toString()
        return Request.Builder()
            .url("${baseUrl.trimEnd('/')}/api/v0/chat/stop_stream")
            .post(json.toRequestBody("application/json; charset=utf-8".toMediaType()))
            .withClientHeaders(headers())
            .build()
    }

    fun buildResumeStreamRequest(chatSessionId: String, messageId: Int, interactionType: String = "text"): Request {
        require(chatSessionId.isNotBlank()) { "chatSessionId is required" }
        val json = JSONObject()
            .put("chat_session_id", chatSessionId)
            .put("message_id", messageId)
            .put("interaction_type", interactionType)
            .toString()
        return Request.Builder()
            .url("${baseUrl.trimEnd('/')}/api/v0/chat/resume_stream")
            .post(json.toRequestBody("application/json; charset=utf-8".toMediaType()))
            .header("Accept", "text/event-stream")
            .withClientHeaders(headers())
            .build()
    }

    fun buildCompletionRequest(payload: CompletionPayload): Request {
        require(payload.chatSessionId.isNotBlank()) { "chatSessionId is required" }
        require(payload.prompt.isNotBlank()) { "prompt is required" }
        require(payload.shumeiDeviceId.isNotBlank()) { "A genuine Shumei device ID is required" }
        return ssePostRequest("/api/v0/chat/completion", payload.toJson())
    }

    fun buildRegenerateRequest(payload: RegeneratePayload): Request {
        require(payload.chatSessionId.isNotBlank() && payload.shumeiDeviceId.isNotBlank())
        return ssePostRequest("/api/v0/chat/regenerate", payload.toJson())
    }

    fun buildEditMessageRequest(payload: EditMessagePayload): Request {
        require(payload.chatSessionId.isNotBlank() && payload.prompt.isNotBlank() && payload.shumeiDeviceId.isNotBlank())
        return ssePostRequest("/api/v0/chat/edit_message", payload.toJson())
    }

    fun buildContinueRequest(payload: ContinuePayload): Request {
        require(payload.chatSessionId.isNotBlank() && payload.shumeiDeviceId.isNotBlank())
        return ssePostRequest("/api/v0/chat/continue", payload.toJson())
    }

    fun buildMessageFeedbackRequest(payload: MessageFeedbackPayload): Request {
        require(payload.chatSessionId.isNotBlank()) { "chatSessionId is required" }
        val body = payload.toJson().toString().toRequestBody("application/json; charset=utf-8".toMediaType())
        return Request.Builder()
            .url("${baseUrl.trimEnd('/')}/api/v0/chat/message_feedback")
            .post(body)
            .withClientHeaders(headers())
            .build()
    }

    private fun ssePostRequest(path: String, json: JSONObject): Request {
        val body = json.toString().toRequestBody("application/json; charset=utf-8".toMediaType())
        return Request.Builder()
            .url("${baseUrl.trimEnd('/')}$path")
            .post(body)
            .header("Accept", "text/event-stream")
            .withClientHeaders(headers())
            .build()
    }
}
