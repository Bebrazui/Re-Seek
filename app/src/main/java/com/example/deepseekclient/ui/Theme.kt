package com.example.deepseekclient.ui

import android.content.Context
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.deepseekclient.R
import com.example.deepseekclient.data.ReasoningLevels
import com.example.deepseekclient.data.ResearchLevels
import com.example.deepseekclient.data.TokenEconomy

object ThemeTokens {
    val Success = Color(0xFF10B981)

    val SpacingXs = 4.dp
    val SpacingSm = 8.dp
    val SpacingMd = 12.dp
    val SpacingLg = 16.dp
    val SpacingXl = 20.dp

    val RadiusSm = 7.dp
    val RadiusMd = 10.dp
    val RadiusLg = 14.dp
    val RadiusXl = 18.dp
    val RadiusPill = 999.dp

    val IconSm = 16.dp
    val IconMd = 20.dp
    val CaptchaHeight = 500.dp
}

@Immutable
data class DeepUpgradePalette(
    val isDark: Boolean,
    val bgPage: Color,
    val bgSidebar: Color,
    val bgSurface: Color,
    val bgSurfaceSub: Color,
    val bgHover: Color,
    val bgActive: Color,
    val bgCode: Color,
    val textPrimary: Color,
    val textBody: Color,
    val textMuted: Color,
    val textDim: Color,
    val borderSubtle: Color,
    val borderDefault: Color,
    val borderFocus: Color,
    val accent: Color,
    val accentSoft: Color,
    val accentText: Color,
    val accentWarn: Color,
    val accentDanger: Color,
    val accentOk: Color
)

val DarkDeepUpgradePalette = DeepUpgradePalette(
    isDark = true,
    bgPage = Color(0xFF0E0E0E),
    bgSidebar = Color(0xFF151515),
    bgSurface = Color(0xFF1C1C1C),
    bgSurfaceSub = Color(0xFF242424),
    bgHover = Color(0xFF2B2B2B),
    bgActive = Color(0xFF323232),
    bgCode = Color(0xFF111111),
    textPrimary = Color(0xFFF2F2F2),
    textBody = Color(0xFFD6D6D6),
    textMuted = Color(0xFF8E8E8E),
    textDim = Color(0xFF626262),
    borderSubtle = Color(0x0EFFFFFF),
    borderDefault = Color(0x1CFFFFFF),
    borderFocus = Color(0xFF525252),
    accent = Color(0xFFD4D4D4),
    accentSoft = Color(0x17FFFFFF),
    accentText = Color(0xFFF2F2F2),
    accentWarn = Color(0xFFD97706),
    accentDanger = Color(0xFFDC2626),
    accentOk = Color(0xFF10B981)
)

val LightDeepUpgradePalette = DeepUpgradePalette(
    isDark = false,
    bgPage = Color(0xFFFAFAFA),
    bgSidebar = Color(0xFFF2F2F2),
    bgSurface = Color(0xFFFFFFFF),
    bgSurfaceSub = Color(0xFFEBEBEB),
    bgHover = Color(0xFFE2E2E2),
    bgActive = Color(0xFFD7D7D7),
    bgCode = Color(0xFFF4F4F4),
    textPrimary = Color(0xFF171717),
    textBody = Color(0xFF262626),
    textMuted = Color(0xFF525252),
    textDim = Color(0xFF737373),
    borderSubtle = Color(0x12000000),
    borderDefault = Color(0x24000000),
    borderFocus = Color(0xFF525252),
    accent = Color(0xFF262626),
    accentSoft = Color(0x12000000),
    accentText = Color(0xFF171717),
    accentWarn = Color(0xFFD97706),
    accentDanger = Color(0xFFDC2626),
    accentOk = Color(0xFF059669)
)

val LocalDeepUpgradeColors = staticCompositionLocalOf { DarkDeepUpgradePalette }

val MaterialTheme.deepUpgrade: DeepUpgradePalette
    @Composable
    @ReadOnlyComposable
    get() = LocalDeepUpgradeColors.current

val OnestFontFamily = FontFamily(
    Font(R.font.onest_regular, FontWeight.Normal),
    Font(R.font.onest_medium, FontWeight.Medium),
    Font(R.font.onest_semibold, FontWeight.SemiBold),
    Font(R.font.onest_bold, FontWeight.Bold)
)

private val DeepUpgradeTypography = Typography(
    titleLarge = TextStyle(fontFamily = OnestFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 24.sp, lineHeight = 30.sp),
    titleMedium = TextStyle(fontFamily = OnestFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 17.sp, lineHeight = 22.sp),
    titleSmall = TextStyle(fontFamily = OnestFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, lineHeight = 20.sp),
    bodyLarge = TextStyle(fontFamily = OnestFontFamily, fontWeight = FontWeight.Normal, fontSize = 16.5.sp, lineHeight = 25.sp),
    bodyMedium = TextStyle(fontFamily = OnestFontFamily, fontWeight = FontWeight.Normal, fontSize = 15.5.sp, lineHeight = 24.5.sp),
    bodySmall = TextStyle(fontFamily = OnestFontFamily, fontWeight = FontWeight.Normal, fontSize = 13.5.sp, lineHeight = 19.5.sp),
    labelLarge = TextStyle(fontFamily = OnestFontFamily, fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 19.sp),
    labelMedium = TextStyle(fontFamily = OnestFontFamily, fontWeight = FontWeight.Medium, fontSize = 13.sp, lineHeight = 17.sp),
    labelSmall = TextStyle(fontFamily = OnestFontFamily, fontWeight = FontWeight.Medium, fontSize = 11.5.sp, lineHeight = 15.sp)
)

class DeepSeekUiPrefs(context: Context) {
    private val prefs = context.getSharedPreferences("deepseek_ui_prefs", Context.MODE_PRIVATE)

    fun isDarkTheme(): Boolean = prefs.getBoolean(KEY_DARK_THEME, true)

    fun setDarkTheme(dark: Boolean) {
        prefs.edit().putBoolean(KEY_DARK_THEME, dark).apply()
    }

    fun isAgentAutoApprove(): Boolean = prefs.getBoolean(KEY_AUTO_APPROVE, false)

    fun setAgentAutoApprove(autoApprove: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_APPROVE, autoApprove).apply()
    }

    fun agentTimeoutSec(): Int = prefs.getInt(KEY_COMMAND_TIMEOUT_SEC, 30).coerceIn(5, 600)

    fun setAgentTimeoutSec(seconds: Int) {
        prefs.edit().putInt(KEY_COMMAND_TIMEOUT_SEC, seconds.coerceIn(5, 600)).apply()
    }

    fun responseLanguage(): String = prefs.getString(KEY_RESPONSE_LANGUAGE, "").orEmpty()

    fun setResponseLanguage(language: String) {
        prefs.edit().putString(KEY_RESPONSE_LANGUAGE, language.trim()).apply()
    }

    fun userMemory(): String = prefs.getString(KEY_USER_MEMORY, "").orEmpty()

    fun setUserMemory(memory: String) {
        val capped = TokenEconomy.clampPromptText(memory, TokenEconomy.MAX_USER_MEMORY_CHARS)
        prefs.edit().putString(KEY_USER_MEMORY, capped).apply()
    }

    fun photoPickerMode(): String = prefs.getString(KEY_PHOTO_PICKER_MODE, PickerModeIds.SYSTEM) ?: PickerModeIds.SYSTEM

    fun setPhotoPickerMode(mode: String) {
        prefs.edit().putString(KEY_PHOTO_PICKER_MODE, mode).apply()
    }

    fun filePickerMode(): String = prefs.getString(KEY_FILE_PICKER_MODE, PickerModeIds.SYSTEM) ?: PickerModeIds.SYSTEM

    fun setFilePickerMode(mode: String) {
        prefs.edit().putString(KEY_FILE_PICKER_MODE, mode).apply()
    }

    fun customPickers(): List<CustomPickerConfig> =
        PickerConfigSerializer.decode(prefs.getString(KEY_CUSTOM_PICKERS, "").orEmpty())

    fun setCustomPickers(list: List<CustomPickerConfig>) {
        prefs.edit().putString(KEY_CUSTOM_PICKERS, PickerConfigSerializer.encode(list)).apply()
    }

    fun uiScale(): Float = prefs.getFloat(KEY_UI_SCALE, 1.0f).coerceIn(0.80f, 1.25f)

    fun setUiScale(scale: Float) {
        prefs.edit().putFloat(KEY_UI_SCALE, scale.coerceIn(0.80f, 1.25f)).apply()
    }

    fun appLanguage(): AppLanguage =
        AppLanguage.fromCode(prefs.getString(KEY_APP_LANGUAGE, AppLanguage.SYSTEM.code))

    fun setAppLanguage(language: AppLanguage) {
        prefs.edit().putString(KEY_APP_LANGUAGE, language.code).apply()
    }

    fun tokenEconomyEnabled(): Boolean = prefs.getBoolean(KEY_TOKEN_ECONOMY, true)

    fun setTokenEconomyEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_TOKEN_ECONOMY, enabled).apply()
    }

    fun conciseAnswers(): Boolean = prefs.getBoolean(KEY_CONCISE_ANSWERS, false)

    fun setConciseAnswers(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_CONCISE_ANSWERS, enabled).apply()
    }

    fun tokenLimitsEnabled(): Boolean = prefs.getBoolean(KEY_TOKEN_LIMITS_ENABLED, false)

    fun setTokenLimitsEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_TOKEN_LIMITS_ENABLED, enabled).apply()
    }

    fun tokenLimit5h(): Long = prefs.getLong(KEY_TOKEN_LIMIT_5H, TokenEconomy.DEFAULT_TOKEN_LIMIT_5H)
        .coerceIn(TokenEconomy.MIN_TOKEN_LIMIT, TokenEconomy.MAX_TOKEN_LIMIT)

    fun setTokenLimit5h(tokens: Long) {
        prefs.edit()
            .putLong(KEY_TOKEN_LIMIT_5H, tokens.coerceIn(TokenEconomy.MIN_TOKEN_LIMIT, TokenEconomy.MAX_TOKEN_LIMIT))
            .apply()
    }

    fun tokenLimitDaily(): Long = prefs.getLong(KEY_TOKEN_LIMIT_DAILY, TokenEconomy.DEFAULT_TOKEN_LIMIT_DAILY)
        .coerceIn(TokenEconomy.MIN_TOKEN_LIMIT, TokenEconomy.MAX_TOKEN_LIMIT)

    fun setTokenLimitDaily(tokens: Long) {
        prefs.edit()
            .putLong(KEY_TOKEN_LIMIT_DAILY, tokens.coerceIn(TokenEconomy.MIN_TOKEN_LIMIT, TokenEconomy.MAX_TOKEN_LIMIT))
            .apply()
    }

    fun tokenLimitMonthly(): Long = prefs.getLong(KEY_TOKEN_LIMIT_MONTHLY, TokenEconomy.DEFAULT_TOKEN_LIMIT_MONTHLY)
        .coerceIn(TokenEconomy.MIN_TOKEN_LIMIT, TokenEconomy.MAX_TOKEN_LIMIT)

    fun setTokenLimitMonthly(tokens: Long) {
        prefs.edit()
            .putLong(KEY_TOKEN_LIMIT_MONTHLY, tokens.coerceIn(TokenEconomy.MIN_TOKEN_LIMIT, TokenEconomy.MAX_TOKEN_LIMIT))
            .apply()
    }

    fun toolResultDelayMs(): Int = prefs.getInt(KEY_TOOL_RESULT_DELAY_MS, TokenEconomy.DEFAULT_TOOL_RESULT_DELAY_MS)
        .coerceIn(0, TokenEconomy.MAX_TOOL_RESULT_DELAY_MS)

    fun setToolResultDelayMs(delayMs: Int) {
        prefs.edit()
            .putInt(KEY_TOOL_RESULT_DELAY_MS, delayMs.coerceIn(0, TokenEconomy.MAX_TOOL_RESULT_DELAY_MS))
            .apply()
    }

    fun reasoningLevel(): Int =
        prefs.getInt(KEY_REASONING_LEVEL, ReasoningLevels.DEFAULT_LEVEL)
            .coerceIn(ReasoningLevels.MIN_LEVEL, ReasoningLevels.MAX_LEVEL)

    fun setReasoningLevel(level: Int) {
        prefs.edit()
            .putInt(KEY_REASONING_LEVEL, ReasoningLevels.clamp(level))
            .apply()
    }

    fun researchLevel(): Int =
        prefs.getInt(KEY_RESEARCH_LEVEL, ResearchLevels.MIN_LEVEL)
            .coerceIn(ResearchLevels.MIN_LEVEL, ResearchLevels.MAX_LEVEL)

    fun setResearchLevel(level: Int) {
        prefs.edit()
            .putInt(KEY_RESEARCH_LEVEL, ResearchLevels.clamp(level))
            .apply()
    }

    fun isAutoExpandThinking(): Boolean = prefs.getBoolean(KEY_AUTO_EXPAND_THINKING, true)

    fun setAutoExpandThinking(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_EXPAND_THINKING, enabled).apply()
    }

    fun isLiveReactionsEnabled(): Boolean = prefs.getBoolean(KEY_LIVE_REACTIONS_ENABLED, false)

    fun setLiveReactionsEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_LIVE_REACTIONS_ENABLED, enabled).apply()
    }

    fun savedSessionTokens(sessionId: String): Long {
        if (sessionId.isBlank()) return 0L
        return tokenPrefs.getLong(sessionId, 0L).coerceAtLeast(0L)
    }

    fun saveSessionTokens(sessionId: String, tokens: Long) {
        if (sessionId.isBlank() || tokens <= 0L) return
        val current = tokenPrefs.getLong(sessionId, 0L)
        if (tokens <= current) return
        val editor = tokenPrefs.edit().putLong(sessionId, tokens)
        if (tokenPrefs.all.size > MAX_SAVED_SESSION_TOKENS) {
            // Keep cache bounded without blocking UI.
            val dropKeys = tokenPrefs.all.keys.take(tokenPrefs.all.size - MAX_SAVED_SESSION_TOKENS + 20)
            dropKeys.forEach { if (it != sessionId) editor.remove(it) }
        }
        editor.apply()
    }

    fun removeSessionTokens(sessionId: String) {
        if (sessionId.isBlank()) return
        tokenPrefs.edit().remove(sessionId).apply()
    }

    fun clearSessionTokens() {
        tokenPrefs.edit().clear().apply()
    }

    private val tokenPrefs = context.getSharedPreferences("deepseek_session_tokens", Context.MODE_PRIVATE)

    private companion object {
        const val KEY_DARK_THEME = "dark_theme"
        const val KEY_AUTO_APPROVE = "agent_auto_approve"
        const val KEY_COMMAND_TIMEOUT_SEC = "agent_timeout_sec"
        const val KEY_RESPONSE_LANGUAGE = "response_language"
        const val KEY_USER_MEMORY = "user_memory"
        const val KEY_PHOTO_PICKER_MODE = "photo_picker_mode"
        const val KEY_FILE_PICKER_MODE = "file_picker_mode"
        const val KEY_CUSTOM_PICKERS = "custom_pickers_json"
        const val KEY_UI_SCALE = "ui_scale"
        const val KEY_APP_LANGUAGE = "app_language"
        const val KEY_TOKEN_ECONOMY = "token_economy_enabled"
        const val KEY_CONCISE_ANSWERS = "concise_answers"
        const val KEY_TOKEN_LIMITS_ENABLED = "token_limits_enabled"
        const val KEY_TOKEN_LIMIT_5H = "token_limit_5h"
        const val KEY_TOKEN_LIMIT_DAILY = "token_limit_daily"
        const val KEY_TOKEN_LIMIT_MONTHLY = "token_limit_monthly"
        const val KEY_TOOL_RESULT_DELAY_MS = "tool_result_delay_ms"
        const val KEY_REASONING_LEVEL = "reasoning_level"
        const val KEY_RESEARCH_LEVEL = "research_level"
        const val KEY_AUTO_EXPAND_THINKING = "auto_expand_thinking"
        const val KEY_LIVE_REACTIONS_ENABLED = "live_reactions_enabled"
        const val MAX_SAVED_SESSION_TOKENS = 250
    }
}

@Composable
fun DeepSeekTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    val palette = if (darkTheme) DarkDeepUpgradePalette else LightDeepUpgradePalette

    val colorScheme = if (darkTheme) {
        darkColorScheme(
            primary = palette.textPrimary,
            onPrimary = palette.bgPage,
            background = palette.bgPage,
            onBackground = palette.textPrimary,
            surface = palette.bgSurface,
            onSurface = palette.textPrimary,
            surfaceVariant = palette.bgSurfaceSub,
            onSurfaceVariant = palette.textMuted,
            secondaryContainer = palette.bgSurface,
            onSecondaryContainer = palette.textPrimary,
            outline = palette.borderDefault,
            outlineVariant = palette.borderSubtle,
            error = palette.accentDanger
        )
    } else {
        lightColorScheme(
            primary = palette.textPrimary,
            onPrimary = palette.bgPage,
            background = palette.bgPage,
            onBackground = palette.textPrimary,
            surface = palette.bgSurface,
            onSurface = palette.textPrimary,
            surfaceVariant = palette.bgSurfaceSub,
            onSurfaceVariant = palette.textMuted,
            secondaryContainer = palette.bgSurfaceSub,
            onSecondaryContainer = palette.textPrimary,
            outline = palette.borderDefault,
            outlineVariant = palette.borderSubtle,
            error = palette.accentDanger
        )
    }

    CompositionLocalProvider(LocalDeepUpgradeColors provides palette) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = DeepUpgradeTypography,
            content = content
        )
    }
}
