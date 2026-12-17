package com.example.deepseekclient.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.deepseekclient.R
import com.example.deepseekclient.data.connectors.ConnectorManifest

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
                    val recRows = recommended.chunked(2)
                    items(recRows, key = { pair -> "rec_" + pair.joinToString("_") { it.id } }) { pair ->
                        ConnectorTileRow(
                            pair = pair,
                            enabledIds = enabledIds,
                            connectedIds = connectedIds,
                            busyConnectorId = busyConnectorId,
                            onRequestToken = ::requestToken,
                            onToggle = onToggle,
                            onDisconnect = onDisconnect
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
                            textAlign = TextAlign.Center
                        )
                    }
                } else {
                    val list = if (normalizedQuery.isEmpty() && recommended.isNotEmpty()) others else filtered
                    val rows = list.chunked(2)
                    items(rows, key = { pair -> pair.joinToString("_") { it.id } }) { pair ->
                        ConnectorTileRow(
                            pair = pair,
                            enabledIds = enabledIds,
                            connectedIds = connectedIds,
                            busyConnectorId = busyConnectorId,
                            onRequestToken = ::requestToken,
                            onToggle = onToggle,
                            onDisconnect = onDisconnect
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
private fun ConnectorTileRow(
    pair: List<ConnectorManifest>,
    enabledIds: Set<String>,
    connectedIds: Set<String>,
    busyConnectorId: String?,
    onRequestToken: (ConnectorManifest) -> Unit,
    onToggle: (String, Boolean) -> Unit,
    onDisconnect: (String) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Max),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        pair.forEach { manifest ->
            ConnectorTile(
                manifest = manifest,
                enabled = manifest.id in enabledIds,
                connected = manifest.id in connectedIds,
                busy = busyConnectorId == manifest.id,
                onConnectClick = {
                    if (manifest.auth.requiresToken && manifest.id !in connectedIds) {
                        onRequestToken(manifest)
                    } else {
                        onToggle(manifest.id, true)
                    }
                },
                onDisconnectClick = { onDisconnect(manifest.id) },
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
            )
        }
        if (pair.size == 1) {
            Spacer(modifier = Modifier.weight(1f))
        }
    }
}

@Composable
private fun ConnectorTile(
    manifest: ConnectorManifest,
    enabled: Boolean,
    connected: Boolean,
    busy: Boolean,
    onConnectClick: () -> Unit,
    onDisconnectClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val du = MaterialTheme.deepUpgrade
    val active = enabled && (!manifest.auth.requiresToken || connected)
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(ThemeTokens.RadiusLg),
        color = du.bgSurface,
        border = BorderStroke(1.dp, if (active) du.borderDefault else du.borderSubtle)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                ConnectorAvatar(manifest = manifest, size = 38.dp)
                Text(
                    text = "v${manifest.version}",
                    color = du.textDim,
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1
                )
            }
            Text(
                text = manifest.name,
                color = du.textPrimary,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = manifest.description.ifBlank { "Без описания" },
                color = du.textMuted,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = true)
            )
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
        shape = RoundedCornerShape(ThemeTokens.RadiusMd),
        color = background,
        border = if (active) BorderStroke(1.dp, du.borderSubtle) else null,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(ThemeTokens.RadiusMd))
            .clickable(enabled = !busy) {
                if (active) onDisconnectClick() else onConnectClick()
            }
    ) {
        Text(
            text = label,
            color = content,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center,
            maxLines = 1,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp)
        )
    }
}

@Composable
private fun ConnectorAvatar(
    manifest: ConnectorManifest,
    size: Dp = 42.dp
) {
    val du = MaterialTheme.deepUpgrade
    val iconRes = when (manifest.id.lowercase()) {
        "github" -> R.drawable.ic_connector_github
        "gmail" -> R.drawable.ic_connector_gmail
        "google_calendar" -> R.drawable.ic_connector_google_calendar
        "notion" -> R.drawable.ic_connector_notion
        "open_meteo" -> R.drawable.ic_connector_open_meteo
        "telegram" -> R.drawable.ic_connector_telegram
        else -> null
    }
    val shape = RoundedCornerShape(ThemeTokens.RadiusMd)
    if (iconRes != null) {
        Image(
            painter = painterResource(id = iconRes),
            contentDescription = manifest.name,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(size)
                .clip(shape)
        )
    } else {
        Surface(
            modifier = Modifier.size(size),
            shape = shape,
            color = du.bgCode,
            border = BorderStroke(1.dp, du.borderSubtle)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = AppIcons.Connectors,
                    contentDescription = manifest.name,
                    tint = du.textPrimary,
                    modifier = Modifier.size(size * 0.52f)
                )
            }
        }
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
                    Text(
                        text = if (manifest.hosts.isNotEmpty()) {
                            "Токен будет привязан к хостам: ${manifest.hosts.joinToString(", ")}"
                        } else {
                            "Хосты не указаны — запросы с токеном будут заблокированы"
                        },
                        color = du.textMuted,
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                    )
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
