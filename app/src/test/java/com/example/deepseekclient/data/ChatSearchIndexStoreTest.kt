package com.example.deepseekclient.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatSearchIndexStoreTest {

    @Test
    fun findsExactPhraseAndMultiWordMentionsWithSnippets() {
        val entries = mapOf(
            "s1" to listOf(
                IndexedMessageSnippet(fromUser = true, text = "Настрой @gmail коннектор для писем"),
                IndexedMessageSnippet(fromUser = false, text = "Готово, @gmail подключён к поиску.")
            ),
            "s2" to listOf(
                IndexedMessageSnippet(fromUser = true, text = "Нужен рефакторинг проекта на Kotlin и Jetpack Compose")
            )
        )

        val mentionMatches = ChatSearchIndexStore.searchInEntries(entries, "@gmail")
        assertEquals(1, mentionMatches.size)
        val hit = mentionMatches["s1"]!!
        assertEquals(2, hit.matchCount)
        assertTrue(hit.fromUser)
        assertTrue(hit.snippet.contains("@gmail"))

        val multiTokenMatches = ChatSearchIndexStore.searchInEntries(entries, "kotlin compose")
        assertEquals(1, multiTokenMatches.size)
        assertTrue(multiTokenMatches.containsKey("s2"))
        assertFalse(multiTokenMatches.containsKey("s1"))
    }

    @Test
    fun skipsSingleCharQueriesAndRespectsCandidateFilter() {
        val entries = mapOf(
            "s1" to listOf(IndexedMessageSnippet(fromUser = true, text = "alpha beta")),
            "s2" to listOf(IndexedMessageSnippet(fromUser = false, text = "beta gamma"))
        )
        assertTrue(ChatSearchIndexStore.searchInEntries(entries, "a").isEmpty())
        val scoped = ChatSearchIndexStore.searchInEntries(entries, "beta", candidateSessionIds = listOf("s2"))
        assertEquals(setOf("s2"), scoped.keys)
    }
}
