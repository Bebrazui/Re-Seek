package com.example.deepseekclient.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReasoningLevelsTest {
    @Test
    fun defaultLevelHasNoDirectiveUnlessResetRequested() {
        assertEquals("", ReasoningLevels.directive(ReasoningLevels.DEFAULT_LEVEL))
        assertTrue(
            ReasoningLevels.directive(ReasoningLevels.DEFAULT_LEVEL, includeDefault = true)
                .startsWith("[УРОВЕНЬ РАССУЖДЕНИЯ: ОБЫЧНЫЙ]")
        )
    }

    @Test
    fun clampsOutOfRangeLevelsAndOrdersDirectives() {
        assertEquals(ReasoningLevels.MIN_LEVEL, ReasoningLevels.clamp(-5))
        assertEquals(ReasoningLevels.MAX_LEVEL, ReasoningLevels.clamp(99))
        assertEquals(0f, ReasoningLevels.progress(-1), 0.0001f)
        assertEquals(0.5f, ReasoningLevels.progress(2), 0.0001f)
        assertEquals(1f, ReasoningLevels.progress(10), 0.0001f)

        assertTrue(ReasoningLevels.directive(0).contains("МИНИМАЛЬНЫЙ"))
        assertTrue(ReasoningLevels.directive(1).contains("НИЗКИЙ"))
        assertTrue(ReasoningLevels.directive(3).contains("ВЫСОКИЙ"))
        assertTrue(ReasoningLevels.directive(4).contains("МАКСИМАЛЬНЫЙ"))
        assertTrue(ReasoningLevels.directive(4).contains("Пройди по шагам"))
        assertTrue(ReasoningLevels.directive(4).contains("Только после этого дай финальный ответ"))
        assertEquals("Максимум", ReasoningLevels.labelRu(4))
        assertEquals("Balanced", ReasoningLevels.labelEn(2))
    }
}
