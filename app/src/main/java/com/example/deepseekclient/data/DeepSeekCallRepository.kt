package com.example.deepseekclient.data

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject

data class TrtcCallRoomInfo(
    val status: String,
    val sessionId: String,
    val chatSessionId: String,
    val taskId: String?,
    val roomId: String,
    val role: String,
    val sdkAppId: Int,
    val userId: String,
    val userSig: String,
    val botId: String,
    val voiceId: String
)

sealed interface CallStartResult {
    data class Ready(val room: TrtcCallRoomInfo) : CallStartResult
    data class Rejected(val reason: String, val bizCode: Int? = null, val httpCode: Int? = null) : CallStartResult
}

data class CallConfigInfo(
    val defaultVoiceId: String,
    val voiceId: String?,
    val searchEnabled: Boolean,
    val voiceIds: List<String>,
    val sttLanguages: List<String>
)

/**
 * HTTP signaling client for the official DeepSeek TRTC Call API:
 * `/api/v0/call/{config,start,update,stop,rating}`.
 */
class DeepSeekCallRepository(
    private val transport: DeepSeekTransport,
    private val identity: ShumeiDeviceIdentityProvider,
    private val proof: ChatProofProvider,
    private val headerContextProvider: () -> ClientHeaderContext = { ClientHeaderContext() },
    private val baseUrl: String = "https://chat.deepseek.com"
) {
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    suspend fun fetchConfig(): CallConfigInfo? = runCatching {
        val request = Request.Builder()
            .url("${baseUrl.trimEnd('/')}/api/v0/call/config")
            .get()
            .withClientHeaders(headerContextProvider())
            .build()
        transport.execute(request).use { response ->
            if (!response.isSuccessful) return@use null
            val body = response.body?.string().orEmpty()
            parseConfig(body)
        }
    }.getOrNull()

    suspend fun startCall(
        chatSessionId: String,
        parentMessageId: Int?,
        sttLanguage: String? = null
    ): CallStartResult {
        val deviceId = runCatching { identity.genuineDeviceId() }.getOrDefault("")
        if (deviceId.isBlank()) {
            return CallStartResult.Rejected("Shumei device ID недоступен")
        }
        val payload = JSONObject()
            .put("chat_session_id", chatSessionId)
            .put("parent_message_id", parentMessageId ?: JSONObject.NULL)
            .put("shumei_device_id", deviceId)
        sttLanguage?.takeIf { it.isNotBlank() }?.let { payload.put("stt_language", it) }

        // Official 2.10.4 (swb.A -> dk2.j -> hs0.A:384 / dk2.k:259) solves PoW for /api/v0/chat/completion.
        val proofResult = runCatching { proof.proofForCompletion() }
        val proofValue = proofResult.getOrNull()
        runCatching {
            android.util.Log.i(
                "DeepSeekCall",
                "call/start req parent=${parentMessageId ?: "null"} stt=${sttLanguage ?: "omitted"} pow=${if (!proofValue.isNullOrBlank()) "ok" else "missing(${proofResult.exceptionOrNull()?.javaClass?.simpleName ?: "empty"})"}"
            )
        }

        val request = Request.Builder()
            .url("${baseUrl.trimEnd('/')}/api/v0/call/start")
            .post(payload.toString().toRequestBody(jsonMediaType))
            .withClientHeaders(headerContextProvider())
            .apply {
                proofValue?.takeIf { it.isNotBlank() }?.let {
                    header("X-DS-PoW-Response", it)
                }
            }
            .build()

        return try {
            transport.execute(request).use { response ->
                val body = response.body?.string().orEmpty()
                val parsed = parseStartResponse(response.code, response.isSuccessful, body)
                if (parsed is CallStartResult.Rejected) {
                    runCatching {
                        val root = runCatching { JSONObject(body) }.getOrNull()
                        val data = root?.optJSONObject("data")
                        val topCode = root?.optInt("code", -1) ?: -1
                        val topMsg = root?.optString("msg").orEmpty().take(80)
                        val bizCode = data?.optInt("biz_code", -1) ?: -1
                        val bizMsg = data?.optString("biz_msg").orEmpty().take(80)
                        val detail = data?.optJSONObject("biz_data")?.optString("detail").orEmpty().take(120)
                        android.util.Log.w(
                            "DeepSeekCall",
                            "call/start rejected http=${response.code} top=$topCode($topMsg) biz=$bizCode($bizMsg) detail=$detail"
                        )
                    }
                }
                parsed
            }
        } catch (e: Exception) {
            CallStartResult.Rejected(e.message ?: e.javaClass.simpleName)
        }
    }

    suspend fun updateCall(
        sessionId: String,
        voiceId: String? = null,
        searchEnabled: Boolean? = null,
        provider: String? = null
    ): Boolean = runCatching {
        val payload = JSONObject().put("session_id", sessionId)
        voiceId?.takeIf { it.isNotBlank() }?.let { payload.put("voice_id", it) }
        searchEnabled?.let { payload.put("search_enabled", it) }
        provider?.takeIf { it.isNotBlank() }?.let { payload.put("provider", it) }
        val request = Request.Builder()
            .url("${baseUrl.trimEnd('/')}/api/v0/call/update")
            .post(payload.toString().toRequestBody(jsonMediaType))
            .withClientHeaders(headerContextProvider())
            .build()
        transport.execute(request).use { it.isSuccessful }
    }.getOrDefault(false)

    suspend fun stopCall(sessionId: String): Boolean = runCatching {
        val payload = JSONObject().put("session_id", sessionId)
        val request = Request.Builder()
            .url("${baseUrl.trimEnd('/')}/api/v0/call/stop")
            .post(payload.toString().toRequestBody(jsonMediaType))
            .withClientHeaders(headerContextProvider())
            .build()
        transport.execute(request).use { it.isSuccessful }
    }.getOrDefault(false)

    suspend fun rateCall(
        sessionId: String,
        feedbackType: String? = null,
        dismissed: Boolean = true
    ): Boolean = runCatching {
        val payload = JSONObject()
            .put("session_id", sessionId)
            .put("dismissed", dismissed)
        feedbackType?.takeIf { it.isNotBlank() }?.let { payload.put("feedback_type", it) }
        val request = Request.Builder()
            .url("${baseUrl.trimEnd('/')}/api/v0/call/rating")
            .post(payload.toString().toRequestBody(jsonMediaType))
            .withClientHeaders(headerContextProvider())
            .build()
        transport.execute(request).use { it.isSuccessful }
    }.getOrDefault(false)

    companion object {
        private fun mapBizError(code: Int): String? = when (code) {
            1 -> "сессия удалена"
            2 -> "дневной лимит звонков"
            3 -> "слишком много активных звонков"
            4 -> "аккаунт ограничен"
            6 -> "неверные параметры"
            7 -> "неверный message_id"
            9 -> "звонок уже идёт"
            10, 5, 8 -> "сервис звонков недоступен"
            11 -> "достигнут лимит использования"
            else -> null
        }

        internal fun parseConfig(body: String): CallConfigInfo? {
            val root = runCatching { JSONObject(body) }.getOrNull() ?: return null
            val biz = root.optJSONObject("data")?.optJSONObject("biz_data")
                ?: root.optJSONObject("data")
                ?: return null
            val voicesArr = biz.optJSONArray("voices")
            val voiceIds = buildList {
                if (voicesArr != null) {
                    for (i in 0 until voicesArr.length()) {
                        val item = voicesArr.opt(i)
                        val id = when (item) {
                            is JSONObject -> item.optString("id").ifBlank { item.optString("voice_id") }
                            is String -> item
                            else -> ""
                        }
                        if (id.isNotBlank()) add(id)
                    }
                }
            }
            val sttArr = biz.optJSONArray("stt_languages")
            val stt = buildList {
                if (sttArr != null) {
                    for (i in 0 until sttArr.length()) {
                        val s = sttArr.optString(i)
                        if (s.isNotBlank()) add(s)
                    }
                }
            }
            return CallConfigInfo(
                defaultVoiceId = biz.optString("default_voice_id"),
                voiceId = biz.optString("voice_id").takeIf { it.isNotBlank() && it != "null" },
                searchEnabled = biz.optBoolean("search_enabled", false),
                voiceIds = voiceIds,
                sttLanguages = stt
            )
        }

        internal fun parseStartResponse(httpCode: Int, isSuccessful: Boolean, body: String): CallStartResult {
            val root = runCatching { JSONObject(body) }.getOrNull()
            if (!isSuccessful) {
                val msg = root?.optString("msg")?.takeIf { it.isNotBlank() && it != "null" }
                    ?: "HTTP $httpCode"
                return CallStartResult.Rejected(reason = msg, httpCode = httpCode)
            }
            if (root == null) {
                return CallStartResult.Rejected("Пустой ответ от call/start", httpCode = httpCode)
            }
            val topCode = root.optInt("code", 0)
            val data = root.optJSONObject("data")
            val bizCode = data?.optInt("biz_code", 0) ?: 0
            val bizMsg = data?.optString("biz_msg")?.takeIf { it.isNotBlank() && it != "null" }
                ?: root.optString("msg").takeIf { it.isNotBlank() && it != "null" }
            if (topCode != 0) {
                return CallStartResult.Rejected(
                    reason = bizMsg ?: "code=$topCode",
                    bizCode = topCode,
                    httpCode = httpCode
                )
            }
            if (bizCode != 0) {
                val detail = data?.optJSONObject("biz_data")?.optString("detail")
                    ?.takeIf { it.isNotBlank() && it != "null" }
                val mapped = mapBizError(bizCode)
                return CallStartResult.Rejected(
                    reason = listOfNotNull(detail, bizMsg, mapped).distinct().joinToString(" · ").ifBlank { "biz_code=$bizCode" },
                    bizCode = bizCode,
                    httpCode = httpCode
                )
            }
            val biz = data?.optJSONObject("biz_data") ?: data
                ?: return CallStartResult.Rejected("Отсутствует biz_data", httpCode = httpCode)

            val sessionId = biz.optString("session_id")
            val chatSessionId = biz.optString("chat_session_id")
            val room = biz.optJSONObject("room")
            val connection = biz.optJSONObject("connection")
            val agent = biz.optJSONObject("agent")
            val voice = biz.optJSONObject("voice")

            val roomId = room?.optString("room_id").orEmpty()
            val sdkAppId = connection?.optLong("sdk_app_id", 0L)?.toInt() ?: 0
            val userId = connection?.optString("user_id").orEmpty()
            val userSig = connection?.optString("user_sig").orEmpty()
            val botId = agent?.optString("bot_id").orEmpty()

            if (sessionId.isBlank() || roomId.isBlank() || sdkAppId <= 0 || userId.isBlank() || userSig.isBlank()) {
                return CallStartResult.Rejected(
                    reason = bizMsg ?: "Неполные параметры TRTC комнаты",
                    httpCode = httpCode
                )
            }
            return CallStartResult.Ready(
                TrtcCallRoomInfo(
                    status = biz.optString("status"),
                    sessionId = sessionId,
                    chatSessionId = chatSessionId,
                    taskId = biz.optString("task_id").takeIf { it.isNotBlank() && it != "null" },
                    roomId = roomId,
                    role = room?.optString("role").orEmpty(),
                    sdkAppId = sdkAppId,
                    userId = userId,
                    userSig = userSig,
                    botId = botId,
                    voiceId = voice?.optString("voice_id").orEmpty()
                )
            )
        }
    }
}
