package com.example.deepseekclient.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CallAndUiBlockTest {
    @Test
    fun parsesValidTrtcCallStartResponse() {
        val json = """
            {
              "code": 0,
              "data": {
                "biz_code": 0,
                "biz_data": {
                  "status": "active",
                  "session_id": "call-1",
                  "chat_session_id": "chat-9",
                  "task_id": "task-7",
                  "room": { "room_id": "room-42", "role": "user" },
                  "connection": { "sdk_app_id": 1400123456, "user_id": "u-1", "user_sig": "sig-abc" },
                  "agent": { "bot_id": "bot-1" },
                  "voice": { "voice_id": "v-1" }
                }
              }
            }
        """.trimIndent()
        val result = DeepSeekCallRepository.parseStartResponse(200, true, json)
        assertTrue(result is CallStartResult.Ready)
        val room = (result as CallStartResult.Ready).room
        assertEquals("call-1", room.sessionId)
        assertEquals("room-42", room.roomId)
        assertEquals(1400123456, room.sdkAppId)
        assertEquals("bot-1", room.botId)
        assertEquals("task-7", room.taskId)
    }

    @Test
    fun rejectsBizErrorFromCallStart() {
        val json = """{"code":0,"data":{"biz_code":403,"biz_msg":"Call disabled"}}"""
        val result = DeepSeekCallRepository.parseStartResponse(200, true, json)
        assertTrue(result is CallStartResult.Rejected)
        assertEquals(403, (result as CallStartResult.Rejected).bizCode)
        assertEquals("Call disabled", result.reason)
    }

    @Test
    fun parsesCallStartBizDataDetail() {
        val json = """{"code":0,"data":{"biz_code":10,"biz_msg":"","biz_data":{"detail":"region blocked"}}}"""
        val result = DeepSeekCallRepository.parseStartResponse(200, true, json)
        assertTrue(result is CallStartResult.Rejected)
        assertEquals(10, (result as CallStartResult.Rejected).bizCode)
        assertEquals("region blocked · сервис звонков недоступен", result.reason)
    }

    @Test
    fun parsesInputUiBlockWithoutTitleAndWithTrailingComma() {
        val text = "Напиши тест\n```ui\n{\"type\":\"input\",\"placeholder\":\"Введите слово\",\"submit\":\"Готово\",}\n```"
        val extracted = ChatUiBlocks.extract(text)
        assertEquals("Напиши тест", extracted.visibleText)
        assertEquals(1, extracted.blocks.size)
        val block = extracted.blocks[0]
        assertEquals(UiBlockKind.INPUT, block.kind)
        assertEquals("Введите слово", block.title)
        assertEquals("Готово", block.submitLabel)
    }

    @Test
    fun splitsThreeInlineUiBlocksInExactPosition() {
        val text = """
            ## Choice
            ```ui
            {"type":"choice","title":"Lang","options":["Python","Rust"]}
            ```
            ## Confirm
            ```ui
            {"type":"confirm","title":"Save?","confirmLabel":"Yes","cancelLabel":"No"}
            ```
            ## Input
            ```ui
            {"type":"input","title":"Var name","placeholder":"user_count","submitLabel":"Ok"}
            ```
            Done.
        """.trimIndent()
        val blocks = ChatUiBlocks.splitIntoBlocks(text, isStreaming = false)
        val types = blocks.map { it.type }
        assertEquals(
            listOf(
                ChatBlockType.RESPONSE,
                ChatBlockType.UI,
                ChatBlockType.RESPONSE,
                ChatBlockType.UI,
                ChatBlockType.RESPONSE,
                ChatBlockType.UI,
                ChatBlockType.RESPONSE
            ),
            types
        )
        assertEquals(UiBlockKind.CHOICE, blocks[1].uiBlock?.kind)
        assertEquals(UiBlockKind.CONFIRM, blocks[3].uiBlock?.kind)
        assertEquals(UiBlockKind.INPUT, blocks[5].uiBlock?.kind)
    }
}
