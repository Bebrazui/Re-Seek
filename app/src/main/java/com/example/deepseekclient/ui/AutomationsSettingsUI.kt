package com.example.deepseekclient.ui

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.deepseekclient.automation.AutomationScheduler
import com.example.deepseekclient.data.automation.AutomationRule
import com.example.deepseekclient.data.automation.AutomationScheduleType
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun AutomationsSettingsContent(
    rules: List<AutomationRule>,
    onUpsert: (AutomationRule) -> Unit,
    onToggle: (String, Boolean) -> Unit,
    onRunNow: (String) -> Unit,
    onDelete: (String) -> Unit,
    onOpenSession: (String) -> Unit
) {
    val du = MaterialTheme.deepUpgrade
    var editingRule by remember { mutableStateOf<AutomationRule?>(null) }
    var showEditor by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(ThemeTokens.RadiusLg))
                .clickable {
                    editingRule = null
                    showEditor = true
                },
            shape = RoundedCornerShape(ThemeTokens.RadiusLg),
            color = du.textPrimary
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 11.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = AppIcons.Add,
                    contentDescription = null,
                    tint = du.bgPage,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = tr("Добавить правило", "Add rule"),
                    color = du.bgPage,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Medium
                )
            }
        }

        if (rules.isEmpty()) {
            Text(
                text = tr("Автоматизаций нет", "No automations"),
                color = du.textMuted,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp)
            )
        } else {
            rules.forEach { rule ->
                AutomationRuleCard(
                    rule = rule,
                    onToggle = { enabled -> onToggle(rule.id, enabled) },
                    onEdit = {
                        editingRule = rule
                        showEditor = true
                    },
                    onRunNow = { onRunNow(rule.id) },
                    onOpenSession = {
                        if (rule.lastSessionId.isNotBlank()) onOpenSession(rule.lastSessionId)
                    },
                    onDelete = { onDelete(rule.id) }
                )
            }
        }
    }

    if (showEditor) {
        AutomationRuleEditorDialog(
            initial = editingRule,
            onDismiss = { showEditor = false },
            onSave = { saved ->
                onUpsert(saved)
                showEditor = false
            }
        )
    }
}

@Composable
private fun AutomationRuleCard(
    rule: AutomationRule,
    onToggle: (Boolean) -> Unit,
    onEdit: () -> Unit,
    onRunNow: () -> Unit,
    onOpenSession: () -> Unit,
    onDelete: () -> Unit
) {
    val du = MaterialTheme.deepUpgrade
    val scheduleText = when (rule.scheduleType) {
        AutomationScheduleType.PERIODIC -> tr(
            "Каждые ${rule.intervalMinutes} мин",
            "Every ${rule.intervalMinutes} min"
        )
        AutomationScheduleType.DAILY_TIME -> tr(
            "Ежедневно в %02d:%02d".format(rule.hour, rule.minute),
            "Daily at %02d:%02d".format(rule.hour, rule.minute)
        )
    }
    val statusLine = buildString {
        if (rule.lastRunAtMs > 0L) {
            append(formatAutomationTimestamp(rule.lastRunAtMs))
            if (rule.lastStatus.isNotBlank()) append(" · ")
        }
        append(formatAutomationStatus(rule.lastStatus))
    }

    val modesSummary = buildList {
        if (rule.searchEnabled) add(tr("Поиск", "Search"))
        if (rule.thinkingEnabled) add(tr("Анализ", "Thinking"))
        if (rule.agentEnabled) add(tr("Агент", "Agent"))
    }.joinToString(" · ")
    val metaLine = buildString {
        append(scheduleText)
        if (modesSummary.isNotEmpty()) append(" · ").append(modesSummary)
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(ThemeTokens.RadiusLg))
            .clickable(onClick = onEdit),
        shape = RoundedCornerShape(ThemeTokens.RadiusLg),
        color = du.bgSurfaceSub,
        border = BorderStroke(1.dp, du.borderSubtle)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = rule.title,
                        color = du.textPrimary,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = metaLine,
                        color = du.textMuted,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Switch(
                    checked = rule.enabled,
                    onCheckedChange = onToggle,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = du.bgPage,
                        checkedTrackColor = du.textPrimary,
                        uncheckedThumbColor = du.textMuted,
                        uncheckedTrackColor = du.bgCode,
                        uncheckedBorderColor = du.borderDefault
                    )
                )
            }

            Text(
                text = rule.prompt,
                color = du.textBody,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            if (rule.checkUrl.isNotBlank()) {
                Text(
                    text = rule.checkUrl + if (rule.checkKeyword.isNotBlank()) " · «${rule.checkKeyword}»" else "",
                    color = du.textDim,
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (statusLine.isNotBlank()) {
                Text(
                    text = statusLine,
                    color = if (rule.lastStatus.startsWith("ERR") || rule.lastStatus == "NO_AUTH") du.accentDanger else du.textDim,
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            HorizontalDivider(color = du.borderSubtle)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = onRunNow) {
                        Icon(AppIcons.Play, contentDescription = null, tint = du.textPrimary, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(tr("Запустить", "Run"), color = du.textPrimary, style = MaterialTheme.typography.labelMedium)
                    }
                    if (rule.lastSessionId.isNotBlank()) {
                        TextButton(onClick = onOpenSession) {
                            Text(tr("Открыть чат", "Open chat"), color = du.textMuted, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
                IconButton(onClick = onDelete, modifier = Modifier.size(32.dp)) {
                    Icon(
                        imageVector = AppIcons.Delete,
                        contentDescription = tr("Удалить", "Delete"),
                        tint = du.textDim,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun AutomationRuleEditorDialog(
    initial: AutomationRule?,
    onDismiss: () -> Unit,
    onSave: (AutomationRule) -> Unit
) {
    val du = MaterialTheme.deepUpgrade
    var title by remember(initial) { mutableStateOf(initial?.title.orEmpty()) }
    var prompt by remember(initial) { mutableStateOf(initial?.prompt.orEmpty()) }
    var scheduleType by remember(initial) { mutableStateOf(initial?.scheduleType ?: AutomationScheduleType.DAILY_TIME) }
    var intervalDraft by remember(initial) { mutableStateOf((initial?.intervalMinutes ?: 60).toString()) }
    var hourDraft by remember(initial) { mutableStateOf((initial?.hour ?: 8).toString()) }
    var minuteDraft by remember(initial) { mutableStateOf("%02d".format(initial?.minute ?: 0)) }
    var checkUrl by remember(initial) { mutableStateOf(initial?.checkUrl.orEmpty()) }
    var checkKeyword by remember(initial) { mutableStateOf(initial?.checkKeyword.orEmpty()) }
    var thinking by remember(initial) { mutableStateOf(initial?.thinkingEnabled ?: false) }
    var search by remember(initial) { mutableStateOf(initial?.searchEnabled ?: false) }
    var agent by remember(initial) { mutableStateOf(initial?.agentEnabled ?: false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = du.bgSurface,
        title = {
            Text(
                text = if (initial == null) tr("Новое правило", "New rule") else tr("Правка правила", "Edit rule"),
                color = du.textPrimary
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AutomationField(
                    label = tr("Название", "Title"),
                    value = title,
                    onValueChange = { title = it },
                    placeholder = tr("Утренняя сводка", "Morning digest")
                )
                AutomationField(
                    label = tr("Запрос", "Prompt"),
                    value = prompt,
                    onValueChange = { prompt = it },
                    placeholder = tr("Коротко суммируй новости по...", "Briefly summarize news about..."),
                    singleLine = false
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ScheduleTypeChip(
                        label = tr("По времени", "Daily time"),
                        selected = scheduleType == AutomationScheduleType.DAILY_TIME,
                        onClick = { scheduleType = AutomationScheduleType.DAILY_TIME },
                        modifier = Modifier.weight(1f)
                    )
                    ScheduleTypeChip(
                        label = tr("Интервал", "Interval"),
                        selected = scheduleType == AutomationScheduleType.PERIODIC,
                        onClick = { scheduleType = AutomationScheduleType.PERIODIC },
                        modifier = Modifier.weight(1f)
                    )
                }

                if (scheduleType == AutomationScheduleType.DAILY_TIME) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AutomationField(
                            label = tr("Час", "Hour"),
                            value = hourDraft,
                            onValueChange = { hourDraft = it.filter(Char::isDigit).take(2) },
                            placeholder = "8",
                            keyboardType = KeyboardType.Number,
                            modifier = Modifier.weight(1f)
                        )
                        AutomationField(
                            label = tr("Минуты", "Minute"),
                            value = minuteDraft,
                            onValueChange = { minuteDraft = it.filter(Char::isDigit).take(2) },
                            placeholder = "00",
                            keyboardType = KeyboardType.Number,
                            modifier = Modifier.weight(1f)
                        )
                    }
                } else {
                    AutomationField(
                        label = tr("Интервал, мин (минимум 15)", "Interval, min (minimum 15)"),
                        value = intervalDraft,
                        onValueChange = { intervalDraft = it.filter(Char::isDigit).take(5) },
                        placeholder = "60",
                        keyboardType = KeyboardType.Number
                    )
                }

                AutomationField(
                    label = tr("HTTPS-проверка (необязательно)", "HTTPS pre-check (optional)"),
                    value = checkUrl,
                    onValueChange = { checkUrl = it },
                    placeholder = "https://api.example.com/status"
                )
                AutomationField(
                    label = tr("Ключевое слово проверки", "Check keyword"),
                    value = checkKeyword,
                    onValueChange = { checkKeyword = it },
                    placeholder = tr("Запуск только при совпадении", "Run only when matched")
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(tr("Анализ", "Thinking"), color = du.textBody, style = MaterialTheme.typography.bodySmall)
                    Switch(checked = thinking, onCheckedChange = { thinking = it })
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(tr("Поиск", "Search"), color = du.textBody, style = MaterialTheme.typography.bodySmall)
                    Switch(checked = search, onCheckedChange = { search = it })
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(tr("Агент", "Agent"), color = du.textBody, style = MaterialTheme.typography.bodySmall)
                    Switch(checked = agent, onCheckedChange = { agent = it })
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(tr("Отмена", "Cancel"), color = du.textMuted)
            }
        },
        confirmButton = {
            TextButton(
                enabled = prompt.isNotBlank(),
                onClick = {
                    val rule = (initial ?: AutomationRule(title = title, prompt = prompt)).copy(
                        title = title,
                        prompt = prompt,
                        scheduleType = scheduleType,
                        intervalMinutes = intervalDraft.toIntOrNull() ?: 60,
                        hour = hourDraft.toIntOrNull() ?: 8,
                        minute = minuteDraft.toIntOrNull() ?: 0,
                        checkUrl = checkUrl,
                        checkKeyword = checkKeyword,
                        thinkingEnabled = thinking,
                        searchEnabled = search,
                        agentEnabled = agent,
                        enabled = initial?.enabled ?: true
                    ).normalized()
                    onSave(rule)
                }
            ) {
                Text(tr("Сохранить", "Save"), color = du.textPrimary)
            }
        }
    )
}

@Composable
private fun ScheduleTypeChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val du = MaterialTheme.deepUpgrade
    val shape = RoundedCornerShape(ThemeTokens.RadiusMd)
    Surface(
        modifier = modifier
            .clip(shape)
            .clickable(onClick = onClick),
        shape = shape,
        color = if (selected) du.textPrimary else du.bgCode,
        border = if (selected) null else BorderStroke(1.dp, du.borderSubtle)
    ) {
        Box(
            modifier = Modifier.padding(vertical = 8.dp, horizontal = 8.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                color = if (selected) du.bgPage else du.textBody,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun AutomationField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    singleLine: Boolean = true,
    keyboardType: KeyboardType = KeyboardType.Text,
    modifier: Modifier = Modifier
) {
    val du = MaterialTheme.deepUpgrade
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(text = label, color = du.textMuted, style = MaterialTheme.typography.labelSmall)
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(ThemeTokens.RadiusMd),
            color = du.bgCode,
            border = BorderStroke(1.dp, du.borderSubtle)
        ) {
            Box(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
                if (value.isEmpty()) {
                    Text(
                        text = placeholder,
                        color = du.textDim,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    singleLine = singleLine,
                    keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
                    textStyle = MaterialTheme.typography.bodySmall.copy(color = du.textPrimary),
                    cursorBrush = SolidColor(du.textPrimary),
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(if (!singleLine) Modifier.height(54.dp) else Modifier)
                )
            }
        }
    }
}

private fun formatAutomationTimestamp(ms: Long): String = runCatching {
    DateTimeFormatter.ofPattern("dd.MM HH:mm", Locale.getDefault())
        .withZone(ZoneId.systemDefault())
        .format(Instant.ofEpochMilli(ms))
}.getOrDefault("")

private fun formatAutomationStatus(status: String): String = when {
    status.isBlank() -> ""
    status == "OK" -> AppI18n.s("Выполнено", "Done")
    status == "SKIPPED_UNCHANGED" -> AppI18n.s("Пропущено: без изменений", "Skipped: unchanged")
    status == "SKIPPED_NO_MATCH" -> AppI18n.s("Пропущено: нет совпадения", "Skipped: no match")
    status == "NO_AUTH" -> AppI18n.s("Нужен вход в аккаунт", "Sign-in required")
    status == "INVALID_URL" -> AppI18n.s("Нужен https:// URL", "HTTPS URL required")
    else -> status
}
