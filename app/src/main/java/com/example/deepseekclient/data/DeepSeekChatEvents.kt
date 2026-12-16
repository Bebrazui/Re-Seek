package com.example.deepseekclient.data

import org.json.JSONException
import org.json.JSONObject

/** Event envelope recovered from cy1.a and the generated event serializers in the APK. */
sealed interface DeepSeekChatEvent {
    data class Delta(val path: String?, val operation: String?, val value: Any) : DeepSeekChatEvent
    data class Ready(
        val requestMessageId: Int?,
        val responseMessageId: Int?,
        val modelType: String?,
        val requestContent: String?
    ) : DeepSeekChatEvent
    data class Title(val content: String) : DeepSeekChatEvent
    data class Toast(val content: String, val finishReason: String?) : DeepSeekChatEvent
    data class Close(val clickBehavior: String?) : DeepSeekChatEvent
    data object Finished : DeepSeekChatEvent
    data class Other(val type: String, val payload: JSONObject) : DeepSeekChatEvent
    data class Malformed(val type: String?, val rawData: String) : DeepSeekChatEvent
}

object DeepSeekChatEventDecoder {
    fun decode(event: SseEvent): DeepSeekChatEvent {
        val type = event.event
        if (type == "finish") return DeepSeekChatEvent.Finished
        val payload = try {
            JSONObject(event.data)
        } catch (_: JSONException) {
            return DeepSeekChatEvent.Malformed(type, event.data)
        }

        return when (type) {
            null, "" -> {
                if (!payload.has("v") || payload.isNull("v")) {
                    DeepSeekChatEvent.Malformed(type, event.data)
                } else {
                    DeepSeekChatEvent.Delta(
                        path = payload.optStringOrNull("p"),
                        operation = payload.optStringOrNull("o"),
                        value = payload.get("v")
                    )
                }
            }
            "ready" -> DeepSeekChatEvent.Ready(
                requestMessageId = payload.optIntOrNull("request_message_id"),
                responseMessageId = payload.optIntOrNull("response_message_id"),
                modelType = payload.optStringOrNull("model_type"),
                requestContent = payload.optStringOrNull("request_content")
            )
            "title" -> payload.optStringOrNull("content")
                ?.let(DeepSeekChatEvent::Title)
                ?: DeepSeekChatEvent.Malformed(type, event.data)
            "toast" -> payload.optStringOrNull("content")
                ?.let { DeepSeekChatEvent.Toast(it, payload.optStringOrNull("finish_reason")) }
                ?: DeepSeekChatEvent.Malformed(type, event.data)
            "close" -> DeepSeekChatEvent.Close(payload.optStringOrNull("click_behavior"))
            "finish" -> DeepSeekChatEvent.Finished
            else -> DeepSeekChatEvent.Other(type, payload)
        }
    }

    private fun JSONObject.optStringOrNull(name: String): String? =
        if (!has(name) || isNull(name)) null else opt(name)?.toString()

    private fun JSONObject.optIntOrNull(name: String): Int? =
        if (!has(name) || isNull(name)) null else opt(name)?.toString()?.toIntOrNull()
}


