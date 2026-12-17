package com.example.deepseekclient.ui

import com.example.deepseekclient.data.ChatBlockType
import com.example.deepseekclient.data.ChatStreamBlock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TimelineGroupingTest {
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
}
