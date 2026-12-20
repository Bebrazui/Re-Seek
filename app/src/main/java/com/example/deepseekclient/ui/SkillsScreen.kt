package com.example.deepseekclient.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.example.deepseekclient.data.skills.SkillEntry

@Composable
fun SkillsScreen(
    skills: List<SkillEntry>,
    enabledIds: Set<String>,
    errorText: String? = null,
    onToggle: (String, Boolean) -> Unit,
    onRefresh: () -> Unit,
    onAddSkill: (id: String, name: String, description: String, body: String) -> Unit,
    onRemoveCustom: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val du = MaterialTheme.deepUpgrade
    var query by remember { mutableStateOf("") }
    var viewingSkill by remember { mutableStateOf<SkillEntry?>(null) }
    var showAddDialog by remember { mutableStateOf(false) }

    val filtered = remember(skills, query) {
        val q = query.trim()
        if (q.isEmpty()) skills
        else skills.filter {
            it.name.contains(q, ignoreCase = true) ||
                it.id.contains(q, ignoreCase = true) ||
                it.description.contains(q, ignoreCase = true)
        }
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = du.bgPage
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                IconButton(onClick = onDismiss, modifier = Modifier.size(36.dp)) {
                    Icon(
                        imageVector = AppIcons.ArrowBack,
                        contentDescription = tr("Назад", "Back"),
                        tint = du.textPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Text(
                    text = tr("Скиллы", "Skills"),
                    color = du.textPrimary,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = onRefresh, modifier = Modifier.size(36.dp)) {
                    Icon(
                        imageVector = AppIcons.Refresh,
                        contentDescription = tr("Обновить", "Refresh"),
                        tint = du.textMuted,
                        modifier = Modifier.size(18.dp)
                    )
                }
                IconButton(onClick = { showAddDialog = true }, modifier = Modifier.size(36.dp)) {
                    Icon(
                        imageVector = AppIcons.Add,
                        contentDescription = tr("Добавить скилл", "Add skill"),
                        tint = du.textPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            HorizontalDivider(color = du.borderSubtle)

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(ThemeTokens.RadiusMd),
                    color = du.bgSurface,
                    border = BorderStroke(1.dp, du.borderSubtle),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = AppIcons.Search,
                            contentDescription = null,
                            tint = du.textDim,
                            modifier = Modifier.size(15.dp)
                        )
                        Box(modifier = Modifier.weight(1f)) {
                            if (query.isEmpty()) {
                                Text(
                                    text = tr("Поиск по скиллам", "Search skills"),
                                    color = du.textDim,
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                            BasicTextField(
                                value = query,
                                onValueChange = { query = it },
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodySmall.copy(color = du.textPrimary),
                                cursorBrush = SolidColor(du.textPrimary),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        if (query.isNotEmpty()) {
                            Icon(
                                imageVector = AppIcons.Close,
                                contentDescription = tr("Очистить", "Clear"),
                                tint = du.textDim,
                                modifier = Modifier.size(14.dp).clickable { query = "" }
                            )
                        }
                    }
                }

                Text(
                    text = tr(
                        "Включённые скиллы попадают в промпт коротким индексом; полный SKILL.md подгружается по требованию. Папка в Alpine: /app_files/skills/<id>/SKILL.md.",
                        "Enabled skills are listed as a compact index; full SKILL.md loads on demand. Alpine folder: /app_files/skills/<id>/SKILL.md."
                    ),
                    color = du.textMuted,
                    style = MaterialTheme.typography.labelSmall
                )

                if (!errorText.isNullOrBlank()) {
                    Text(
                        text = errorText,
                        color = du.accentDanger,
                        style = MaterialTheme.typography.labelSmall
                    )
                }
            }

            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(start = 14.dp, end = 14.dp, bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (filtered.isEmpty()) {
                    item {
                        Text(
                            text = tr("Скиллов пока нет", "No skills yet"),
                            color = du.textDim,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp)
                        )
                    }
                }
                items(filtered, key = { it.id }) { skill ->
                    val enabled = skill.id in enabledIds
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(ThemeTokens.RadiusLg))
                            .clickable { viewingSkill = skill },
                        shape = RoundedCornerShape(ThemeTokens.RadiusLg),
                        color = du.bgSurface,
                        border = BorderStroke(1.dp, if (enabled) du.borderDefault else du.borderSubtle)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = skill.name,
                                        color = du.textPrimary,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = skill.id,
                                        color = du.textDim,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontFamily = FontFamily.Monospace
                                    )
                                }
                                if (!skill.isBundled) {
                                    IconButton(
                                        onClick = { onRemoveCustom(skill.id) },
                                        modifier = Modifier.size(30.dp)
                                    ) {
                                        Icon(
                                            imageVector = AppIcons.Delete,
                                            contentDescription = tr("Удалить", "Delete"),
                                            tint = du.textMuted,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                                Switch(
                                    checked = enabled,
                                    onCheckedChange = { onToggle(skill.id, it) },
                                    colors = SwitchDefaults.colors(
                                        checkedThumbColor = du.bgPage,
                                        checkedTrackColor = du.textPrimary,
                                        uncheckedThumbColor = du.textMuted,
                                        uncheckedTrackColor = du.bgCode,
                                        uncheckedBorderColor = du.borderDefault
                                    )
                                )
                            }
                            if (skill.description.isNotBlank()) {
                                Text(
                                    text = skill.description,
                                    color = du.textMuted,
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    viewingSkill?.let { skill ->
        Dialog(onDismissRequest = { viewingSkill = null }) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(ThemeTokens.RadiusXl),
                color = du.bgSurface,
                border = BorderStroke(1.dp, du.borderSubtle)
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = skill.name,
                        color = du.textPrimary,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "/app_files/skills/${skill.id}/SKILL.md",
                        color = du.textDim,
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 320.dp)
                            .background(du.bgCode, RoundedCornerShape(ThemeTokens.RadiusMd))
                            .verticalScroll(rememberScrollState())
                            .padding(10.dp)
                    ) {
                        Text(
                            text = skill.body,
                            color = du.textBody,
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        TextButton(onClick = { viewingSkill = null }) {
                            Text(tr("Закрыть", "Close"), color = du.textPrimary)
                        }
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        var idDraft by remember { mutableStateOf("") }
        var nameDraft by remember { mutableStateOf("") }
        var descDraft by remember { mutableStateOf("") }
        var bodyDraft by remember { mutableStateOf("") }
        Dialog(onDismissRequest = { showAddDialog = false }) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(ThemeTokens.RadiusXl),
                color = du.bgSurface,
                border = BorderStroke(1.dp, du.borderSubtle)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = tr("Новый скилл", "New skill"),
                        color = du.textPrimary,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    SkillField(tr("Название", "Name"), nameDraft, { nameDraft = it }, singleLine = true)
                    SkillField(tr("Идентификатор", "ID"), idDraft, { idDraft = it }, singleLine = true)
                    SkillField(tr("Краткое описание", "Short description"), descDraft, { descDraft = it }, singleLine = true)
                    SkillField(tr("Инструкция", "Instructions"), bodyDraft, { bodyDraft = it }, singleLine = false)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End)
                    ) {
                        TextButton(onClick = { showAddDialog = false }) {
                            Text(tr("Отмена", "Cancel"), color = du.textMuted)
                        }
                        TextButton(
                            enabled = nameDraft.isNotBlank() && bodyDraft.isNotBlank(),
                            onClick = {
                                onAddSkill(idDraft, nameDraft, descDraft, bodyDraft)
                                showAddDialog = false
                            }
                        ) {
                            Text(tr("Сохранить", "Save"), color = du.textPrimary)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SkillField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    singleLine: Boolean
) {
    val du = MaterialTheme.deepUpgrade
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = label,
            color = du.textMuted,
            style = MaterialTheme.typography.labelSmall
        )
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(ThemeTokens.RadiusMd),
            color = du.bgCode,
            border = BorderStroke(1.dp, du.borderSubtle)
        ) {
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = singleLine,
                textStyle = MaterialTheme.typography.bodySmall.copy(color = du.textPrimary),
                cursorBrush = SolidColor(du.textPrimary),
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (singleLine) Modifier else Modifier.heightIn(min = 96.dp, max = 180.dp))
                    .padding(horizontal = 10.dp, vertical = 8.dp)
            )
        }
    }
}
