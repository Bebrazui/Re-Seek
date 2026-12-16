package com.example.deepseekclient.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.deepseekclient.data.connectors.ConnectorManifest
import kotlin.math.abs

private val ConnectorAvatarColors = listOf(
    Color(0xFF3B82F6),
    Color(0xFF8B5CF6),
    Color(0xFFEC4899),
    Color(0xFFF59E0B),
    Color(0xFF10B981),
    Color(0xFF06B6D4),
    Color(0xFFEF4444),
    Color(0xFF6366F1)
)

/** Компактная кнопка в верхней панели чата. */
@Composable
fun ConnectorsPill(count: Int, onClick: () -> Unit) {
    val du = MaterialTheme.deepUpgrade
    Surface(
        shape = RoundedCornerShape(ThemeTokens.RadiusPill),
        color = du.bgSurface,
        border = BorderStroke(1.dp, du.borderDefault),
        modifier = Modifier.clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                imageVector = AppIcons.Connectors,
                contentDescription = null,
                tint = du.textMuted,
                modifier = Modifier.size(13.dp)
            )
            Text(
                text = "Коннекторы",
                color = du.textBody,
                style = MaterialTheme.typography.labelSmall
            )
            if (count > 0) {
                Box(
                    modifier = Modifier
                        .size(14.dp)
                        .clip(CircleShape)
                        .background(du.textPrimary),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = count.toString(),
                        color = du.bgPage,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}

@Composable
fun ConnectorsScreen(
    connectors: List<ConnectorManifest>,
    enabledIds: Set<String>,
    connectedIds: Set<String>,
    busyConnectorId: String?,
    onToggle: (String, Boolean) -> Unit,
    onConnect: (String, String) -> Unit,
    onDisconnect: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val du = MaterialTheme.deepUpgrade
    var query by remember { mutableStateOf("") }
    var tokenTarget by remember { mutableStateOf<ConnectorManifest?>(null) }
    var tokenValue by remember { mutableStateOf("") }

    fun requestToken(manifest: ConnectorManifest) {
        tokenValue = ""
        tokenTarget = manifest
    }

    val normalizedQuery = query.trim().lowercase()
    val filtered = remember(connectors, normalizedQuery) {
        if (normalizedQuery.isEmpty()) {
            connectors
        } else {
            connectors.filter { manifest ->
                manifest.name.lowercase().contains(normalizedQuery) ||
                    manifest.description.lowercase().contains(normalizedQuery)
            }
        }
    }
    val recommended = filtered.filter { it.recommended }
    val others = filtered.filter { !it.recommended }

    Surface(modifier = Modifier.fillMaxSize(), color = du.bgPage) {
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
                        contentDescription = "Назад",
                        tint = du.textPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Text(
                    text = "Коннекторы",
                    color = du.textPrimary,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
            }

            ConnectorSearchField(
                query = query,
                onQueryChange = { query = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 10.dp)
            )

            HorizontalDivider(color = du.borderSubtle)

            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (normalizedQuery.isEmpty() && recommended.isNotEmpty()) {
                    item { ConnectorSectionLabel("Рекомендуемые") }
                    items(recommended, key = { "rec_${it.id}" }) { manifest ->
                        ConnectorCard(
                            manifest = manifest,
                            enabled = manifest.id in enabledIds,
                            connected = manifest.id in connectedIds,
                            busy = busyConnectorId == manifest.id,
                            onConnectClick = {
                                if (manifest.auth.requiresToken && manifest.id !in connectedIds) {
                                    requestToken(manifest)
                                } else {
                                    onToggle(manifest.id, true)
                                }
                            },
                            onDisconnectClick = { onDisconnect(manifest.id) }
                        )
                    }
                    if (others.isNotEmpty()) {
                        item {
                            Spacer(modifier = Modifier.height(6.dp))
                            ConnectorSectionLabel("Все коннекторы")
                        }
                    }
                }

                if (filtered.isEmpty()) {
                    item {
                        Text(
                            text = if (connectors.isEmpty()) "Коннекторы не установлены" else "Ничего не найдено",
                            color = du.textMuted,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 40.dp),
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center
                        )
                    }
                } else {
                    val list = if (normalizedQuery.isEmpty() && recommended.isNotEmpty()) others else filtered
                    items(list, key = { it.id }) { manifest ->
                        ConnectorCard(
                            manifest = manifest,
                            enabled = manifest.id in enabledIds,
                            connected = manifest.id in connectedIds,
                            busy = busyConnectorId == manifest.id,
                            onConnectClick = {
                                if (manifest.auth.requiresToken && manifest.id !in connectedIds) {
                                    requestToken(manifest)
                                } else {
                                    onToggle(manifest.id, true)
                                }
                            },
                            onDisconnectClick = { onDisconnect(manifest.id) }
                        )
                    }
                }
            }
        }
    }

    tokenTarget?.let { target ->
        ConnectorTokenDialog(
            manifest = target,
            value = tokenValue,
            onValueChange = { tokenValue = it },
            onDismiss = { tokenTarget = null },
            onSubmit = {
                val token = tokenValue.trim()
                if (token.isNotEmpty()) {
                    tokenTarget = null
                    onConnect(target.id, token)
                }
            }
        )
    }
}

@Composable
private fun ConnectorSearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val du = MaterialTheme.deepUpgrade
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(ThemeTokens.RadiusMd),
        color = du.bgCode,
        border = BorderStroke(1.dp, du.borderSubtle)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = AppIcons.Search,
                contentDescription = null,
                tint = du.textMuted,
                modifier = Modifier.size(14.dp)
            )
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodySmall.copy(color = du.textPrimary),
                cursorBrush = SolidColor(du.textPrimary),
                modifier = Modifier.weight(1f),
                decorationBox = { inner ->
                    Box {
                        if (query.isEmpty()) {
                            Text(
                                text = "Поиск коннекторов",
                                color = du.textDim,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        inner()
                    }
                }
            )
            if (query.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .size(18.dp)
                        .clip(CircleShape)
                        .clickable { onQueryChange("") },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = AppIcons.Close,
                        contentDescription = "Очистить",
                        tint = du.textMuted,
                        modifier = Modifier.size(11.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun ConnectorSectionLabel(text: String) {
    val du = MaterialTheme.deepUpgrade
    Text(
        text = text.uppercase(),
        color = du.textDim,
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.Medium,
        modifier = Modifier.padding(top = 2.dp, bottom = 2.dp)
    )
}

@Composable
private fun ConnectorCard(
    manifest: ConnectorManifest,
    enabled: Boolean,
    connected: Boolean,
    busy: Boolean,
    onConnectClick: () -> Unit,
    onDisconnectClick: () -> Unit
) {
    val du = MaterialTheme.deepUpgrade
    val active = enabled && (!manifest.auth.requiresToken || connected)
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(ThemeTokens.RadiusLg),
        color = du.bgSurface,
        border = BorderStroke(1.dp, if (active) du.borderDefault else du.borderSubtle)
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ConnectorAvatar(manifest)
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = manifest.name,
                        color = du.textPrimary,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "v${manifest.version}",
                        color = du.textDim,
                        style = MaterialTheme.typography.labelSmall
                    )
                }
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = manifest.description.ifBlank { "Без описания" },
                    color = du.textMuted,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.width(10.dp))
            ConnectorActionButton(
                active = active,
                busy = busy,
                onConnectClick = onConnectClick,
                onDisconnectClick = onDisconnectClick
            )
        }
    }
}

@Composable
private fun ConnectorActionButton(
    active: Boolean,
    busy: Boolean,
    onConnectClick: () -> Unit,
    onDisconnectClick: () -> Unit
) {
    val du = MaterialTheme.deepUpgrade
    val label = when {
        busy -> "…"
        active -> "Отключить"
        else -> "Подключить"
    }
    val background = if (active) du.bgCode else du.textPrimary
    val content = if (active) du.textMuted else du.bgPage
    Surface(
        shape = RoundedCornerShape(ThemeTokens.RadiusPill),
        color = background,
        border = if (active) BorderStroke(1.dp, du.borderSubtle) else null,
        modifier = Modifier
            .clip(RoundedCornerShape(ThemeTokens.RadiusPill))
            .clickable(enabled = !busy) {
                if (active) onDisconnectClick() else onConnectClick()
            }
    ) {
        Text(
            text = label,
            color = content,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
        )
    }
}

@Composable
private fun ConnectorAvatar(manifest: ConnectorManifest) {
    val du = MaterialTheme.deepUpgrade
    val color = remember(manifest.id) {
        ConnectorAvatarColors[abs(manifest.id.hashCode()) % ConnectorAvatarColors.size]
    }
    val initials = remember(manifest.name) {
        manifest.name
            .split(' ', '-', '_')
            .filter { it.isNotBlank() }
            .take(2)
            .map { it.first().uppercaseChar() }
            .joinToString("")
            .ifBlank { "?" }
    }
    Box(
        modifier = Modifier
            .size(42.dp)
            .clip(RoundedCornerShape(ThemeTokens.RadiusMd))
            .background(color.copy(alpha = if (du.isDark) 0.22f else 0.14f)),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = initials,
            color = color,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun ConnectorTokenDialog(
    manifest: ConnectorManifest,
    value: String,
    onValueChange: (String) -> Unit,
    onDismiss: () -> Unit,
    onSubmit: () -> Unit
) {
    val du = MaterialTheme.deepUpgrade
    val hint = when {
        manifest.auth.type.contains("oauth", ignoreCase = true) -> {
            "Вставьте access token с доступом к ${manifest.name}."
        }
        manifest.auth.type.equals("bot_token", true) ->
            "Вставьте токен бота из @BotFather."
        manifest.auth.type.equals("bearer_paste", true) ->
            "Вставьте personal access token сервиса."
        else -> "Вставьте токен доступа."
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(ThemeTokens.RadiusXl),
            color = du.bgSurface,
            border = BorderStroke(1.dp, du.borderDefault)
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    ConnectorAvatar(manifest)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Подключить ${manifest.name}",
                            color = du.textPrimary,
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            text = hint,
                            color = du.textMuted,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }

                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(ThemeTokens.RadiusMd),
                    color = du.bgCode,
                    border = BorderStroke(1.dp, du.borderSubtle)
                ) {
                    BasicTextField(
                        value = value,
                        onValueChange = onValueChange,
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodySmall.copy(
                            color = du.textPrimary,
                            fontFamily = FontFamily.Monospace
                        ),
                        cursorBrush = SolidColor(du.textPrimary),
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 11.dp),
                        decorationBox = { inner ->
                            Box {
                                if (value.isEmpty()) {
                                    Text(
                                        text = "Вставьте токен…",
                                        color = du.textDim,
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }
                                inner()
                            }
                        }
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = onDismiss) {
                        Text(
                            text = "Отмена",
                            color = du.textMuted,
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Surface(
                        shape = RoundedCornerShape(ThemeTokens.RadiusPill),
                        color = if (value.isNotBlank()) du.textPrimary else du.bgSurfaceSub,
                        modifier = Modifier
                            .clip(RoundedCornerShape(ThemeTokens.RadiusPill))
                            .clickable(enabled = value.isNotBlank(), onClick = onSubmit)
                    ) {
                        Text(
                            text = "Сохранить",
                            color = if (value.isNotBlank()) du.bgPage else du.textDim,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                        )
                    }
                }
            }
        }
    }
}
