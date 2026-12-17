package com.example.deepseekclient.data

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

class LargeStreamExtractionTest {

    @Test
    fun extractsManyThinkAndResponseChunksInSinglePass() {
        val fragments = JSONArray()
        val expectedThinking = StringBuilder()
        val expectedResponse = StringBuilder()
        repeat(3000) { i ->
            val chunk = "think-$i "
            expectedThinking.append(chunk)
            fragments.put(JSONObject().put("type", "THINK").put("content", chunk))
        }
        repeat(2000) { i ->
            val chunk = "answer-$i "
            expectedResponse.append(chunk)
            fragments.put(JSONObject().put("type", "RESPONSE").put("content", chunk))
        }

        val extracted = DeepSeekDeltaReducer.extractFragments(fragments)

        assertEquals(expectedThinking.toString(), extracted.thinkingText)
        assertEquals(expectedResponse.toString(), extracted.responseText)
        assertEquals(2, extracted.blocks.size)
        assertEquals(ChatBlockType.THINK, extracted.blocks[0].type)
        assertEquals(expectedThinking.toString(), extracted.blocks[0].text)
        assertEquals(ChatBlockType.RESPONSE, extracted.blocks[1].type)
        assertEquals(expectedResponse.toString(), extracted.blocks[1].text)
    }
}
