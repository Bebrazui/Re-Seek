package com.example.deepseekclient.ui

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import com.example.deepseekclient.data.Workspace
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalTextToolbar
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

@Composable
fun ChatScreen(
    viewModel: ChatViewModel,
    accountLabel: String?,
    onLogout: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val hostView = LocalView.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val density = LocalDensity.current
    val du = MaterialTheme.deepUpgrade
    val quoteTextToolbar = remember(hostView) {
        QuoteTextToolbar(
            view = hostView,
            isEnglishProvider = { AppI18n.isEnglish },
            onQuoteSelected = { selected ->
                viewModel.quoteMessageText(selected)
            }
        )
    }
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val listState = rememberLazyListState()
    val touchController = remember { AsciiTouchController() }

    val imeVisible = WindowInsets.ime.getBottom(density) > 0

    var showMoreMenu by remember { mutableStateOf(false) }
    var showSettingsDialog by remember { mutableStateOf(false) }
    var settingsInitialSection by remember { mutableStateOf<SettingsSection?>(null) }
    var showConnectorsPage by remember { mutableStateOf(false) }
    var showWorkspacesPage by remember { mutableStateOf(false) }
    var showSkillsPage by remember { mutableStateOf(false) }
    var showAutomationsPage by remember { mutableStateOf(false) }
    var showManualIdDialog by remember { mutableStateOf(false) }
    var showDeleteAllDialog by remember { mutableStateOf(false) }
    var showAttachSheet by remember { mutableStateOf(false) }
    var editingMessage by remember { mutableStateOf<Pair<Int, String>?>(null) }
    var quotingMessageText by remember { mutableStateOf<String?>(null) }
    var inAppPickerKind by remember { mutableStateOf<PickerTargetKind?>(null) }
    var showWorkspaceModal by remember { mutableStateOf(false) }
    var editingWorkspace by remember { mutableStateOf<Workspace?>(null) }

    val pickSystemPhotos = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(10)
    ) { uris ->
        if (uris.isNotEmpty()) viewModel.attachUris(uris)
    }

    val requestPostNotifications = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { /* Permission result handled naturally by system check on next run. */ }

    LaunchedEffect(viewModel.pendingAutomationPermissionCheck) {
        if (!viewModel.pendingAutomationPermissionCheck) return@LaunchedEffect
        viewModel.consumeAutomationPermissionCheck()
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
            val granted = androidx.core.content.ContextCompat.checkSelfPermission(
                context,
                android.Manifest.permission.POST_NOTIFICATIONS
            ) == android.content.pm.PackageManager.PERMISSION_GRANTED
            if (!granted) {
                requestPostNotifications.launch(android.Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        if (!com.example.deepseekclient.automation.AutomationScheduler.canScheduleExactAlarms(context) &&
            android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S
        ) {
            runCatching {
                val intent = android.content.Intent(
                    android.provider.Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                    android.net.Uri.parse("package:${context.packageName}")
                )
                context.startActivity(intent)
            }
        }
    }

    val pickSystemFiles = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) viewModel.attachUris(uris)
    }

    val pickCustomLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode != Activity.RESULT_OK) return@rememberLauncherForActivityResult
        val data = result.data ?: return@rememberLauncherForActivityResult
        val uris = buildList {
            data.clipData?.let { clip ->
                for (i in 0 until clip.itemCount) {
                    clip.getItemAt(i)?.uri?.let(::add)
                }
            }
            if (isEmpty()) {
                data.data?.let(::add)
            }
        }
        if (uris.isNotEmpty()) viewModel.attachUris(uris)
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) viewModel.startLiveMode()
    }

    fun openLiveVoice() {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            viewModel.startLiveMode()
        } else {
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    LaunchedEffect(viewModel.pendingWidgetLiveVoice) {
        if (viewModel.pendingWidgetLiveVoice) {
            viewModel.consumePendingWidgetLiveVoice()
            openLiveVoice()
        }
    }

    fun launchPicker(kind: PickerTargetKind) {
        val mode = if (kind == PickerTargetKind.PHOTO) viewModel.photoPickerMode else viewModel.filePickerMode
        when (mode) {
            PickerModeIds.BUILTIN -> inAppPickerKind = kind
            PickerModeIds.SYSTEM -> {
                if (kind == PickerTargetKind.PHOTO) {
                    pickSystemPhotos.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                } else {
                    pickSystemFiles.launch(arrayOf("*/*"))
                }
            }
            else -> {
                val custom = viewModel.customPickers.firstOrNull { it.id == mode }
                if (custom == null) {
                    inAppPickerKind = kind
                } else {
                    runCatching {
                        pickCustomLauncher.launch(custom.buildIntent())
                    }.onFailure {
                        inAppPickerKind = kind
                    }
                }
            }
        }
    }

    var hasStoragePerm by remember { mutableStateOf(viewModel.hasAllFilesPermission()) }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasStoragePerm = viewModel.hasAllFilesPermission()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var autoFollowBottom by remember { mutableStateOf(true) }

    val scrollFollowConnection = remember(listState) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput && available.y > 0f) {
                    autoFollowBottom = false
                }
                return Offset.Zero
            }

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource
            ): Offset {
                if (source == NestedScrollSource.UserInput && !listState.canScrollForward) {
                    autoFollowBottom = true
                }
                return Offset.Zero
            }
        }
    }

    LaunchedEffect(viewModel.messages.size) {
        if (viewModel.messages.isNotEmpty()) {
            autoFollowBottom = true
            if (!viewModel.streaming) {
                listState.animateScrollToItem(viewModel.messages.size)
            }
        }
    }

    LaunchedEffect(listState, viewModel.streaming, autoFollowBottom) {
        if (!viewModel.streaming || !autoFollowBottom) return@LaunchedEffect
        val maxPxPerSec = with(density) { 640.dp.toPx() }
        val tailHintPx = with(density) { 28.dp.toPx() }
        var lastNanos = 0L
        while (isActive && autoFollowBottom && viewModel.streaming) {
            val now = withFrameNanos { it }
            val dt = if (lastNanos == 0L) 0.016f else ((now - lastNanos) / 1_000_000_000f).coerceIn(0.004f, 0.05f)
            lastNanos = now
            if (listState.isScrollInProgress || !listState.canScrollForward) continue
            val info = listState.layoutInfo
            val total = info.totalItemsCount
            val lastVisible = info.visibleItemsInfo.lastOrNull() ?: continue
            val contentEnd = info.viewportEndOffset - info.afterContentPadding
            val atLastItem = lastVisible.index >= total - 1
            val remainingPx = if (atLastItem) {
                (lastVisible.offset + lastVisible.size - contentEnd).toFloat().coerceAtLeast(0f)
            } else {
                val overhang = (lastVisible.offset + lastVisible.size - contentEnd).toFloat().coerceAtLeast(0f)
                val unseen = (total - 1 - lastVisible.index).coerceAtLeast(1)
                overhang + unseen * tailHintPx
            }
            if (remainingPx > 0.5f) {
                val damped = remainingPx * (1f - kotlin.math.exp((-dt * 12f).toDouble()).toFloat())
                val maxStep = (maxPxPerSec * dt).coerceAtLeast(remainingPx * 0.25f)
                val step = damped.coerceIn(1f, maxStep).coerceAtMost(remainingPx)
                try {
                    listState.scroll(MutatePriority.Default) {
                        scrollBy(step)
                    }
                } catch (e: CancellationException) {
                    if (!isActive) throw e
                }
            }
        }
    }

    LaunchedEffect(drawerState.isOpen) {
        if (drawerState.isOpen) {
            if (!viewModel.loadingSessions &&
                (viewModel.sessionList.isEmpty() || viewModel.sessionsError != null)
            ) {
                viewModel.loadSessionsPage(append = false)
            }
            if (viewModel.serverChatStatus == null) {
                viewModel.refreshServerStatus(force = false)
            }
        }
    }

    LaunchedEffect(viewModel.pendingScrollToMessageIndex, viewModel.messages.size) {
        val target = viewModel.pendingScrollToMessageIndex ?: return@LaunchedEffect
        if (target in viewModel.messages.indices) {
            autoFollowBottom = false
            listState.animateScrollToItem(target)
            viewModel.consumePendingScrollToMessage()
        }
    }

    val canBackToNewChat = (
        viewModel.session != null ||
            viewModel.messages.isNotEmpty() ||
            viewModel.streaming
        ) &&
        !drawerState.isOpen &&
        !showSettingsDialog &&
        !showConnectorsPage &&
        !showWorkspacesPage &&
        !showSkillsPage &&
        !showAutomationsPage &&
        !viewModel.liveState.active &&
        !showMoreMenu &&
        !showManualIdDialog &&
        !showDeleteAllDialog &&
        !showAttachSheet &&
        editingMessage == null &&
        inAppPickerKind == null &&
        !showWorkspaceModal &&
        editingWorkspace == null &&
        viewModel.pendingApproval == null

    BackHandler(enabled = canBackToNewChat) {
        if (viewModel.streaming) viewModel.stopCurrentStream()
        viewModel.startNewChat()
    }
    BackHandler(enabled = drawerState.isOpen && !showSettingsDialog) {
        scope.launch { drawerState.close() }
    }
    BackHandler(enabled = showSettingsDialog) {
        showSettingsDialog = false
    }
    BackHandler(enabled = showConnectorsPage) {
        showConnectorsPage = false
    }
    BackHandler(enabled = showWorkspacesPage) {
        showWorkspacesPage = false
    }
    BackHandler(enabled = showSkillsPage) {
        showSkillsPage = false
    }
    BackHandler(enabled = showAutomationsPage) {
        showAutomationsPage = false
    }
    BackHandler(enabled = viewModel.liveState.active) {
        viewModel.stopLiveMode()
    }

    fun formatConversationText(): String =
        viewModel.messages.joinToString("\n\n") { msg ->
            val role = if (msg.fromUser) AppI18n.s("Вы", "You") else "DeepSeek"
            "### $role\n${msg.text}"
        }

    fun copyWholeConversation() {
        if (viewModel.messages.isEmpty()) return
        clipboard.setText(AnnotatedString(formatConversationText()))
    }

    fun shareConversation() {
        if (viewModel.messages.isEmpty()) return
        val title = viewModel.session?.title?.takeIf { it.isNotBlank() } ?: "Re:seek"
        viewModel.createShareLinkForCurrentChat { result ->
            val shareText = result.getOrNull()?.shareUrl ?: "# $title\n\n${formatConversationText()}"
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, title)
                putExtra(Intent.EXTRA_TEXT, shareText)
            }
            runCatching {
                context.startActivity(Intent.createChooser(shareIntent, AppI18n.s("Поделиться чатом", "Share chat")))
            }
        }
    }

    fun openStoragePermissionSettings() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val uri = Uri.parse("package:${context.packageName}")
            val intent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, uri).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching { context.startActivity(intent) }.onFailure {
                val fallback = Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(fallback)
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        ModalNavigationDrawer(
            drawerState = drawerState,
        gesturesEnabled = drawerState.isOpen || !imeVisible,
        drawerContent = {
            ChatDrawerContent(
                sessions = viewModel.sessionList.toList(),
                activeSessionId = viewModel.session?.id,
                hasMore = viewModel.sessionsHasMore,
                loading = viewModel.loadingSessions,
                errorText = viewModel.sessionsError,
                accountLabel = accountLabel,
                isDarkTheme = viewModel.isDarkTheme,
                workspaces = viewModel.workspaces,
                activeWorkspaceId = viewModel.activeWorkspaceId,
                sessionWorkspaceMap = viewModel.sessionWorkspaceMap,
                onOpenWorkspaces = {
                    scope.launch { drawerState.close() }
                    showWorkspacesPage = true
                },
                skillsCount = viewModel.enabledSkillIds.size,
                onOpenSkills = {
                    scope.launch { drawerState.close() }
                    viewModel.refreshSkills()
                    showSkillsPage = true
                },
                automationsCount = viewModel.automationRules.count { it.enabled },
                onOpenAutomations = {
                    scope.launch { drawerState.close() }
                    viewModel.refreshAutomations()
                    showAutomationsPage = true
                },
                quotaRemainingPercent = viewModel.serverChatStatus?.quotas?.firstNotNullOfOrNull { it.remainingPercent },
                searchMatches = viewModel.searchMatches,
                indexingSearch = viewModel.indexingSearch,
                onSearchQueryChanged = viewModel::onDrawerSearchQueryChanged,
                onNewChat = {
                    viewModel.startNewChat()
                    scope.launch { drawerState.close() }
                },
                onSelectSession = { item, focusQuery ->
                    scope.launch { drawerState.close() }
                    viewModel.loadSessionHistory(item.id, focusQuery)
                },
                onDeleteSession = viewModel::deleteSession,
                onLoadMore = { viewModel.loadSessionsPage(append = true) },
                connectorsCount = viewModel.enabledConnectorIds.size,
                onOpenConnectors = {
                    scope.launch { drawerState.close() }
                    viewModel.refreshConnectors()
                    showConnectorsPage = true
                },
                onToggleTheme = viewModel::toggleTheme,
                onOpenSettings = {
                    scope.launch { drawerState.close() }
                    viewModel.refreshTokenStats()
                    settingsInitialSection = null
                    showSettingsDialog = true
                },
                onLogout = {
                    scope.launch { drawerState.close() }
                    onLogout()
                }
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(du.bgPage)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                IconButton(
                    onClick = { scope.launch { drawerState.open() } },
                    modifier = Modifier.size(42.dp)
                ) {
                    Icon(
                        imageVector = AppIcons.Menu,
                        contentDescription = tr("Меню чатов", "Chat menu"),
                        tint = du.textPrimary,
                        modifier = Modifier.size(22.dp)
                    )
                }

                Text(
                    text = viewModel.session?.title ?: tr("Новый чат", "New chat"),
                    color = du.textPrimary,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )

                viewModel.activeWorkspace()?.let { ws ->
                    Surface(
                        shape = RoundedCornerShape(ThemeTokens.RadiusPill),
                        color = du.bgSurface,
                        modifier = Modifier
                            .clip(RoundedCornerShape(ThemeTokens.RadiusPill))
                            .clickable {
                                editingWorkspace = ws
                                showWorkspaceModal = true
                            }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = AppIcons.Folder,
                                contentDescription = tr("Пространство", "Workspace"),
                                tint = du.textMuted,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = ws.name,
                                color = du.textBody,
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.widthIn(max = 96.dp)
                            )
                        }
                    }
                }

                TopUsageBadgeSlot(viewModel = viewModel)

                Surface(
                    shape = RoundedCornerShape(ThemeTokens.RadiusMd),
                    color = if (viewModel.temporaryChatMode) du.bgSurface else Color.Transparent,
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(ThemeTokens.RadiusMd))
                        .clickable(enabled = !viewModel.streaming) { viewModel.toggleTemporaryChat() }
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = AppIcons.Incognito,
                            contentDescription = tr("Временный чат", "Temporary chat"),
                            tint = if (viewModel.temporaryChatMode) du.textPrimary else du.textMuted,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                Box {
                    IconButton(
                        onClick = { showMoreMenu = true },
                        modifier = Modifier.size(42.dp)
                    ) {
                        Icon(
                            imageVector = AppIcons.MoreDots,
                            contentDescription = tr("Действия с чатом", "Chat actions"),
                            tint = du.textMuted,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    DropdownMenu(
                        expanded = showMoreMenu,
                        onDismissRequest = { showMoreMenu = false },
                        containerColor = du.bgSurface,
                        shape = RoundedCornerShape(ThemeTokens.RadiusLg),
                        tonalElevation = 0.dp,
                        shadowElevation = 0.dp,
                        border = BorderStroke(1.dp, du.borderSubtle)
                    ) {
                        DropdownMenuItem(
                            text = { Text(tr("Новый чат", "New chat"), color = du.textBody) },
                            onClick = {
                                showMoreMenu = false
                                viewModel.startNewChat()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(tr("Обновить историю", "Refresh history"), color = du.textBody) },
                            onClick = {
                                showMoreMenu = false
                                viewModel.loadSessionsPage(append = false)
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(tr("Скопировать диалог", "Copy conversation"), color = du.textBody) },
                            enabled = viewModel.messages.isNotEmpty(),
                            onClick = {
                                showMoreMenu = false
                                copyWholeConversation()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(tr("Поделиться чатом", "Share chat"), color = du.textBody) },
                            enabled = viewModel.messages.isNotEmpty(),
                            onClick = {
                                showMoreMenu = false
                                shareConversation()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(tr("Настройки", "Settings"), color = du.textBody) },
                            onClick = {
                                showMoreMenu = false
                                viewModel.refreshTokenStats()
                                settingsInitialSection = null
                                showSettingsDialog = true
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(tr("Открыть по ID", "Open by ID"), color = du.textBody) },
                            onClick = {
                                showMoreMenu = false
                                showManualIdDialog = true
                            }
                        )
                        if (viewModel.sessionList.isNotEmpty()) {
                            HorizontalDivider(color = du.borderSubtle)
                            DropdownMenuItem(
                                text = { Text(tr("Удалить все диалоги", "Delete all chats"), color = du.accentDanger) },
                                onClick = {
                                    showMoreMenu = false
                                    showDeleteAllDialog = true
                                }
                            )
                        }
                    }
                }
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .background(du.bgPage)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(Unit) {
                            awaitPointerEventScope {
                                while (true) {
                                    val event = awaitPointerEvent(PointerEventPass.Final)
                                    if (viewModel.messages.isNotEmpty()) {
                                        if (touchController.pressed) {
                                            touchController.updateTouch(-9999f, -9999f, isDown = false)
                                        }
                                        continue
                                    }
                                    val change = event.changes.firstOrNull()
                                    if (change != null && change.pressed) {
                                        touchController.updateTouch(change.position.x, change.position.y, isDown = true)
                                    } else if (touchController.pressed) {
                                        touchController.updateTouch(-9999f, -9999f, isDown = false)
                                    }
                                }
                            }
                        }
                ) {
                    if (viewModel.messages.isEmpty()) {
                        AsciiBackground(
                            isEmpty = true,
                            rippleTrigger = viewModel.asciiRippleTrigger,
                            touchController = touchController
                        )
                    }

                    val bannerEase = remember { CubicBezierEasing(0.16f, 1f, 0.3f, 1f) }
                    Column(modifier = Modifier.fillMaxSize()) {
                        AnimatedVisibility(
                            visible = viewModel.agentEnabled && !hasStoragePerm,
                            enter = fadeIn(tween(200, easing = bannerEase)) + expandVertically(tween(220, easing = bannerEase)),
                            exit = fadeOut(tween(150, easing = bannerEase)) + shrinkVertically(tween(180, easing = bannerEase))
                        ) {
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 6.dp),
                                shape = RoundedCornerShape(ThemeTokens.RadiusMd),
                                color = du.bgSurface,
                                border = BorderStroke(1.dp, du.accentWarn)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = tr(
                                            "Для работы с /sdcard выдайте доступ к файлам",
                                            "Grant file access to work with /sdcard"
                                        ),
                                        color = du.textBody,
                                        style = MaterialTheme.typography.bodySmall,
                                        modifier = Modifier.weight(1f)
                                    )
                                    TextButton(onClick = ::openStoragePermissionSettings) {
                                        Text(tr("Выдать", "Grant"), color = du.accentWarn)
                                    }
                                }
                            }
                        }

                        AnimatedVisibility(
                            visible = viewModel.agentEnabled && viewModel.alpineBusy,
                            enter = fadeIn(tween(200, easing = bannerEase)) + expandVertically(tween(220, easing = bannerEase)),
                            exit = fadeOut(tween(150, easing = bannerEase)) + shrinkVertically(tween(180, easing = bannerEase))
                        ) {
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 4.dp),
                                shape = RoundedCornerShape(ThemeTokens.RadiusMd),
                                color = du.bgSurface,
                                border = BorderStroke(1.dp, du.borderSubtle)
                            ) {
                                Text(
                                    text = tr(
                                        "Распаковка Alpine Linux proot…",
                                        "Extracting Alpine Linux proot…"
                                    ),
                                    color = du.textMuted,
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                )
                            }
                        }

                        AnimatedVisibility(
                            visible = viewModel.temporaryChatMode,
                            enter = fadeIn(tween(180, easing = bannerEase)) + expandVertically(tween(200, easing = bannerEase)),
                            exit = fadeOut(tween(140, easing = bannerEase)) + shrinkVertically(tween(160, easing = bannerEase))
                        ) {
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 6.dp),
                                shape = RoundedCornerShape(ThemeTokens.RadiusMd),
                                color = du.bgSurface,
                                border = BorderStroke(1.dp, du.borderSubtle)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = AppIcons.Incognito,
                                        contentDescription = null,
                                        tint = du.textPrimary,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Text(
                                        text = tr(
                                            "Временный чат · без памяти, удаляется при выходе",
                                            "Temporary chat · no memory, deleted on exit"
                                        ),
                                        color = du.textBody,
                                        style = MaterialTheme.typography.labelMedium,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }

                        AnimatedVisibility(
                            visible = viewModel.limitError != null,
                            enter = fadeIn(tween(200, easing = bannerEase)) + expandVertically(tween(220, easing = bannerEase)),
                            exit = fadeOut(tween(150, easing = bannerEase)) + shrinkVertically(tween(180, easing = bannerEase))
                        ) {
                            viewModel.limitError?.let { limitErr ->
                                ChatLimitErrorBanner(
                                    error = limitErr,
                                    onOpenLimits = {
                                        viewModel.refreshTokenStats()
                                        viewModel.refreshServerStatus(force = true)
                                        settingsInitialSection = SettingsSection.LIMITS
                                        showSettingsDialog = true
                                    },
                                    onStartNewChat = { viewModel.startNewChat() },
                                    onDismiss = viewModel::dismissError
                                )
                            }
                        }

                        AnimatedVisibility(
                            visible = viewModel.errorText != null && viewModel.limitError == null,
                            enter = fadeIn(tween(200, easing = bannerEase)) + expandVertically(tween(220, easing = bannerEase)),
                            exit = fadeOut(tween(150, easing = bannerEase)) + shrinkVertically(tween(180, easing = bannerEase))
                        ) {
                            val msg = viewModel.errorText ?: ""
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 8.dp),
                                shape = RoundedCornerShape(ThemeTokens.RadiusMd),
                                color = du.bgSurface,
                                border = BorderStroke(1.dp, du.accentDanger)
                            ) {
                                val canRetry = viewModel.canRetryLastAssistant()
                                if (canRetry) {
                                    Column(
                                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                                        verticalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        Text(
                                            text = msg,
                                            color = du.accentDanger,
                                            style = MaterialTheme.typography.bodySmall
                                        )
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.End),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            TextButton(onClick = viewModel::retryLastAssistant) {
                                                Text(tr("Повторить", "Retry"), color = du.textPrimary)
                                            }
                                            TextButton(onClick = viewModel::dismissError) {
                                                Text(tr("Скрыть", "Dismiss"), color = du.textBody)
                                            }
                                        }
                                    }
                                } else {
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = msg,
                                            color = du.accentDanger,
                                            style = MaterialTheme.typography.bodySmall,
                                            modifier = Modifier.weight(1f)
                                        )
                                        TextButton(onClick = viewModel::dismissError) {
                                            Text(tr("Скрыть", "Dismiss"), color = du.textBody)
                                        }
                                    }
                                }
                            }
                        }

                        if (viewModel.messages.isEmpty()) {
                            Box(
                                modifier = Modifier.weight(1f).fillMaxWidth(),
                                contentAlignment = Alignment.Center
                            ) {
                                EmptyChatStage(onSelectStarter = { starter ->
                                    viewModel.prompt = starter
                                    viewModel.triggerRipple()
                                })
                            }
                        } else {
                            CompositionLocalProvider(LocalTextToolbar provides quoteTextToolbar) {
                            LazyColumn(
                                state = listState,
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                                    .nestedScroll(scrollFollowConnection),
                                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 18.dp),
                                verticalArrangement = Arrangement.spacedBy(22.dp)
                            ) {
                                itemsIndexed(
                                    items = viewModel.messages,
                                    key = { index, _ -> "msg_$index" }
                                ) { index, message ->
                                    MessageBubble(
                                        message = message,
                                        isStreaming = viewModel.streaming && index == viewModel.activeAssistantIndex,
                                        autoExpandThinking = viewModel.autoExpandThinking,
                                        onRegenerate = { viewModel.regenerateAt(index) },
                                        onContinue = { viewModel.continueAt(index) },
                                        onResume = if (index == viewModel.interruptedAssistantIndex && !viewModel.streaming) {
                                            { viewModel.resumeAt(index) }
                                        } else null,
                                        onEdit = {
                                            editingMessage = index to message.text
                                        },
                                        onQuote = {
                                            val segs = com.example.deepseekclient.data.QuoteSupport.extractSegments(message.text)
                                            if (segs.size <= 1 && message.text.length <= 280) {
                                                viewModel.quoteMessageText(message.text)
                                            } else {
                                                quotingMessageText = message.text
                                            }
                                        },
                                        isSpeaking = message.messageId != null && message.messageId == viewModel.speakingMessageId,
                                        onToggleSpeak = { viewModel.toggleSpeakMessage(index) },
                                        uiActionsEnabled = !viewModel.streaming,
                                        onUiBlockAction = { blockId, answer ->
                                            viewModel.answerUiBlock(index, blockId, answer)
                                        }
                                    )
                                }
                                item(key = "bottom_anchor") {
                                    Box(modifier = Modifier.fillMaxWidth().size(1.dp))
                                }
                            }
                            }
                        }

                        ChatComposerSlot(
                            viewModel = viewModel,
                            onOpenAttachSheet = { showAttachSheet = true },
                            onOpenLiveVoice = ::openLiveVoice
                        )
                    }
                }
            }
        }
        }

        val settingsEase = remember { CubicBezierEasing(0.16f, 1f, 0.3f, 1f) }
        AnimatedVisibility(
            visible = showSettingsDialog,
            enter = fadeIn(tween(220, easing = settingsEase)) +
                slideInVertically(tween(260, easing = settingsEase)) { it / 10 },
            exit = fadeOut(tween(180, easing = settingsEase)) +
                slideOutVertically(tween(200, easing = settingsEase)) { it / 10 }
        ) {
            LaunchedEffect(Unit) { viewModel.refreshAutomations() }
            DeepUpgradeSettingsScreen(
                initialAutoApprove = viewModel.autoApproveCommands,
                initialAutoExpandThinking = viewModel.autoExpandThinking,
                initialTimeoutSec = viewModel.commandTimeoutSec,
                initialLanguage = viewModel.responseLanguage,
                initialMemory = viewModel.userMemory,
                initialAutoMemoryEnabled = viewModel.autoMemoryEnabled,
                activeWorkspaceName = viewModel.activeWorkspace()?.name,
                autoMemoryFacts = viewModel.activeAutoMemoryFacts(),
                onDeleteAutoFact = { factId -> viewModel.deleteMemoryFact(factId) },
                onClearAutoFacts = { viewModel.clearAutoMemoryFacts() },
                initialPhotoPickerMode = viewModel.photoPickerMode,
                initialFilePickerMode = viewModel.filePickerMode,
                initialCustomPickers = viewModel.customPickers,
                initialUiScale = viewModel.uiScale,
                initialAppLanguage = viewModel.appLanguage,
                initialTokenEconomyEnabled = viewModel.tokenEconomyEnabled,
                initialConciseAnswers = viewModel.conciseAnswers,
                initialTokenLimitsEnabled = viewModel.tokenLimitsEnabled,
                initialTokenLimit5h = viewModel.tokenLimit5h,
                initialTokenLimitDaily = viewModel.tokenLimitDaily,
                initialTokenLimitMonthly = viewModel.tokenLimitMonthly,
                initialToolResultDelayMs = viewModel.toolResultDelayMs,
                tokenStats = viewModel.tokenStats,
                onClearTokenStats = viewModel::clearTokenStats,
                initialSection = settingsInitialSection,
                serverChatStatus = viewModel.serverChatStatus,
                loadingServerStatus = viewModel.loadingServerStatus,
                serverStatusError = viewModel.serverStatusError,
                onRefreshServerStatus = { viewModel.refreshServerStatus(force = true) },
                liveReactionsEnabled = viewModel.liveReactionsEnabled,
                liveReactionsPreparing = viewModel.liveReactionsPreparing,
                liveReactionsDone = viewModel.liveReactionsDone,
                liveReactionsTotal = viewModel.liveReactionsTotal,
                liveReactionsReadyCount = viewModel.liveReactionsReadyCount,
                liveReactionsCurrentLabel = viewModel.liveReactionsCurrentLabel,
                liveReactionsError = viewModel.liveReactionsError,
                onToggleLiveReactions = viewModel::toggleLiveReactions,
                onRefreshLiveReactions = { viewModel.prepareLiveReactions(force = true) },
                onCancelLiveReactions = viewModel::cancelLiveReactionsPreparation,
                onClearLiveReactions = viewModel::clearLiveReactionsCache,
                onSave = { autoApprove, timeoutSec, language, memory, autoMemory, photoMode, fileMode, pickers, uiScale, appLang, economyEnabled, concise, limitsEnabled, limit5h, limitDaily, limitMonthly, toolDelayMs, autoExpandThinking ->
                    viewModel.saveSettings(
                        autoApprove = autoApprove,
                        timeoutSec = timeoutSec,
                        language = language,
                        memory = memory,
                        autoMemory = autoMemory,
                        photoMode = photoMode,
                        fileMode = fileMode,
                        pickers = pickers,
                        uiScale = uiScale,
                        appLanguage = appLang,
                        economyEnabled = economyEnabled,
                        concise = concise,
                        limitsEnabled = limitsEnabled,
                        limit5h = limit5h,
                        limitDaily = limitDaily,
                        limitMonthly = limitMonthly,
                        toolDelayMs = toolDelayMs,
                        autoExpandThinking = autoExpandThinking
                    )
                    showSettingsDialog = false
                    settingsInitialSection = null
                },
                onDismiss = {
                    showSettingsDialog = false
                    settingsInitialSection = null
                }
            )
        }

        AnimatedVisibility(
            visible = showConnectorsPage,
            enter = fadeIn(tween(200, easing = settingsEase)) +
                slideInVertically(tween(240, easing = settingsEase)) { it / 12 },
            exit = fadeOut(tween(160, easing = settingsEase)) +
                slideOutVertically(tween(200, easing = settingsEase)) { it / 12 }
        ) {
            ConnectorsScreen(
                connectors = viewModel.connectors,
                bundledIds = viewModel.bundledConnectorIds,
                enabledIds = viewModel.enabledConnectorIds,
                connectedIds = viewModel.connectedConnectorIds,
                busyConnectorId = viewModel.connectorBusyId,
                importBusy = viewModel.connectorImportBusy,
                importError = viewModel.connectorImportError,
                pendingImport = viewModel.pendingConnectorImport,
                onToggle = viewModel::setConnectorEnabled,
                onConnect = viewModel::connectConnector,
                onDisconnect = viewModel::disconnectConnector,
                onImportUrl = viewModel::prepareConnectorImportFromUrl,
                onImportZip = viewModel::prepareConnectorImportFromZip,
                onConfirmImport = viewModel::confirmConnectorImport,
                onDismissImport = viewModel::dismissConnectorImport,
                onAddMcpServer = viewModel::addMcpServer,
                onRemoveCustom = viewModel::removeCustomConnector,
                onDismiss = { showConnectorsPage = false }
            )
        }

        AnimatedVisibility(
            visible = showWorkspacesPage,
            enter = fadeIn(tween(200, easing = settingsEase)) +
                slideInVertically(tween(240, easing = settingsEase)) { it / 12 },
            exit = fadeOut(tween(160, easing = settingsEase)) +
                slideOutVertically(tween(200, easing = settingsEase)) { it / 12 }
        ) {
            WorkspacesScreen(
                workspaces = viewModel.workspaces,
                activeWorkspaceId = viewModel.activeWorkspaceId,
                sessions = viewModel.sessionList.toList(),
                sessionWorkspaceMap = viewModel.sessionWorkspaceMap,
                onSelectWorkspace = { id -> viewModel.selectWorkspace(id) },
                onCreateWorkspace = {
                    editingWorkspace = null
                    showWorkspaceModal = true
                },
                onEditWorkspace = { ws ->
                    editingWorkspace = ws
                    showWorkspaceModal = true
                },
                onDismiss = { showWorkspacesPage = false }
            )
        }

        AnimatedVisibility(
            visible = showSkillsPage,
            enter = fadeIn(tween(200, easing = settingsEase)) +
                slideInVertically(tween(240, easing = settingsEase)) { it / 12 },
            exit = fadeOut(tween(160, easing = settingsEase)) +
                slideOutVertically(tween(200, easing = settingsEase)) { it / 12 }
        ) {
            SkillsScreen(
                skills = viewModel.skills,
                enabledIds = viewModel.enabledSkillIds,
                errorText = viewModel.skillsError,
                onToggle = viewModel::setSkillEnabled,
                onRefresh = viewModel::refreshSkills,
                onAddSkill = viewModel::addCustomSkill,
                onRemoveCustom = viewModel::removeCustomSkill,
                onDismiss = { showSkillsPage = false }
            )
        }

        AnimatedVisibility(
            visible = showAutomationsPage,
            enter = fadeIn(tween(200, easing = settingsEase)) +
                slideInVertically(tween(240, easing = settingsEase)) { it / 12 },
            exit = fadeOut(tween(160, easing = settingsEase)) +
                slideOutVertically(tween(200, easing = settingsEase)) { it / 12 }
        ) {
            AutomationsScreen(
                rules = viewModel.automationRules,
                onUpsert = viewModel::upsertAutomation,
                onToggle = viewModel::toggleAutomation,
                onRunNow = viewModel::runAutomationNow,
                onDelete = viewModel::deleteAutomation,
                onOpenSession = { sessionId ->
                    showAutomationsPage = false
                    viewModel.loadSessionHistory(sessionId)
                },
                onCreateInChat = {
                    showAutomationsPage = false
                    viewModel.startAutomationInChat()
                },
                onDismiss = { showAutomationsPage = false }
            )
        }

        AnimatedVisibility(
            visible = viewModel.liveState.active,
            enter = fadeIn(tween(200, easing = settingsEase)) +
                slideInVertically(tween(240, easing = settingsEase)) { it / 12 },
            exit = fadeOut(tween(160, easing = settingsEase)) +
                slideOutVertically(tween(200, easing = settingsEase)) { it / 12 }
        ) {
            LiveVoiceScreen(
                state = viewModel.liveState,
                onToggleMute = viewModel::toggleLiveMute,
                onSendNow = viewModel::commitLiveSpeechNow,
                onInterrupt = viewModel::interruptLiveTurn,
                onRetryListening = viewModel::retryLiveListening,
                onClose = viewModel::stopLiveMode
            )
        }
    }

    viewModel.pendingApproval?.let { approval ->
        ToolApprovalDialog(
            approval = approval,
            onDecision = viewModel::resolveToolApproval
        )
    }

    editingMessage?.let { (idx, initialText) ->
        EditMessageModal(
            initialText = initialText,
            onSave = { updated ->
                editingMessage = null
                viewModel.commitEdit(idx, updated)
            },
            onDismiss = { editingMessage = null }
        )
    }

    if (showManualIdDialog) {
        ManualSessionDialog(
            initialId = viewModel.session?.id.orEmpty(),
            onOpen = { id ->
                showManualIdDialog = false
                viewModel.loadSessionHistory(id)
            },
            onDismiss = { showManualIdDialog = false }
        )
    }

    quotingMessageText?.let { rawText ->
        QuoteSnippetDialog(
            messageText = rawText,
            onSelect = { chosen ->
                quotingMessageText = null
                viewModel.quoteMessageText(chosen)
            },
            onDismiss = { quotingMessageText = null }
        )
    }

    if (showAttachSheet) {
        AttachMenuBottomSheet(
            onPickPhoto = { launchPicker(PickerTargetKind.PHOTO) },
            onPickFile = { launchPicker(PickerTargetKind.FILE) },
            onPickVideo = {
                val intent = Intent(Intent.ACTION_GET_CONTENT).apply {
                    type = "video/*"
                    addCategory(Intent.CATEGORY_OPENABLE)
                }
                runCatching { pickCustomLauncher.launch(Intent.createChooser(intent, AppI18n.s("Выберите видео", "Select video"))) }
            },
            onDismiss = { showAttachSheet = false }
        )
    }

    inAppPickerKind?.let { kind ->
        InAppFilePickerModal(
            kind = kind,
            hasStoragePermission = hasStoragePerm,
            onRequestStoragePermission = ::openStoragePermissionSettings,
            onSelectFiles = { files ->
                inAppPickerKind = null
                viewModel.attachHostFiles(files, isPhotoMode = (kind == PickerTargetKind.PHOTO))
            },
            onDismiss = { inAppPickerKind = null }
        )
    }

    if (showDeleteAllDialog) {
        ConfirmDeleteAllDialog(
            onConfirm = {
                showDeleteAllDialog = false
                viewModel.deleteAllSessions()
            },
            onDismiss = { showDeleteAllDialog = false }
        )
    }

    if (showWorkspaceModal) {
        val currentWs = editingWorkspace
        WorkspaceEditorModal(
            existing = currentWs,
            onSave = { name, instructions ->
                viewModel.saveWorkspace(currentWs?.id, name, instructions)
                showWorkspaceModal = false
            },
            onDelete = currentWs?.let { target ->
                {
                    viewModel.deleteWorkspace(target.id)
                    showWorkspaceModal = false
                }
            },
            onDismiss = { showWorkspaceModal = false }
        )
    }
}

@Composable
private fun TopUsageBadgeSlot(viewModel: ChatViewModel) {
    val usage = viewModel.liveMetrics
    if ((viewModel.messages.isNotEmpty() || viewModel.streaming) &&
        (viewModel.agentEnabled || usage.contextFraction >= 0.25f)
    ) {
        TopUsageBadge(usage = usage)
    }
}

@Composable
private fun ChatComposerSlot(
    viewModel: ChatViewModel,
    onOpenAttachSheet: () -> Unit,
    onOpenLiveVoice: () -> Unit
) {
    val context = LocalContext.current
    val dictationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            viewModel.startDictation()
        } else {
            android.widget.Toast.makeText(
                context,
                AppI18n.s("Нет доступа к микрофону", "Microphone permission denied"),
                android.widget.Toast.LENGTH_SHORT
            ).show()
        }
    }
    val launchVoiceInput: () -> Unit = {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            viewModel.startDictation()
        } else {
            dictationPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }
    DeepUpgradeComposer(
        prompt = viewModel.prompt,
        onPromptChange = viewModel::onPromptChanged,
        attachments = viewModel.attachments,
        onRemoveAttachment = viewModel::removeAttachment,
        onToggleAttachmentTarget = viewModel::toggleAttachmentTarget,
        onPasteUris = viewModel::attachUris,
        onOpenAttachSheet = onOpenAttachSheet,
        quotedText = viewModel.quotedText,
        onClearQuote = viewModel::clearQuotedText,
        thinkingEnabled = viewModel.thinkingEnabled,
        onToggleThinking = viewModel::toggleThinking,
        reasoningLevel = viewModel.reasoningLevel,
        onReasoningLevelChange = { level ->
            viewModel.changeReasoningLevel(level)
            if (!viewModel.thinkingEnabled) viewModel.thinkingEnabled = true
        },
        researchLevel = viewModel.researchLevel,
        onResearchLevelChange = viewModel::changeResearchLevel,
        searchEnabled = viewModel.searchEnabled,
        onToggleSearch = viewModel::toggleSearch,
        agentEnabled = viewModel.agentEnabled,
        onToggleAgent = viewModel::toggleAgentMode,
        streaming = viewModel.streaming,
        enabledSkills = viewModel.enabledSkillsList,
        dictating = viewModel.dictating,
        dictationFinishing = viewModel.dictationFinishing,
        dictationLevel = viewModel.dictationLevel,
        dictationPartial = viewModel.dictationPartial,
        onStartDictation = launchVoiceInput,
        onCancelDictation = { viewModel.stopDictation(cancel = true) },
        onFinishDictation = { viewModel.stopDictation(cancel = false) },
        onOpenLiveVoice = onOpenLiveVoice,
        onSend = viewModel::sendPrompt,
        onStop = viewModel::stopCurrentStream
    )
}
