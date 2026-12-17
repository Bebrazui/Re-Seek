package com.example.deepseekclient.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ThinkingBlockTest {

    @Test
    fun thinkingTapCyclesClosedCompactFullClosed() {
        var state = BlockDisclosureState.Closed
        state = nextThinkingState(state)
        assertEquals(BlockDisclosureState.Compact, state)
        state = nextThinkingState(state)
        assertEquals(BlockDisclosureState.Full, state)
        state = nextThinkingState(state)
        assertEquals(BlockDisclosureState.Closed, state)
    }

    @Test
    fun compactSnippetKeepsNewestTextAndFitsBudget() {
        val text = "first line\nsecond line\nthird line"
        val snippet = compactThinkingSnippet(text, maxChars = 20)

        assertTrue(snippet.endsWith("third line"))
        assertFalse(snippet.contains("first"))
        assertTrue(snippet.length <= 20)
    }

    @Test
    fun compactSnippetTracksLatestStreamedCharacters() {
        val text = "старое начало " + "x".repeat(2500) + " свежий хвост"
        val snippet = compactThinkingSnippet(text)

        assertTrue(snippet.endsWith("свежий хвост"))
        assertFalse(snippet.contains("старое начало"))
        assertTrue(snippet.length <= 1400)
    }

    @Test
    fun compactSnippetTrimsTrailingWhitespace() {
        assertEquals("old\nrecent", compactThinkingSnippet("old\nrecent  \n", maxChars = 100))
        assertEquals("", compactThinkingSnippet("   \n\t", maxChars = 100))
    }

    @Test
    fun chunksPreserveTextAndStayStableWhileStreaming() {
        val first = "a".repeat(5000)
        val firstChunks = chunkTextForDisplay(first, maxChars = 1800)
        assertEquals(first, firstChunks.joinToString(""))

        val extended = first + "b".repeat(300)
        val nextChunks = chunkTextForDisplay(extended, maxChars = 1800)
        assertEquals(extended, nextChunks.joinToString(""))
        assertEquals(firstChunks.dropLast(1), nextChunks.dropLast(1))
    }

    @Test
    fun chunksPreferNewlineBoundariesAndDoNotSplitSurrogatePairs() {
        val withNewlines = buildString {
            repeat(120) { append("строка ").append(it).append('\n') }
        }
        val chunks = chunkTextForDisplay(withNewlines, maxChars = 200)
        assertEquals(withNewlines, chunks.joinToString(""))
        assertTrue(chunks.dropLast(1).all { it.endsWith("\n") })

        val emoji = "a".repeat(1799) + "😀" + "b".repeat(10)
        val emojiChunks = chunkTextForDisplay(emoji, maxChars = 1800)
        assertEquals(emoji, emojiChunks.joinToString(""))
        assertTrue(emojiChunks.first().endsWith("😀"))
    }
}
