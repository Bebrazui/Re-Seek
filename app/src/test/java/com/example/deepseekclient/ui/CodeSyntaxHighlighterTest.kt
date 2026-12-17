package com.example.deepseekclient.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CodeSyntaxHighlighterTest {

    @Test
    fun keepsOriginalTextAndHighlightsKotlinTokens() {
        val code = "fun greet(name: String) = \"Hi\" // comment\nval n = 42"
        val highlighted = CodeSyntaxHighlighter.highlight(code, "kotlin", isDark = true)

        assertEquals(code, highlighted.text)
        val styled = highlighted.spanStyles.associate {
            code.substring(it.start, it.end) to it.item.color
        }
        assertTrue(styled.containsKey("fun"))
        assertTrue(styled.containsKey("\"Hi\""))
        assertTrue(styled.containsKey("// comment"))
        assertTrue(styled.containsKey("42"))
        assertNotEquals(styled["fun"], styled["\"Hi\""])
        assertNotEquals(styled["fun"], styled["// comment"])
    }

    @Test
    fun highlightsMarkupTagsAttributesAndStrings() {
        val code = "<div class=\"card\">Hello</div>"
        val highlighted = CodeSyntaxHighlighter.highlight(code, "html", isDark = false)

        assertEquals(code, highlighted.text)
        val styledTexts = highlighted.spanStyles.map { code.substring(it.start, it.end) }
        assertTrue("div" in styledTexts)
        assertTrue("class" in styledTexts)
        assertTrue("\"card\"" in styledTexts)
    }

    @Test
    fun highlightsJsonKeysDifferentlyFromValues() {
        val code = "{\"name\": \"value\", \"count\": 3}"
        val highlighted = CodeSyntaxHighlighter.highlight(code, "json", isDark = true)

        assertEquals(code, highlighted.text)
        val styled = highlighted.spanStyles.associate {
            code.substring(it.start, it.end) to it.item.color
        }
        assertTrue(styled.containsKey("\"name\""))
        assertTrue(styled.containsKey("\"value\""))
        assertTrue(styled.containsKey("3"))
        assertNotEquals(styled["\"name\""], styled["\"value\""])
    }

    @Test
    fun handlesPythonCommentsAndTripleQuotedStrings() {
        val code = "def run():\n    \"\"\"doc\"\"\"\n    x = 1  # note"
        val highlighted = CodeSyntaxHighlighter.highlight(code, "python", isDark = true)

        assertEquals(code, highlighted.text)
        val styled = highlighted.spanStyles.associate {
            code.substring(it.start, it.end) to it.item.color
        }
        assertTrue(styled.containsKey("def"))
        assertTrue(styled.containsKey("\"\"\"doc\"\"\""))
        assertTrue(styled.containsKey("# note"))
    }

    @Test
    fun plainAndEmptyCodeAreSafe() {
        assertEquals("just text", CodeSyntaxHighlighter.highlight("just text", "text", true).text)
        assertEquals("", CodeSyntaxHighlighter.highlight("", "kotlin", true).text)
    }
}
