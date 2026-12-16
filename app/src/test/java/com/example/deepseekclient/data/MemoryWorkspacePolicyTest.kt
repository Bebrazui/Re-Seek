package com.example.deepseekclient.data

import com.example.deepseekclient.ui.ArtifactDetector
import com.example.deepseekclient.ui.ArtifactKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MemoryWorkspacePolicyTest {

    @Test
    fun upsertDeduplicatesAndCapsFactLength() {
        val first = MemoryFactPolicy.upsertFact(
            existing = emptyList(),
            rawFact = "   Пользователь   пишет   на Kotlin и Compose  ",
            nowMs = 100L
        )
        assertNotNull(first.savedFact)
        assertEquals("Пользователь пишет на Kotlin и Compose", first.savedFact!!.text)
        assertEquals(1, first.facts.size)

        val dup = MemoryFactPolicy.upsertFact(
            existing = first.facts,
            rawFact = "пользователь пишет на kotlin и compose",
            nowMs = 200L
        )
        assertTrue(dup.replacedExisting)
        assertEquals(1, dup.facts.size)
        assertEquals(200L, dup.facts.single().updatedAtMs)
    }

    @Test
    fun upsertEvictsOldestBeyondMaxFactsAndTotalChars() {
        var facts = emptyList<MemoryFact>()
        for (i in 1..20) {
            facts = MemoryFactPolicy.upsertFact(
                existing = facts,
                rawFact = "Важный факт номер $i о проекте пользователя",
                nowMs = i.toLong()
            ).facts
        }
        assertEquals(MemoryFactPolicy.MAX_FACTS, facts.size)
        assertTrue(MemoryFactPolicy.totalChars(facts) <= MemoryFactPolicy.MAX_TOTAL_CHARS)
        assertTrue(facts.first().text.contains("номер 5"))
        assertTrue(facts.last().text.contains("номер 20"))
    }

    @Test
    fun forgetMatchesSubstringAndTokens() {
        var facts = emptyList<MemoryFact>()
        facts = MemoryFactPolicy.upsertFact(facts, "Предпочитает тёмную тему в редакторе", 1L).facts
        facts = MemoryFactPolicy.upsertFact(facts, "Основной сервер работает на порту 8080", 2L).facts

        val (afterForget, removed) = MemoryFactPolicy.forgetFacts(facts, "сервер 8080")
        assertEquals(1, removed)
        assertEquals(1, afterForget.size)
        assertEquals("Предпочитает тёмную тему в редакторе", afterForget.single().text)
    }

    @Test
    fun extractsMemoryToolCallsAndSanitizesWorkspaceDir() {
        assertEquals("ws_test_123", sanitizeWorkspaceDirName("  ws/test:123!! "))

        val raw = """
            Хорошо, запомнил ваш стек.
            ```json:tool
            {"tool":"memory.save","fact":"Пишет мобильный клиент на Jetpack Compose"}
            ```
        """.trimIndent()
        val calls = DeepSeekToolParser.extractToolCalls(raw, DeepSeekToolParser.MEMORY_TOOLS)
        assertEquals(1, calls.size)
        assertEquals("memory.save", calls[0].tool)
        assertEquals("Хорошо, запомнил ваш стек.", DeepSeekToolParser.stripMarkup(raw, isStreaming = false))
    }

    @Test
    fun artifactDetectorRecognizesHtmlAndSvg() {
        assertEquals(ArtifactKind.HTML, ArtifactDetector.detect("html", "<div>Hi</div>"))
        assertEquals(ArtifactKind.SVG, ArtifactDetector.detect("", "  <svg viewBox='0 0 10 10'></svg>"))
        assertEquals(ArtifactKind.HTML, ArtifactDetector.detect("", "<!DOCTYPE html><html></html>"))
        assertNull(ArtifactDetector.detect("kotlin", "fun main() {}"))
    }
}
