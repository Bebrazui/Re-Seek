package com.example.deepseekclient.data

import okhttp3.Request
import org.json.JSONObject

/** Events received from wss://chat.deepseek.com/api/v0/asr/ws (e30 / f30 / i30 / l30). */
sealed interface AsrBackendEvent {
    data class Started(val audioId: String) : AsrBackendEvent
    data class Result(val text: String) : AsrBackendEvent
    data class Ended(val code: Int, val message: String, val toast: String?) : AsrBackendEvent
    data class Unknown(val raw: String) : AsrBackendEvent
}

/** Events received from wss://chat.deepseek.com/api/v0/chat/tts/ (unb / ynb / vnb). */
sealed interface TtsBackendEvent {
    data class Ready(val audioId: String?) : TtsBackendEvent
    data class Finished(val code: Int) : TtsBackendEvent
    data class Unknown(val raw: String) : TtsBackendEvent
}

data class TtsAudioFrame(
    val seq: Int,
    val payload: ByteArray
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is TtsAudioFrame) return false
        return seq == other.seq && payload.contentEquals(other.payload)
    }

    override fun hashCode(): Int = 31 * seq + payload.contentHashCode()
}

data class TtsVoiceItem(
    val voiceId: String,
    val label: String,
    val languages: List<String>,
    val isDefault: Boolean
)

data class TtsVoiceCatalog(
    val voices: List<TtsVoiceItem>,
    val defaultVoiceId: String,
    val currentVoiceId: String
)

object DeepSeekVoiceProtocol {
    const val ASR_SAMPLE_RATE = 16_000
    const val TTS_PCM_SAMPLE_RATE = 24_000

    fun buildAsrWebSocketRequest(
        transport: DeepSeekTransport,
        headerContext: ClientHeaderContext,
        preferredLanguage: String? = null,
        format: String = "pcm"
    ): Request {
        val urlBuilder = transport.endpoint("/api/v0/asr/ws").newBuilder()
            .addQueryParameter("format", format)
        preferredLanguage?.trim()?.takeIf { it.isNotEmpty() }?.let { lang ->
            urlBuilder.addQueryParameter("preferred_language", lang)
        }
        return Request.Builder()
            .url(urlBuilder.build())
            .withClientHeaders(headerContext)
            .build()
    }

    fun buildTtsWebSocketRequest(
        transport: DeepSeekTransport,
        headerContext: ClientHeaderContext,
        chatSessionId: String,
        messageId: Int,
        mode: String = "auto",
        format: String = "pcm"
    ): Request {
        val url = transport.endpoint("/api/v0/chat/tts/").newBuilder()
            .addQueryParameter("chat_session_id", chatSessionId)
            .addQueryParameter("message_id", messageId.toString())
            .addQueryParameter("mode", mode)
            .addQueryParameter("format", format)
            .build()
        return Request.Builder()
            .url(url)
            .withClientHeaders(headerContext)
            .build()
    }

    fun buildTtsVoicesRequest(
        transport: DeepSeekTransport,
        headerContext: ClientHeaderContext
    ): Request = Request.Builder()
        .url(transport.endpoint("/api/v0/chat/tts/voices"))
        .get()
        .withClientHeaders(headerContext)
        .build()

    fun asrDoneJson(): String = JSONObject()
        .put("type", "finish")
        .put("finish_reason", "done")
        .toString()

    fun asrCancelJson(): String = JSONObject()
        .put("type", "finish")
        .put("finish_reason", "cancel")
        .toString()

    fun ttsAckJson(receivedSeq: Long, playedSeq: Long): String = JSONObject()
        .put("event", "ack")
        .put("received_seq", receivedSeq.coerceAtLeast(0L))
        .put("played_seq", playedSeq.coerceAtLeast(0L))
        .toString()

    fun ttsFinishJson(): String = JSONObject()
        .put("event", "finish")
        .toString()

    fun ttsAbortJson(): String = JSONObject()
        .put("event", "abort")
        .toString()

    fun parseAsrEvent(raw: String): AsrBackendEvent {
        val json = runCatching { JSONObject(raw) }.getOrNull() ?: return AsrBackendEvent.Unknown(raw)
        val type = json.optString("type").lowercase()
        return when (type) {
            "start" -> {
                val audioId = json.optString("audio_id")
                if (audioId.isBlank()) AsrBackendEvent.Unknown(raw) else AsrBackendEvent.Started(audioId)
            }
            "result" -> AsrBackendEvent.Result(json.optString("result"))
            "end" -> AsrBackendEvent.Ended(
                code = json.optInt("code", 0),
                message = json.optString("msg"),
                toast = json.opt("toast")?.takeIf { it != JSONObject.NULL }?.toString()
            )
            else -> when {
                json.has("audio_id") && !json.has("result") -> AsrBackendEvent.Started(json.optString("audio_id"))
                json.has("result") -> AsrBackendEvent.Result(json.optString("result"))
                json.has("code") -> AsrBackendEvent.Ended(
                    code = json.optInt("code", 0),
                    message = json.optString("msg"),
                    toast = json.opt("toast")?.takeIf { it != JSONObject.NULL }?.toString()
                )
                else -> AsrBackendEvent.Unknown(raw)
            }
        }
    }

    /** Разбирает бинарный TTS-фрейм по формату официального клиента: 4 байта BE seq + аудиополезная нагрузка. */
    fun parseTtsAudioFrame(rawBytes: ByteArray): TtsAudioFrame? {
        if (rawBytes.size <= 4) return null
        val seq = ((rawBytes[0].toInt() and 0xFF) shl 24) or
            ((rawBytes[1].toInt() and 0xFF) shl 16) or
            ((rawBytes[2].toInt() and 0xFF) shl 8) or
            (rawBytes[3].toInt() and 0xFF)
        return TtsAudioFrame(
            seq = seq,
            payload = rawBytes.copyOfRange(4, rawBytes.size)
        )
    }

    fun parseTtsEvent(raw: String): TtsBackendEvent {
        val json = runCatching { JSONObject(raw) }.getOrNull() ?: return TtsBackendEvent.Unknown(raw)
        val event = json.optString("event").lowercase()
        return when (event) {
            "ready" -> {
                val audioId = json.opt("audio_id")?.takeIf { it != JSONObject.NULL }?.toString()
                TtsBackendEvent.Ready(audioId)
            }
            "finish" -> TtsBackendEvent.Finished(code = json.optInt("code", 0))
            else -> TtsBackendEvent.Unknown(raw)
        }
    }

    fun parseTtsVoices(raw: String): TtsVoiceCatalog {
        val root = JSONObject(raw)
        val data = root.optJSONObject("data")
        val biz = data?.optJSONObject("biz_data") ?: data ?: root
        val array = biz.optJSONArray("voices")
        val items = buildList {
            if (array != null) {
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    val voiceId = obj.optString("voice_id").trim()
                    if (voiceId.isEmpty()) continue
                    val i18n = obj.optJSONObject("name_i18n")
                    val label = i18n?.optString("ru")?.takeIf { it.isNotBlank() }
                        ?: i18n?.optString("en")?.takeIf { it.isNotBlank() }
                        ?: i18n?.keys()?.asSequence()?.firstOrNull()?.let { k -> i18n.optString(k) }
                        ?: voiceId
                    val langsJson = obj.optJSONArray("languages")
                    val langs = buildList {
                        if (langsJson != null) {
                            for (j in 0 until langsJson.length()) {
                                langsJson.optString(j).takeIf { it.isNotBlank() }?.let(::add)
                            }
                        }
                    }
                    add(
                        TtsVoiceItem(
                            voiceId = voiceId,
                            label = label,
                            languages = langs,
                            isDefault = obj.optBoolean("is_default", false)
                        )
                    )
                }
            }
        }
        return TtsVoiceCatalog(
            voices = items,
            defaultVoiceId = biz.optString("default_voice_id"),
            currentVoiceId = biz.optString("current_voice_id")
        )
    }

    fun mapPreferredAsrLanguage(setting: String): String? {
        val clean = setting.trim().lowercase()
        if (clean.isEmpty()) return null
        return when {
            clean.startsWith("рус") || clean == "ru" || clean == "russian" -> "ru"
            clean.startsWith("eng") || clean == "en" || clean.startsWith("англ") -> "en"
            clean.startsWith("中文") || clean == "zh" || clean.startsWith("кит") -> "zh"
            clean.length <= 5 && clean.all { it.isLetter() || it == '-' } -> clean
            else -> null
        }
    }
}
