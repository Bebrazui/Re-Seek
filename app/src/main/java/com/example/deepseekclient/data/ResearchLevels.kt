package com.example.deepseekclient.data

/**
 * Discrete Research-depth presets. Level 0 turns Research off; levels 1..4 scale the
 * client-side multi-step pipeline (plan + N search completions + synthesis report).
 */
object ResearchLevels {
    const val MIN_LEVEL = 0
    const val QUICK_LEVEL = 1
    const val STANDARD_LEVEL = 2
    const val DEEP_LEVEL = 3
    const val MAX_LEVEL = 4

    fun clamp(level: Int): Int = level.coerceIn(MIN_LEVEL, MAX_LEVEL)

    fun isActive(level: Int): Boolean = clamp(level) > MIN_LEVEL

    fun progress(level: Int): Float =
        clamp(level).toFloat() / MAX_LEVEL.toFloat()

    /** Total search query budget across all research waves. */
    fun maxSubqueries(level: Int): Int = when (clamp(level)) {
        MIN_LEVEL -> 0
        QUICK_LEVEL -> 3
        STANDARD_LEVEL -> 8
        DEEP_LEVEL -> 16
        else -> 30
    }

    /** Number of queries planned for the initial wave (remaining budget feeds follow-up gap waves). */
    fun initialWaveSize(level: Int): Int = when (clamp(level)) {
        MIN_LEVEL -> 0
        QUICK_LEVEL -> 3
        STANDARD_LEVEL -> 5
        DEEP_LEVEL -> 8
        else -> 12
    }

    /** How many iterative gap-analysis follow-up waves can run after wave 1. */
    fun maxFollowUpWaves(level: Int): Int = when (clamp(level)) {
        MIN_LEVEL, QUICK_LEVEL -> 0
        STANDARD_LEVEL -> 1
        DEEP_LEVEL -> 2
        else -> 3
    }

    /** All active research levels plan targeted subqueries before searching. */
    fun usesPlan(level: Int): Boolean = clamp(level) >= QUICK_LEVEL

    fun labelRu(level: Int): String = when (clamp(level)) {
        MIN_LEVEL -> "Выкл"
        QUICK_LEVEL -> "Быстро"
        STANDARD_LEVEL -> "Стандарт"
        DEEP_LEVEL -> "Глубоко"
        else -> "Максимум"
    }

    fun labelEn(level: Int): String = when (clamp(level)) {
        MIN_LEVEL -> "Off"
        QUICK_LEVEL -> "Quick"
        STANDARD_LEVEL -> "Standard"
        DEEP_LEVEL -> "Deep"
        else -> "Maximum"
    }

    fun descriptionRu(level: Int): String = when (clamp(level)) {
        MIN_LEVEL -> "Research выключен"
        QUICK_LEVEL -> "План и до 3 поисковых запросов"
        STANDARD_LEVEL -> "План, до 8 запросов и 1 волна уточнений"
        DEEP_LEVEL -> "План, до 16 запросов и 2 волны уточнений"
        else -> "План, до 30 запросов и 3 волны уточнений"
    }

    fun descriptionEn(level: Int): String = when (clamp(level)) {
        MIN_LEVEL -> "Research is off"
        QUICK_LEVEL -> "Plan and up to 3 search queries"
        STANDARD_LEVEL -> "Plan, up to 8 queries, and 1 follow-up wave"
        DEEP_LEVEL -> "Plan, up to 16 queries, and 2 follow-up waves"
        else -> "Plan, up to 30 queries, and 3 follow-up waves"
    }
}
