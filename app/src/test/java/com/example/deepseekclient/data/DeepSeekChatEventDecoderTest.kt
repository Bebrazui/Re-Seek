package com.example.deepseekclient.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DeepSeekChatEventDecoderTest {
    @Test fun decodesDefaultDeltaCommand() {
        val event = DeepSeekChatEventDecoder.decode(
            SseEvent(null, """{"p":"/content","o":"APPEND","v":"hello"}""")
        ) as DeepSeekChatEvent.Delta
        assertEquals("/content", event.path)
        assertEquals("APPEND", event.operation)
        assertEquals("hello", event.value)
    }

    @Test fun decodesReadyEvent() {
        val event = DeepSeekChatEventDecoder.decode(
            SseEvent("ready", """{"request_message_id":7,"response_message_id":8,"model_type":"deepseek","request_content":"hello"}""")
        ) as DeepSeekChatEvent.Ready
        assertEquals(7, event.requestMessageId)
        assertEquals(8, event.responseMessageId)
        assertEquals("deepseek", event.modelType)
        assertEquals("hello", event.requestContent)
    }

    @Test fun decodesTitleAndCloseEvents() {
        val title = DeepSeekChatEventDecoder.decode(SseEvent("title", """{"content":"New title"}"""))
        assertEquals(DeepSeekChatEvent.Title("New title"), title)
        val close = DeepSeekChatEventDecoder.decode(SseEvent("close", """{"click_behavior":"continue"}"""))
        assertEquals(DeepSeekChatEvent.Close("continue"), close)
    }

    @Test fun finishEventDoesNotRequireJsonPayload() {
        assertTrue(DeepSeekChatEventDecoder.decode(SseEvent("finish", "")) is DeepSeekChatEvent.Finished)
    }
}
