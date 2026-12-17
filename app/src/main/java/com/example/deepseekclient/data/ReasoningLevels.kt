package com.example.deepseekclient.data

/**
 * Discrete reasoning-depth presets. The value is a behavioural prompt hint sent to the model
 * (not a hard API reasoning budget). Level 2 is the neutral default without extra directive.
 */
object ReasoningLevels {
    const val MIN_LEVEL = 0
    const val LOW_LEVEL = 1
    const val DEFAULT_LEVEL = 2
    const val HIGH_LEVEL = 3
    const val MAX_LEVEL = 4

    fun clamp(level: Int): Int = level.coerceIn(MIN_LEVEL, MAX_LEVEL)

    fun progress(level: Int): Float =
        (clamp(level) - MIN_LEVEL).toFloat() / (MAX_LEVEL - MIN_LEVEL).toFloat()

    fun labelRu(level: Int): String = when (clamp(level)) {
        MIN_LEVEL -> "Минимум"
        LOW_LEVEL -> "Низко"
        DEFAULT_LEVEL -> "Обычно"
        HIGH_LEVEL -> "Высоко"
        else -> "Максимум"
    }

    fun labelEn(level: Int): String = when (clamp(level)) {
        MIN_LEVEL -> "Minimal"
        LOW_LEVEL -> "Low"
        DEFAULT_LEVEL -> "Balanced"
        HIGH_LEVEL -> "High"
        else -> "Maximum"
    }

    /**
     * Prompt directive for [level]. The balanced level has no directive on a fresh chat;
     * when [includeDefault] is true it emits a short reset so a previously sent stronger
     * directive in the same conversation is overridden.
     */
    fun directive(level: Int, includeDefault: Boolean = false): String = when (clamp(level)) {
        MIN_LEVEL -> "[УРОВЕНЬ РАССУЖДЕНИЯ: МИНИМАЛЬНЫЙ]\n" +
            "Думай минимально даже если задача сложная: без перебора вариантов и самопроверки, " +
            "сразу дай рабочий ответ."
        LOW_LEVEL -> "[УРОВЕНЬ РАССУЖДЕНИЯ: НИЗКИЙ]\n" +
            "Рассуждай кратко: только ключевые шаги и один быстрый риск-чек, затем сразу ответ."
        DEFAULT_LEVEL -> if (includeDefault) {
            "[УРОВЕНЬ РАССУЖДЕНИЯ: ОБЫЧНЫЙ]\n" +
                "Рассуждай в обычном объёме, без намеренного углубления или сокращения."
        } else {
            ""
        }
        HIGH_LEVEL -> "[УРОВЕНЬ РАССУЖДЕНИЯ: ВЫСОКИЙ]\n" +
            "Думай подробнее обычного: рассмотри варианты решения, выяви edge-cases и риски, " +
            "проверь логические ошибки и уязвимости, затем дай финальный ответ."
        else -> "[УРОВЕНЬ РАССУЖДЕНИЯ: МАКСИМАЛЬНЫЙ]\n" +
            "Думай максимально глубоко, даже если задача кажется простой. " +
            "Пройди по шагам: " +
            "1) рассмотри все возможные варианты решения и альтернативные подходы; " +
            "2) выяви edge-cases, граничные условия и неочевидные сценарии использования; " +
            "3) проверь решение на возможные проблемы: логические ошибки, узкие места производительности, " +
            "некорректную обработку входных данных; " +
            "4) оцени уязвимости: инъекции, утечки данных, небезопасные допущения, ошибки валидации; " +
            "5) проведи самопроверку результата — перечитай ответ и убедись, что он полный, корректный " +
            "и не противоречит условию; " +
            "6) заранее продумай исправления для найденных проблем и уязвимостей. " +
            "Только после этого дай финальный ответ."
    }
}
