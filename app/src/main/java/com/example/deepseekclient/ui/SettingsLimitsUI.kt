package com.example.deepseekclient.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.example.deepseekclient.data.ChatLimitError
import com.example.deepseekclient.data.QuoteSupport
import com.example.deepseekclient.data.ServerChatStatus
import com.example.deepseekclient.data.ServerLimitErrorKind
import com.example.deepseekclient.data.ServerLimitErrorParser
import com.example.deepseekclient.data.ServerQuotaItem
import com.example.deepseekclient.data.TokenStatsSnapshot
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

enum class SettingsSection {
    GENERAL,
    LIVE,
    LIMITS,
    USAGE,
    MEMORY,
    PICKERS
}

@Composable
fun SettingsSection.displayTitle(): String = when (this) {
    SettingsSection.GENERAL -> tr("Основное", "General")
    SettingsSection.LIVE -> tr("Live-режим", "Live mode")
    SettingsSection.LIMITS -> tr("Лимиты", "Limits")
    SettingsSection.USAGE -> tr("Статистика", "Usage")
    SettingsSection.MEMORY -> tr("Память", "Memory")
    SettingsSection.PICKERS -> tr("Выбор файлов", "Pickers")
}

@Composable
fun ChatLimitErrorBanner(
    error: ChatLimitError,
    onOpenLimits: () -> Unit,
    onStartNewChat: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val du = MaterialTheme.deepUpgrade
    val isRu = !LocalIsEnglish.current
    var nowMs by remember(error.resetAtSec) { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(error.resetAtSec) {
        if (error.resetAtSec != null) {
            while (true) {
                delay(30_000L)
                nowMs = System.currentTimeMillis()
            }
        }
    }

    val title = if (isRu) error.titleRu else error.titleEn
    val detail = if (isRu) error.detailRu else error.detailEn
    val resetLine = error.resetAtSec?.let { resetSec ->
        val clock = ServerLimitErrorParser.formatResetClock(resetSec, nowMs)
        val remaining = ServerLimitErrorParser.formatRemainingTime(resetSec, nowMs, isRu)
        if (remaining != null) {
            tr("Сброс в $clock (через $remaining)", "Resets at $clock (in $remaining)")
        } else {
            tr("Сброс в $clock", "Resets at $clock")
        }
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 8.dp),
        shape = RoundedCornerShape(ThemeTokens.RadiusLg),
        color = du.bgSurface,
        border = BorderStroke(1.dp, du.accentDanger.copy(alpha = 0.65f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = AppIcons.AlertCircle,
                    contentDescription = null,
                    tint = du.accentDanger,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = title,
                    color = du.textPrimary,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                error.modelType?.takeIf { it.isNotBlank() }?.let { model ->
                    Text(
                        text = formatModelLabel(model),
                        color = du.textMuted,
                        style = MaterialTheme.typography.labelSmall
                    )
                }
            }

            Text(
                text = detail,
                color = du.textBody,
                style = MaterialTheme.typography.bodySmall
            )

            if (resetLine != null) {
                Text(
                    text = resetLine,
                    color = du.accentDanger,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Medium
                )
            }

            val rawServer = error.serverMessage?.trim()
            if (!rawServer.isNullOrBlank() && rawServer != detail) {
                Text(
                    text = rawServer,
                    color = du.textMuted,
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (error.kind == ServerLimitErrorKind.SESSION_MESSAGE_LIMIT ||
                    error.kind == ServerLimitErrorKind.SESSION_FILE_LIMIT
                ) {
                    TextButton(onClick = {
                        onDismiss()
                        onStartNewChat()
                    }) {
                        Text(tr("Новый чат", "New chat"), color = du.textPrimary)
                    }
                }
                TextButton(onClick = onOpenLimits) {
                    Text(tr("Лимиты", "Limits"), color = du.textPrimary)
                }
                TextButton(onClick = onDismiss) {
                    Text(tr("Скрыть", "Dismiss"), color = du.textMuted)
                }
            }
        }
    }
}

@Composable
internal fun SettingsSectionMenu(
    appLanguage: AppLanguage,
    uiScale: Float,
    serverStatus: ServerChatStatus?,
    loadingServerStatus: Boolean,
    limitsEnabled: Boolean,
    tokenStats: TokenStatsSnapshot,
    autoMemoryCount: Int,
    hasUserMemory: Boolean,
    photoMode: String,
    fileMode: String,
    liveReactionsEnabled: Boolean = false,
    liveReactionsPreparing: Boolean = false,
    liveReactionsReadyCount: Int = 0,
    liveReactionsTotalCount: Int = 0,
    liveReactionsDone: Int = 0,
    onSelect: (SettingsSection) -> Unit
) {
    val du = MaterialTheme.deepUpgrade
    val nowMs = remember(serverStatus) { System.currentTimeMillis() }
    val exhaustedCount = serverStatus?.exhaustedQuotas?.size ?: 0
    val isMuted = serverStatus?.mute?.isActive(nowMs) == true

    val limitsSubtitle = when {
        loadingServerStatus && serverStatus == null -> tr("Проверка статуса сервера...", "Checking server status...")
        isMuted -> tr("Аккаунт временно ограничен сервером", "Account temporarily muted by server")
        exhaustedCount > 0 -> tr("Исчерпано серверных квот: $exhaustedCount", "Exhausted server quotas: $exhaustedCount")
        serverStatus != null && limitsEnabled -> tr("Сервер доступен · локальные лимиты вкл.", "Server available · local limits on")
        serverStatus != null -> tr("Серверных ограничений нет", "No active server limits")
        limitsEnabled -> tr("Локальные лимиты включены", "Local token limits enabled")
        else -> tr("Серверные квоты и локальные пороги", "Server quotas and local budgets")
    }

    val generalSubtitle = buildString {
        append(
            when (appLanguage) {
                AppLanguage.SYSTEM -> tr("Системный", "System")
                AppLanguage.RU -> "Русский"
                AppLanguage.EN -> "English"
            }
        )
        append(" · ")
        append("${(uiScale * 100).toInt()}%")
    }

    val usageSubtitle = if (tokenStats.hasAnyData) {
        tr(
            "${formatCompactTokensPublic(tokenStats.totalTokens)} токенов · ${tokenStats.totalRequests} запр.",
            "${formatCompactTokensPublic(tokenStats.totalTokens)} tokens · ${tokenStats.totalRequests} req"
        )
    } else {
        tr("Расход токенов за 5ч, неделю и месяц", "Token usage for 5h, week, and month")
    }

    val memorySubtitle = when {
        autoMemoryCount > 0 -> tr("Автофактов: $autoMemoryCount", "Auto facts: $autoMemoryCount")
        hasUserMemory -> tr("Заданы заметки о пользователе", "Custom user notes saved")
        else -> tr("Постоянные заметки и автопамять", "Persistent notes and auto-memory")
    }

    val pickersSubtitle = tr(
        "Фото и файлы для вложений",
        "Photo and file pickers for attachments"
    )

    val liveSubtitle = when {
        liveReactionsPreparing -> tr(
            "Подготовка реакций: $liveReactionsDone/$liveReactionsTotalCount",
            "Preparing reactions: $liveReactionsDone/$liveReactionsTotalCount"
        )
        liveReactionsEnabled && liveReactionsTotalCount > 0 && liveReactionsReadyCount == liveReactionsTotalCount -> tr(
            "Быстрые реакции: готово $liveReactionsReadyCount/$liveReactionsTotalCount",
            "Quick reactions: ready $liveReactionsReadyCount/$liveReactionsTotalCount"
        )
        liveReactionsEnabled -> tr(
            "Быстрые реакции: $liveReactionsReadyCount/$liveReactionsTotalCount",
            "Quick reactions: $liveReactionsReadyCount/$liveReactionsTotalCount"
        )
        else -> tr(
            "Быстрые реакции и поддакивания",
            "Quick reactions and backchannels"
        )
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SettingsMenuRow(
            icon = AppIcons.Settings,
            title = SettingsSection.GENERAL.displayTitle(),
            subtitle = generalSubtitle,
            onClick = { onSelect(SettingsSection.GENERAL) }
        )
        SettingsMenuRow(
            icon = AppIcons.VoiceLive,
            title = SettingsSection.LIVE.displayTitle(),
            subtitle = liveSubtitle,
            onClick = { onSelect(SettingsSection.LIVE) }
        )
        SettingsMenuRow(
            icon = AppIcons.Gauge,
            title = SettingsSection.LIMITS.displayTitle(),
            subtitle = limitsSubtitle,
            accentTint = if (isMuted || exhaustedCount > 0) du.accentDanger else null,
            onClick = { onSelect(SettingsSection.LIMITS) }
        )
        SettingsMenuRow(
            icon = AppIcons.BarChart,
            title = SettingsSection.USAGE.displayTitle(),
            subtitle = usageSubtitle,
            onClick = { onSelect(SettingsSection.USAGE) }
        )
        SettingsMenuRow(
            icon = AppIcons.Think,
            title = SettingsSection.MEMORY.displayTitle(),
            subtitle = memorySubtitle,
            onClick = { onSelect(SettingsSection.MEMORY) }
        )
        SettingsMenuRow(
            icon = AppIcons.Folder,
            title = SettingsSection.PICKERS.displayTitle(),
            subtitle = pickersSubtitle,
            onClick = { onSelect(SettingsSection.PICKERS) }
        )
    }
}

@Composable
private fun SettingsMenuRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    accentTint: Color? = null,
    onClick: () -> Unit
) {
    val du = MaterialTheme.deepUpgrade
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(ThemeTokens.RadiusLg))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(ThemeTokens.RadiusLg),
        color = du.bgSurface,
        border = BorderStroke(
            width = 1.dp,
            color = accentTint?.copy(alpha = 0.55f) ?: du.borderSubtle
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(ThemeTokens.RadiusMd))
                    .background(du.bgCode),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accentTint ?: du.textPrimary,
                    modifier = Modifier.size(17.dp)
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = title,
                    color = du.textPrimary,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    color = accentTint ?: du.textMuted,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Icon(
                imageVector = AppIcons.ChevronRight,
                contentDescription = null,
                tint = du.textDim,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

@Composable
internal fun ServerLimitsSectionContent(
    serverStatus: ServerChatStatus?,
    loadingServerStatus: Boolean,
    serverStatusError: String?,
    onRefreshServerStatus: () -> Unit,
    tokenStats: TokenStatsSnapshot,
    limitsEnabled: Boolean,
    limit5hTokens: Long,
    limitDailyTokens: Long,
    limitMonthlyTokens: Long,
    localLimitControls: @Composable () -> Unit
) {
    val du = MaterialTheme.deepUpgrade
    val isRu = !LocalIsEnglish.current
    var nowMs by remember(serverStatus) { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(serverStatus) {
        while (true) {
            delay(30_000L)
            nowMs = System.currentTimeMillis()
        }
    }

    // 1. Server quotas block (/api/v0/chat/status)
    Surface(
        shape = RoundedCornerShape(ThemeTokens.RadiusXl),
        color = du.bgSurface,
        border = BorderStroke(1.dp, du.borderSubtle),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = tr("Серверные лимиты DeepSeek", "DeepSeek server limits"),
                        color = du.textPrimary,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    val checkedLabel = serverStatus?.let {
                        val ts = it.generatedAtSec?.let { sec -> (sec * 1000.0).toLong() } ?: it.fetchedAtMs
                        tr(
                            "Обновлено в ${formatTimeClock(ts)}",
                            "Updated at ${formatTimeClock(ts)}"
                        )
                    } ?: tr("Данные с /api/v0/chat/status", "Live data from /api/v0/chat/status")
                    Text(
                        text = checkedLabel,
                        color = du.textMuted,
                        style = MaterialTheme.typography.labelSmall
                    )
                }

                Surface(
                    shape = RoundedCornerShape(ThemeTokens.RadiusMd),
                    color = du.bgCode,
                    border = BorderStroke(1.dp, du.borderSubtle),
                    modifier = Modifier
                        .clip(RoundedCornerShape(ThemeTokens.RadiusMd))
                        .clickable(enabled = !loadingServerStatus, onClick = onRefreshServerStatus)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (loadingServerStatus) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(13.dp),
                                strokeWidth = 1.6.dp,
                                color = du.textPrimary
                            )
                        } else {
                            Icon(
                                imageVector = AppIcons.Refresh,
                                contentDescription = tr("Обновить", "Refresh"),
                                tint = du.textPrimary,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                        Text(
                            text = tr("Обновить", "Refresh"),
                            color = du.textPrimary,
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                }
            }

            if (serverStatusError != null) {
                Surface(
                    shape = RoundedCornerShape(ThemeTokens.RadiusMd),
                    color = du.bgCode,
                    border = BorderStroke(1.dp, du.accentDanger.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = serverStatusError,
                        color = du.accentDanger,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }

            val mute = serverStatus?.mute
            if (mute != null && mute.isActive(nowMs)) {
                Surface(
                    shape = RoundedCornerShape(ThemeTokens.RadiusMd),
                    color = du.bgCode,
                    border = BorderStroke(1.dp, du.accentDanger.copy(alpha = 0.6f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = tr("Временное ограничение аккаунта", "Account temporarily muted"),
                            color = du.accentDanger,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                        mute.message?.let { msg ->
                            Text(
                                text = msg,
                                color = du.textBody,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        mute.muteUntilSec?.let { untilSec ->
                            val clock = ServerLimitErrorParser.formatResetClock(untilSec, nowMs)
                            val rem = ServerLimitErrorParser.formatRemainingTime(untilSec, nowMs, isRu)
                            Text(
                                text = if (rem != null) {
                                    tr("До $clock (осталось $rem)", "Until $clock ($rem left)")
                                } else {
                                    tr("До $clock", "Until $clock")
                                },
                                color = du.textMuted,
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    }
                }
            }

            val quotas = serverStatus?.quotas.orEmpty()
            if (serverStatus == null && loadingServerStatus) {
                Text(
                    text = tr("Загружаю статус квот...", "Loading quota status..."),
                    color = du.textMuted,
                    style = MaterialTheme.typography.bodySmall
                )
            } else if (quotas.isEmpty()) {
                val okText = if (mute?.isActive(nowMs) == true) {
                    tr("Отдельных исчерпаний по моделям нет.", "No separate per-model quota exhaustions.")
                } else {
                    tr(
                        "Активных серверных ограничений нет. DeepSeek возвращает статус исчерпания по моделям, когда квота достигнута.",
                        "No active server limits. DeepSeek reports per-model exhaustion status once a quota is reached."
                    )
                }
                Surface(
                    shape = RoundedCornerShape(ThemeTokens.RadiusMd),
                    color = du.bgCode,
                    border = BorderStroke(1.dp, du.borderSubtle),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = AppIcons.Check,
                            contentDescription = null,
                            tint = du.accentOk,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = okText,
                            color = du.textBody,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    quotas.forEach { quota ->
                        ServerQuotaRow(quota = quota, nowMs = nowMs, isRu = isRu)
                    }
                }
            }
            serverStatus?.callProbeSummary?.takeIf { it.isNotBlank() }?.let { probe ->
                HorizontalDivider(color = du.borderSubtle)
                Text(
                    text = tr("Доступность звонка", "Call availability"),
                    color = du.textPrimary,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    text = probe,
                    color = du.textMuted,
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace
                )
            }
        }
    }

    // 2. Local token windows & budgets
    Surface(
        shape = RoundedCornerShape(ThemeTokens.RadiusXl),
        color = du.bgSurface,
        border = BorderStroke(1.dp, du.borderSubtle),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = tr("Расход по окнам и локальные пороги", "Window usage and local budgets"),
                color = du.textPrimary,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold
            )

            LimitWindowBar(
                label = tr("Последние 5 часов", "Last 5 hours"),
                used = tokenStats.last5hTokens,
                limit = limit5hTokens,
                enforced = limitsEnabled
            )
            LimitWindowBar(
                label = tr("Сегодня", "Today"),
                used = tokenStats.todayTokens,
                limit = limitDailyTokens,
                enforced = limitsEnabled
            )
            LimitWindowBar(
                label = tr("За месяц", "This month"),
                used = tokenStats.monthTokens,
                limit = limitMonthlyTokens,
                enforced = limitsEnabled
            )

            HorizontalDivider(color = du.borderSubtle)
            localLimitControls()
        }
    }

    // 3. Official client protocol caps reference
    Surface(
        shape = RoundedCornerShape(ThemeTokens.RadiusXl),
        color = du.bgSurface,
        border = BorderStroke(1.dp, du.borderSubtle),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = tr("Ограничения протокола", "Protocol limits"),
                color = du.textPrimary,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold
            )
            ProtocolCapRow(
                label = tr("Контекст истории и файлов", "History & files context"),
                value = "61 440 " + tr("токенов", "tokens")
            )
            ProtocolCapRow(
                label = tr("Файлов на диалог", "Files per chat"),
                value = "50"
            )
            ProtocolCapRow(
                label = tr("Макс. размер файла", "Max file size"),
                value = "100 " + tr("МиБ", "MiB")
            )
            ProtocolCapRow(
                label = tr("Закрепленных чатов", "Pinned chats"),
                value = "99"
            )
        }
    }
}

@Composable
private fun ServerQuotaRow(
    quota: ServerQuotaItem,
    nowMs: Long,
    isRu: Boolean
) {
    val du = MaterialTheme.deepUpgrade
    val statusColor = if (quota.isExhausted) du.accentDanger else du.accentOk
    val statusLabel = if (quota.isExhausted) {
        tr("Исчерпано", "Exhausted")
    } else {
        tr("Доступно", "Available")
    }

    Surface(
        shape = RoundedCornerShape(ThemeTokens.RadiusMd),
        color = du.bgCode,
        border = BorderStroke(
            1.dp,
            if (quota.isExhausted) du.accentDanger.copy(alpha = 0.55f) else du.borderSubtle
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = formatModelLabel(quota.modelType),
                    color = du.textPrimary,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    text = statusLabel,
                    color = statusColor,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold
                )
            }

            val percent = quota.remainingPercent
            if (percent != null && !quota.isExhausted) {
                Text(
                    text = tr("Осталось $percent% дневной квоты", "$percent% of today's quota remaining"),
                    color = if (percent <= 20) du.accentDanger else du.textBody,
                    style = MaterialTheme.typography.bodySmall
                )
                LinearProgressIndicator(
                    progress = { percent / 100f },
                    modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)),
                    color = if (percent <= 20) du.accentDanger else du.textPrimary,
                    trackColor = du.borderSubtle,
                    gapSize = 0.dp,
                    drawStopIndicator = {}
                )
            }

            if (quota.resetAtSec != null && (quota.isExhausted || percent != null)) {
                val clock = ServerLimitErrorParser.formatResetClock(quota.resetAtSec, nowMs)
                val rem = ServerLimitErrorParser.formatRemainingTime(quota.resetAtSec, nowMs, isRu)
                Text(
                    text = if (rem != null) {
                        tr("Сброс в $clock (через $rem)", "Resets at $clock (in $rem)")
                    } else {
                        tr("Сброс в $clock", "Resets at $clock")
                    },
                    color = du.textBody,
                    style = MaterialTheme.typography.labelSmall
                )
            }

            val msg = if (percent != null && !quota.isExhausted) null else quota.message ?: quota.alertDescription ?: quota.alertTitle
            if (!msg.isNullOrBlank()) {
                Text(
                    text = msg,
                    color = du.textMuted,
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
    }
}

@Composable
private fun LimitWindowBar(
    label: String,
    used: Long,
    limit: Long,
    enforced: Boolean
) {
    val du = MaterialTheme.deepUpgrade
    val safeLimit = limit.coerceAtLeast(1L)
    val fraction = (used.toFloat() / safeLimit.toFloat()).coerceIn(0f, 1f)
    val pct = (fraction * 100f).toInt()
    val overLimit = used >= safeLimit
    val barColor = when {
        overLimit && enforced -> du.accentDanger
        fraction >= 0.8f -> du.accentDanger.copy(alpha = 0.75f)
        else -> du.textPrimary
    }

    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                color = du.textBody,
                style = MaterialTheme.typography.bodySmall
            )
            Text(
                text = "${formatCompactTokensPublic(used)} / ${formatCompactTokensPublic(safeLimit)} ($pct%)",
                color = if (overLimit && enforced) du.accentDanger else du.textPrimary,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Medium
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(5.dp)
                .clip(RoundedCornerShape(ThemeTokens.RadiusPill))
                .background(du.bgCode)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(fraction)
                    .height(5.dp)
                    .clip(RoundedCornerShape(ThemeTokens.RadiusPill))
                    .background(barColor)
            )
        }
    }
}

@Composable
private fun ProtocolCapRow(label: String, value: String) {
    val du = MaterialTheme.deepUpgrade
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            color = du.textMuted,
            style = MaterialTheme.typography.bodySmall
        )
        Text(
            text = value,
            color = du.textPrimary,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Medium
        )
    }
}

@Composable
private fun formatModelLabel(modelType: String?): String = when (modelType?.lowercase(Locale.ROOT)) {
    null, "" -> tr("Общая квота", "General quota")
    "deepseek_chat", "chat", "default" -> "DeepSeek Chat"
    "deepseek_reasoner", "reasoner", "r1", "expert" -> "DeepSeek Reasoner"
    "vision" -> "Vision"
    else -> modelType
}

private fun formatTimeClock(epochMs: Long): String {
    val fmt = DateTimeFormatter.ofPattern("HH:mm", Locale.getDefault())
    return fmt.format(Instant.ofEpochMilli(epochMs).atZone(ZoneId.systemDefault()))
}

private fun formatCompactTokensPublic(tokens: Long): String = when {
    tokens < 1_000L -> tokens.toString()
    tokens < 1_000_000L -> {
        val k = kotlin.math.round(tokens / 100f) / 10f
        if (k % 1f == 0f) "${k.toInt()}K" else "${k}K"
    }
    else -> {
        val m = kotlin.math.round(tokens / 100_000f) / 10f
        if (m % 1f == 0f) "${m.toInt()}M" else "${m}M"
    }
}

@Composable
fun QuoteSnippetDialog(
    messageText: String,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val du = MaterialTheme.deepUpgrade
    val segments = remember(messageText) { QuoteSupport.extractSegments(messageText) }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(ThemeTokens.RadiusXl),
            color = du.bgSurface,
            border = BorderStroke(1.dp, du.borderSubtle)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = tr("Выберите фрагмент для цитаты", "Pick a fragment to quote"),
                    color = du.textPrimary,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    segments.forEach { segment ->
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(ThemeTokens.RadiusMd))
                                .clickable { onSelect(segment) },
                            shape = RoundedCornerShape(ThemeTokens.RadiusMd),
                            color = du.bgCode,
                            border = BorderStroke(1.dp, du.borderSubtle)
                        ) {
                            Text(
                                text = segment,
                                color = du.textBody,
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 4,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = { onSelect(messageText.trim()) }) {
                        Text(tr("Цитировать всё", "Quote all"), color = du.textPrimary)
                    }
                    TextButton(onClick = onDismiss) {
                        Text(tr("Отмена", "Cancel"), color = du.textMuted)
                    }
                }
            }
        }
    }
}
