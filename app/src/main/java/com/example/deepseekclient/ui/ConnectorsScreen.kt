package com.example.deepseekclient.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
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
import com.example.deepseekclient.data.connectors.PendingConnectorImport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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
                text = tr("Коннекторы", "Connectors"),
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
    bundledIds: Set<String> = emptySet(),
    enabledIds: Set<String>,
    connectedIds: Set<String>,
    busyConnectorId: String?,
    importBusy: Boolean = false,
    importError: String? = null,
    pendingImport: PendingConnectorImport? = null,
    onToggle: (String, Boolean) -> Unit,
    onConnect: (String, String) -> Unit,
    onDisconnect: (String) -> Unit,
    onImportUrl: (String) -> Unit = {},
    onImportZip: (ByteArray, String) -> Unit = { _, _ -> },
    onConfirmImport: () -> Unit = {},
    onDismissImport: () -> Unit = {},
    onAddMcpServer: (String, String, String) -> Unit = { _, _, _ -> },
    onRemoveCustom: (String) -> Unit = {},
    onDismiss: () -> Unit
) {
    val du = MaterialTheme.deepUpgrade
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var tokenTarget by remember { mutableStateOf<ConnectorManifest?>(null) }
    var tokenValue by remember { mutableStateOf("") }
    var showAddDialog by remember { mutableStateOf(false) }
    var importUrl by remember { mutableStateOf("") }
    var localZipError by remember { mutableStateOf<String?>(null) }

    val zipPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        localZipError = null
        scope.launch {
            val bytes = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                }.getOrNull()
            }
            if (bytes == null) {
                localZipError = AppI18n.s("Не удалось открыть ZIP-файл", "Could not open ZIP file")
            } else {
                onImportZip(bytes, uri.lastPathSegment ?: "connector.zip")
            }
        }
    }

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
                        contentDescription = tr("Назад", "Back"),
                        tint = du.textPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Text(
                    text = tr("Коннекторы", "Connectors"),
                    color = du.textPrimary,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                IconButton(
                    onClick = {
                        localZipError = null
                        onDismissImport()
                        showAddDialog = true
                    },
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        imageVector = AppIcons.Add,
                        contentDescription = tr("Добавить коннектор", "Add connector"),
                        tint = du.textPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                }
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
                    item { ConnectorSectionLabel(tr("Рекомендуемые", "Recommended")) }
                    val recRows = recommended.chunked(2)
                    items(recRows, key = { pair -> "rec_" + pair.joinToString("_") { it.id } }) { pair ->
                        ConnectorTileRow(
                            pair = pair,
                            bundledIds = bundledIds,
                            enabledIds = enabledIds,
                            connectedIds = connectedIds,
                            busyConnectorId = busyConnectorId,
                            onRequestToken = ::requestToken,
                            onToggle = onToggle,
                            onDisconnect = onDisconnect,
                            onRemoveCustom = onRemoveCustom
                        )
                    }
                    if (others.isNotEmpty()) {
                        item {
                            Spacer(modifier = Modifier.height(6.dp))
                            ConnectorSectionLabel(tr("Все коннекторы", "All connectors"))
                        }
                    }
                }

                if (filtered.isEmpty()) {
                    item {
                        Text(
                            text = if (connectors.isEmpty()) {
                                tr("Коннекторы не установлены", "No connectors installed")
                            } else {
                                tr("Ничего не найдено", "Nothing found")
                            },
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
                            bundledIds = bundledIds,
                            enabledIds = enabledIds,
                            connectedIds = connectedIds,
                            busyConnectorId = busyConnectorId,
                            onRequestToken = ::requestToken,
                            onToggle = onToggle,
                            onDisconnect = onDisconnect,
                            onRemoveCustom = onRemoveCustom
                        )
                    }
                }
            }
        }
    }

    if (showAddDialog && pendingImport == null) {
        AddConnectorDialog(
            urlValue = importUrl,
            onUrlChange = { importUrl = it },
            busy = importBusy,
            error = localZipError ?: importError,
            onSubmitUrl = { onImportUrl(importUrl) },
            onAddMcp = { name, url, token ->
                onAddMcpServer(name, url, token)
                showAddDialog = false
            },
            onPickZip = {
                zipPickerLauncher.launch(
                    arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream")
                )
            },
            onDismiss = {
                if (!importBusy) {
                    showAddDialog = false
                    localZipError = null
                    onDismissImport()
                }
            }
        )
    }

    pendingImport?.let { preview ->
        ConnectorImportPreviewDialog(
            preview = preview,
            busy = importBusy,
            error = importError,
            onConfirm = {
                showAddDialog = false
                onConfirmImport()
            },
            onDismiss = {
                if (!importBusy) onDismissImport()
            }
        )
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
                                text = tr("Поиск коннекторов", "Search connectors"),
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
                        contentDescription = tr("Очистить", "Clear"),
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
    bundledIds: Set<String>,
    enabledIds: Set<String>,
    connectedIds: Set<String>,
    busyConnectorId: String?,
    onRequestToken: (ConnectorManifest) -> Unit,
    onToggle: (String, Boolean) -> Unit,
    onDisconnect: (String) -> Unit,
    onRemoveCustom: (String) -> Unit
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
                isCustom = bundledIds.isNotEmpty() && manifest.id !in bundledIds,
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
                onRemoveClick = { onRemoveCustom(manifest.id) },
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
    isCustom: Boolean,
    enabled: Boolean,
    connected: Boolean,
    busy: Boolean,
    onConnectClick: () -> Unit,
    onDisconnectClick: () -> Unit,
    onRemoveClick: () -> Unit,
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
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "v${manifest.version}",
                        color = du.textDim,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1
                    )
                    if (isCustom && !busy) {
                        Box(
                            modifier = Modifier
                                .size(20.dp)
                                .clip(CircleShape)
                                .clickable(onClick = onRemoveClick),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = AppIcons.Delete,
                                contentDescription = tr("Удалить", "Delete"),
                                tint = du.textDim,
                                modifier = Modifier.size(12.dp)
                            )
                        }
                    }
                }
            }
            Text(
                text = manifest.name,
                color = du.textPrimary,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = manifest.description.ifBlank { tr("Без описания", "No description") },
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
        active -> tr("Отключить", "Disconnect")
        else -> tr("Подключить", "Connect")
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
            val customVector = remember(manifest.iconSvg) {
                SvgIconParser.toImageVector(manifest.iconSvg)
            }
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = customVector ?: AppIcons.Connectors,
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
            tr(
                "Вставьте access token с доступом к ${manifest.name}.",
                "Paste an access token for ${manifest.name}."
            )
        }
        manifest.auth.type.equals("bot_token", true) ->
            tr("Вставьте токен бота из @BotFather.", "Paste the bot token from @BotFather.")
        manifest.auth.type.equals("bearer_paste", true) ->
            tr("Вставьте personal access token сервиса.", "Paste a personal access token.")
        else -> tr("Вставьте токен доступа.", "Paste an access token.")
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
                            text = tr("Подключить ${manifest.name}", "Connect ${manifest.name}"),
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
                            tr(
                                "Токен будет привязан к хостам: ${manifest.hosts.joinToString(", ")}",
                                "Token will be bound to hosts: ${manifest.hosts.joinToString(", ")}"
                            )
                        } else {
                            tr(
                                "Хосты не указаны — запросы с токеном будут заблокированы",
                                "No hosts listed — requests with a token will be blocked"
                            )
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
                                        text = tr("Вставьте токен…", "Paste token…"),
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
                            text = tr("Отмена", "Cancel"),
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
                            text = tr("Сохранить", "Save"),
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

@Composable
private fun AddConnectorDialog(
    urlValue: String,
    onUrlChange: (String) -> Unit,
    busy: Boolean,
    error: String?,
    onSubmitUrl: () -> Unit,
    onAddMcp: (name: String, url: String, token: String) -> Unit,
    onPickZip: () -> Unit,
    onDismiss: () -> Unit
) {
    val du = MaterialTheme.deepUpgrade
    var isMcpTab by remember { mutableStateOf(false) }
    var mcpName by remember { mutableStateOf("") }
    var mcpUrl by remember { mutableStateOf("") }
    var mcpToken by remember { mutableStateOf("") }
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(ThemeTokens.RadiusXl),
            color = du.bgSurface,
            border = BorderStroke(1.dp, du.borderDefault)
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = tr("Добавить коннектор", "Add connector"),
                    color = du.textPrimary,
                    style = MaterialTheme.typography.titleSmall
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(ThemeTokens.RadiusMd))
                        .background(du.bgCode)
                        .padding(3.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    listOf(false to tr("Пакет", "Package"), true to "MCP").forEach { (mcp, label) ->
                        val active = isMcpTab == mcp
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(ThemeTokens.RadiusSm))
                                .clickable(enabled = !busy) { isMcpTab = mcp },
                            shape = RoundedCornerShape(ThemeTokens.RadiusSm),
                            color = if (active) du.bgSurface else du.bgCode
                        ) {
                            Text(
                                text = label,
                                color = if (active) du.textPrimary else du.textMuted,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (active) FontWeight.Medium else FontWeight.Normal,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(vertical = 7.dp)
                            )
                        }
                    }
                }
                if (isMcpTab) {
                    Text(
                        text = tr(
                            "Подключение удалённого MCP-сервера по HTTPS (JSON-RPC).",
                            "Connect a remote MCP server over HTTPS (JSON-RPC)."
                        ),
                        color = du.textMuted,
                        style = MaterialTheme.typography.bodySmall
                    )
                    McpDialogField(mcpName, { mcpName = it }, tr("Название (необязательно)", "Name (optional)"), !busy)
                    McpDialogField(mcpUrl, { mcpUrl = it }, "https://example.com/mcp", !busy)
                    McpDialogField(mcpToken, { mcpToken = it }, tr("Токен (необязательно)", "Token (optional)"), !busy, isSecret = true)
                    if (!error.isNullOrBlank()) {
                        Text(
                            text = error,
                            color = du.accentDanger,
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(onClick = onDismiss, enabled = !busy) {
                            Text(
                                text = tr("Отмена", "Cancel"),
                                color = du.textMuted,
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        val canAdd = !busy && mcpUrl.trim().startsWith("https://")
                        Surface(
                            shape = RoundedCornerShape(ThemeTokens.RadiusPill),
                            color = if (canAdd) du.textPrimary else du.bgSurfaceSub,
                            modifier = Modifier
                                .clip(RoundedCornerShape(ThemeTokens.RadiusPill))
                                .clickable(enabled = canAdd) { onAddMcp(mcpName, mcpUrl, mcpToken) }
                        ) {
                            Text(
                                text = if (busy) "…" else tr("Добавить", "Add"),
                                color = if (canAdd) du.bgPage else du.textDim,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                            )
                        }
                    }
                } else {
                Text(
                    text = tr(
                        "Укажите HTTPS-ссылку на .zip архив или manifest.json, либо выберите .zip с устройства.",
                        "Enter an HTTPS link to a .zip archive or manifest.json, or pick a .zip from your device."
                    ),
                    color = du.textMuted,
                    style = MaterialTheme.typography.bodySmall
                )

                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(ThemeTokens.RadiusMd),
                    color = du.bgCode,
                    border = BorderStroke(1.dp, du.borderSubtle)
                ) {
                    BasicTextField(
                        value = urlValue,
                        onValueChange = onUrlChange,
                        enabled = !busy,
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodySmall.copy(
                            color = du.textPrimary,
                            fontFamily = FontFamily.Monospace
                        ),
                        cursorBrush = SolidColor(du.textPrimary),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 11.dp),
                        decorationBox = { inner ->
                            Box {
                                if (urlValue.isEmpty()) {
                                    Text(
                                        text = "https://.../connector.zip",
                                        color = du.textDim,
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }
                                inner()
                            }
                        }
                    )
                }

                if (!error.isNullOrBlank()) {
                    Text(
                        text = error,
                        color = du.accentDanger,
                        style = MaterialTheme.typography.labelSmall
                    )
                }

                Surface(
                    shape = RoundedCornerShape(ThemeTokens.RadiusMd),
                    color = du.bgSurfaceSub,
                    border = BorderStroke(1.dp, du.borderDefault),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(ThemeTokens.RadiusMd))
                        .clickable(enabled = !busy, onClick = onPickZip)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = AppIcons.Folder,
                            contentDescription = null,
                            tint = du.textPrimary,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = tr("Выбрать .zip файл с устройства", "Pick .zip file from device"),
                            color = du.textPrimary,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = onDismiss, enabled = !busy) {
                        Text(
                            text = tr("Отмена", "Cancel"),
                            color = du.textMuted,
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    val canLoad = !busy && urlValue.isNotBlank()
                    Surface(
                        shape = RoundedCornerShape(ThemeTokens.RadiusPill),
                        color = if (canLoad) du.textPrimary else du.bgSurfaceSub,
                        modifier = Modifier
                            .clip(RoundedCornerShape(ThemeTokens.RadiusPill))
                            .clickable(enabled = canLoad, onClick = onSubmitUrl)
                    ) {
                        Text(
                            text = if (busy) "…" else tr("Загрузить", "Load"),
                            color = if (canLoad) du.bgPage else du.textDim,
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
}

@Composable
private fun McpDialogField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    enabled: Boolean,
    isSecret: Boolean = false
) {
    val du = MaterialTheme.deepUpgrade
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(ThemeTokens.RadiusMd),
        color = du.bgCode,
        border = BorderStroke(1.dp, du.borderSubtle)
    ) {
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            enabled = enabled,
            singleLine = true,
            visualTransformation = if (isSecret) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
            textStyle = MaterialTheme.typography.bodySmall.copy(
                color = du.textPrimary,
                fontFamily = FontFamily.Monospace
            ),
            cursorBrush = SolidColor(du.textPrimary),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 11.dp),
            decorationBox = { inner ->
                Box {
                    if (value.isEmpty()) {
                        Text(
                            text = placeholder,
                            color = du.textDim,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    inner()
                }
            }
        )
    }
}

@Composable
private fun ConnectorImportPreviewDialog(
    preview: PendingConnectorImport,
    busy: Boolean,
    error: String?,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val du = MaterialTheme.deepUpgrade
    val manifest = preview.pack.manifest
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
                    ConnectorAvatar(manifest = manifest, size = 40.dp)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "${manifest.name} v${manifest.version}",
                            color = du.textPrimary,
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "id: ${manifest.id}",
                            color = du.textDim,
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }

                if (preview.willReplaceExisting) {
                    Text(
                        text = tr(
                            "Обновит уже установленный пользовательский коннектор «${manifest.id}».",
                            "Will replace existing custom connector \"${manifest.id}\"."
                        ),
                        color = du.accentWarn,
                        style = MaterialTheme.typography.labelSmall
                    )
                }

                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(ThemeTokens.RadiusMd),
                    color = du.bgCode,
                    border = BorderStroke(1.dp, du.borderSubtle)
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = tr("Хосты: ${manifest.hosts.joinToString(", ")}", "Hosts: ${manifest.hosts.joinToString(", ")}"),
                            color = du.textBody,
                            style = MaterialTheme.typography.labelSmall
                        )
                        if (manifest.baseUrl.isNotBlank()) {
                            Text(
                                text = manifest.baseUrl,
                                color = du.textDim,
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = FontFamily.Monospace,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 150.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    manifest.tools.forEach { tool ->
                        val riskTag = if (tool.isWrite) "write" else "read"
                        Text(
                            text = "• ${manifest.id}.${tool.name} [$riskTag] — ${tool.title}",
                            color = du.textMuted,
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                }

                if (!error.isNullOrBlank()) {
                    Text(
                        text = error,
                        color = du.accentDanger,
                        style = MaterialTheme.typography.labelSmall
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = onDismiss, enabled = !busy) {
                        Text(
                            text = tr("Отмена", "Cancel"),
                            color = du.textMuted,
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Surface(
                        shape = RoundedCornerShape(ThemeTokens.RadiusPill),
                        color = if (!busy) du.textPrimary else du.bgSurfaceSub,
                        modifier = Modifier
                            .clip(RoundedCornerShape(ThemeTokens.RadiusPill))
                            .clickable(enabled = !busy, onClick = onConfirm)
                    ) {
                        Text(
                            text = if (busy) "…" else tr("Установить", "Install"),
                            color = if (!busy) du.bgPage else du.textDim,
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
