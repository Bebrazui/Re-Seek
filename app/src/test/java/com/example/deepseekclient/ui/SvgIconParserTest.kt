package com.example.deepseekclient.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SvgIconParserTest {
    @Test
    fun parsesStrokedPathAndCircleShapes() {
        val svg = """
            <svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 16 16" fill="none" stroke="currentColor" stroke-width="1.35">
              <path d="M11.6 12.6H4.8Z"/>
              <circle cx="8" cy="8" r="2.5"/>
              <rect x="2" y="3" width="10" height="9" rx="1"/>
              <line x1="1" y1="2" x2="14" y2="13"/>
            </svg>
        """.trimIndent()

        val doc = SvgIconParser.parseDocument(svg)
        assertNotNull(doc)
        assertEquals(16f, doc!!.viewportWidth, 0.01f)
        assertEquals(16f, doc.viewportHeight, 0.01f)
        assertEquals(4, doc.shapes.size)
        doc.shapes.forEach { shape ->
            assertFalse(shape.filled)
            assertTrue(shape.stroked)
            assertEquals(1.35f, shape.strokeWidth, 0.01f)
        }
        assertNotNull(SvgIconParser.toImageVector(svg))
    }

    @Test
    fun returnsNullOnMalformedEmptyOrOversizedSvg() {
        assertNull(SvgIconParser.toImageVector(null))
        assertNull(SvgIconParser.toImageVector(""))
        assertNull(SvgIconParser.parseDocument("<svg viewBox=\"0 0 16 16\"></svg>"))
        assertNull(SvgIconParser.parseDocument("not svg"))
        val oversized = "<svg viewBox=\"0 0 16 16\"><path d=\"M0 0 " + "L1 1 ".repeat(5000) + "\"/></svg>"
        assertNull(SvgIconParser.toImageVector(oversized))
    }
}
