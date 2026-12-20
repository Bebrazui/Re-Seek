package com.example.deepseekclient.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ResearchPromptsTest {
    @Test
    fun researchLevelsScaleUpToThirtyQueriesWithFollowUpWaves() {
        assertEquals(3, ResearchLevels.maxSubqueries(ResearchLevels.QUICK_LEVEL))
        assertEquals(8, ResearchLevels.maxSubqueries(ResearchLevels.STANDARD_LEVEL))
        assertEquals(16, ResearchLevels.maxSubqueries(ResearchLevels.DEEP_LEVEL))
        assertEquals(30, ResearchLevels.maxSubqueries(ResearchLevels.MAX_LEVEL))

        assertTrue(ResearchLevels.usesPlan(ResearchLevels.QUICK_LEVEL))
        assertEquals(0, ResearchLevels.maxFollowUpWaves(ResearchLevels.QUICK_LEVEL))
        assertEquals(1, ResearchLevels.maxFollowUpWaves(ResearchLevels.STANDARD_LEVEL))
        assertEquals(2, ResearchLevels.maxFollowUpWaves(ResearchLevels.DEEP_LEVEL))
        assertEquals(3, ResearchLevels.maxFollowUpWaves(ResearchLevels.MAX_LEVEL))
    }

    @Test
    fun parsePlanSupportsUpToThirtyDistinctSubqueries() {
        val queries = (1..32).map { "\"query $it\"" } + "\"Query 1\""
        val raw = """
            ```json
            {"goal":"Глубокий обзор","outline":["a","b","c"],"subqueries":[${queries.joinToString(",")}],"risks":["r1"]}
            ```
        """.trimIndent()
        val plan = ResearchPrompts.parsePlan(raw, "fallback", maxSubqueries = 30)
        assertTrue(plan.fromModel)
        assertEquals(30, plan.subqueries.size)
        assertEquals("query 1", plan.subqueries.first())
        assertEquals("query 30", plan.subqueries.last())
    }

    @Test
    fun parseGapAnalysisAndClassifyTurnWork() {
        val followUpRaw = """{"done":false,"gaps":["нет свежих цифр"],"subqueries":["bench 2026","pricing 2026","Bench 2026"]}"""
        val followUp = ResearchPrompts.parseGapAnalysis(followUpRaw, maxNewQueries = 5)
        assertFalse(followUp.done)
        assertEquals(listOf("нет свежих цифр"), followUp.gaps)
        assertEquals(listOf("bench 2026", "pricing 2026"), followUp.subqueries)

        val done = ResearchPrompts.parseGapAnalysis("""{"done":true,"gaps":[],"subqueries":["ignored"]}""", maxNewQueries = 5)
        assertTrue(done.done)
        assertTrue(done.subqueries.isEmpty())

        val gapPrompt = ResearchPrompts.gapAnalysisPrompt(
            question = "Вопрос",
            plan = ResearchPrompts.quickPlan("Вопрос"),
            rounds = listOf(ResearchPromptDigest("q1", "notes")),
            maxNewQueries = 4
        )
        assertEquals(ResearchUserTurn.PLAN, ResearchPrompts.classifyUserTurn(gapPrompt))
    }

    @Test
    fun dedupeCitationsAcceptsMoreThanTwentyFourSources() {
        val rounds = (1..4).map { r ->
            (1..12).map { i ->
                SearchCitation(index = i, title = "Src $r-$i", url = "https://example.com/$r/$i", siteName = "example.com")
            }
        }
        val deduped = ResearchPrompts.dedupeCitations(rounds)
        assertEquals(48, deduped.size)
        assertEquals(1, deduped.first().index)
        assertEquals(48, deduped.last().index)
    }
}
