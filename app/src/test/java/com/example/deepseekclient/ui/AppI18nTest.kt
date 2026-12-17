package com.example.deepseekclient.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppI18nTest {
    @Test
    fun parsesLanguageCodesAndResolvesEnglishFallback() {
        assertEquals(AppLanguage.SYSTEM, AppLanguage.fromCode(null))
        assertEquals(AppLanguage.SYSTEM, AppLanguage.fromCode("unknown"))
        assertEquals(AppLanguage.RU, AppLanguage.fromCode("ru"))
        assertEquals(AppLanguage.EN, AppLanguage.fromCode("EN"))

        assertFalse(AppI18n.resolveIsEnglish(AppLanguage.RU, systemLanguage = "en"))
        assertTrue(AppI18n.resolveIsEnglish(AppLanguage.EN, systemLanguage = "ru"))
        assertFalse(AppI18n.resolveIsEnglish(AppLanguage.SYSTEM, systemLanguage = "ru"))
        assertTrue(AppI18n.resolveIsEnglish(AppLanguage.SYSTEM, systemLanguage = "en"))
        assertTrue(AppI18n.resolveIsEnglish(AppLanguage.SYSTEM, systemLanguage = "de"))
    }
}
