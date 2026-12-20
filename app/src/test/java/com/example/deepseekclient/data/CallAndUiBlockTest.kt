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

    @Test
    fun enableAgentBlockParsesAndResolvesCorrectly() {
        val raw = """
            Для этой задачи нужен терминал.
            ```ui
            {"type":"enable_agent","text":"Включить доступ к Alpine?"}
            ```
        """.trimIndent()
        val extraction = ChatUiBlocks.extract(raw)
        assertEquals(1, extraction.blocks.size)
        val block = extraction.blocks.single()
        assertEquals(UiBlockKind.ENABLE_AGENT, block.kind)
        assertEquals("Включить", block.confirmLabel)
        assertEquals("Отмена", block.cancelLabel)
        assertEquals(
            "Режим агента включён. Продолжай задачу.",
            ChatUiBlocks.promptFor(block, UiBlockAnswer.EnableAgent(accepted = true))
        )
        assertEquals(null, ChatUiBlocks.promptFor(block, UiBlockAnswer.EnableAgent(accepted = false)))
        assertEquals("Агент включён", ChatUiBlocks.displayAnswer(UiBlockAnswer.EnableAgent(accepted = true)))
    }

    @Test
    fun parsesXmlUiTagVariantAndStripsRawJson() {
        val raw = """
            <ui>
            {"type":"enable_agent","title":"Включить режим агента?","text":"Нужен доступ к терминалу (shell) для осмотра контейнера.","confirmLabel":"Включить","cancelLabel":"Отмена"}
            </ui>
        """.trimIndent()
        val extraction = ChatUiBlocks.extract(raw)
        assertEquals("", extraction.visibleText)
        assertEquals(1, extraction.blocks.size)
        val block = extraction.blocks.single()
        assertEquals(UiBlockKind.ENABLE_AGENT, block.kind)
        assertEquals("Нужен доступ к терминалу (shell) для осмотра контейнера.", block.body)
        assertEquals("", ChatUiBlocks.stripForStreaming("<ui>\n{\"type\":\"enable_agent\""))
    }

    @Test
    fun streamingToolMarkupStripperKeepsClosingFenceOfUiBlock() {
        val raw = "```ui\n{\"type\":\"choice\",\"title\":\"Тип?\",\"options\":[\"A\",\"B\"]}\n```"
        val stripped = DeepSeekToolParser.stripMarkup(raw, isStreaming = true)
        assertEquals(raw, stripped)
        val blocks = ChatUiBlocks.splitIntoBlocks(stripped, isStreaming = true)
        assertEquals(1, blocks.size)
        assertEquals(UiBlockKind.CHOICE, blocks.single().uiBlock?.kind)
    }

    @Test
    fun strictParserRequiresJsonToolFenceForAutomation() {
        val plainJson = """
            ```json
            {"tool":"automation.create","title":"Тест","prompt":"Напомни","schedule_type":"periodic","interval_minutes":60}
            ```
        """.trimIndent()
        assertEquals(0, DeepSeekToolParser.extractToolCalls(plainJson, DeepSeekToolParser.AUTOMATION_TOOLS).size)

        val validToolFence = """
            ```json:tool
            {"tool":"automation.create","title":"Тест","prompt":"Напомни","schedule_type":"periodic","interval_minutes":60}
            ```
        """.trimIndent()
        val calls = DeepSeekToolParser.extractToolCalls(validToolFence, DeepSeekToolParser.AUTOMATION_TOOLS)
        assertEquals(1, calls.size)
        assertEquals("automation.create", calls.single().tool)
        assertEquals("", DeepSeekToolParser.stripMarkup(validToolFence, isStreaming = false))
    }
}
