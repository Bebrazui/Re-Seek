package com.example.deepseekclient.ui

import com.example.deepseekclient.data.DeepSeekDeltaReducer
import com.example.deepseekclient.data.SearchCitation
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class SearchCitationTest {
    @Test
    fun extractsCitationsFromSearchFragmentAndResolvesReferenceTags() {
        val fragments = JSONArray().put(
            JSONObject()
                .put("type", "SEARCH")
                .put(
                    "results",
                    JSONArray()
                        .put(
                            JSONObject()
                                .put("cite_index", 1)
                                .put("title", "Kotlin Docs")
                                .put("url", "https://kotlinlang.org/docs")
                                .put("site_name", "kotlinlang.org")
                        )
                        .put(
                            JSONObject()
                                .put("cite_index", 2)
                                .put("title", "Compose Performance")
                                .put("url", "https://developer.android.com/develop/ui/compose/performance")
                        )
                )
        )

        val extracted = DeepSeekDeltaReducer.extractFragments(fragments)
        assertEquals(2, extracted.citations.size)
        assertEquals("kotlinlang.org", extracted.citations[0].siteName)
        assertEquals("developer.android.com", extracted.citations[1].siteName)

        val ref0 = resolveCitation(0, extracted.citations)
        assertNotNull(ref0)
        assertEquals("https://kotlinlang.org/docs", ref0!!.url)

        val cite2 = resolveCitation(2, extracted.citations)
        assertNotNull(cite2)
        assertEquals("https://developer.android.com/develop/ui/compose/performance", cite2!!.url)
    }

    @Test
    fun stripsTrailingIncompleteCitationWhileStreaming() {
        assertEquals("Hello ", stripTrailingIncompleteCitation("Hello [reference:1"))
        assertEquals("Hello ", stripTrailingIncompleteCitation("Hello [citation:"))
        assertEquals("Hello [reference:0]", stripTrailingIncompleteCitation("Hello [reference:0]"))
        assertEquals("Array[0]", stripTrailingIncompleteCitation("Array[0]"))
    }

    @Test
    fun autoExpandsActiveThinkingAndCollapsesWhenResponseStarts() {
        // Active thinking / work group expands automatically when enabled
        assertEquals(
            BlockDisclosureState.Compact,
            resolveEffectiveDisclosureState(null, null, autoExpand = true, active = true, autoState = BlockDisclosureState.Compact)
        )
        assertEquals(
            BlockDisclosureState.Full,
            resolveEffectiveDisclosureState(null, null, autoExpand = true, active = true, autoState = BlockDisclosureState.Full)
        )
        // Once final response starts (active = false), it collapses automatically
        assertEquals(
            BlockDisclosureState.Closed,
            resolveEffectiveDisclosureState(null, null, autoExpand = true, active = false, autoState = BlockDisclosureState.Full)
        )
        // Manual close during streaming wins over auto-expand
        assertEquals(
            BlockDisclosureState.Closed,
            resolveEffectiveDisclosureState(null, BlockDisclosureState.Closed, autoExpand = true, active = true, autoState = BlockDisclosureState.Compact)
        )
        // Disabled setting stays closed
        assertEquals(
            BlockDisclosureState.Closed,
            resolveEffectiveDisclosureState(null, null, autoExpand = false, active = true, autoState = BlockDisclosureState.Compact)
        )
    }
}
