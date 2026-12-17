package com.example.deepseekclient.ui

import com.example.deepseekclient.data.AgentToolEvent
import com.example.deepseekclient.data.ChatBlockType
import com.example.deepseekclient.data.ChatStreamBlock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TimelineGroupingTest {
    private val sampleTool = AgentToolEvent(
        tool = "open_meteo.forecast",
        title = "Open-Meteo: Москва",
        summary = "Готово",
        detail = "+14°C",
        ok = true,
        running = false
    )

    @Test
    fun keepsSingleProcessBlockStandaloneAndWrapsMultipleIntoWorkGroup() {
        val singleThink = groupTimelineBlocks(
            listOf(
                ChatStreamBlock(ChatBlockType.THINK, "Мысль"),
                ChatStreamBlock(ChatBlockType.RESPONSE, "Ответ")
            )
        )
        assertEquals(2, singleThink.size)
        assertTrue(singleThink[0] is TimelineItem.SingleProcess)
        assertTrue(singleThink[1] is TimelineItem.Response)

        val singleTool = groupTimelineBlocks(
            listOf(
                ChatStreamBlock(ChatBlockType.TOOL, "", toolEvent = sampleTool),
                ChatStreamBlock(ChatBlockType.RESPONSE, "В Москве +14°C")
            )
        )
        assertEquals(2, singleTool.size)
        assertTrue(singleTool[0] is TimelineItem.SingleProcess)
        assertEquals(ChatBlockType.TOOL, (singleTool[0] as TimelineItem.SingleProcess).block.type)
        assertTrue(singleTool[1] is TimelineItem.Response)

        val multi = groupTimelineBlocks(
            listOf(
                ChatStreamBlock(ChatBlockType.THINK, "Мысль 1"),
                ChatStreamBlock(ChatBlockType.SEARCH, "Поиск 1"),
                ChatStreamBlock(ChatBlockType.THINK, "Мысль 2"),
                ChatStreamBlock(ChatBlockType.RESPONSE, "Итог")
            )
        )
        assertEquals(2, multi.size)
        val work = multi[0] as TimelineItem.WorkGroup
        assertEquals(3, work.entries.size)
        assertEquals(ChatBlockType.THINK, work.entries[0].block.type)
        assertEquals(ChatBlockType.SEARCH, work.entries[1].block.type)
        assertEquals(ChatBlockType.THINK, work.entries[2].block.type)
        assertTrue(multi[1] is TimelineItem.Response)
    }

    @Test
    fun groupsThinkAndToolCallsIntoUnifiedWorkGroup() {
        val items = groupTimelineBlocks(
            listOf(
                ChatStreamBlock(ChatBlockType.THINK, "Нужно узнать погоду"),
                ChatStreamBlock(ChatBlockType.TOOL, "", toolEvent = sampleTool),
                ChatStreamBlock(ChatBlockType.THINK, "Анализ результата"),
                ChatStreamBlock(
                    ChatBlockType.TOOL,
                    "",
                    toolEvent = sampleTool.copy(tool = "memory.save", title = "Сохранить в память")
                ),
                ChatStreamBlock(ChatBlockType.RESPONSE, "Сейчас +14°C.")
            )
        )
        assertEquals(2, items.size)
        val work = items[0] as TimelineItem.WorkGroup
        assertEquals(
            listOf(ChatBlockType.THINK, ChatBlockType.TOOL, ChatBlockType.THINK, ChatBlockType.TOOL),
            work.entries.map { it.block.type }
        )
        assertTrue(items[1] is TimelineItem.Response)
    }
}
