package com.example.deepseekclient.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import java.util.Locale

enum class AppLanguage(val code: String) {
    SYSTEM("system"),
    RU("ru"),
    EN("en");

    companion object {
        fun fromCode(raw: String?): AppLanguage =
            entries.firstOrNull { it.code.equals(raw?.trim(), ignoreCase = true) } ?: SYSTEM
    }
}

object AppI18n {
    @Volatile
    var isEnglish: Boolean = false

    fun resolveIsEnglish(
        lang: AppLanguage,
        systemLanguage: String = Locale.getDefault().language
    ): Boolean = when (lang) {
        AppLanguage.EN -> true
        AppLanguage.RU -> false
        AppLanguage.SYSTEM -> !systemLanguage.equals("ru", ignoreCase = true)
    }

    fun s(ru: String, en: String): String = if (isEnglish) en else ru
}

val LocalIsEnglish = staticCompositionLocalOf { false }

@Composable
fun tr(ru: String, en: String): String = if (LocalIsEnglish.current) en else ru
