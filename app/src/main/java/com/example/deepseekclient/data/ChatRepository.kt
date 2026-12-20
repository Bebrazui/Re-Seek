package com.example.deepseekclient.data

import okhttp3.Request
import okhttp3.Response

/** Supplies only genuine values obtained through the official app/device integrations. */
interface ChatProofProvider {
    suspend fun proofForCompletion(): String?
    suspend fun proofForPath(targetPath: String): String? = proofForCompletion()
    suspend fun prewarmCompletionProof() {}
}

class ChatRepository(
    private val transport: DeepSeekTransport,
    private val protocol: ChatProtocolAdapter,
    private val streamClient: SseStreamClient,
    private val identity: ShumeiDeviceIdentityProvider,
    private val proof: ChatProofProvider
) {
    /** Creates a server-side chat session and parses the recovered data.chat_session envelope. */
    suspend fun createSession(): ChatSession {
        transport.execute(protocol.buildCreateSessionRequest()).use { response ->
            if (!response.isSuccessful) throw response.toHttpStatusException()
            val body = response.body?.string().orEmpty()
            return ChatSessionParser.parse(body)
        }
    }

    /**
     * Sends one completion and forwards raw SSE frames. Caller must supply the server-issued
     * session ID and persist/derive parent_message_id from verified conversation state.
     */
    suspend fun send(
        chatSessionId: String,
        parentMessageId: Int?,
        prompt: String,
        refFileIds: List<String> = emptyList(),
        thinkingEnabled: Boolean = false,
        searchEnabled: Boolean = false,
        audioId: String? = null,
        onEvent: (SseEvent) -> Unit
    ) {
        val deviceId = requireDeviceId()
        val payload = CompletionPayload(
            chatSessionId = chatSessionId,
            parentMessageId = parentMessageId,
            prompt = prompt,
            preempt = false,
            shumeiDeviceId = deviceId,
            refFileIds = refFileIds,
            thinkingEnabled = thinkingEnabled,
            searchEnabled = searchEnabled,
            audioId = audioId
        )
        streamWithProof(protocol.buildCompletionRequest(payload), onEvent)
    }

    private suspend fun requireDeviceId(): String {
        val deviceId = identity.genuineDeviceId()
        if (deviceId.isBlank()) throw AuthPrerequisiteMissing("Genuine Shumei device identity is unavailable")
        return deviceId
    }

    @Volatile
    var lastPowElapsedMs: Long = 0L
        private set

    suspend fun prewarmProof() {
        runCatching { proof.prewarmCompletionProof() }
    }

    private suspend fun streamWithProof(request: Request, onEvent: (SseEvent) -> Unit) {
        val powStart = android.os.SystemClock.elapsedRealtime()
        val proofValue = proof.proofForCompletion()
        lastPowElapsedMs = android.os.SystemClock.elapsedRealtime() - powStart
        val signedRequest = request.newBuilder().apply {
            proofValue?.takeIf { it.isNotBlank() }?.let {
                header("X-DS-PoW-Response", it)
            }
        }.build()
        streamClient.collect(signedRequest, onEvent)
    }

    suspend fun send(
        session: ChatSession,
        prompt: String,
        refFileIds: List<String> = emptyList(),
        thinkingEnabled: Boolean = false,
        searchEnabled: Boolean = false,
        audioId: String? = null,
        onEvent: (SseEvent) -> Unit
    ) = send(
        chatSessionId = session.id,
        parentMessageId = session.currentMessageId,
        prompt = prompt,
        refFileIds = refFileIds,
        thinkingEnabled = thinkingEnabled,
        searchEnabled = searchEnabled,
        audioId = audioId,
        onEvent = onEvent
    )
    /** Same request path as send(), but maps verified APK SSE event types to typed values. */
    suspend fun sendDecoded(
        session: ChatSession,
        prompt: String,
        refFileIds: List<String> = emptyList(),
        thinkingEnabled: Boolean = false,
        searchEnabled: Boolean = false,
        onEvent: (DeepSeekChatEvent) -> Unit
    ) = send(session, prompt, refFileIds, thinkingEnabled, searchEnabled) { event ->
        onEvent(DeepSeekChatEventDecoder.decode(event))
    }

    /** Applies Delta frames and emits a throttled accumulated snapshot so long streams stay smooth. */
    suspend fun sendReduced(
        session: ChatSession,
        prompt: String,
        refFileIds: List<String> = emptyList(),
        thinkingEnabled: Boolean = false,
        searchEnabled: Boolean = false,
        audioId: String? = null,
        reducer: DeepSeekDeltaReducer = DeepSeekDeltaReducer(),
        onEvent: (DeepSeekChatEvent, DeepSeekChatSnapshot) -> Unit
    ) {
        collectReducedStream(reducer, onEvent) { rawCallback ->
            send(
                session = session,
                prompt = prompt,
                refFileIds = refFileIds,
                thinkingEnabled = thinkingEnabled,
                searchEnabled = searchEnabled,
                audioId = audioId,
                onEvent = rawCallback
            )
        }
    }

    suspend fun currentUser(): Response = transport.execute(protocol.buildCurrentUserRequest())

    suspend fun fetchChatStatus(): ServerChatStatus {
        val base = transport.execute(protocol.buildChatStatusRequest()).use { response ->
            if (!response.isSuccessful) throw response.toHttpStatusException()
            val body = response.body?.string().orEmpty()
            ServerQuotaParser.parseChatStatus(body)
        }
        val callSummary = runCatching { probeCallAvailability() }.getOrNull()
        return base.copy(callProbeSummary = callSummary)
    }

    private suspend fun probeCallAvailability(): String {
        val parts = ArrayList<String>(2)
        runCatching {
            transport.execute(protocol.buildCallConfigRequest()).use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    parts += "call/config: HTTP ${resp.code}"
                } else {
                    val root = org.json.JSONObject(body)
                    val code = root.optInt("code", -1)
                    val biz = root.optJSONObject("data")?.optJSONObject("biz_data")
                        ?: root.optJSONObject("data")
                        ?: org.json.JSONObject()
                    val voices = biz.optJSONArray("voices")?.length() ?: 0
                    val providers = biz.optJSONArray("providers")?.length() ?: 0
                    val search = if (biz.has("search_enabled")) biz.optBoolean("search_enabled").toString() else "n/a"
                    val sttLangs = biz.optJSONArray("stt_languages")?.let { arr ->
                        (0 until arr.length()).mapNotNull { arr.optString(it).takeIf(String::isNotBlank) }.joinToString(",")
                    }.orEmpty().ifBlank { "none" }
                    val defaultVoice = biz.optString("default_voice_id").takeIf { it.isNotBlank() && it != "null" } ?: "n/a"
                    val msg = root.optString("msg").takeIf { it.isNotBlank() && it != "null" }
                    parts += if (code == 0 || voices > 0) {
                        "call/config: HTTP ${resp.code}, code=$code, voices=$voices, default=$defaultVoice, providers=$providers, search=$search, stt=$sttLangs"
                    } else {
                        "call/config: HTTP ${resp.code}, code=$code${msg?.let { " ($it)" }.orEmpty()}"
                    }
                }
            }
        }.onFailure { err ->
            parts += "call/config: ${err.javaClass.simpleName}"
        }
        runCatching {
            transport.execute(protocol.buildClientSettingsRequest()).use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    parts += "client/settings: HTTP ${resp.code}"
                } else {
                    val root = org.json.JSONObject(body)
                    val code = root.optInt("code", -1)
                    val rawCallFlag = Regex("\"call\"\\s*:\\s*(true|false)", RegexOption.IGNORE_CASE)
                        .findAll(body)
                        .map { it.groupValues[1].lowercase() }
                        .distinct()
                        .joinToString("/")
                    parts += "client/settings: HTTP ${resp.code}, code=$code, call=${rawCallFlag.ifEmpty { "absent" }}"
                }
            }
        }.onFailure { err ->
            parts += "client/settings: ${err.javaClass.simpleName}"
        }
        return parts.joinToString("\n")
    }

    suspend fun stopStream(chatSessionId: String, messageId: Int): Boolean =
        transport.execute(protocol.buildStopStreamRequest(chatSessionId, messageId)).use { it.isSuccessful }

    suspend fun regenerateReduced(
        chatSessionId: String,
        childMessageId: Int,
        thinkingEnabled: Boolean = false,
        searchEnabled: Boolean = false,
        reducer: DeepSeekDeltaReducer = DeepSeekDeltaReducer(),
        onEvent: (DeepSeekChatEvent, DeepSeekChatSnapshot) -> Unit
    ) {
        val payload = RegeneratePayload(
            chatSessionId = chatSessionId,
            childMessageId = childMessageId,
            thinkingEnabled = thinkingEnabled,
            searchEnabled = searchEnabled,
            shumeiDeviceId = requireDeviceId()
        )
        streamReduced(protocol.buildRegenerateRequest(payload), reducer, onEvent)
    }

    suspend fun editMessageReduced(
        chatSessionId: String,
        messageId: Int,
        prompt: String,
        thinkingEnabled: Boolean = false,
        searchEnabled: Boolean = false,
        reducer: DeepSeekDeltaReducer = DeepSeekDeltaReducer(),
        onEvent: (DeepSeekChatEvent, DeepSeekChatSnapshot) -> Unit
    ) {
        val payload = EditMessagePayload(
            chatSessionId = chatSessionId,
            messageId = messageId,
            prompt = prompt,
            shumeiDeviceId = requireDeviceId(),
            thinkingEnabled = thinkingEnabled,
            searchEnabled = searchEnabled
        )
        streamReduced(protocol.buildEditMessageRequest(payload), reducer, onEvent)
    }

    suspend fun continueMessageReduced(
        chatSessionId: String,
        messageId: Int,
        fallbackToResume: Boolean = true,
        reducer: DeepSeekDeltaReducer = DeepSeekDeltaReducer(),
        onEvent: (DeepSeekChatEvent, DeepSeekChatSnapshot) -> Unit
    ) {
        val payload = ContinuePayload(
            chatSessionId = chatSessionId,
            messageId = messageId,
            fallbackToResume = fallbackToResume,
            shumeiDeviceId = requireDeviceId()
        )
        streamReduced(protocol.buildContinueRequest(payload), reducer, onEvent)
    }

    suspend fun sendFeedback(payload: MessageFeedbackPayload): Boolean =
        transport.execute(protocol.buildMessageFeedbackRequest(payload)).use { it.isSuccessful }

    suspend fun fetchHistoryRaw(chatSessionId: String, scenario: String = "default"): String {
        transport.execute(protocol.buildHistoryMessagesRequest(chatSessionId, scenario)).use { response ->
            if (!response.isSuccessful) throw response.toHttpStatusException()
            return response.body?.string().orEmpty()
        }
    }

    suspend fun fetchHistory(chatSessionId: String, scenario: String = "default"): ChatHistoryResult =
        ChatHistoryParser.parse(fetchHistoryRaw(chatSessionId, scenario))

    suspend fun fetchSessionPage(
        cursorPinned: Boolean? = null,
        cursorUpdatedAt: Double? = null
    ): ChatSessionPage {
        transport.execute(protocol.buildFetchSessionPageRequest(cursorPinned, cursorUpdatedAt)).use { response ->
            if (!response.isSuccessful) throw response.toHttpStatusException()
            val body = response.body?.string().orEmpty()
            return ChatSessionParser.parsePage(body)
        }
    }

    suspend fun deleteSession(chatSessionId: String): Boolean =
        transport.execute(protocol.buildDeleteSessionRequest(chatSessionId)).use { it.isSuccessful }

    suspend fun deleteAllSessions(): Boolean =
        transport.execute(protocol.buildDeleteAllSessionsRequest()).use { it.isSuccessful }

    suspend fun resumeStreamReduced(
        chatSessionId: String,
        messageId: Int,
        interactionType: String = "text",
        reducer: DeepSeekDeltaReducer = DeepSeekDeltaReducer(),
        onEvent: (DeepSeekChatEvent, DeepSeekChatSnapshot) -> Unit
    ) {
        val request = protocol.buildResumeStreamRequest(chatSessionId, messageId, interactionType)
        collectReducedStream(reducer, onEvent) { rawCallback ->
            streamClient.collect(request, rawCallback)
        }
    }

    private suspend fun collectReducedStream(
        reducer: DeepSeekDeltaReducer,
        onEvent: (DeepSeekChatEvent, DeepSeekChatSnapshot) -> Unit,
        collect: suspend (onRawEvent: (SseEvent) -> Unit) -> Unit
    ) {
        var lastDeltaEmitNs = 0L
        var pendingDelta: DeepSeekChatEvent.Delta? = null
        var sawFinished = false

        fun emit(event: DeepSeekChatEvent, nowNs: Long) {
            pendingDelta = null
            lastDeltaEmitNs = if (event is DeepSeekChatEvent.Delta) nowNs else 0L
            if (event is DeepSeekChatEvent.Finished) sawFinished = true
            onEvent(event, reducer.snapshot())
        }

        try {
            collect { frame ->
                val event = DeepSeekChatEventDecoder.decode(frame)
                if (event is DeepSeekChatEvent.Delta) {
                    reducer.apply(event)
                    val nowNs = System.nanoTime()
                    if (lastDeltaEmitNs == 0L || nowNs - lastDeltaEmitNs >= REDUCED_EMIT_INTERVAL_NS) {
                        emit(event, nowNs)
                    } else {
                        pendingDelta = event
                    }
                } else {
                    emit(event, System.nanoTime())
                }
            }
            if (!sawFinished) {
                emit(DeepSeekChatEvent.Finished, System.nanoTime())
            }
        } finally {
            pendingDelta?.let { event ->
                pendingDelta = null
                onEvent(event, reducer.snapshot())
            }
        }
    }

    private suspend fun streamReduced(
        request: Request,
        reducer: DeepSeekDeltaReducer,
        onEvent: (DeepSeekChatEvent, DeepSeekChatSnapshot) -> Unit
    ) {
        collectReducedStream(reducer, onEvent) { rawCallback ->
            streamWithProof(request, rawCallback)
        }
    }

    private companion object {
        /** ~60 UI refreshes per second for fluid streaming text pacing. */
        const val REDUCED_EMIT_INTERVAL_NS = 16_000_000L
    }
}

data class ChatHistoryMessage(
    val messageId: Int,
    val parentId: Int?,
    val role: String,
    val content: String,
    val thinking: String,
    val searchSummary: String,
    val status: String,
    val feedback: String?,
    val tokenStats: TokenUsageStats = TokenUsageStats(),
    val blocks: List<ChatStreamBlock> = emptyList(),
    val citations: List<SearchCitation> = emptyList()
)

data class ChatHistoryResult(
    val session: ChatSession,
    val messages: List<ChatHistoryMessage>
)

object ChatHistoryParser {
    fun parse(responseBody: String): ChatHistoryResult {
        val root = org.json.JSONObject(responseBody)
        val data = root.optJSONObject("data")?.let { it.optJSONObject("biz_data") ?: it }
            ?: root.optJSONObject("biz_data")
            ?: root
        val sessionJson = data.optJSONObject("chat_session")
            ?: throw IllegalArgumentException("History response missing chat_session")
        val session = ChatSessionParser.parse(org.json.JSONObject().put("chat_session", sessionJson).toString())
        val rawMessages = data.optJSONArray("chat_messages") ?: org.json.JSONArray()
        val parsed = ArrayList<ChatHistoryMessage>(rawMessages.length())
        for (i in 0 until rawMessages.length()) {
            val item = rawMessages.optJSONObject(i) ?: continue
            val fragments = item.optJSONArray("fragments") ?: org.json.JSONArray()
            val extracted = DeepSeekDeltaReducer.extractFragments(fragments)
            val fallbackContent = extracted.responseText.ifBlank {
                item.optString("content").takeIf { it.isNotBlank() && it != "null" }.orEmpty()
            }
            parsed.add(
                ChatHistoryMessage(
                    messageId = item.optInt("message_id"),
                    parentId = item.optInt("parent_id").takeIf { item.has("parent_id") && !item.isNull("parent_id") },
                    role = item.optString("role", "ASSISTANT"),
                    content = fallbackContent,
                    thinking = extracted.thinkingText,
                    searchSummary = extracted.searchSummary,
                    status = item.optString("status", "FINISHED"),
                    feedback = item.optString("feedback").takeIf { it.isNotBlank() && it != "null" },
                    tokenStats = UsageBreakdownParser.extract(item),
                    blocks = extracted.blocks,
                    citations = extracted.citations
                )
            )
        }
        return ChatHistoryResult(session, parsed)
    }
}





