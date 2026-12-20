package com.example.deepseekclient.ui

import com.example.deepseekclient.data.ChatBlockType
import com.example.deepseekclient.data.ChatHistoryMessage
import org.junit.Assert.assertEquals
import org.junit.Test

class ChatHistoryMapperTest {
    @Test
    fun stripsAgentDirectiveAndConvertsToolOutputTurnsIntoToolEvents() {
        val raw = listOf(
            ChatHistoryMessage(
                messageId = 1,
                parentId = null,
                role = "USER",
                content = "[ALPINE LINUX PROOT]\n...\n\n[Запрос пользователя]\nпокажи файлы в /sdcard",
                thinking = "",
                searchSummary = "",
                status = "FINISHED",
                feedback = null
            ),
            ChatHistoryMessage(
                messageId = 2,
                parentId = 1,
                role = "ASSISTANT",
                content = "Проверяю.\n```json:tool\n{\"tool\":\"shell\",\"command\":\"ls /sdcard\"}\n```",
                thinking = "",
                searchSummary = "",
                status = "FINISHED",
                feedback = null
            ),
            ChatHistoryMessage(
                messageId = 3,
                parentId = 2,
                role = "USER",
                content = "[шаг 2/48 · контекст 1420 т (1%) · 3.4с]\n[TOOL OUTPUT]\nTOOL=shell STATUS=OK\nDownload\nPictures",
                thinking = "",
                searchSummary = "",
                status = "FINISHED",
                feedback = null
            ),
            ChatHistoryMessage(
                messageId = 4,
                parentId = 3,
                role = "ASSISTANT",
                content = "В `/sdcard` есть папки Download и Pictures.",
                thinking = "",
                searchSummary = "",
                status = "FINISHED",
                feedback = null
            )
        )

        val mapped = ChatHistoryMapper.toUiMessages(raw)
        assertEquals(2, mapped.size)
        assertEquals(true, mapped[0].fromUser)
        assertEquals("покажи файлы в /sdcard", mapped[0].text)

        val assistant = mapped[1]
        assertEquals(false, assistant.fromUser)
        assertEquals(
            "Проверяю.\n\nВ `/sdcard` есть папки Download и Pictures.",
            assistant.text
        )
        assertEquals(4, assistant.messageId)
        assertEquals(2, assistant.regenerateMessageId)
        assertEquals(1, assistant.parentId)
        assertEquals(1, assistant.toolEvents.size)
        assertEquals("ls /sdcard", assistant.toolEvents[0].title)
        assertEquals("Готово", assistant.toolEvents[0].summary)
        assertEquals("Download\nPictures", assistant.toolEvents[0].detail)
        assertEquals(
            listOf(ChatBlockType.RESPONSE, ChatBlockType.TOOL, ChatBlockType.RESPONSE),
            assistant.blocks.map { it.type }
        )
    }

    @Test
    fun stripsMemoryAndLanguageHeadersFromUserTurn() {
        val raw = listOf(
            ChatHistoryMessage(
                messageId = 10,
                parentId = null,
                role = "USER",
                content = "[ДОЛГОВРЕМЕННАЯ ПАМЯТЬ О ПОЛЬЗОВАТЕЛЕ]\nПишу на Kotlin.\n\n[НАСТРОЙКИ ОТВЕТА]\nОтвечай строго на языке: Русский\n\n[Запрос пользователя]\nКак сделать flow?",
                thinking = "",
                searchSummary = "",
                status = "FINISHED",
                feedback = null
            )
        )
        val mapped = ChatHistoryMapper.toUiMessages(raw)
        assertEquals(1, mapped.size)
        assertEquals("Как сделать flow?", mapped[0].text)
    }

    @Test
    fun stripsReasoningLevelDirectiveFromUserTurn() {
        val raw = listOf(
            ChatHistoryMessage(
                messageId = 14,
                parentId = null,
                role = "USER",
                content = "[УРОВЕНЬ РАССУЖДЕНИЯ: МАКСИМАЛЬНЫЙ]\n" +
                    "Думай максимально глубоко.\n\n[Запрос пользователя]\nСделай калькулятор",
                thinking = "",
                searchSummary = "",
                status = "FINISHED",
                feedback = null
            )
        )
        val mapped = ChatHistoryMapper.toUiMessages(raw)
        assertEquals(1, mapped.size)
        assertEquals("Сделай калькулятор", mapped[0].text)

        val legacyWithoutMarker = listOf(
            ChatHistoryMessage(
                messageId = 15,
                parentId = 14,
                role = "USER",
                content = "[УРОВЕНЬ РАССУЖДЕНИЯ: ОБЫЧНЫЙ]\n" +
                    "Рассуждай в обычном объёме, без намеренного углубления или сокращения.\n\nэто же gc tune",
                thinking = "",
                searchSummary = "",
                status = "FINISHED",
                feedback = null
            )
        )
        val mappedLegacy = ChatHistoryMapper.toUiMessages(legacyWithoutMarker)
        assertEquals(1, mappedLegacy.size)
        assertEquals("это же gc tune", mappedLegacy[0].text)
    }

    @Test
    fun stripsConnectorsOnlyDirectiveFromUserTurn() {
        val raw = listOf(
            ChatHistoryMessage(
                messageId = 11,
                parentId = null,
                role = "USER",
                content = "[КОННЕКТОРЫ]\nПользователь подключил коннекторы.\n\n[Запрос пользователя]\nКакая погода в Москве?",
                thinking = "",
                searchSummary = "",
                status = "FINISHED",
                feedback = null
            )
        )
        val mapped = ChatHistoryMapper.toUiMessages(raw)
        assertEquals(1, mapped.size)
        assertEquals("Какая погода в Москве?", mapped[0].text)
    }

    @Test
    fun stripsVoiceLiveDirectiveAndSpeechMarkerFromUserTurn() {
        val raw = listOf(
            ChatHistoryMessage(
                messageId = 12,
                parentId = null,
                role = "USER",
                content = "[ДОЛГОВРЕМЕННАЯ ПАМЯТЬ О ПОЛЬЗОВАТЕЛЕ]\nПиши по делу.\n\n" +
                    "[НАСТРОЙКИ ОТВЕТА]\nОтвечай строго на языке: Русский\n\n" +
                    "[ГОЛОСОВОЙ LIVE-РЕЖИМ]\nПользователь говорит с тобой голосом.\n\n" +
                    "[Речь пользователя]\nHello",
                thinking = "",
                searchSummary = "",
                status = "FINISHED",
                feedback = null
            ),
            ChatHistoryMessage(
                messageId = 13,
                parentId = 12,
                role = "USER",
                content = "[ГОЛОСОВОЙ LIVE-РЕЖИМ]\nОтвечай кратко.\n\n[Речь пользователя]\nПривет ещё раз",
                thinking = "",
                searchSummary = "",
                status = "FINISHED",
                feedback = null
            )
        )
        val mapped = ChatHistoryMapper.toUiMessages(raw)
        assertEquals(2, mapped.size)
        assertEquals("Hello", mapped[0].text)
        assertEquals("Привет ещё раз", mapped[1].text)
    }

    @Test
    fun stripsCompactDirectiveHeadersFromUserTurn() {
        val raw = listOf(
            ChatHistoryMessage(
                messageId = 20,
                parentId = null,
                role = "USER",
                content = "[UI] Optional end block\n```ui\n{\"type\":\"choice\",\"title\":\"?\",\"options\":[\"A\",\"B\"]}\n```\n\n" +
                    "[ENV] Alpine aarch64 ash/apk, cwd=/root\n\n" +
                    "[MEM] <=20 lasting facts only\n\n[Запрос пользователя]\nпроверь файлы",
                thinking = "",
                searchSummary = "",
                status = "FINISHED",
                feedback = null
            )
        )
        val mapped = ChatHistoryMapper.toUiMessages(raw)
        assertEquals(1, mapped.size)
        assertEquals("проверь файлы", mapped[0].text)
    }

    @Test
    fun mergesConsecutiveToolOnlyStepsIntoUnifiedTimelineWithSvgIcons() {
        val weatherSvg = "<svg viewBox=\"0 0 16 16\"><path d=\"M2 8h12\"/></svg>"
        val raw = listOf(
            ChatHistoryMessage(
                messageId = 20,
                parentId = null,
                role = "USER",
                content = "[Запрос пользователя]\nПогода в Москве?",
                thinking = "",
                searchSummary = "",
                status = "FINISHED",
                feedback = null
            ),
            ChatHistoryMessage(
                messageId = 21,
                parentId = 20,
                role = "ASSISTANT",
                content = "```json:tool\n{\"tool\":\"open_meteo.geocode\",\"name\":\"Moscow\"}\n```",
                thinking = "Найду координаты Москвы.",
                searchSummary = "",
                status = "FINISHED",
                feedback = null
            ),
            ChatHistoryMessage(
                messageId = 22,
                parentId = 21,
                role = "USER",
                content = "[шаг 2/12]\n[TOOL OUTPUT]\nTOOL=open_meteo.geocode STATUS=OK\nlat=55.75, lon=37.61",
                thinking = "",
                searchSummary = "",
                status = "FINISHED",
                feedback = null
            ),
            ChatHistoryMessage(
                messageId = 23,
                parentId = 22,
                role = "ASSISTANT",
                content = "```json:tool\n{\"tool\":\"open_meteo.forecast\",\"lat\":55.75,\"lon\":37.61}\n```",
                thinking = "Теперь запрошу прогноз.",
                searchSummary = "",
                status = "FINISHED",
                feedback = null
            ),
            ChatHistoryMessage(
                messageId = 24,
                parentId = 23,
                role = "USER",
                content = "[шаг 3/12]\n[TOOL OUTPUT]\nTOOL=open_meteo.forecast STATUS=OK\ntemp=+12C",
                thinking = "",
                searchSummary = "",
                status = "FINISHED",
                feedback = null
            ),
            ChatHistoryMessage(
                messageId = 25,
                parentId = 24,
                role = "ASSISTANT",
                content = "В Москве сейчас +12°C.",
                thinking = "",
                searchSummary = "",
                status = "FINISHED",
                feedback = null
            )
        )

        val mapped = ChatHistoryMapper.toUiMessages(raw) { tool ->
            if (tool.startsWith("open_meteo.")) weatherSvg else null
        }
        assertEquals(2, mapped.size)
        val assistant = mapped[1]
        assertEquals("В Москве сейчас +12°C.", assistant.text)
        assertEquals(2, assistant.toolEvents.size)
        assertEquals(weatherSvg, assistant.toolEvents[0].iconSvg)
        assertEquals(
            listOf(
                ChatBlockType.THINK,
                ChatBlockType.TOOL,
                ChatBlockType.THINK,
                ChatBlockType.TOOL,
                ChatBlockType.RESPONSE
            ),
            assistant.blocks.map { it.type }
        )
    }

    @Test
    fun roundTripsCustomPickerConfigs() {
        val original = listOf(
            CustomPickerConfig(
                id = "custom:1234",
                kind = PickerTargetKind.FILE,
                label = "Solid Explorer",
                packageName = "pl.solidexplorer2",
                className = "pl.solidexplorer2.FilePicker",
                action = "android.intent.action.GET_CONTENT"
            )
        )
        val encoded = PickerConfigSerializer.encode(original)
        val decoded = PickerConfigSerializer.decode(encoded)
        assertEquals(original, decoded)
    }
}
