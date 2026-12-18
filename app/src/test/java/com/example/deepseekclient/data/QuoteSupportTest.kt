package com.example.deepseekclient.data

import org.junit.Assert.assertEquals
import org.junit.Test

class QuoteSupportTest {
    @Test
    fun extractsParagraphsAndKeepsCodeFencesIntact() {
        val text = """
            First paragraph line 1
            line 2

            ```kotlin
            fun hello() {

                println("hi")
            }
            ```

            Closing note
        """.trimIndent()

        val segments = QuoteSupport.extractSegments(text)
        assertEquals(3, segments.size)
        assertEquals("First paragraph line 1\nline 2", segments[0])
        assertEquals("```kotlin\nfun hello() {\n\n    println(\"hi\")\n}\n```", segments[1])
        assertEquals("Closing note", segments[2])
    }

    @Test
    fun formatsMultiLineQuoteWithPrompt() {
        val formatted = QuoteSupport.formatQuotedPrompt("Line A\n\nLine B", "Explain this")
        assertEquals("> Line A\n>\n> Line B\n\nExplain this", formatted)
    }
}
