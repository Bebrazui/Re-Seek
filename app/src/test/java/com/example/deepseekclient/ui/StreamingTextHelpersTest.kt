package com.example.deepseekclient.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamingTextHelpersTest {

    @Test
    fun pacerAdvancesSmoothlyAndClampsToTarget() {
        val next = computeNextStreamShown(shown = 10f, target = 20, dtSec = 0.016f)
        assertTrue(next > 10f && next < 20f)

        val fast = computeNextStreamShown(shown = 10f, target = 300, dtSec = 0.016f)
        assertTrue(fast > next)

        assertEquals(20f, computeNextStreamShown(shown = 19.9f, target = 20, dtSec = 0.05f), 0.001f)
        assertEquals(5f, computeNextStreamShown(shown = 12f, target = 5, dtSec = 0.016f), 0.001f)
    }

    @Test
    fun splitStableMarkdownPrefixRespectsCodeFences() {
        val fenced = "Intro\n\n```kotlin\nval a = 1\n\nval b = 2\n```\n\nTail paragraph"
        val (stable, tail) = splitStableMarkdownPrefix(fenced)
        assertEquals("Intro\n\n```kotlin\nval a = 1\n\nval b = 2\n```\n\n", stable)
        assertEquals("Tail paragraph", tail)

        val openFence = "Intro\n\n```kotlin\nval a = 1\n\nval b = 2"
        val (s2, t2) = splitStableMarkdownPrefix(openFence)
        assertEquals("Intro\n\n", s2)
        assertEquals("```kotlin\nval a = 1\n\nval b = 2", t2)

        val single = "Only one paragraph without breaks"
        val (s3, t3) = splitStableMarkdownPrefix(single)
        assertEquals("", s3)
        assertEquals(single, t3)
    }

    @Test
    fun tailWordFadeStylesTrailingWordsIncreasingly() {
        val src = AnnotatedString("Раз два три четыре пять шесть")
        val faded = applyTailWordFade(src, Color.White, tailWords = 4)
        assertEquals(src.text, faded.text)
        assertEquals(4, faded.spanStyles.size)

        val ordered = faded.spanStyles.sortedBy { it.start }
        assertTrue(ordered[0].item.color.alpha > ordered[1].item.color.alpha)
        assertTrue(ordered[1].item.color.alpha > ordered[2].item.color.alpha)
        assertTrue(ordered[2].item.color.alpha > ordered[3].item.color.alpha)
        assertEquals("шесть", faded.text.substring(ordered[3].start, ordered[3].end))
    }

    @Test
    fun tailWordFadeLeavesShortTextUntouched() {
        val short = AnnotatedString("Ок")
        val result = applyTailWordFade(short, Color.White)
        assertEquals(0, result.spanStyles.size)
    }
}
