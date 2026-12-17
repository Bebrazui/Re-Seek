package com.example.deepseekclient.ui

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
                content = "[СИСТЕМНАЯ СРЕДА: МОБИЛЬНЫЙ АГЕНТ]\n...\n\n[Запрос пользователя]\nпокажи файлы в /sdcard",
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
                content = "[шаг 2/12]\n[TOOL OUTPUT]\nTOOL=shell STATUS=OK\nDownload\nPictures",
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
        assertEquals(3, mapped.size)
        assertEquals(true, mapped[0].fromUser)
        assertEquals("покажи файлы в /sdcard", mapped[0].text)

        assertEquals(false, mapped[1].fromUser)
        assertEquals("Проверяю.", mapped[1].text)
        assertEquals(1, mapped[1].toolEvents.size)
        assertEquals("ls /sdcard", mapped[1].toolEvents[0].title)
        assertEquals("Готово", mapped[1].toolEvents[0].summary)
        assertEquals("Download\nPictures", mapped[1].toolEvents[0].detail)

        assertEquals(false, mapped[2].fromUser)
        assertEquals("В `/sdcard` есть папки Download и Pictures.", mapped[2].text)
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
