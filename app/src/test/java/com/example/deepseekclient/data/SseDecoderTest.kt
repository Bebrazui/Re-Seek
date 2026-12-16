package com.example.deepseekclient.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SseDecoderTest {
    @Test fun dispatchesDataImmediatelyWithTheCurrentEventName() {
        val decoder = SseDecoder()
        assertNull(decoder.acceptLine("event: ready"))
        val event = decoder.acceptLine("data: {\"response_message_id\":42}")!!
        assertEquals("ready", event.event)
        assertEquals("{\"response_message_id\":42}", event.data)
    }

    @Test fun eventNameIsClearedAfterEachDataLine() {
        val decoder = SseDecoder()
        decoder.acceptLine("event: title")
        assertEquals("title", decoder.acceptLine("data: {\"content\":\"A\"}")!!.event)
        assertNull(decoder.acceptLine("data: {\"p\":\"content\",\"o\":\"APPEND\",\"v\":\"B\"}")!!.event)
    }

    @Test fun ignoresCommentsBlankLinesAndUnrecognizedFields() {
        val decoder = SseDecoder()
        assertNull(decoder.acceptLine(": heartbeat"))
        assertNull(decoder.acceptLine("id: 42"))
        assertNull(decoder.acceptLine("retry: 1500"))
        assertNull(decoder.acceptLine("event: close"))
        assertNull(decoder.acceptLine(""))
        assertEquals("close", decoder.acceptLine("data: {\"click_behavior\":null}")!!.event)
    }

    @Test fun eofDoesNotInventAnEvent() {
        val decoder = SseDecoder()
        decoder.acceptLine("event: ready")
        assertNull(decoder.finish())
    }
}
