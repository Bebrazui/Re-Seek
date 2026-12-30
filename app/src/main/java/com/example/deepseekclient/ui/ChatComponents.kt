package com.example.deepseekclient.ui

import androidx.compose.foundation.content.MediaType
import androidx.compose.foundation.content.ReceiveContentListener
import androidx.compose.foundation.content.consume
import androidx.compose.foundation.content.contentReceiver
import androidx.compose.foundation.content.hasMediaType
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.example.deepseekclient.data.ChatMessageSearchMatch
import com.example.deepseekclient.data.ChatSession
import com.example.deepseekclient.data.MemoryFact
import com.example.deepseekclient.data.MemoryFactPolicy
import com.example.deepseekclient.data.ReasoningLevels
import com.example.deepseekclient.data.ResearchLevels
import com.example.deepseekclient.data.ServerChatStatus
import com.example.deepseekclient.data.TokenDayStats
import com.example.deepseekclient.data.TokenEconomy
import com.example.deepseekclient.data.TokenStatsSnapshot
import com.example.deepseekclient.data.Workspace
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

@Composable
private fun rotatingComposerPrompts(): List<String> = listOf(
    tr("Спросите что угодно…", "Ask anything…"),
    tr("Разбери код и найди, что можно упростить…", "Review code and find what to simplify…"),
    tr("Сравни два решения по плюсам, минусам и рискам…", "Compare two solutions by pros, cons, and risks…"),
    tr("Напиши рабочий скрипт без заглушек для задачи…", "Write a working script without placeholders for…"),
    tr("Объясни простыми словами, как это устроено внутри…", "Explain clearly how this works under the hood…"),
    tr("Составь чёткий план действий по шагам…", "Draft a clear step-by-step plan…"),
    tr("Найди ошибку в логе и предложи минимальный фикс…", "Find the bug in this log and suggest a minimal fix…")
)

@Immutable
data class UsageMetrics(
    val contextFraction: Float = 0f,
    val totalTokens: Long = 0L,
    val inputTokens: Long = 0L,
    val outputTokens: Long = 0L,
    val tokensPerSecond: Float? = null
)

@Composable
private fun DrawerShortcutTile(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    count: Int,
    highlighted: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val du = MaterialTheme.deepUpgrade
    val shape = RoundedCornerShape(ThemeTokens.RadiusMd)
    Surface(
        shape = shape,
        color = du.bgSurface,
        border = if (highlighted) BorderStroke(1.dp, du.borderDefault) else BorderStroke(1.dp, du.borderSubtle),
        modifier = modifier
            .height(38.dp)
            .clip(shape)
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.fillMaxSize().padding(horizontal = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = du.textPrimary,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = title,
                color = du.textPrimary,
                fontSize = 11.sp,
                lineHeight = 14.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (count > 0) {
                Text(
                    text = count.toString(),
                    color = du.textMuted,
                    fontSize = 10.sp,
                    lineHeight = 14.sp,
                    fontFamily = FontFamily.Monospace
                )
            }
        }
    }
}

@Composable
fun ChatDrawerContent(
    sessions: List<ChatSession>,
    activeSessionId: String?,
    hasMore: Boolean,
    loading: Boolean,
    errorText: String?,
    accountLabel: String?,
    isDarkTheme: Boolean,
    workspaces: List<Workspace> = emptyList(),
    activeWorkspaceId: String? = null,
    sessionWorkspaceMap: Map<String, String> = emptyMap(),
    onOpenWorkspaces: () -> Unit = {},
    skillsCount: Int = 0,
    onOpenSkills: () -> Unit = {},
    automationsCount: Int = 0,
    onOpenAutomations: () -> Unit = {},
    quotaRemainingPercent: Int? = null,
    searchMatches: Map<String, ChatMessageSearchMatch> = emptyMap(),
    indexingSearch: Boolean = false,
    onSearchQueryChanged: (String) -> Unit = {},
    onNewChat: () -> Unit,
    onSelectSession: (ChatSession, String) -> Unit,
    onDeleteSession: (ChatSession) -> Unit,
    onLoadMore: () -> Unit,
    connectorsCount: Int,
    onOpenConnectors: () -> Unit,
    onToggleTheme: () -> Unit,
    onOpenSettings: () -> Unit,
    onLogout: () -> Unit
) {
    val du = MaterialTheme.deepUpgrade
    val easeOut = remember { CubicBezierEasing(0.16f, 1f, 0.3f, 1f) }
    var searchQuery by remember { mutableStateOf("") }
    var searchFocused by remember { mutableStateOf(false) }
    LaunchedEffect(searchQuery) {
        onSearchQueryChanged(searchQuery)
    }
    var plusAngle by remember { mutableFloatStateOf(0f) }
    val animatedPlusAngle by animateFloatAsState(
        targetValue = plusAngle,
        animationSpec = tween(durationMillis = 360, easing = easeOut),
        label = "plusRotate"
    )
    var themeAngle by remember { mutableFloatStateOf(0f) }
    val animatedThemeAngle by animateFloatAsState(
        targetValue = themeAngle,
        animationSpec = tween(durationMillis = 680, easing = easeOut),
        label = "themeRotate"
    )
    val searchIconAngle by animateFloatAsState(
        targetValue = if (searchFocused) -12f else 0f,
        animationSpec = tween(durationMillis = 240, easing = easeOut),
        label = "searchIconAngle"
    )

    val q = searchQuery.trim()
    val scopedSessions = if (activeWorkspaceId == null) {
        sessions.filter { sessionWorkspaceMap[it.id] == null }
    } else {
        sessions.filter { sessionWorkspaceMap[it.id] == activeWorkspaceId }
    }
    val untitled = tr("Без названия", "Untitled")
    val filtered = if (q.isEmpty()) {
        scopedSessions
    } else {
        scopedSessions
            .filter { item ->
                val titleHit = (item.title ?: untitled).contains(q, ignoreCase = true) ||
                    item.id.contains(q, ignoreCase = true)
                titleHit || searchMatches.containsKey(item.id)
            }
            .sortedByDescending { item ->
                val titleHit = (item.title ?: untitled).contains(q, ignoreCase = true)
                val msgHits = searchMatches[item.id]?.matchCount ?: 0
                (if (titleHit) 10_000 else 0) + msgHits
            }
    }

    val sessionsListState = rememberLazyListState()
    val topSessionId = filtered.firstOrNull()?.id
    var previousTopSessionId by remember { mutableStateOf(topSessionId) }
    LaunchedEffect(topSessionId, q, activeWorkspaceId) {
        val prevTop = previousTopSessionId
        previousTopSessionId = topSessionId
        val visibleTopKey = sessionsListState.layoutInfo.visibleItemsInfo.firstOrNull()?.key
        val prependedAboveTop = prevTop != null &&
            topSessionId != null &&
            topSessionId != prevTop &&
            (sessionsListState.firstVisibleItemIndex == 0 || visibleTopKey == prevTop)
        if (prependedAboveTop) {
            // Reset LazyColumn's key-based scroll anchor so newly prepended chats stay visible at index 0.
            sessionsListState.scrollToItem(0)
        }
    }
    LaunchedEffect(q, activeWorkspaceId) {
        if (sessionsListState.firstVisibleItemIndex > 0 || sessionsListState.firstVisibleItemScrollOffset > 0) {
            sessionsListState.scrollToItem(0)
        }
    }

    ModalDrawerSheet(
        modifier = Modifier.width(296.dp),
        drawerContainerColor = du.bgSidebar,
        drawerContentColor = du.textBody
    ) {
        Column(
            modifier = Modifier
                .fillMaxHeight()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 4.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Re:seek",
                    color = du.textPrimary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.4).sp
                )
                IconButton(
                    onClick = {
                        plusAngle += 180f
                        onNewChat()
                    },
                    modifier = Modifier.size(34.dp)
                ) {
                    Icon(
                        imageVector = AppIcons.Add,
                        contentDescription = tr("Новый чат", "New chat"),
                        tint = du.textMuted,
                        modifier = Modifier.size(18.dp).rotate(animatedPlusAngle)
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(ThemeTokens.RadiusMd),
                color = du.bgSurface,
                border = BorderStroke(1.dp, if (searchFocused) du.borderFocus else du.borderSubtle),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = AppIcons.Search,
                        contentDescription = null,
                        tint = if (searchFocused) du.textBody else du.textDim,
                        modifier = Modifier.size(15.dp).rotate(searchIconAngle)
                    )
                    Box(modifier = Modifier.weight(1f)) {
                        if (searchQuery.isEmpty()) {
                            Text(
                                text = tr("Поиск по чатам и сообщениям", "Search chats & messages"),
                                color = du.textDim,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        BasicTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodySmall.copy(color = du.textPrimary),
                            cursorBrush = SolidColor(du.textPrimary),
                            modifier = Modifier
                                .fillMaxWidth()
                                .onFocusChanged { searchFocused = it.isFocused }
                        )
                    }
                    AnimatedVisibility(
                        visible = searchQuery.isNotEmpty(),
                        enter = fadeIn(tween(180, easing = easeOut)),
                        exit = fadeOut(tween(130, easing = easeOut))
                    ) {
                        Icon(
                            imageVector = AppIcons.Close,
                            contentDescription = tr("Очистить поиск", "Clear search"),
                            tint = du.textDim,
                            modifier = Modifier.size(14.dp).clickable { searchQuery = "" }
                        )
                    }
                }
            }

            Spacer(Modifier.height(8.dp))

            val activeWorkspaceName = remember(workspaces, activeWorkspaceId) {
                workspaces.firstOrNull { it.id == activeWorkspaceId }?.name
            }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    DrawerShortcutTile(
                        icon = AppIcons.Connectors,
                        title = tr("Коннекторы", "Connectors"),
                        count = connectorsCount,
                        highlighted = connectorsCount > 0,
                        onClick = onOpenConnectors,
                        modifier = Modifier.weight(1f)
                    )
                    DrawerShortcutTile(
                        icon = AppIcons.Folder,
                        title = activeWorkspaceName ?: tr("Пространства", "Workspaces"),
                        count = workspaces.size,
                        highlighted = activeWorkspaceId != null,
                        onClick = onOpenWorkspaces,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    DrawerShortcutTile(
                        icon = AppIcons.Code,
                        title = tr("Скиллы", "Skills"),
                        count = skillsCount,
                        highlighted = skillsCount > 0,
                        onClick = onOpenSkills,
                        modifier = Modifier.weight(1f)
                    )
                    DrawerShortcutTile(
                        icon = AppIcons.History,
                        title = tr("Автоматизации", "Automations"),
                        count = automationsCount,
                        highlighted = automationsCount > 0,
                        onClick = onOpenAutomations,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

            AnimatedVisibility(
                visible = (loading && sessions.isEmpty()) || (indexingSearch && q.length >= 2),
                enter = fadeIn(tween(180, easing = easeOut)) + expandVertically(tween(200, easing = easeOut)),
                exit = fadeOut(tween(140, easing = easeOut)) + shrinkVertically(tween(160, easing = easeOut))
            ) {
                Column(modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
                    if (indexingSearch && q.length >= 2) {
                        Text(
                            text = tr("Поиск по сообщениям…", "Searching messages…"),
                            color = du.textDim,
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(start = 4.dp, bottom = 4.dp)
                        )
                    }
                    LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth(),
                        color = du.accent,
                        trackColor = du.borderSubtle
                    )
                }
            }
            errorText?.let { msg ->
                Text(
                    text = msg,
                    color = du.accentDanger,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp)
                )
            }

            LazyColumn(
                state = sessionsListState,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                if (filtered.isEmpty() && !loading && !indexingSearch) {
                    item {
                        Text(
                            text = if (searchQuery.isBlank()) tr("История диалогов пуста", "No chats yet") else tr("Ничего не найдено", "Nothing found"),
                            color = du.textDim,
                            style = MaterialTheme.typography.bodySmall,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth().padding(vertical = 20.dp)
                        )
                    }
                }
                items(filtered, key = { it.id }) { item ->
                    val isActive = item.id == activeSessionId
                    val match = if (q.length >= 2) searchMatches[item.id] else null
                    val bgColor by animateColorAsState(
                        targetValue = if (isActive) du.bgActive else du.bgSidebar,
                        animationSpec = tween(180, easing = easeOut),
                        label = "sessionBg"
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(ThemeTokens.RadiusMd))
                            .background(bgColor)
                            .clickable { onSelectSession(item, if (match != null) q else "") }
                            .padding(start = 10.dp, end = 4.dp, top = 7.dp, bottom = 7.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = item.title ?: untitled,
                                color = if (isActive) du.textPrimary else du.textMuted,
                                fontWeight = if (isActive) FontWeight.Medium else FontWeight.Normal,
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            if (match != null && match.matchCount > 1) {
                                Text(
                                    text = "${match.matchCount}",
                                    color = du.textDim,
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.padding(end = 4.dp)
                                )
                            }
                            IconButton(
                                onClick = { onDeleteSession(item) },
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(
                                    imageVector = AppIcons.Delete,
                                    contentDescription = tr("Удалить чат", "Delete chat"),
                                    tint = du.textDim,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                        if (match != null) {
                            val prefix = if (match.fromUser) tr("Вы: ", "You: ") else tr("Ответ: ", "Reply: ")
                            Text(
                                text = buildHighlightedSnippet(prefix, match.snippet, q, du.textPrimary),
                                color = du.textDim,
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(top = 2.dp, end = 8.dp)
                            )
                        }
                    }
                }
                if (hasMore && searchQuery.isBlank()) {
                    item {
                        OutlinedButton(
                            onClick = onLoadMore,
                            enabled = !loading,
                            border = BorderStroke(1.dp, du.borderDefault),
                            modifier = Modifier.fillMaxWidth().padding(top = 6.dp)
                        ) {
                            Text(tr("Показать ещё", "Load more"), color = du.textBody, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }

            HorizontalDivider(color = du.borderSubtle, modifier = Modifier.padding(vertical = 8.dp))

            if (quotaRemainingPercent != null) {
                val qColor = if (quotaRemainingPercent <= 20) du.accentDanger else du.textMuted
                val qFill = if (quotaRemainingPercent <= 20) du.accentDanger else du.textPrimary
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(ThemeTokens.RadiusSm))
                        .clickable(onClick = onOpenSettings)
                        .padding(horizontal = 4.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = tr("Квота", "Quota"),
                            color = du.textDim,
                            style = MaterialTheme.typography.labelSmall
                        )
                        Text(
                            text = "$quotaRemainingPercent%",
                            color = qColor,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Medium
                        )
                    }
                    LinearProgressIndicator(
                        progress = { quotaRemainingPercent.coerceIn(0, 100) / 100f },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(2.dp)
                            .clip(RoundedCornerShape(1.dp)),
                        color = qFill,
                        trackColor = du.borderSubtle,
                        gapSize = 0.dp,
                        drawStopIndicator = {}
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(ThemeTokens.RadiusMd))
                        .padding(horizontal = 4.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(26.dp)
                            .clip(RoundedCornerShape(ThemeTokens.RadiusSm))
                            .background(du.bgSurfaceSub),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = AppIcons.Account,
                            contentDescription = null,
                            tint = du.textMuted,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                    Text(
                        text = accountLabel?.ifBlank { null } ?: tr("Аккаунт", "Account"),
                        color = du.textBody,
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }

                IconButton(
                    onClick = {
                        themeAngle += 180f
                        onToggleTheme()
                    },
                    modifier = Modifier.size(34.dp)
                ) {
                    val sunAlpha by animateFloatAsState(
                        targetValue = if (isDarkTheme) 1f else 0f,
                        animationSpec = tween(320),
                        label = "sunAlpha"
                    )
                    val moonAlpha by animateFloatAsState(
                        targetValue = if (isDarkTheme) 0f else 1f,
                        animationSpec = tween(320),
                        label = "moonAlpha"
                    )
                    Box(
                        modifier = Modifier.size(17.dp).rotate(animatedThemeAngle),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = AppIcons.Sun,
                            contentDescription = tr("Светлая тема", "Light theme"),
                            tint = du.textMuted,
                            modifier = Modifier.fillMaxSize().alpha(sunAlpha)
                        )
                        Icon(
                            imageVector = AppIcons.Moon,
                            contentDescription = tr("Тёмная тема", "Dark theme"),
                            tint = du.textMuted,
                            modifier = Modifier.fillMaxSize().alpha(moonAlpha)
                        )
                    }
                }

                IconButton(
                    onClick = onOpenSettings,
                    modifier = Modifier.size(34.dp)
                ) {
                    Icon(
                        imageVector = AppIcons.Settings,
                        contentDescription = tr("Настройки", "Settings"),
                        tint = du.textMuted,
                        modifier = Modifier.size(16.dp)
                    )
                }

                IconButton(
                    onClick = onLogout,
                    modifier = Modifier.size(34.dp)
                ) {
                    Icon(
                        imageVector = AppIcons.Logout,
                        contentDescription = tr("Выйти", "Sign out"),
                        tint = du.textMuted,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun TopUsageBadge(usage: UsageMetrics) {
    val du = MaterialTheme.deepUpgrade
    val clamped = usage.contextFraction.coerceIn(0f, 1f)
    val isWarn = clamped >= 0.8f
    val ringColor = if (isWarn) du.accentWarn else du.accent
    val pctValue = clamped * 100f
    val pctText = when {
        pctValue <= 0f && usage.totalTokens <= 0L -> "0%"
        pctValue < 0.1f -> "<0.1%"
        pctValue < 10f -> "${((pctValue * 10f).roundToInt() / 10f)}%"
        else -> "${pctValue.roundToInt()}%"
    }
    val tokensPart = if (usage.totalTokens > 0L) " · ${formatCompactTokens(usage.totalTokens)}" else ""
    val tpsUnit = tr("т/с", "t/s")
    val speedPart = usage.tokensPerSecond?.takeIf { it > 0.1f }?.let {
        " · ${((it * 10f).roundToInt() / 10f)} $tpsUnit"
    }.orEmpty()
    var detailsOpen by remember { mutableStateOf(false) }

    Box {
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .clickable { detailsOpen = true }
                .padding(horizontal = 4.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Canvas(modifier = Modifier.size(15.dp)) {
                val stroke = 2.2.dp.toPx()
                drawArc(
                    color = du.borderDefault,
                    startAngle = -90f,
                    sweepAngle = 360f,
                    useCenter = false,
                    style = Stroke(width = stroke, cap = StrokeCap.Round)
                )
                drawArc(
                    color = ringColor,
                    startAngle = -90f,
                    sweepAngle = 360f * clamped.coerceAtLeast(if (usage.totalTokens > 0L) 0.02f else 0f),
                    useCenter = false,
                    style = Stroke(width = stroke, cap = StrokeCap.Round)
                )
            }
            Text(
                text = pctText + tokensPart + speedPart,
                color = if (isWarn) du.accentWarn else du.textMuted,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
                softWrap = false
            )
        }

        DropdownMenu(
            expanded = detailsOpen,
            onDismissRequest = { detailsOpen = false },
            containerColor = du.bgSurface,
            shape = RoundedCornerShape(ThemeTokens.RadiusLg),
            tonalElevation = 0.dp,
            shadowElevation = 0.dp,
            border = BorderStroke(1.dp, du.borderSubtle)
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                UsageDetailLine(label = tr("Контекст", "Context"), value = pctText, valueColor = if (isWarn) du.accentWarn else du.textPrimary)
                UsageDetailLine(label = tr("Всего токенов", "Total tokens"), value = "${usage.totalTokens}", valueColor = du.textPrimary)
                if (usage.inputTokens > 0L) {
                    UsageDetailLine(label = tr("Вход", "Input"), value = "${usage.inputTokens}", valueColor = du.textMuted)
                }
                if (usage.outputTokens > 0L) {
                    UsageDetailLine(label = tr("Выход", "Output"), value = "${usage.outputTokens}", valueColor = du.textMuted)
                }
                usage.tokensPerSecond?.takeIf { it > 0.1f }?.let { spd ->
                    UsageDetailLine(
                        label = tr("Скорость", "Speed"),
                        value = "${((spd * 10f).roundToInt() / 10f)} $tpsUnit",
                        valueColor = du.textMuted
                    )
                }
            }
        }
    }
}

@Composable
private fun UsageDetailLine(label: String, value: String, valueColor: androidx.compose.ui.graphics.Color) {
    val du = MaterialTheme.deepUpgrade
    Row(
        modifier = Modifier.width(172.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            color = du.textMuted,
            style = MaterialTheme.typography.labelSmall
        )
        Text(
            text = value,
            color = valueColor,
            style = MaterialTheme.typography.labelSmall,
            fontFamily = FontFamily.Monospace
        )
    }
}

private fun formatCompactTokens(tokens: Long): String {
    val suffix = AppI18n.s("т", "t")
    return when {
        tokens < 1_000L -> "$tokens $suffix"
        tokens < 1_000_000L -> {
            val k = (tokens / 100f).roundToInt() / 10f
            val str = if (k % 1f == 0f) k.toInt().toString() else k.toString()
            "${str}K $suffix"
        }
        else -> {
            val m = (tokens / 100_000f).roundToInt() / 10f
            val str = if (m % 1f == 0f) m.toInt().toString() else m.toString()
            "${str}M $suffix"
        }
    }
}

@Composable
fun EmptyChatStage(
    @Suppress("UNUSED_PARAMETER") onSelectStarter: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val du = MaterialTheme.deepUpgrade
    val anchor = LocalSplashLogoAnchor.current
    val logoAlpha = remember { Animatable(if (anchor?.splashHoldingLogo == true) 1f else 0f) }
    val logoY = remember { Animatable(if (anchor?.splashHoldingLogo == true) 0f else 8f) }
    val titleAlpha = remember { Animatable(0f) }
    val titleY = remember { Animatable(10f) }
    val subAlpha = remember { Animatable(0f) }
    val subY = remember { Animatable(10f) }

    LaunchedEffect(Unit) {
        val easing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)
        launch { logoAlpha.animateTo(1f, tween(320, easing = easing)) }
        launch { logoY.animateTo(0f, tween(320, easing = easing)) }
        launch {
            delay(40)
            titleAlpha.animateTo(1f, tween(340, easing = easing))
        }
        launch {
            delay(40)
            titleY.animateTo(0f, tween(340, easing = easing))
        }
        launch {
            delay(85)
            subAlpha.animateTo(1f, tween(340, easing = easing))
        }
        launch {
            delay(85)
            subY.animateTo(0f, tween(340, easing = easing))
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        val showStaticLogo = anchor?.splashHoldingLogo != true
        ReSeekLogoMark(
            progress = 1f,
            width = 38.dp,
            height = 44.dp,
            modifier = Modifier
                .onGloballyPositioned { coords ->
                    if (anchor != null) {
                        val pos = coords.positionInRoot()
                        anchor.targetWidthPx = coords.size.width.toFloat()
                        anchor.targetHeightPx = coords.size.height.toFloat()
                        anchor.targetCenter = androidx.compose.ui.geometry.Offset(
                            x = pos.x + coords.size.width / 2f,
                            y = pos.y + coords.size.height / 2f
                        )
                    }
                }
                .alpha(if (showStaticLogo) logoAlpha.value else 0f)
                .offset { IntOffset(0, logoY.value.dp.toPx().roundToInt()) }
        )
        Spacer(Modifier.height(16.dp))
        Text(
            text = tr("Чем помочь?", "How can I help?"),
            color = du.textPrimary,
            style = MaterialTheme.typography.titleLarge,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .alpha(titleAlpha.value)
                .offset { IntOffset(0, titleY.value.dp.toPx().roundToInt()) }
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = tr(
                "Спрашивайте, разбирайте код или включайте глубокий анализ и поиск.",
                "Ask anything, inspect code, or enable deep reasoning and search."
            ),
            color = du.textMuted,
            style = MaterialTheme.typography.bodySmall,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .alpha(subAlpha.value)
                .offset { IntOffset(0, subY.value.dp.toPx().roundToInt()) }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DeepUpgradeComposer(
    prompt: String,
    onPromptChange: (String) -> Unit,
    attachments: List<ChatAttachment>,
    onRemoveAttachment: (String) -> Unit,
    onToggleAttachmentTarget: (String) -> Unit = {},
    onPasteUris: (List<android.net.Uri>) -> Unit = {},
    onOpenAttachSheet: () -> Unit,
    quotedText: String? = null,
    onClearQuote: () -> Unit = {},
    thinkingEnabled: Boolean,
    onToggleThinking: () -> Unit,
    reasoningLevel: Int = ReasoningLevels.DEFAULT_LEVEL,
    onReasoningLevelChange: (Int) -> Unit = {},
    researchLevel: Int = ResearchLevels.MIN_LEVEL,
    onResearchLevelChange: (Int) -> Unit = {},
    searchEnabled: Boolean,
    onToggleSearch: () -> Unit,
    agentEnabled: Boolean,
    onToggleAgent: () -> Unit,
    streaming: Boolean,
    enabledSkills: List<com.example.deepseekclient.data.skills.SkillEntry> = emptyList(),
    dictating: Boolean = false,
    dictationFinishing: Boolean = false,
    dictationLevel: Float = 0f,
    dictationPartial: String = "",
    onStartDictation: () -> Unit = {},
    onCancelDictation: () -> Unit = {},
    onFinishDictation: () -> Unit = {},
    onOpenLiveVoice: () -> Unit,
    onSend: () -> Unit,
    onStop: () -> Unit
) {
    val du = MaterialTheme.deepUpgrade
    var focused by remember { mutableStateOf(false) }
    var placeholderIdx by remember { mutableIntStateOf(0) }
    var showReasoningSlider by remember { mutableStateOf(false) }
    var showResearchSlider by remember { mutableStateOf(false) }

    val placeholders = rotatingComposerPrompts()
    LaunchedEffect(prompt.isEmpty(), placeholders.size) {
        if (prompt.isNotEmpty()) return@LaunchedEffect
        while (true) {
            delay(5000)
            placeholderIdx = (placeholderIdx + 1) % placeholders.size
        }
    }

    val uploadingAny = attachments.any { it.uploading }
    val hasReadyAttachments = attachments.any {
        (it.target == com.example.deepseekclient.data.AttachmentTarget.CONTAINER && !it.alpinePath.isNullOrBlank()) ||
            (it.target == com.example.deepseekclient.data.AttachmentTarget.CHAT && it.serverId != null)
    }
    val hasDraftPayload = prompt.isNotBlank() || attachments.isNotEmpty()
    val sendEnabled = !uploadingAny && (streaming || prompt.isNotBlank() || hasReadyAttachments)
    val actionMode = when {
        streaming -> 2 // Stop
        hasDraftPayload -> 1 // Send
        else -> 0 // Live voice
    }

    val slashQuery = remember(prompt) { com.example.deepseekclient.data.SlashCommands.detectActiveQuery(prompt) }
    val slashSuggestions = remember(slashQuery, enabledSkills) {
        if (slashQuery == null) emptyList()
        else com.example.deepseekclient.data.SlashCommands.filterSuggestions(slashQuery, enabledSkills)
    }
    val promptState = rememberTextFieldState(initialText = prompt)
    LaunchedEffect(promptState) {
        snapshotFlow { promptState.text.toString() }.collect { text ->
            if (text != prompt) onPromptChange(text)
        }
    }
    LaunchedEffect(prompt) {
        if (promptState.text.toString() != prompt) {
            promptState.setTextAndPlaceCursorAtEnd(prompt)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime).only(WindowInsetsSides.Bottom))
            .padding(start = 14.dp, end = 14.dp, bottom = 12.dp, top = 6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        AnimatedVisibility(
            visible = slashSuggestions.isNotEmpty() && !streaming,
            enter = fadeIn(tween(140)) + expandVertically(tween(160)),
            exit = fadeOut(tween(100)) + shrinkVertically(tween(120))
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 200.dp),
                shape = RoundedCornerShape(ThemeTokens.RadiusLg),
                color = du.bgSurface,
                border = BorderStroke(1.dp, du.borderDefault)
            ) {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    slashSuggestions.forEachIndexed { idx, item ->
                        if (idx > 0) HorizontalDivider(color = du.borderSubtle)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onPromptChange(
                                        com.example.deepseekclient.data.SlashCommands.applySuggestion(prompt, item.command)
                                    )
                                }
                                .padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = if (item.isSkill) AppIcons.Code else AppIcons.History,
                                contentDescription = null,
                                tint = du.textMuted,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = item.title,
                                color = du.textPrimary,
                                style = MaterialTheme.typography.labelLarge,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = item.subtitle,
                                color = du.textMuted,
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(24.dp),
            color = du.bgSurface,
            border = if (focused) BorderStroke(1.dp, du.borderSubtle) else null
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                AnimatedVisibility(
                    visible = !quotedText.isNullOrBlank(),
                    enter = fadeIn(tween(180, easing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f))) +
                        expandVertically(tween(200, easing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f))),
                    exit = fadeOut(tween(130, easing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f))) +
                        shrinkVertically(tween(150, easing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)))
                ) {
                    val q = quotedText.orEmpty()
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(ThemeTokens.RadiusMd),
                        color = du.bgCode,
                        border = BorderStroke(1.dp, du.borderSubtle)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(2.dp)
                                    .height(26.dp)
                                    .clip(RoundedCornerShape(1.dp))
                                    .background(du.textMuted)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = tr("Цитата", "Quote"),
                                    color = du.textMuted,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    text = q.replace('\n', ' '),
                                    color = du.textBody,
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(
                                onClick = onClearQuote,
                                modifier = Modifier.size(26.dp)
                            ) {
                                Icon(
                                    imageVector = AppIcons.Close,
                                    contentDescription = tr("Убрать цитату", "Remove quote"),
                                    tint = du.textDim,
                                    modifier = Modifier.size(13.dp)
                                )
                            }
                        }
                    }
                }

                AnimatedVisibility(
                    visible = attachments.isNotEmpty(),
                    enter = fadeIn(tween(200, easing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f))) +
                        expandVertically(tween(220, easing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f))),
                    exit = fadeOut(tween(140, easing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f))) +
                        shrinkVertically(tween(160, easing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        attachments
                            .filterNot { it.localId.startsWith("vid_frame_") || it.localId.startsWith("vid_audio_") }
                            .forEach { att ->
                            AttachmentPreviewCard(
                                att = att,
                                onRemove = { onRemoveAttachment(att.localId) },
                                onToggleTarget = { onToggleAttachmentTarget(att.localId) }
                            )
                        }
                    }
                }

                AnimatedContent(
                    targetState = dictating || dictationFinishing,
                    transitionSpec = {
                        (fadeIn(tween(180)) + expandVertically(tween(220))) togetherWith
                            (fadeOut(tween(140)) + shrinkVertically(tween(180)))
                    },
                    label = "composer_dictation_morph"
                ) { isVoiceMode ->
                    if (isVoiceMode) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (dictationPartial.isNotBlank()) {
                                Text(
                                    text = dictationPartial,
                                    color = du.textPrimary,
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 2.dp)
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = du.bgSurfaceSub,
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(CircleShape)
                                        .clickable(onClick = onCancelDictation)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = AppIcons.Close,
                                            contentDescription = tr("Отмена", "Cancel"),
                                            tint = du.textMuted,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                                DictationWaveform(
                                    level = if (dictationFinishing) 0.1f else dictationLevel,
                                    modifier = Modifier.weight(1f).height(28.dp)
                                )
                                Surface(
                                    shape = CircleShape,
                                    color = du.textPrimary,
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(CircleShape)
                                        .clickable(enabled = !dictationFinishing, onClick = onFinishDictation)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        if (dictationFinishing) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(16.dp),
                                                strokeWidth = 2.dp,
                                                color = du.bgPage
                                            )
                                        } else {
                                            Icon(
                                                imageVector = AppIcons.Check,
                                                contentDescription = tr("Готово", "Done"),
                                                tint = du.bgPage,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 2.dp, vertical = 4.dp)
                            ) {
                                if (promptState.text.isEmpty()) {
                                    Text(
                                        text = tr("Сообщение для DeepSeek", "Message DeepSeek"),
                                        color = du.textDim,
                                        style = MaterialTheme.typography.bodyMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                val receiveContentListener = remember(onPasteUris) {
                                    ReceiveContentListener { transferableContent ->
                                        if (!transferableContent.hasMediaType(MediaType.Image)) {
                                            return@ReceiveContentListener transferableContent
                                        }
                                        val uris = mutableListOf<android.net.Uri>()
                                        val remaining = transferableContent.consume { item ->
                                            val uri = item.uri
                                            if (uri != null) {
                                                uris += uri
                                                true
                                            } else {
                                                false
                                            }
                                        }
                                        if (uris.isNotEmpty()) {
                                            onPasteUris(uris)
                                        }
                                        remaining
                                    }
                                }
                                BasicTextField(
                                    state = promptState,
                                    lineLimits = TextFieldLineLimits.MultiLine(maxHeightInLines = 6),
                                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = du.textPrimary),
                                    cursorBrush = SolidColor(du.textPrimary),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .contentReceiver(receiveContentListener)
                                        .onFocusChanged { focused = it.isFocused }
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                    Surface(
                        shape = CircleShape,
                        color = du.bgSurfaceSub,
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .clickable(enabled = !streaming, onClick = onOpenAttachSheet)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = AppIcons.Add,
                                contentDescription = tr("Прикрепить", "Attach"),
                                tint = du.textMuted,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }

                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .horizontalScroll(rememberScrollState()),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        ComposerModePill(
                            label = tr("Агент", "Agent"),
                            icon = AppIcons.Terminal,
                            active = agentEnabled,
                            onClick = onToggleAgent
                        )
                        ComposerModePill(
                            label = tr("Анализ", "Think"),
                            icon = AppIcons.Think,
                            active = thinkingEnabled,
                            onClick = onToggleThinking,
                            onLongClick = { showReasoningSlider = true },
                            badge = if (reasoningLevel != ReasoningLevels.DEFAULT_LEVEL) {
                                "${ReasoningLevels.clamp(reasoningLevel) * 25}%"
                            } else {
                                null
                            },
                            indicator = reasoningLevel != ReasoningLevels.DEFAULT_LEVEL,
                            accentProgress = if (reasoningLevel == ReasoningLevels.DEFAULT_LEVEL) {
                                0f
                            } else {
                                ReasoningLevels.progress(reasoningLevel)
                            }
                        )
                        ComposerModePill(
                            label = tr("Поиск", "Search"),
                            icon = AppIcons.Globe,
                            active = searchEnabled,
                            onClick = onToggleSearch,
                            onLongClick = { showResearchSlider = true },
                            badge = if (ResearchLevels.isActive(researchLevel)) {
                                "R${ResearchLevels.clamp(researchLevel)}"
                            } else {
                                null
                            },
                            indicator = ResearchLevels.isActive(researchLevel),
                            accentProgress = if (ResearchLevels.isActive(researchLevel)) {
                                ResearchLevels.progress(researchLevel)
                            } else {
                                0f
                            }
                        )
                    }

                    if (!streaming) {
                        Surface(
                            shape = CircleShape,
                            color = du.bgSurfaceSub,
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .clickable(onClick = onStartDictation)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = AppIcons.Mic,
                                    contentDescription = tr("Голосовой ввод", "Voice input"),
                                    tint = du.textPrimary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }

                    val actionEnabled = actionMode != 1 || sendEnabled
                    Surface(
                        shape = CircleShape,
                        color = if (actionMode == 0) du.bgSurfaceSub else du.textPrimary.copy(alpha = if (actionMode == 1 && !sendEnabled) 0.35f else 1f),
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .clickable(enabled = actionEnabled) {
                                when (actionMode) {
                                    0 -> onOpenLiveVoice()
                                    1 -> onSend()
                                    else -> onStop()
                                }
                            }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            AnimatedContent(
                                targetState = actionMode,
                                transitionSpec = { fadeIn(tween(150)) togetherWith fadeOut(tween(120)) },
                                label = "composerAction"
                            ) { mode ->
                                when (mode) {
                                    0 -> Icon(
                                        imageVector = AppIcons.VoiceLive,
                                        contentDescription = tr("Голосовой режим", "Live voice"),
                                        tint = du.textPrimary,
                                        modifier = Modifier.size(19.dp)
                                    )
                                    1 -> Icon(
                                        imageVector = AppIcons.Send,
                                        contentDescription = tr("Отправить", "Send"),
                                        tint = du.bgPage,
                                        modifier = Modifier.size(19.dp)
                                    )
                                    else -> Icon(
                                        imageVector = AppIcons.Stop,
                                        contentDescription = tr("Остановить", "Stop"),
                                        tint = du.bgPage,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                    }
                }
            }
        }
        }
        }

        if (showReasoningSlider) {
            Popup(
                popupPositionProvider = ReasoningPopupPositionProvider,
                onDismissRequest = { showReasoningSlider = false },
                properties = PopupProperties(focusable = true)
            ) {
                ReasoningSliderPanel(
                    level = reasoningLevel,
                    onLevelChange = { level ->
                        onReasoningLevelChange(level)
                    }
                )
            }
        }

        if (showResearchSlider) {
            Popup(
                popupPositionProvider = ReasoningPopupPositionProvider,
                onDismissRequest = { showResearchSlider = false },
                properties = PopupProperties(focusable = true)
            ) {
                ResearchSliderPanel(
                    level = researchLevel,
                    onLevelChange = { level ->
                        onResearchLevelChange(level)
                    }
                )
            }
        }
    }
}

@Composable
private fun DictationWaveform(
    level: Float,
    modifier: Modifier = Modifier
) {
    val du = MaterialTheme.deepUpgrade
    val barCount = 24
    val smooth by animateFloatAsState(
        targetValue = level.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 80),
        label = "dictationLevel"
    )
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(65L)
            tick++
        }
    }
    androidx.compose.foundation.Canvas(modifier = modifier) {
        val step = size.width / barCount
        val barWidth = (step * 0.45f).coerceAtLeast(2.dp.toPx())
        val midY = size.height / 2f
        val minH = 4.dp.toPx()
        val maxH = size.height * 0.9f
        for (i in 0 until barCount) {
            val phase = (tick * 0.35f) + (i * 0.55f)
            val wave = ((kotlin.math.sin(phase.toDouble()) + 1.0) * 0.5).toFloat()
            val centerBias = 1f - kotlin.math.abs((i - (barCount - 1) / 2f) / ((barCount - 1) / 2f)) * 0.55f
            val h = (minH + (maxH - minH) * (0.22f + smooth * 0.78f) * wave * centerBias)
                .coerceIn(minH, maxH)
            val x = i * step + (step - barWidth) / 2f
            drawRoundRect(
                color = du.textPrimary.copy(alpha = 0.45f + 0.55f * smooth),
                topLeft = androidx.compose.ui.geometry.Offset(x, midY - h / 2f),
                size = androidx.compose.ui.geometry.Size(barWidth, h),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(barWidth / 2f, barWidth / 2f)
            )
        }
    }
}

@Composable
private fun AttachmentPreviewCard(
    att: ChatAttachment,
    onRemove: () -> Unit,
    onToggleTarget: () -> Unit
) {
    val du = MaterialTheme.deepUpgrade
    val isContainer = att.target == com.example.deepseekclient.data.AttachmentTarget.CONTAINER
    val canToggle = if (isContainer) !att.localFilePath.isNullOrBlank() || att.serverId != null else !att.alpinePath.isNullOrBlank()
    val borderColor = when {
        att.error != null -> du.accentDanger
        isContainer -> du.borderDefault
        else -> du.borderSubtle
    }
    Box(modifier = Modifier.size(width = 76.dp, height = 76.dp)) {
        Surface(
            shape = RoundedCornerShape(ThemeTokens.RadiusLg),
            color = du.bgCode,
            border = BorderStroke(1.dp, borderColor),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                if (att.isImage && att.preview != null) {
                    Image(
                        bitmap = att.preview,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(ThemeTokens.RadiusLg))
                    )
                } else {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                        modifier = Modifier.padding(bottom = 16.dp)
                    ) {
                        Icon(
                            imageVector = when {
                                isContainer -> AppIcons.Terminal
                                com.example.deepseekclient.data.LocalMediaProcessor.isVideo("", att.name) -> AppIcons.Play
                                com.example.deepseekclient.data.LocalMediaProcessor.isAudio("", att.name) -> AppIcons.VoiceLive
                                att.isImage -> AppIcons.Photo
                                else -> AppIcons.Paperclip
                            },
                            contentDescription = null,
                            tint = if (att.error != null) du.accentDanger else du.textMuted,
                            modifier = Modifier.size(20.dp)
                        )
                        val sizeText = com.example.deepseekclient.data.AttachmentRouting.formatBytes(att.sizeBytes)
                        if (sizeText.isNotEmpty()) {
                            Text(
                                text = sizeText,
                                color = du.textDim,
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }

                if (att.uploading) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(du.bgPage.copy(alpha = 0.72f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.padding(horizontal = 8.dp)
                        ) {
                            LinearProgressIndicator(
                                color = du.textPrimary,
                                trackColor = du.bgSurfaceSub,
                                modifier = Modifier.fillMaxWidth().height(2.5.dp)
                            )
                            Text(
                                text = att.statusText.ifBlank { tr("Загрузка...", "Uploading...") },
                                color = du.textMuted,
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }

        if (canToggle && !att.uploading) {
            Surface(
                shape = RoundedCornerShape(ThemeTokens.RadiusSm),
                color = if (isContainer) du.bgSurfaceSub else du.bgPage,
                border = BorderStroke(1.dp, du.borderSubtle),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 4.dp, start = 4.dp, end = 4.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(ThemeTokens.RadiusSm))
                    .clickable(onClick = onToggleTarget)
            ) {
                Text(
                    text = if (isContainer) "Alpine" else tr("Чат", "Chat"),
                    color = if (isContainer) du.textPrimary else du.textMuted,
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    softWrap = false,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                )
            }
        }

        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(4.dp)
                .size(20.dp)
                .clip(CircleShape)
                .background(du.bgPage)
                .clickable(onClick = onRemove),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = AppIcons.Close,
                contentDescription = tr("Удалить", "Remove"),
                tint = du.textPrimary,
                modifier = Modifier.size(11.dp)
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AttachMenuBottomSheet(
    onPickPhoto: () -> Unit,
    onPickFile: () -> Unit,
    onPickVideo: () -> Unit = {},
    onDismiss: () -> Unit
) {
    val du = MaterialTheme.deepUpgrade
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = du.bgSurface,
        contentColor = du.textPrimary,
        shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp),
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 10.dp, bottom = 6.dp)
                    .width(36.dp)
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(du.borderDefault)
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 22.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = tr("Прикрепить", "Attach"),
                color = du.textPrimary,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                AttachSheetTile(
                    title = tr("Фото", "Photo"),
                    icon = AppIcons.Photo,
                    onClick = {
                        onDismiss()
                        onPickPhoto()
                    },
                    modifier = Modifier.weight(1f)
                )
                AttachSheetTile(
                    title = tr("Файл", "File"),
                    icon = AppIcons.Paperclip,
                    onClick = {
                        onDismiss()
                        onPickFile()
                    },
                    modifier = Modifier.weight(1f)
                )
                AttachSheetTile(
                    title = tr("Видео", "Video"),
                    icon = AppIcons.Play,
                    onClick = {
                        onDismiss()
                        onPickVideo()
                    },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun AttachSheetTile(
    title: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val du = MaterialTheme.deepUpgrade
    Surface(
        modifier = modifier
            .height(98.dp)
            .clip(RoundedCornerShape(ThemeTokens.RadiusLg))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(ThemeTokens.RadiusLg),
        color = du.bgCode,
        border = BorderStroke(1.dp, du.borderSubtle)
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = title,
                tint = du.textPrimary,
                modifier = Modifier.size(26.dp)
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = title,
                color = du.textBody,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

@Composable
fun TextAttachmentModal(
    onAttach: (fileName: String, content: String) -> Unit,
    onDismiss: () -> Unit
) {
    val du = MaterialTheme.deepUpgrade
    var nameDraft by remember { mutableStateOf("snippet.txt") }
    var contentDraft by remember { mutableStateOf("") }

    DeepUpgradeModal(title = tr("Прикрепить текст", "Attach text"), onDismiss = onDismiss) {
        Surface(
            shape = RoundedCornerShape(ThemeTokens.RadiusMd),
            color = du.bgCode,
            border = BorderStroke(1.dp, du.borderSubtle),
            modifier = Modifier.fillMaxWidth()
        ) {
            Box(modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)) {
                if (nameDraft.isEmpty()) Text(tr("Имя файла", "File name"), color = du.textDim, style = MaterialTheme.typography.bodySmall)
                BasicTextField(
                    value = nameDraft,
                    onValueChange = { nameDraft = it },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodySmall.copy(color = du.textPrimary),
                    cursorBrush = SolidColor(du.textPrimary),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
        Surface(
            shape = RoundedCornerShape(ThemeTokens.RadiusMd),
            color = du.bgCode,
            border = BorderStroke(1.dp, du.borderSubtle),
            modifier = Modifier.fillMaxWidth().heightIn(min = 140.dp)
        ) {
            Box(modifier = Modifier.padding(12.dp)) {
                if (contentDraft.isEmpty()) {
                    Text(
                        tr("Вставьте код, лог или длинный текст…", "Paste code, log, or long text…"),
                        color = du.textDim,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                BasicTextField(
                    value = contentDraft,
                    onValueChange = { contentDraft = it },
                    textStyle = MaterialTheme.typography.bodySmall.copy(color = du.textPrimary),
                    cursorBrush = SolidColor(du.textPrimary),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 120.dp)
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically
        ) {
            ModalGhostButton(tr("Отмена", "Cancel"), onClick = onDismiss)
            Spacer(Modifier.width(6.dp))
            ModalPrimaryPill(tr("Прикрепить", "Attach"), enabled = contentDraft.isNotBlank()) {
                onAttach(nameDraft, contentDraft)
            }
        }
    }
}

private object ReasoningPopupPositionProvider : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize
    ): IntOffset {
        val x = (anchorBounds.left + anchorBounds.width / 2 - popupContentSize.width / 2)
            .coerceIn(0, (windowSize.width - popupContentSize.width).coerceAtLeast(0))
        val y = (anchorBounds.top - popupContentSize.height - 22)
            .coerceIn(0, (windowSize.height - popupContentSize.height).coerceAtLeast(0))
        return IntOffset(x, y)
    }
}

@Composable
private fun ReasoningSliderPanel(
    level: Int,
    onLevelChange: (Int) -> Unit
) {
    val du = MaterialTheme.deepUpgrade
    val clampedLevel = ReasoningLevels.clamp(level)
    val animatedLevel by animateFloatAsState(
        targetValue = clampedLevel.toFloat(),
        animationSpec = spring(dampingRatio = 0.82f, stiffness = 560f),
        label = "reasoningSliderLevel"
    )
    val progress = (animatedLevel / ReasoningLevels.MAX_LEVEL.toFloat()).coerceIn(0f, 1f)

    val startColor = lerp(Color(0xFF3A3548), Color(0xFF4C1D95), progress)
    val midColor = lerp(Color(0xFF55506B), Color(0xFF7C3AED), progress)
    val endColor = lerp(Color(0xFF7A7392), Color(0xFFC084FC), progress)

    val infinite = rememberInfiniteTransition(label = "reasoningParticles")
    val phase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 5600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "reasoningPhase"
    )

    var appeared by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { appeared = true }
    val enterScale by animateFloatAsState(
        targetValue = if (appeared) 1f else 0.94f,
        animationSpec = tween(200, easing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)),
        label = "reasoningEnterScale"
    )
    val enterAlpha by animateFloatAsState(
        targetValue = if (appeared) 1f else 0f,
        animationSpec = tween(160),
        label = "reasoningEnterAlpha"
    )

    val haptic = LocalHapticFeedback.current
    val density = androidx.compose.ui.platform.LocalDensity.current
    val thumbPadPx = with(density) { 12.5.dp.toPx() }
    var trackWidthPx by remember { mutableIntStateOf(1) }

    val currentLevel by rememberUpdatedState(clampedLevel)
    val currentOnLevelChange by rememberUpdatedState(onLevelChange)

    fun updateFromX(x: Float) {
        val usable = (trackWidthPx - thumbPadPx * 2f).coerceAtLeast(1f)
        val fraction = ((x - thumbPadPx) / usable).coerceIn(0f, 1f)
        val next = (fraction * ReasoningLevels.MAX_LEVEL).roundToInt()
            .coerceIn(ReasoningLevels.MIN_LEVEL, ReasoningLevels.MAX_LEVEL)
        if (next != currentLevel) {
            currentOnLevelChange(next)
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
    }

    Surface(
        modifier = Modifier
            .width(308.dp)
            .graphicsLayer {
                scaleX = enterScale
                scaleY = enterScale
                alpha = enterAlpha
            },
        shape = RoundedCornerShape(10.dp),
        color = du.bgSurface,
        border = BorderStroke(1.dp, du.borderDefault),
        shadowElevation = 14.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 11.dp, vertical = 9.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = tr("Глубина анализа", "Reasoning Effort"),
                    color = du.textPrimary,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
                Text(
                    text = tr(
                        ReasoningLevels.labelRu(clampedLevel),
                        ReasoningLevels.labelEn(clampedLevel)
                    ),
                    color = du.textPrimary,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(31.dp)
                    .onSizeChanged { trackWidthPx = it.width }
                    .pointerInput(Unit) {
                        detectTapGestures { offset -> updateFromX(offset.x) }
                    }
                    .pointerInput(Unit) {
                        detectHorizontalDragGestures(
                            onDragStart = { offset -> updateFromX(offset.x) },
                            onHorizontalDrag = { change, _ -> updateFromX(change.position.x) }
                        )
                    }
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val w = size.width
                    val h = size.height
                    val trackStart = 0f
                    val trackEnd = w
                    val trackWidth = trackEnd - trackStart
                    val trackH = 22.dp.toPx()
                    val trackTop = (h - trackH) / 2f
                    val cy = h / 2f
                    val trackCorner = CornerRadius(trackH / 2f, trackH / 2f)
                    val thumbRadius = 12.5.dp.toPx()
                    val thumbMin = trackStart + thumbRadius + 1.dp.toPx()
                    val thumbMax = (trackEnd - thumbRadius - 1.dp.toPx()).coerceAtLeast(thumbMin)
                    val thumbX = thumbMin + (thumbMax - thumbMin) * progress
                    val fillWidth = (thumbX + thumbRadius - trackStart).coerceIn(trackH, trackWidth)

                    // Unfilled pill track.
                    drawRoundRect(
                        color = du.bgCode,
                        topLeft = Offset(trackStart, trackTop),
                        size = Size(trackWidth, trackH),
                        cornerRadius = trackCorner
                    )

                    // Filled gradient pill.
                    drawRoundRect(
                        brush = Brush.horizontalGradient(
                            colorStops = arrayOf(
                                0f to startColor,
                                0.5f to midColor,
                                1f to endColor
                            ),
                            startX = trackStart,
                            endX = trackEnd
                        ),
                        topLeft = Offset(trackStart, trackTop),
                        size = Size(fillWidth, trackH),
                        cornerRadius = trackCorner
                    )

                    // Five snap divisions inside the track.
                    for (i in ReasoningLevels.MIN_LEVEL..ReasoningLevels.MAX_LEVEL) {
                        val divX = trackStart + trackWidth *
                            (i.toFloat() / ReasoningLevels.MAX_LEVEL.toFloat())
                        val divisionAlpha = if (i == clampedLevel) 0.42f else 0.2f
                        drawLine(
                            color = Color.White.copy(alpha = divisionAlpha),
                            start = Offset(divX, cy - 3.5.dp.toPx()),
                            end = Offset(divX, cy + 3.5.dp.toPx()),
                            strokeWidth = 1.1.dp.toPx(),
                            cap = StrokeCap.Round
                        )
                    }

                    // Small particles flow leftwards inside the filled part.
                    // Higher reasoning level = faster flow and more dots; only some have a soft glow.
                    val particleStart = trackStart + trackH * 0.58f
                    val particleEnd = (thumbX - thumbRadius * 0.85f).coerceAtLeast(particleStart)
                    if (particleEnd - particleStart > 2.dp.toPx()) {
                        val particleCount = (3f + progress * 20f).roundToInt()
                        val lane = (trackH * 0.5f - 5.5.dp.toPx()).coerceAtLeast(1f)
                        val travel = particleEnd - particleStart
                        repeat(particleCount) { i ->
                            val f1 = ((i * 37 + 11) % 101) / 101f
                            val f2 = ((i * 53 + 17) % 97) / 97f
                            val f3 = ((i * 29 + 7) % 89) / 89f
                            // Each dot keeps its own speed; the whole flow accelerates with the level.
                            val cyclesPerPhase = 0.45f + progress * 1.9f + f3 * 0.35f
                            val flow = (f1 + phase * cyclesPerPhase) % 1f
                            val x = particleEnd - flow * travel
                            val y = cy + (f2 * 2f - 1f) * lane
                            val twinkle = 0.45f + 0.55f * (
                                (sin(phase * (2f * PI.toFloat()) * (1.2f + f3) + i * 2.4f) + 1f) * 0.5f
                                )
                            val alpha = ((0.32f + 0.62f * progress) * twinkle).coerceIn(0f, 1f)
                            val radius = (0.52f + f3 * 0.55f + progress * 0.14f).dp.toPx()
                            if (i % 4 == 0 && progress > 0.2f) {
                                drawCircle(
                                    color = Color.White.copy(alpha = alpha * 0.16f),
                                    radius = radius * 2.4f,
                                    center = Offset(x, y)
                                )
                            }
                            drawCircle(
                                color = Color.White.copy(alpha = alpha),
                                radius = radius,
                                center = Offset(x, y)
                            )
                        }
                    }

                    // Large white thumb without any halo/glow.
                    drawCircle(
                        color = Color.Black.copy(alpha = 0.24f),
                        radius = thumbRadius + 0.6.dp.toPx(),
                        center = Offset(thumbX, cy + 1.dp.toPx())
                    )
                    drawCircle(
                        color = Color.White,
                        radius = thumbRadius,
                        center = Offset(thumbX, cy)
                    )
                }
            }
        }
    }
}

@Composable
private fun ResearchSliderPanel(
    level: Int,
    onLevelChange: (Int) -> Unit
) {
    val du = MaterialTheme.deepUpgrade
    val clampedLevel = ResearchLevels.clamp(level)
    val animatedLevel by animateFloatAsState(
        targetValue = clampedLevel.toFloat(),
        animationSpec = spring(dampingRatio = 0.82f, stiffness = 560f),
        label = "researchSliderLevel"
    )
    val progress = (animatedLevel / ResearchLevels.MAX_LEVEL.toFloat()).coerceIn(0f, 1f)
    val maxLevel = ResearchLevels.MAX_LEVEL

    val startColor = lerp(Color(0xFF27333F), Color(0xFF0C4A6E), progress)
    val midColor = lerp(Color(0xFF3A4A5C), Color(0xFF0284C7), progress)
    val endColor = lerp(Color(0xFF55687C), Color(0xFF38BDF8), progress)

    val infinite = rememberInfiniteTransition(label = "researchParticles")
    val phase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 5200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "researchPhase"
    )

    var appeared by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { appeared = true }
    val enterScale by animateFloatAsState(
        targetValue = if (appeared) 1f else 0.94f,
        animationSpec = tween(200, easing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)),
        label = "researchEnterScale"
    )
    val enterAlpha by animateFloatAsState(
        targetValue = if (appeared) 1f else 0f,
        animationSpec = tween(160),
        label = "researchEnterAlpha"
    )

    val haptic = LocalHapticFeedback.current
    val density = androidx.compose.ui.platform.LocalDensity.current
    val thumbPadPx = with(density) { 12.5.dp.toPx() }
    var trackWidthPx by remember { mutableIntStateOf(1) }

    val currentLevel by rememberUpdatedState(clampedLevel)
    val currentOnLevelChange by rememberUpdatedState(onLevelChange)

    fun updateFromX(x: Float) {
        val usable = (trackWidthPx - thumbPadPx * 2f).coerceAtLeast(1f)
        val fraction = ((x - thumbPadPx) / usable).coerceIn(0f, 1f)
        val next = (fraction * maxLevel).roundToInt()
            .coerceIn(ResearchLevels.MIN_LEVEL, maxLevel)
        if (next != currentLevel) {
            currentOnLevelChange(next)
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
    }

    Surface(
        modifier = Modifier
            .width(308.dp)
            .graphicsLayer {
                scaleX = enterScale
                scaleY = enterScale
                alpha = enterAlpha
            },
        shape = RoundedCornerShape(10.dp),
        color = du.bgSurface,
        border = BorderStroke(1.dp, du.borderDefault),
        shadowElevation = 14.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 11.dp, vertical = 9.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = tr("Глубина исследования", "Research Depth"),
                    color = du.textPrimary,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
                Text(
                    text = tr(
                        ResearchLevels.labelRu(clampedLevel),
                        ResearchLevels.labelEn(clampedLevel)
                    ),
                    color = du.textPrimary,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(31.dp)
                    .onSizeChanged { trackWidthPx = it.width }
                    .pointerInput(Unit) {
                        detectTapGestures { offset -> updateFromX(offset.x) }
                    }
                    .pointerInput(Unit) {
                        detectHorizontalDragGestures(
                            onDragStart = { offset -> updateFromX(offset.x) },
                            onHorizontalDrag = { change, _ -> updateFromX(change.position.x) }
                        )
                    }
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val w = size.width
                    val h = size.height
                    val trackWidth = w
                    val trackH = 22.dp.toPx()
                    val trackTop = (h - trackH) / 2f
                    val cy = h / 2f
                    val trackCorner = CornerRadius(trackH / 2f, trackH / 2f)
                    val thumbRadius = 12.5.dp.toPx()
                    val thumbMin = thumbRadius + 1.dp.toPx()
                    val thumbMax = (w - thumbRadius - 1.dp.toPx()).coerceAtLeast(thumbMin)
                    val thumbX = thumbMin + (thumbMax - thumbMin) * progress
                    val fillWidth = (thumbX + thumbRadius).coerceIn(trackH, trackWidth)

                    drawRoundRect(
                        color = du.bgCode,
                        topLeft = Offset(0f, trackTop),
                        size = Size(trackWidth, trackH),
                        cornerRadius = trackCorner
                    )
                    drawRoundRect(
                        brush = Brush.horizontalGradient(
                            colorStops = arrayOf(
                                0f to startColor,
                                0.5f to midColor,
                                1f to endColor
                            ),
                            startX = 0f,
                            endX = w
                        ),
                        topLeft = Offset(0f, trackTop),
                        size = Size(fillWidth, trackH),
                        cornerRadius = trackCorner
                    )

                    for (i in ResearchLevels.MIN_LEVEL..maxLevel) {
                        val divX = trackWidth * (i.toFloat() / maxLevel.toFloat())
                        val divisionAlpha = if (i == clampedLevel) 0.42f else 0.2f
                        drawLine(
                            color = Color.White.copy(alpha = divisionAlpha),
                            start = Offset(divX, cy - 3.5.dp.toPx()),
                            end = Offset(divX, cy + 3.5.dp.toPx()),
                            strokeWidth = 1.1.dp.toPx(),
                            cap = StrokeCap.Round
                        )
                    }

                    val particleStart = trackH * 0.58f
                    val particleEnd = (thumbX - thumbRadius * 0.85f).coerceAtLeast(particleStart)
                    if (particleEnd - particleStart > 2.dp.toPx()) {
                        val particleCount = (2f + progress * 18f).roundToInt()
                        val lane = (trackH * 0.5f - 5.5.dp.toPx()).coerceAtLeast(1f)
                        val travel = particleEnd - particleStart
                        repeat(particleCount) { i ->
                            val f1 = ((i * 41 + 13) % 101) / 101f
                            val f2 = ((i * 59 + 19) % 97) / 97f
                            val f3 = ((i * 31 + 5) % 89) / 89f
                            val cyclesPerPhase = 0.45f + progress * 1.8f + f3 * 0.35f
                            val flow = (f1 + phase * cyclesPerPhase) % 1f
                            val x = particleEnd - flow * travel
                            val y = cy + (f2 * 2f - 1f) * lane
                            val twinkle = 0.45f + 0.55f * (
                                (sin(phase * (2f * PI.toFloat()) * (1.2f + f3) + i * 2.4f) + 1f) * 0.5f
                                )
                            val alpha = ((0.3f + 0.62f * progress) * twinkle).coerceIn(0f, 1f)
                            val radius = (0.52f + f3 * 0.55f + progress * 0.14f).dp.toPx()
                            if (i % 4 == 0 && progress > 0.2f) {
                                drawCircle(
                                    color = Color.White.copy(alpha = alpha * 0.16f),
                                    radius = radius * 2.4f,
                                    center = Offset(x, y)
                                )
                            }
                            drawCircle(
                                color = Color.White.copy(alpha = alpha),
                                radius = radius,
                                center = Offset(x, y)
                            )
                        }
                    }

                    drawCircle(
                        color = Color.Black.copy(alpha = 0.24f),
                        radius = thumbRadius + 0.6.dp.toPx(),
                        center = Offset(thumbX, cy + 1.dp.toPx())
                    )
                    drawCircle(
                        color = Color.White,
                        radius = thumbRadius,
                        center = Offset(thumbX, cy)
                    )
                }
            }

            Text(
                text = tr(
                    ResearchLevels.descriptionRu(clampedLevel),
                    ResearchLevels.descriptionEn(clampedLevel)
                ),
                color = du.textMuted,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ComposerModePill(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    active: Boolean,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    badge: String? = null,
    indicator: Boolean = false,
    accentProgress: Float = 0f
) {
    val du = MaterialTheme.deepUpgrade
    val purpleAccent = Color(0xFFB15CFF)
    val purpleSoft = Color(0xFF8B5CF6)
    val accentColor = if (accentProgress > 0f) {
        lerp(du.accentText, purpleAccent, accentProgress)
    } else {
        du.accentText
    }
    val activeSurface = if (accentProgress > 0f) {
        lerp(du.accentSoft, purpleSoft.copy(alpha = 0.28f), accentProgress)
    } else {
        du.accentSoft
    }
    val activeBorder = if (accentProgress > 0f) {
        lerp(du.borderDefault, purpleAccent.copy(alpha = 0.72f), accentProgress)
    } else {
        du.borderDefault
    }
    Surface(
        shape = RoundedCornerShape(ThemeTokens.RadiusPill),
        color = if (active) activeSurface else du.bgSurfaceSub,
        border = if (active) BorderStroke(1.dp, activeBorder) else null,
        modifier = Modifier
            .clip(RoundedCornerShape(ThemeTokens.RadiusPill))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = if (active) 9.dp else 8.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = if (active) accentColor else du.textMuted,
                    modifier = Modifier.size(16.dp)
                )
                if (indicator && !active) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .offset(x = 3.dp, y = (-2).dp)
                            .size(5.dp)
                            .clip(CircleShape)
                            .background(purpleAccent)
                    )
                }
            }
            AnimatedVisibility(
                visible = active,
                enter = fadeIn(tween(160)) + expandHorizontally(tween(180)),
                exit = fadeOut(tween(120)) + shrinkHorizontally(tween(160))
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = label,
                        color = accentColor,
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.padding(start = 4.dp)
                    )
                    if (badge != null) {
                        Text(
                            text = badge,
                            color = accentColor.copy(alpha = 0.78f),
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.padding(start = 3.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DeepUpgradeModal(
    title: String,
    onDismiss: () -> Unit,
    content: @Composable () -> Unit
) {
    val du = MaterialTheme.deepUpgrade
    val alpha = remember { Animatable(0f) }
    val offsetY = remember { Animatable(22f) }
    LaunchedEffect(Unit) {
        val ease = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)
        launch { alpha.animateTo(1f, tween(200, easing = ease)) }
        launch { offsetY.animateTo(0f, tween(220, easing = ease)) }
    }
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    this.alpha = alpha.value
                    this.translationY = offsetY.value
                },
            shape = RoundedCornerShape(ThemeTokens.RadiusXl),
            color = du.bgSurface,
            border = BorderStroke(1.dp, du.borderDefault)
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = title,
                    color = du.textPrimary,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                content()
            }
        }
    }
}

@Composable
private fun ModalPrimaryPill(
    label: String,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    val du = MaterialTheme.deepUpgrade
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(ThemeTokens.RadiusMd))
            .background(du.textPrimary.copy(alpha = if (enabled) 1f else 0.35f))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = du.bgPage,
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            softWrap = false
        )
    }
}

@Composable
private fun ModalGhostButton(
    label: String,
    color: androidx.compose.ui.graphics.Color? = null,
    onClick: () -> Unit
) {
    val du = MaterialTheme.deepUpgrade
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(ThemeTokens.RadiusMd))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = color ?: du.textMuted,
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            softWrap = false
        )
    }
}

@Composable
fun ManualSessionDialog(
    initialId: String,
    onOpen: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val du = MaterialTheme.deepUpgrade
    var draft by remember(initialId) { mutableStateOf(initialId) }
    DeepUpgradeModal(title = tr("Открыть диалог по ID", "Open chat by ID"), onDismiss = onDismiss) {
        Surface(
            shape = RoundedCornerShape(ThemeTokens.RadiusMd),
            color = du.bgCode,
            border = BorderStroke(1.dp, du.borderSubtle),
            modifier = Modifier.fillMaxWidth()
        ) {
            Box(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                if (draft.isEmpty()) {
                    Text(tr("ID сессии", "Session ID"), color = du.textDim, style = MaterialTheme.typography.bodyMedium)
                }
                BasicTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = du.textPrimary),
                    cursorBrush = SolidColor(du.textPrimary),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically
        ) {
            ModalGhostButton(tr("Отмена", "Cancel"), onClick = onDismiss)
            Spacer(Modifier.width(6.dp))
            ModalPrimaryPill(tr("Открыть", "Open"), enabled = draft.isNotBlank()) { onOpen(draft.trim()) }
        }
    }
}

@Composable
fun EditMessageModal(
    initialText: String,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val du = MaterialTheme.deepUpgrade
    var draft by remember(initialText) { mutableStateOf(initialText) }
    DeepUpgradeModal(title = tr("Изменить сообщение", "Edit message"), onDismiss = onDismiss) {
        Surface(
            shape = RoundedCornerShape(ThemeTokens.RadiusMd),
            color = du.bgCode,
            border = BorderStroke(1.dp, du.borderSubtle),
            modifier = Modifier.fillMaxWidth()
        ) {
            BasicTextField(
                value = draft,
                onValueChange = { draft = it },
                maxLines = 6,
                textStyle = MaterialTheme.typography.bodyMedium.copy(color = du.textPrimary),
                cursorBrush = SolidColor(du.textPrimary),
                modifier = Modifier.fillMaxWidth().padding(12.dp)
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically
        ) {
            ModalGhostButton(tr("Отмена", "Cancel"), onClick = onDismiss)
            Spacer(Modifier.width(6.dp))
            ModalPrimaryPill(tr("Сохранить", "Save"), enabled = draft.isNotBlank()) { onSave(draft.trim()) }
        }
    }
}

@Composable
fun ConfirmDeleteAllDialog(
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val du = MaterialTheme.deepUpgrade
    DeepUpgradeModal(title = tr("Удалить все диалоги", "Delete all chats"), onDismiss = onDismiss) {
        Text(
            text = tr(
                "Все сохранённые чаты в аккаунте будут удалены. Это действие нельзя отменить.",
                "All saved chats in this account will be deleted. This cannot be undone."
            ),
            color = du.textMuted,
            style = MaterialTheme.typography.bodySmall
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically
        ) {
            ModalGhostButton(tr("Отмена", "Cancel"), onClick = onDismiss)
            Spacer(Modifier.width(6.dp))
            ModalGhostButton(tr("Удалить все", "Delete all"), color = du.accentDanger, onClick = onConfirm)
        }
    }
}

@Composable
fun ToolApprovalDialog(
    approval: PendingToolApproval,
    onDecision: (ToolApprovalDecision) -> Unit
) {
    val du = MaterialTheme.deepUpgrade
    DeepUpgradeModal(title = tr("Команда агента", "Agent command"), onDismiss = { onDecision(ToolApprovalDecision.DENY) }) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = AppIcons.Terminal,
                contentDescription = null,
                tint = du.textMuted,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = approval.title,
                color = du.textPrimary,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
        }

        approval.warningText?.let { warning ->
            Text(
                text = warning,
                color = du.accentDanger,
                style = MaterialTheme.typography.labelSmall
            )
        }

        Surface(
            shape = RoundedCornerShape(ThemeTokens.RadiusMd),
            color = du.bgCode,
            border = BorderStroke(1.dp, du.borderSubtle),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 260.dp)
        ) {
            Box(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(10.dp)
            ) {
                Text(
                    text = approval.detail,
                    color = du.textMuted,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.5.sp,
                    lineHeight = 16.sp
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            ModalGhostButton(tr("Отклонить", "Deny"), color = du.accentDanger) {
                onDecision(ToolApprovalDecision.DENY)
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (approval.allowAlways) {
                    ModalGhostButton(tr("Всегда", "Always")) {
                        onDecision(ToolApprovalDecision.ALLOW_CHAT)
                    }
                }
                ModalPrimaryPill(tr("Выполнить", "Run")) {
                    onDecision(ToolApprovalDecision.ALLOW_ONCE)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DeepUpgradeSettingsScreen(
    initialAutoApprove: Boolean,
    initialAutoExpandThinking: Boolean = true,
    initialTimeoutSec: Int,
    initialLanguage: String,
    initialMemory: String,
    initialAutoMemoryEnabled: Boolean = true,
    activeWorkspaceName: String? = null,
    autoMemoryFacts: List<MemoryFact> = emptyList(),
    onDeleteAutoFact: (String) -> Unit = {},
    onClearAutoFacts: () -> Unit = {},
    initialPhotoPickerMode: String,
    initialFilePickerMode: String,
    initialCustomPickers: List<CustomPickerConfig>,
    initialUiScale: Float,
    initialAppLanguage: AppLanguage = AppLanguage.SYSTEM,
    initialTokenEconomyEnabled: Boolean = true,
    initialConciseAnswers: Boolean = false,
    initialTokenLimitsEnabled: Boolean = false,
    initialTokenLimit5h: Long = TokenEconomy.DEFAULT_TOKEN_LIMIT_5H,
    initialTokenLimitDaily: Long = TokenEconomy.DEFAULT_TOKEN_LIMIT_DAILY,
    initialTokenLimitMonthly: Long = TokenEconomy.DEFAULT_TOKEN_LIMIT_MONTHLY,
    initialToolResultDelayMs: Int = TokenEconomy.DEFAULT_TOOL_RESULT_DELAY_MS,
    tokenStats: TokenStatsSnapshot = TokenStatsSnapshot(),
    onClearTokenStats: () -> Unit = {},
    initialSection: SettingsSection? = null,
    serverChatStatus: ServerChatStatus? = null,
    loadingServerStatus: Boolean = false,
    serverStatusError: String? = null,
    onRefreshServerStatus: () -> Unit = {},
    liveReactionsEnabled: Boolean = false,
    liveReactionsPreparing: Boolean = false,
    liveReactionsDone: Int = 0,
    liveReactionsTotal: Int = 0,
    liveReactionsReadyCount: Int = 0,
    liveReactionsCurrentLabel: String = "",
    liveReactionsError: String? = null,
    onToggleLiveReactions: (Boolean) -> Unit = {},
    onRefreshLiveReactions: () -> Unit = {},
    onCancelLiveReactions: () -> Unit = {},
    onClearLiveReactions: () -> Unit = {},
    onSave: (
        autoApprove: Boolean,
        timeoutSec: Int,
        language: String,
        memory: String,
        autoMemory: Boolean,
        photoMode: String,
        fileMode: String,
        pickers: List<CustomPickerConfig>,
        uiScale: Float,
        appLanguage: AppLanguage,
        economyEnabled: Boolean,
        concise: Boolean,
        limitsEnabled: Boolean,
        limit5h: Long,
        limitDaily: Long,
        limitMonthly: Long,
        toolDelayMs: Int,
        autoExpandThinking: Boolean
    ) -> Unit,
    onDismiss: () -> Unit
) {
    val du = MaterialTheme.deepUpgrade
    var selectedSection by remember(initialSection) { mutableStateOf(initialSection) }
    var autoApprove by remember(initialAutoApprove) { mutableStateOf(initialAutoApprove) }
    var autoExpandThinkingDraft by remember(initialAutoExpandThinking) { mutableStateOf(initialAutoExpandThinking) }
    var timeoutDraft by remember(initialTimeoutSec) { mutableStateOf(initialTimeoutSec.toString()) }
    var uiScaleDraft by remember(initialUiScale) { mutableFloatStateOf(initialUiScale.coerceIn(0.80f, 1.25f)) }
    var appLanguageDraft by remember(initialAppLanguage) { mutableStateOf(initialAppLanguage) }
    var economyDraft by remember(initialTokenEconomyEnabled) { mutableStateOf(initialTokenEconomyEnabled) }
    var conciseDraft by remember(initialConciseAnswers) { mutableStateOf(initialConciseAnswers) }
    var limitsEnabledDraft by remember(initialTokenLimitsEnabled) { mutableStateOf(initialTokenLimitsEnabled) }
    var limit5hDraft by remember(initialTokenLimit5h) {
        mutableStateOf((initialTokenLimit5h / 1000L).coerceAtLeast(1L).toString())
    }
    var limitDailyDraft by remember(initialTokenLimitDaily) {
        mutableStateOf((initialTokenLimitDaily / 1000L).coerceAtLeast(1L).toString())
    }
    var limitMonthlyDraft by remember(initialTokenLimitMonthly) {
        mutableStateOf((initialTokenLimitMonthly / 1000L).coerceAtLeast(1L).toString())
    }
    var toolDelayDraft by remember(initialToolResultDelayMs) {
        mutableIntStateOf(initialToolResultDelayMs)
    }

    val presetLanguages = remember { listOf("", "Русский", "English") }
    var customLangMode by remember(initialLanguage) {
        mutableStateOf(initialLanguage.isNotBlank() && initialLanguage !in presetLanguages)
    }
    var languageDraft by remember(initialLanguage) { mutableStateOf(initialLanguage) }
    var memoryDraft by remember(initialMemory) { mutableStateOf(initialMemory) }
    var autoMemoryDraft by remember(initialAutoMemoryEnabled) { mutableStateOf(initialAutoMemoryEnabled) }
    var photoModeDraft by remember(initialPhotoPickerMode) { mutableStateOf(initialPhotoPickerMode) }
    var fileModeDraft by remember(initialFilePickerMode) { mutableStateOf(initialFilePickerMode) }
    var customPickersDraft by remember(initialCustomPickers) { mutableStateOf(initialCustomPickers) }
    var addPickerForKind by remember { mutableStateOf<PickerTargetKind?>(null) }

    BackHandler(enabled = selectedSection != null) {
        selectedSection = null
    }

    LaunchedEffect(selectedSection) {
        if (selectedSection == SettingsSection.LIMITS || serverChatStatus == null) {
            onRefreshServerStatus()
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
                val saveCurrentSettings = {
                    val parsedTimeout = (timeoutDraft.toIntOrNull() ?: initialTimeoutSec).coerceIn(5, 600)
                    onSave(
                        autoApprove,
                        parsedTimeout,
                        languageDraft,
                        memoryDraft,
                        autoMemoryDraft,
                        photoModeDraft,
                        fileModeDraft,
                        customPickersDraft,
                        uiScaleDraft,
                        appLanguageDraft,
                        economyDraft,
                        conciseDraft,
                        limitsEnabledDraft,
                        parseLimitDraft(limit5hDraft, initialTokenLimit5h),
                        parseLimitDraft(limitDailyDraft, initialTokenLimitDaily),
                        parseLimitDraft(limitMonthlyDraft, initialTokenLimitMonthly),
                        toolDelayDraft,
                        autoExpandThinkingDraft
                    )
                }
                IconButton(
                    onClick = {
                        if (selectedSection != null) {
                            selectedSection = null
                        } else {
                            saveCurrentSettings()
                        }
                    },
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        imageVector = AppIcons.ArrowBack,
                        contentDescription = tr("Назад", "Back"),
                        tint = du.textPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Text(
                    text = selectedSection?.displayTitle() ?: tr("Настройки", "Settings"),
                    color = du.textPrimary,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
            }

            HorizontalDivider(color = du.borderSubtle)

            val settingsNavEase = remember { CubicBezierEasing(0.16f, 1f, 0.3f, 1f) }
            AnimatedContent(
                targetState = selectedSection,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                transitionSpec = {
                    val enteringDetail = targetState != null && initialState == null
                    if (enteringDetail) {
                        (slideInHorizontally(tween(220, easing = settingsNavEase)) { it / 6 } +
                            fadeIn(tween(200, easing = settingsNavEase))) togetherWith
                            (slideOutHorizontally(tween(180, easing = settingsNavEase)) { -it / 10 } +
                                fadeOut(tween(140, easing = settingsNavEase)))
                    } else {
                        (slideInHorizontally(tween(220, easing = settingsNavEase)) { -it / 6 } +
                            fadeIn(tween(200, easing = settingsNavEase))) togetherWith
                            (slideOutHorizontally(tween(180, easing = settingsNavEase)) { it / 10 } +
                                fadeOut(tween(140, easing = settingsNavEase)))
                    }.using(SizeTransform(clip = false))
                },
                label = "settingsSection"
            ) { section ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                if (section == null) {
                    SettingsSectionMenu(
                        appLanguage = appLanguageDraft,
                        uiScale = uiScaleDraft,
                        serverStatus = serverChatStatus,
                        loadingServerStatus = loadingServerStatus,
                        limitsEnabled = limitsEnabledDraft,
                        tokenStats = tokenStats,
                        autoMemoryCount = autoMemoryFacts.size,
                        hasUserMemory = memoryDraft.isNotBlank(),
                        photoMode = photoModeDraft,
                        fileMode = fileModeDraft,
                        liveReactionsEnabled = liveReactionsEnabled,
                        liveReactionsPreparing = liveReactionsPreparing,
                        liveReactionsReadyCount = liveReactionsReadyCount,
                        liveReactionsTotalCount = liveReactionsTotal,
                        liveReactionsDone = liveReactionsDone,
                        onSelect = { selectedSection = it }
                    )
                } else if (section == SettingsSection.LIVE) {
                    LiveReactionsSettingsContent(
                        enabled = liveReactionsEnabled,
                        preparing = liveReactionsPreparing,
                        done = liveReactionsDone,
                        total = liveReactionsTotal,
                        readyCount = liveReactionsReadyCount,
                        currentLabel = liveReactionsCurrentLabel,
                        error = liveReactionsError,
                        onToggle = onToggleLiveReactions,
                        onRefresh = onRefreshLiveReactions,
                        onCancel = onCancelLiveReactions,
                        onClear = onClearLiveReactions
                    )
                } else if (section == SettingsSection.GENERAL) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = tr("Язык приложения", "App language"),
                            color = du.textPrimary,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            SettingsChoiceChip(
                                label = tr("Системный", "System"),
                                selected = appLanguageDraft == AppLanguage.SYSTEM,
                                onClick = { appLanguageDraft = AppLanguage.SYSTEM }
                            )
                            SettingsChoiceChip(
                                label = "Русский",
                                selected = appLanguageDraft == AppLanguage.RU,
                                onClick = { appLanguageDraft = AppLanguage.RU }
                            )
                            SettingsChoiceChip(
                                label = "English",
                                selected = appLanguageDraft == AppLanguage.EN,
                                onClick = { appLanguageDraft = AppLanguage.EN }
                            )
                        }
                    }

                    HorizontalDivider(color = du.borderSubtle)

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        val scalePct = (uiScaleDraft * 100f).roundToInt()
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = tr("Размер интерфейса", "Interface scale"),
                                    color = du.textPrimary,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    text = tr(
                                        "Масштаб текста, кнопок и отступов: $scalePct%",
                                        "Scale of text, buttons, and spacing: $scalePct%"
                                    ),
                                    color = du.textMuted,
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                            if (scalePct != 100) {
                                ModalGhostButton(tr("Сброс", "Reset")) { uiScaleDraft = 1.0f }
                            }
                        }
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            listOf(
                                0.85f to "85%",
                                0.92f to "92%",
                                1.0f to "100%",
                                1.10f to "110%",
                                1.20f to "120%"
                            ).forEach { (preset, label) ->
                                SettingsChoiceChip(
                                    label = label,
                                    selected = kotlin.math.abs(uiScaleDraft - preset) < 0.015f,
                                    onClick = { uiScaleDraft = preset }
                                )
                            }
                        }
                        Slider(
                            value = uiScaleDraft,
                            onValueChange = { raw ->
                                uiScaleDraft = ((raw * 20f).roundToInt() / 20f).coerceIn(0.80f, 1.25f)
                            },
                            valueRange = 0.80f..1.25f,
                            steps = 8,
                            colors = SliderDefaults.colors(
                                thumbColor = du.textPrimary,
                                activeTrackColor = du.textPrimary,
                                inactiveTrackColor = du.bgCode,
                                activeTickColor = du.bgPage,
                                inactiveTickColor = du.borderDefault
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    HorizontalDivider(color = du.borderSubtle)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = tr("Автораскрытие раздумий", "Auto-expand thinking"),
                                color = du.textPrimary,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = tr(
                                    "Раскрывать раздумья и «Работу» во время генерации и сворачивать перед итоговым ответом",
                                    "Expand thinking and Work while streaming, then collapse when the final answer begins"
                                ),
                                color = du.textMuted,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        Switch(
                            checked = autoExpandThinkingDraft,
                            onCheckedChange = { autoExpandThinkingDraft = it },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = du.bgPage,
                                checkedTrackColor = du.textPrimary,
                                uncheckedThumbColor = du.textMuted,
                                uncheckedTrackColor = du.bgCode,
                                uncheckedBorderColor = du.borderDefault
                            )
                        )
                    }

                    HorizontalDivider(color = du.borderSubtle)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = tr("Автоодобрение команд", "Auto-approve commands"),
                                color = du.textPrimary,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = tr(
                                    "Выполнять shell и файловые команды агента без подтверждения",
                                    "Run agent shell and file commands without confirmation"
                                ),
                                color = du.textMuted,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        Switch(
                            checked = autoApprove,
                            onCheckedChange = { autoApprove = it },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = du.bgPage,
                                checkedTrackColor = du.textPrimary,
                                uncheckedThumbColor = du.textMuted,
                                uncheckedTrackColor = du.bgCode,
                                uncheckedBorderColor = du.borderDefault
                            )
                        )
                    }

                    HorizontalDivider(color = du.borderSubtle)

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = tr("Таймаут команд (сек)", "Command timeout (sec)"),
                            color = du.textPrimary,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium
                        )
                        val secSuffix = tr("с", "s")
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            listOf(15, 30, 60, 180, 300).forEach { sec ->
                                val selected = timeoutDraft.toIntOrNull() == sec
                                SettingsChoiceChip(
                                    label = "$sec$secSuffix",
                                    selected = selected,
                                    onClick = { timeoutDraft = sec.toString() }
                                )
                            }
                        }
                        Surface(
                            shape = RoundedCornerShape(ThemeTokens.RadiusMd),
                            color = du.bgCode,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                BasicTextField(
                                    value = timeoutDraft,
                                    onValueChange = { raw ->
                                        timeoutDraft = raw.filter { it.isDigit() }.take(3)
                                    },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = du.textPrimary),
                                    cursorBrush = SolidColor(du.textPrimary),
                                    modifier = Modifier.weight(1f)
                                )
                                Text(tr("от 5 до 600 с", "5 to 600 s"), color = du.textDim, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }

                    HorizontalDivider(color = du.borderSubtle)

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = tr("Язык ответа модели", "Model response language"),
                            color = du.textPrimary,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            SettingsChoiceChip(
                                label = tr("Как в запросе", "Match prompt"),
                                selected = !customLangMode && languageDraft.isBlank(),
                                onClick = {
                                    customLangMode = false
                                    languageDraft = ""
                                }
                            )
                            SettingsChoiceChip(
                                label = "Русский",
                                selected = !customLangMode && languageDraft == "Русский",
                                onClick = {
                                    customLangMode = false
                                    languageDraft = "Русский"
                                }
                            )
                            SettingsChoiceChip(
                                label = "English",
                                selected = !customLangMode && languageDraft == "English",
                                onClick = {
                                    customLangMode = false
                                    languageDraft = "English"
                                }
                            )
                            SettingsChoiceChip(
                                label = tr("Свой", "Custom"),
                                selected = customLangMode,
                                onClick = {
                                    customLangMode = true
                                    if (languageDraft in presetLanguages) languageDraft = ""
                                }
                            )
                        }
                        if (customLangMode) {
                            Surface(
                                shape = RoundedCornerShape(ThemeTokens.RadiusMd),
                                color = du.bgCode,
                                border = BorderStroke(1.dp, du.borderSubtle),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Box(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                                    if (languageDraft.isEmpty()) {
                                        Text(
                                            text = tr("Например: Українська, Deutsch, 日本語", "For example: Deutsch, Español, 日本語"),
                                            color = du.textDim,
                                            style = MaterialTheme.typography.bodySmall
                                        )
                                    }
                                    BasicTextField(
                                        value = languageDraft,
                                        onValueChange = { languageDraft = it },
                                        singleLine = true,
                                        textStyle = MaterialTheme.typography.bodyMedium.copy(color = du.textPrimary),
                                        cursorBrush = SolidColor(du.textPrimary),
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }
                        }
                    }

                    HorizontalDivider(color = du.borderSubtle)

                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = tr("Экономия токенов", "Token economy"),
                                    color = du.textPrimary,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    text = tr(
                                        "Сжимает вывод инструментов и убирает повторные вызовы и одинаковые ответы.",
                                        "Compacts tool output and removes duplicate calls and identical outputs."
                                    ),
                                    color = du.textMuted,
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                            Switch(
                                checked = economyDraft,
                                onCheckedChange = { economyDraft = it },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = du.bgPage,
                                    checkedTrackColor = du.textPrimary,
                                    uncheckedThumbColor = du.textMuted,
                                    uncheckedTrackColor = du.bgCode,
                                    uncheckedBorderColor = du.borderDefault
                                )
                            )
                        }

                        SettingsSwitchRow(
                            title = tr("Краткие ответы", "Concise answers"),
                            subtitle = tr(
                                "Просит модель отвечать короче и без вступлений. Правило добавляется один раз за чат.",
                                "Asks the model to answer briefly without filler. The rule is added once per chat."
                            ),
                            checked = conciseDraft,
                            onCheckedChange = { conciseDraft = it }
                        )

                        HorizontalDivider(color = du.borderSubtle)

                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = tr("Задержка между результатами инструментов", "Tool result send delay"),
                                color = du.textPrimary,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = tr(
                                    "Пауза перед отправкой вывода инструментов модели. Снижает риск антибот-проверок.",
                                    "Pause before sending tool output back to the model. Reduces anti-bot check risk."
                                ),
                                color = du.textMuted,
                                style = MaterialTheme.typography.labelSmall
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                listOf(0, 500, 1000, 2000, 3000, 5000).forEach { ms ->
                                    SettingsChoiceChip(
                                        label = delayLabel(ms),
                                        selected = toolDelayDraft == ms,
                                        onClick = { toolDelayDraft = ms }
                                    )
                                }
                            }
                        }
                    }
                } else if (section == SettingsSection.MEMORY) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                            Text(
                                text = tr("Автопамять между чатами", "Cross-chat auto-memory"),
                                color = du.textPrimary,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = tr(
                                    "Модель сама сохраняет только важные факты, не засоряя контекст. Работает и без режима агента.",
                                    "Automatically saves only key facts without bloating context. Works without Agent mode."
                                ),
                                color = du.textMuted,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        Switch(
                            checked = autoMemoryDraft,
                            onCheckedChange = { autoMemoryDraft = it },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = du.accentText,
                                checkedTrackColor = du.accent,
                                uncheckedThumbColor = du.textMuted,
                                uncheckedTrackColor = du.bgCode,
                                uncheckedBorderColor = du.borderDefault
                            )
                        )
                    }

                    val scopeTitle = activeWorkspaceName?.let { tr("Пространство: $it", "Workspace: $it") }
                        ?: tr("Общая память", "Global memory")
                    val usedChars = MemoryFactPolicy.totalChars(autoMemoryFacts)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = scopeTitle,
                            color = du.textBody,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = tr(
                                "${autoMemoryFacts.size}/${MemoryFactPolicy.MAX_FACTS} фактов · $usedChars/${MemoryFactPolicy.MAX_TOTAL_CHARS} симв.",
                                "${autoMemoryFacts.size}/${MemoryFactPolicy.MAX_FACTS} facts · $usedChars/${MemoryFactPolicy.MAX_TOTAL_CHARS} chars"
                            ),
                            color = du.textDim,
                            style = MaterialTheme.typography.labelSmall
                        )
                    }

                    if (autoMemoryFacts.isEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(ThemeTokens.RadiusMd),
                            color = du.bgCode,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = tr(
                                    "Пока нет сохранённых фактов. Когда вы сообщите важные предпочтения или детали проекта, модель сохранит их сюда.",
                                    "No saved facts yet. When you share key preferences or project details, the model will store them here."
                                ),
                                color = du.textDim,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            autoMemoryFacts.forEach { fact ->
                                Surface(
                                    shape = RoundedCornerShape(ThemeTokens.RadiusMd),
                                    color = du.bgSurface,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            text = fact.text,
                                            color = du.textPrimary,
                                            style = MaterialTheme.typography.bodySmall,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Icon(
                                            imageVector = AppIcons.Close,
                                            contentDescription = tr("Удалить факт", "Delete fact"),
                                            tint = du.textDim,
                                            modifier = Modifier
                                                .size(14.dp)
                                                .clickable { onDeleteAutoFact(fact.id) }
                                        )
                                    }
                                }
                            }
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            ModalGhostButton(tr("Очистить факты", "Clear facts"), color = du.accentDanger, onClick = onClearAutoFacts)
                        }
                    }

                    HorizontalDivider(color = du.borderSubtle)

                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = tr("Ручные правила", "Custom instructions"),
                            color = du.textPrimary,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = tr(
                                "Постоянные инструкции, которые передаются модели в начале новых диалогов.",
                                "Persistent instructions sent to the model at the start of new chats."
                            ),
                            color = du.textMuted,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(ThemeTokens.RadiusMd),
                        color = du.bgCode,
                        border = BorderStroke(1.dp, du.borderSubtle),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 160.dp)
                    ) {
                        Box(modifier = Modifier.padding(12.dp)) {
                            if (memoryDraft.isEmpty()) {
                                Text(
                                    text = tr(
                                        "Например: пиши кратко и без воды, код на Kotlin/Python, рабочий каталог /sdcard/Projects",
                                        "Example: keep answers concise, use Kotlin/Python, workspace /sdcard/Projects"
                                    ),
                                    color = du.textDim,
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                            BasicTextField(
                                value = memoryDraft,
                                onValueChange = { memoryDraft = it.take(TokenEconomy.MAX_USER_MEMORY_CHARS) },
                                textStyle = MaterialTheme.typography.bodyMedium.copy(color = du.textPrimary),
                                cursorBrush = SolidColor(du.textPrimary),
                                modifier = Modifier.fillMaxWidth().heightIn(min = 136.dp)
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${memoryDraft.length}/${TokenEconomy.MAX_USER_MEMORY_CHARS}",
                            color = du.textDim,
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace
                        )
                        Spacer(Modifier.weight(1f))
                        if (memoryDraft.isNotEmpty()) {
                            ModalGhostButton(tr("Очистить правила", "Clear rules"), color = du.accentDanger) {
                                memoryDraft = ""
                            }
                        }
                    }
                } else if (section == SettingsSection.PICKERS) {
                    PickerKindSection(
                        title = tr("Выбиральщик фото", "Photo picker"),
                        kind = PickerTargetKind.PHOTO,
                        selectedMode = photoModeDraft,
                        customPickers = customPickersDraft.filter { it.kind == PickerTargetKind.PHOTO },
                        onSelectMode = { photoModeDraft = it },
                        onDeleteCustom = { id ->
                            customPickersDraft = customPickersDraft.filterNot { it.id == id }
                            if (photoModeDraft == id) photoModeDraft = PickerModeIds.SYSTEM
                        },
                        onAddClick = { addPickerForKind = PickerTargetKind.PHOTO }
                    )
                    HorizontalDivider(color = du.borderSubtle)
                    PickerKindSection(
                        title = tr("Выбиральщик файлов", "File picker"),
                        kind = PickerTargetKind.FILE,
                        selectedMode = fileModeDraft,
                        customPickers = customPickersDraft.filter { it.kind == PickerTargetKind.FILE },
                        onSelectMode = { fileModeDraft = it },
                        onDeleteCustom = { id ->
                            customPickersDraft = customPickersDraft.filterNot { it.id == id }
                            if (fileModeDraft == id) fileModeDraft = PickerModeIds.SYSTEM
                        },
                        onAddClick = { addPickerForKind = PickerTargetKind.FILE }
                    )
                } else if (section == SettingsSection.USAGE) {
                    TokenStatsTab(
                        stats = tokenStats,
                        limitsEnabled = limitsEnabledDraft,
                        limit5hTokens = parseLimitDraft(limit5hDraft, initialTokenLimit5h),
                        limitDailyTokens = parseLimitDraft(limitDailyDraft, initialTokenLimitDaily),
                        limitMonthlyTokens = parseLimitDraft(limitMonthlyDraft, initialTokenLimitMonthly),
                        onClearStats = onClearTokenStats
                    )
                } else if (section == SettingsSection.LIMITS) {
                    ServerLimitsSectionContent(
                        serverStatus = serverChatStatus,
                        loadingServerStatus = loadingServerStatus,
                        serverStatusError = serverStatusError,
                        onRefreshServerStatus = onRefreshServerStatus,
                        tokenStats = tokenStats,
                        limitsEnabled = limitsEnabledDraft,
                        limit5hTokens = parseLimitDraft(limit5hDraft, initialTokenLimit5h),
                        limitDailyTokens = parseLimitDraft(limitDailyDraft, initialTokenLimitDaily),
                        limitMonthlyTokens = parseLimitDraft(limitMonthlyDraft, initialTokenLimitMonthly),
                        localLimitControls = {
                            SettingsSwitchRow(
                                title = tr("Локальные лимиты токенов", "Local token limits"),
                                subtitle = tr(
                                    "Останавливает новые запросы при превышении порога за 5 часов, день или месяц.",
                                    "Blocks new requests when the 5-hour, daily, or monthly budget is reached."
                                ),
                                checked = limitsEnabledDraft,
                                onCheckedChange = { limitsEnabledDraft = it }
                            )
                            if (limitsEnabledDraft) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    SettingsLimitField(
                                        label = tr("5 часов", "5 hours"),
                                        value = limit5hDraft,
                                        onValueChange = { limit5hDraft = it },
                                        modifier = Modifier.weight(1f)
                                    )
                                    SettingsLimitField(
                                        label = tr("День", "Daily"),
                                        value = limitDailyDraft,
                                        onValueChange = { limitDailyDraft = it },
                                        modifier = Modifier.weight(1f)
                                    )
                                    SettingsLimitField(
                                        label = tr("Месяц", "Monthly"),
                                        value = limitMonthlyDraft,
                                        onValueChange = { limitMonthlyDraft = it },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                Text(
                                    text = tr(
                                        "Значения в тысячах токенов. Учитываются все запросы: обычные, агент и голос.",
                                        "Values are in thousands of tokens. Counts all requests: plain, agent, and voice."
                                    ),
                                    color = du.textDim,
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                        }
                    )
                }
            }
            }
        }
    }

    addPickerForKind?.let { kind ->
        AddCustomPickerModal(
            kind = kind,
            onAdd = { picker ->
                customPickersDraft = customPickersDraft + picker
                if (kind == PickerTargetKind.PHOTO) photoModeDraft = picker.id else fileModeDraft = picker.id
                addPickerForKind = null
            },
            onDismiss = { addPickerForKind = null }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PickerKindSection(
    title: String,
    kind: PickerTargetKind,
    selectedMode: String,
    customPickers: List<CustomPickerConfig>,
    onSelectMode: (String) -> Unit,
    onDeleteCustom: (String) -> Unit,
    onAddClick: () -> Unit
) {
    val du = MaterialTheme.deepUpgrade
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = title,
            color = du.textPrimary,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            SettingsChoiceChip(
                label = tr("Системный", "System"),
                selected = selectedMode == PickerModeIds.SYSTEM,
                onClick = { onSelectMode(PickerModeIds.SYSTEM) }
            )
            SettingsChoiceChip(
                label = tr("Встроенный", "Built-in"),
                selected = selectedMode == PickerModeIds.BUILTIN,
                onClick = { onSelectMode(PickerModeIds.BUILTIN) }
            )
            customPickers.forEach { picker ->
                val selected = selectedMode == picker.id
                Surface(
                    shape = RoundedCornerShape(ThemeTokens.RadiusPill),
                    color = if (selected) du.accentSoft else du.bgCode,
                    border = BorderStroke(1.dp, if (selected) du.borderDefault else du.borderSubtle),
                    modifier = Modifier.clip(RoundedCornerShape(ThemeTokens.RadiusPill))
                ) {
                    Row(
                        modifier = Modifier
                            .clickable { onSelectMode(picker.id) }
                            .padding(start = 10.dp, end = 7.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Text(
                            text = picker.label,
                            color = if (selected) du.textPrimary else du.textMuted,
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            softWrap = false
                        )
                        Icon(
                            imageVector = AppIcons.Close,
                            contentDescription = tr("Удалить", "Remove"),
                            tint = du.textDim,
                            modifier = Modifier.size(12.dp).clickable { onDeleteCustom(picker.id) }
                        )
                    }
                }
            }
            Surface(
                shape = RoundedCornerShape(ThemeTokens.RadiusPill),
                color = du.bgSurfaceSub,
                border = BorderStroke(1.dp, du.borderSubtle),
                modifier = Modifier
                    .clip(RoundedCornerShape(ThemeTokens.RadiusPill))
                    .clickable(onClick = onAddClick)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(AppIcons.Add, contentDescription = null, tint = du.textBody, modifier = Modifier.size(12.dp))
                    Text(
                        text = if (kind == PickerTargetKind.PHOTO) tr("Добавить для фото", "Add photo picker") else tr("Добавить для файлов", "Add file picker"),
                        color = du.textBody,
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}

@Composable
private fun AddCustomPickerModal(
    kind: PickerTargetKind,
    onAdd: (CustomPickerConfig) -> Unit,
    onDismiss: () -> Unit
) {
    val du = MaterialTheme.deepUpgrade
    val context = LocalContext.current
    val installed = remember(kind) { SystemPickerDiscovery.queryAvailablePickers(context, kind) }
    var manualMode by remember { mutableStateOf(false) }
    var labelDraft by remember { mutableStateOf("") }
    var packageDraft by remember { mutableStateOf("") }
    var actionDraft by remember {
        mutableStateOf(
            if (kind == PickerTargetKind.PHOTO) android.content.Intent.ACTION_PICK
            else android.content.Intent.ACTION_GET_CONTENT
        )
    }

    DeepUpgradeModal(
        title = if (kind == PickerTargetKind.PHOTO) tr("Добавить пикер фото", "Add photo picker") else tr("Добавить пикер файлов", "Add file picker"),
        onDismiss = onDismiss
    ) {
        if (!manualMode) {
            Text(
                text = tr("Выберите установленное приложение или задайте пакет вручную:", "Pick an installed app or enter a package manually:"),
                color = du.textMuted,
                style = MaterialTheme.typography.bodySmall
            )
            LazyColumn(
                modifier = Modifier.fillMaxWidth().heightIn(min = 120.dp, max = 260.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (installed.isEmpty()) {
                    item {
                        Text(
                            text = tr("Подходящих сторонних приложений не найдено", "No compatible third-party apps found"),
                            color = du.textDim,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(8.dp)
                        )
                    }
                }
                items(installed, key = { "${it.packageName}/${it.className}" }) { app ->
                    Surface(
                        shape = RoundedCornerShape(ThemeTokens.RadiusMd),
                        color = du.bgCode,
                        border = BorderStroke(1.dp, du.borderSubtle),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(ThemeTokens.RadiusMd))
                            .clickable {
                                onAdd(
                                    CustomPickerConfig(
                                        id = SystemPickerDiscovery.newCustomId(),
                                        kind = kind,
                                        label = app.label,
                                        packageName = app.packageName,
                                        className = app.className,
                                        action = app.action
                                    )
                                )
                            }
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
                            Text(
                                text = app.label,
                                color = du.textPrimary,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = app.packageName,
                                color = du.textDim,
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                ModalGhostButton(tr("Ввести вручную", "Enter manually")) { manualMode = true }
                ModalGhostButton(tr("Закрыть", "Close"), onClick = onDismiss)
            }
        } else {
            Surface(
                shape = RoundedCornerShape(ThemeTokens.RadiusMd),
                color = du.bgCode,
                border = BorderStroke(1.dp, du.borderSubtle),
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)) {
                    if (labelDraft.isEmpty()) Text(tr("Название (например: Solid Explorer)", "Name (e.g. Solid Explorer)"), color = du.textDim, style = MaterialTheme.typography.bodySmall)
                    BasicTextField(
                        value = labelDraft,
                        onValueChange = { labelDraft = it },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodySmall.copy(color = du.textPrimary),
                        cursorBrush = SolidColor(du.textPrimary),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
            Surface(
                shape = RoundedCornerShape(ThemeTokens.RadiusMd),
                color = du.bgCode,
                border = BorderStroke(1.dp, du.borderSubtle),
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)) {
                    if (packageDraft.isEmpty()) Text(tr("Package ID (например: pl.solidexplorer2)", "Package ID (e.g. pl.solidexplorer2)"), color = du.textDim, style = MaterialTheme.typography.bodySmall)
                    BasicTextField(
                        value = packageDraft,
                        onValueChange = { packageDraft = it },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodySmall.copy(color = du.textPrimary),
                        cursorBrush = SolidColor(du.textPrimary),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(
                    "GET_CONTENT" to android.content.Intent.ACTION_GET_CONTENT,
                    "OPEN_DOC" to android.content.Intent.ACTION_OPEN_DOCUMENT,
                    "PICK" to android.content.Intent.ACTION_PICK
                ).forEach { (title, act) ->
                    SettingsChoiceChip(label = title, selected = actionDraft == act) {
                        actionDraft = act
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                ModalGhostButton(tr("Назад", "Back")) { manualMode = false }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    ModalGhostButton(tr("Отмена", "Cancel"), onClick = onDismiss)
                    ModalPrimaryPill(
                        label = tr("Добавить", "Add"),
                        enabled = labelDraft.isNotBlank() && packageDraft.isNotBlank()
                    ) {
                        onAdd(
                            CustomPickerConfig(
                                id = SystemPickerDiscovery.newCustomId(),
                                kind = kind,
                                label = labelDraft.trim(),
                                packageName = packageDraft.trim(),
                                className = null,
                                action = actionDraft
                            )
                        )
                    }
                }
            }
        }
    }
}

private fun parseLimitDraft(draft: String, fallbackTokens: Long): Long {
    val fallbackK = (fallbackTokens / 1000L).coerceAtLeast(1L)
    val valueK = draft.trim().toLongOrNull()?.coerceAtLeast(1L) ?: fallbackK
    return (valueK * 1000L).coerceIn(TokenEconomy.MIN_TOKEN_LIMIT, TokenEconomy.MAX_TOKEN_LIMIT)
}

@Composable
private fun delayLabel(ms: Int): String = when (ms) {
    0 -> tr("0 с", "0 s")
    500 -> tr("0.5 с", "0.5 s")
    1000 -> tr("1 с", "1 s")
    2000 -> tr("2 с", "2 s")
    3000 -> tr("3 с", "3 s")
    else -> tr("${ms / 1000} с", "${ms / 1000} s")
}

@Composable
private fun SettingsLimitField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val du = MaterialTheme.deepUpgrade
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = label,
            color = du.textMuted,
            style = MaterialTheme.typography.labelSmall
        )
        Surface(
            shape = RoundedCornerShape(ThemeTokens.RadiusMd),
            color = du.bgCode,
            border = BorderStroke(1.dp, du.borderSubtle),
            modifier = Modifier.fillMaxWidth()
        ) {
            Box(modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp)) {
                BasicTextField(
                    value = value,
                    onValueChange = { raw -> onValueChange(raw.filter { it.isDigit() }.take(9)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    textStyle = MaterialTheme.typography.bodySmall.copy(
                        color = du.textPrimary,
                        fontFamily = FontFamily.Monospace
                    ),
                    cursorBrush = SolidColor(du.textPrimary),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
        Text(
            text = tr("тыс. токенов", "k tokens"),
            color = du.textDim,
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun LiveReactionsSettingsContent(
    enabled: Boolean,
    preparing: Boolean,
    done: Int,
    total: Int,
    readyCount: Int,
    currentLabel: String,
    error: String?,
    onToggle: (Boolean) -> Unit,
    onRefresh: () -> Unit,
    onCancel: () -> Unit,
    onClear: () -> Unit
) {
    val du = MaterialTheme.deepUpgrade
    val progress = if (total > 0) (done.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(ThemeTokens.RadiusLg),
            color = du.bgSurface,
            border = BorderStroke(1.dp, du.borderSubtle)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = tr("Быстрые реакции", "Quick reactions"),
                        color = du.textPrimary,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = tr("бета", "beta"),
                        color = du.textMuted,
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier
                            .background(du.bgCode, RoundedCornerShape(ThemeTokens.RadiusSm))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }

                SettingsSwitchRow(
                    title = tr("Мгновенные ответы и поддакивания", "Instant replies and backchannels"),
                    subtitle = tr(
                        "При включении создаёт один временный чат, озвучивает короткие фразы через DeepSeek TTS, сохраняет локально и удаляет временный чат.",
                        "When enabled, creates one temporary chat, synthesizes short phrases via DeepSeek TTS into local cache, and deletes the temporary chat."
                    ),
                    checked = enabled,
                    onCheckedChange = onToggle
                )

                HorizontalDivider(color = du.borderSubtle)

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (preparing) {
                                tr("Подготовка кэша", "Preparing cache")
                            } else {
                                tr("Локальный кэш", "Local cache")
                            },
                            color = du.textMuted,
                            style = MaterialTheme.typography.labelMedium
                        )
                        Text(
                            text = if (preparing) "$done/$total" else "$readyCount/$total",
                            color = du.textPrimary,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Medium
                        )
                    }

                    if (preparing) {
                        LinearProgressIndicator(
                            progress = { progress },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(4.dp)
                                .clip(RoundedCornerShape(ThemeTokens.RadiusPill)),
                            color = du.textPrimary,
                            trackColor = du.bgCode
                        )
                        if (currentLabel.isNotBlank()) {
                            Text(
                                text = currentLabel,
                                color = du.textDim,
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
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
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (preparing) {
                        OutlinedButton(
                            onClick = onCancel,
                            shape = RoundedCornerShape(ThemeTokens.RadiusMd),
                            border = BorderStroke(1.dp, du.borderDefault),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                text = tr("Отменить", "Cancel"),
                                color = du.textPrimary,
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                    } else {
                        OutlinedButton(
                            onClick = onRefresh,
                            shape = RoundedCornerShape(ThemeTokens.RadiusMd),
                            border = BorderStroke(1.dp, du.borderDefault),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                text = tr("Обновить кэш", "Refresh cache"),
                                color = du.textPrimary,
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                    }
                    OutlinedButton(
                        onClick = onClear,
                        enabled = readyCount > 0 || preparing,
                        shape = RoundedCornerShape(ThemeTokens.RadiusMd),
                        border = BorderStroke(1.dp, du.borderSubtle),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = tr("Очистить кэш", "Clear cache"),
                            color = if (readyCount > 0 || preparing) du.textMuted else du.textDim,
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                }
            }
        }

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(ThemeTokens.RadiusLg),
            color = du.bgSurface,
            border = BorderStroke(1.dp, du.borderSubtle)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = tr("Что попадёт в кэш", "Cached phrases"),
                    color = du.textPrimary,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    text = tr(
                        "Поддакивания: «Угу.», «Ага.», «Мгм.», «Так-так.», «Да-да.» — проигрываются в короткой паузе во время длинной речи.",
                        "Backchannels: «Угу.», «Ага.», «Мгм.», «Так-так.», «Да-да.» — played during brief pauses in long speech."
                    ),
                    color = du.textMuted,
                    style = MaterialTheme.typography.labelSmall
                )
                Text(
                    text = tr(
                        "Мгновенные ответы: приветствие, «как дела», «что делаешь», «спасибо» — срабатывают сразу без ожидания сети. Если в фразе есть реальный вопрос или задача, запрос уйдёт в DeepSeek.",
                        "Instant replies: greetings, \"how are you\", \"what are you doing\", \"thanks\" — played immediately without waiting for the network. Any actual task or question still goes to DeepSeek."
                    ),
                    color = du.textMuted,
                    style = MaterialTheme.typography.labelSmall
                )
            }
        }
    }
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val du = MaterialTheme.deepUpgrade
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = du.textPrimary,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = subtitle,
                color = du.textMuted,
                style = MaterialTheme.typography.labelSmall
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = du.bgPage,
                checkedTrackColor = du.textPrimary,
                uncheckedThumbColor = du.textMuted,
                uncheckedTrackColor = du.bgCode,
                uncheckedBorderColor = du.borderDefault
            )
        )
    }
}

@Composable
private fun TokenStatsTab(
    stats: TokenStatsSnapshot,
    limitsEnabled: Boolean,
    limit5hTokens: Long,
    limitDailyTokens: Long,
    limitMonthlyTokens: Long,
    onClearStats: () -> Unit
) {
    val du = MaterialTheme.deepUpgrade
    val easeOut = remember { CubicBezierEasing(0.16f, 1f, 0.3f, 1f) }
    val total = stats.totalTokens
    val totalForShare = total.coerceAtLeast(1L)
    val inputShare = (stats.totalInputTokens.toFloat() / totalForShare).coerceIn(0f, 1f)
    val outputShare = (stats.totalOutputTokens.toFloat() / totalForShare).coerceIn(0f, 1f)

    // Hero card with lifetime totals.
    Surface(
        shape = RoundedCornerShape(ThemeTokens.RadiusXl),
        color = du.bgSurface,
        border = BorderStroke(1.dp, du.borderSubtle),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .background(Brush.linearGradient(listOf(du.bgSurfaceSub, du.bgSurface)))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = tr("Всего токенов", "Total tokens"),
                    color = du.textMuted,
                    style = MaterialTheme.typography.labelMedium
                )
                if (stats.savedTokens > 0L) {
                    Surface(
                        shape = RoundedCornerShape(ThemeTokens.RadiusPill),
                        color = du.accentOk.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, du.accentOk.copy(alpha = 0.35f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(5.dp)
                                    .clip(CircleShape)
                                    .background(du.accentOk)
                            )
                            Text(
                                text = tr(
                                    "−${formatCompactTokens(stats.savedTokens)} сэкономлено",
                                    "−${formatCompactTokens(stats.savedTokens)} saved"
                                ),
                                color = du.accentOk,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }
            }
            Text(
                text = formatTokenCount(total),
                color = du.textPrimary,
                style = MaterialTheme.typography.titleLarge.copy(
                    fontSize = 30.sp,
                    lineHeight = 34.sp,
                    fontWeight = FontWeight.SemiBold
                )
            )
            Text(
                text = tr(
                    "${formatCompactTokens(stats.totalInputTokens)} вход · ${formatCompactTokens(stats.totalOutputTokens)} выход",
                    "${formatCompactTokens(stats.totalInputTokens)} input · ${formatCompactTokens(stats.totalOutputTokens)} output"
                ),
                color = du.textMuted,
                style = MaterialTheme.typography.bodySmall
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(RoundedCornerShape(ThemeTokens.RadiusPill))
                    .background(du.bgCode)
            ) {
                if (stats.totalInputTokens > 0L) {
                    Box(
                        modifier = Modifier
                            .weight(inputShare.coerceAtLeast(0.02f))
                            .fillMaxHeight()
                            .background(du.textMuted)
                    )
                }
                if (stats.totalOutputTokens > 0L) {
                    Box(
                        modifier = Modifier
                            .weight(outputShare.coerceAtLeast(0.02f))
                            .fillMaxHeight()
                            .background(du.accentOk)
                    )
                }
            }
        }
    }

    // Three compact summary tiles.
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        TokenStatTile(
            modifier = Modifier.weight(1f),
            label = tr("Сегодня", "Today"),
            value = formatCompactTokens(stats.todayTokens),
            accent = du.accentOk
        )
        TokenStatTile(
            modifier = Modifier.weight(1f),
            label = tr("Запросов", "Requests"),
            value = stats.totalRequests.toString(),
            accent = du.textPrimary
        )
        TokenStatTile(
            modifier = Modifier.weight(1f),
            label = tr("Средний", "Avg / req"),
            value = formatCompactTokens(stats.avgTokensPerRequest),
            accent = du.textPrimary
        )
    }

    // Tool usage tiles: estimated tokens sent back from tools and call count.
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        TokenStatTile(
            modifier = Modifier.weight(1f),
            label = tr("Токены вывода инструментов", "Tool output tokens"),
            value = "≈ ${formatCompactTokens(stats.totalToolOutputTokens)}",
            accent = du.accentWarn
        )
        TokenStatTile(
            modifier = Modifier.weight(1f),
            label = tr("Вызовов инструментов", "Tool calls"),
            value = stats.totalToolCalls.toString(),
            accent = du.textPrimary
        )
    }

    if (limitsEnabled) {
        Surface(
            shape = RoundedCornerShape(ThemeTokens.RadiusLg),
            color = du.bgSurface,
            border = BorderStroke(1.dp, du.borderSubtle),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = tr("Лимиты токенов", "Token limits"),
                        color = du.textPrimary,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = tr("включены", "enabled"),
                        color = du.accentOk,
                        style = MaterialTheme.typography.labelSmall
                    )
                }
                TokenLimitRow(
                    label = tr("За 5 часов", "Last 5 hours"),
                    usedTokens = stats.last5hTokens,
                    limitTokens = limit5hTokens
                )
                TokenLimitRow(
                    label = tr("За сегодня", "Today"),
                    usedTokens = stats.todayTokens,
                    limitTokens = limitDailyTokens
                )
                TokenLimitRow(
                    label = tr("За месяц", "This month"),
                    usedTokens = stats.monthTokens,
                    limitTokens = limitMonthlyTokens
                )
            }
        }
    }

    // 7-day activity chart.
    Surface(
        shape = RoundedCornerShape(ThemeTokens.RadiusLg),
        color = du.bgSurface,
        border = BorderStroke(1.dp, du.borderSubtle),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = tr("Активность за 7 дней", "7-day activity"),
                        color = du.textPrimary,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = tr("Токены по дням", "Tokens per day"),
                        color = du.textDim,
                        style = MaterialTheme.typography.labelSmall
                    )
                }
                Text(
                    text = formatCompactTokens(stats.weekTokens),
                    color = du.textBody,
                    style = MaterialTheme.typography.labelMedium,
                    fontFamily = FontFamily.Monospace
                )
            }
            val maxDay = stats.days.maxOfOrNull { it.totalTokens }?.coerceAtLeast(1L) ?: 1L
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(126.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.Bottom
            ) {
                stats.days.forEach { day ->
                    val isToday = day.dayKey == stats.todayKey
                    val target = if (day.totalTokens > 0L) {
                        (day.totalTokens.toFloat() / maxDay).coerceIn(0.04f, 1f)
                    } else {
                        0f
                    }
                    val animated by animateFloatAsState(
                        targetValue = target,
                        animationSpec = tween(650, easing = easeOut),
                        label = "tokenBar-${day.dayKey}"
                    )
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Bottom
                    ) {
                        Text(
                            text = formatCompactShort(day.totalTokens),
                            color = if (isToday) du.textBody else du.textDim,
                            style = MaterialTheme.typography.labelSmall,
                            fontSize = 9.sp,
                            maxLines = 1,
                            softWrap = false
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        val barColor = if (isToday) du.accentOk else du.accent
                        val barBrush = if (day.totalTokens > 0L) {
                            Brush.verticalGradient(
                                colors = listOf(
                                    barColor,
                                    barColor.copy(alpha = if (isToday) 0.55f else 0.25f)
                                )
                            )
                        } else {
                            SolidColor(du.bgCode)
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(
                                    if (day.totalTokens > 0L) {
                                        (78.dp * animated).coerceAtLeast(3.dp)
                                    } else {
                                        2.dp
                                    }
                                )
                                .clip(
                                    RoundedCornerShape(
                                        topStart = 6.dp,
                                        topEnd = 6.dp,
                                        bottomStart = 2.dp,
                                        bottomEnd = 2.dp
                                    )
                                )
                                .background(brush = barBrush)
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = weekdayShortLabel(day.dayKey),
                            color = if (isToday) du.textPrimary else du.textDim,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (isToday) FontWeight.SemiBold else FontWeight.Normal,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }

    if (!stats.hasAnyData) {
        Surface(
            shape = RoundedCornerShape(ThemeTokens.RadiusMd),
            color = du.bgCode,
            border = BorderStroke(1.dp, du.borderSubtle),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = tr(
                    "Статистика появится после первых ответов. Расход считается по данным сервера, а при их отсутствии — по оценке длины текста.",
                    "Statistics will appear after your first replies. Usage comes from server data, with a text-length estimate as fallback."
                ),
                color = du.textDim,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(12.dp)
            )
        }
    }

    // Detailed breakdown card.
    Surface(
        shape = RoundedCornerShape(ThemeTokens.RadiusLg),
        color = du.bgSurface,
        border = BorderStroke(1.dp, du.borderSubtle),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = tr("Структура расхода", "Usage breakdown"),
                color = du.textPrimary,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium
            )
            TokenShareRow(
                label = tr("Входные токены", "Input tokens"),
                tokens = stats.totalInputTokens,
                share = if (total > 0L) inputShare else 0f,
                color = du.textMuted
            )
            TokenShareRow(
                label = tr("Выходные токены", "Output tokens"),
                tokens = stats.totalOutputTokens,
                share = if (total > 0L) outputShare else 0f,
                color = du.accentOk
            )
            HorizontalDivider(color = du.borderSubtle)
            TokenBreakdownLine(
                label = tr("Запросов к модели", "Model requests"),
                value = stats.totalRequests.toString()
            )
            TokenBreakdownLine(
                label = tr("Из них с агентом", "With agent"),
                value = stats.agentRequests.toString()
            )
            TokenBreakdownLine(
                label = tr("Обычные ответы", "Plain replies"),
                value = (stats.totalRequests - stats.agentRequests).coerceAtLeast(0).toString()
            )
            HorizontalDivider(color = du.borderSubtle)
            TokenBreakdownLine(
                label = tr("Агент: вход / выход", "Agent: input / output"),
                value = "${formatCompactTokens(stats.totalAgentInputTokens)} / ${formatCompactTokens(stats.totalAgentOutputTokens)}"
            )
            TokenBreakdownLine(
                label = tr("Вывод инструментов (оценка)", "Tool output (estimate)"),
                value = "≈ ${formatCompactTokens(stats.totalToolOutputTokens)}",
                valueColor = du.accentWarn
            )
            TokenBreakdownLine(
                label = tr("Вызовов инструментов", "Tool calls"),
                value = stats.totalToolCalls.toString()
            )
            if (stats.savedTokens > 0L) {
                HorizontalDivider(color = du.borderSubtle)
                TokenBreakdownLine(
                    label = tr("Сэкономлено (оценка)", "Saved (estimate)"),
                    value = "≈ ${formatCompactTokens(stats.savedTokens)}",
                    valueColor = du.accentOk
                )
            }
        }
    }

    if (stats.hasAnyData) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End
        ) {
            ModalGhostButton(
                label = tr("Сбросить статистику", "Reset statistics"),
                color = du.accentDanger,
                onClick = onClearStats
            )
        }
    }
}

@Composable
private fun TokenLimitRow(
    label: String,
    usedTokens: Long,
    limitTokens: Long
) {
    val du = MaterialTheme.deepUpgrade
    val safeLimit = limitTokens.coerceAtLeast(1L)
    val ratio = (usedTokens.toFloat() / safeLimit).coerceIn(0f, 1f)
    val exceeded = usedTokens >= safeLimit
    val color = when {
        exceeded -> du.accentDanger
        ratio >= 0.8f -> du.accentWarn
        else -> du.accentOk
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
                text = if (exceeded) {
                    tr(
                        "${formatCompactTokens(usedTokens)} / ${formatCompactTokens(limitTokens)} · лимит",
                        "${formatCompactTokens(usedTokens)} / ${formatCompactTokens(limitTokens)} · reached"
                    )
                } else {
                    "${formatCompactTokens(usedTokens)} / ${formatCompactTokens(limitTokens)}"
                },
                color = color,
                style = MaterialTheme.typography.labelSmall,
                fontFamily = FontFamily.Monospace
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
                    .fillMaxWidth(ratio)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(ThemeTokens.RadiusPill))
                    .background(color)
            )
        }
    }
}

@Composable
private fun TokenStatTile(
    modifier: Modifier = Modifier,
    label: String,
    value: String,
    accent: Color
) {
    val du = MaterialTheme.deepUpgrade
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(ThemeTokens.RadiusMd),
        color = du.bgSurface,
        border = BorderStroke(1.dp, du.borderSubtle)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = label,
                color = du.textMuted,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = value,
                color = accent,
                style = MaterialTheme.typography.titleSmall,
                fontFamily = FontFamily.Monospace,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun TokenShareRow(
    label: String,
    tokens: Long,
    share: Float,
    color: Color
) {
    val du = MaterialTheme.deepUpgrade
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(color)
                )
                Text(
                    text = label,
                    color = du.textBody,
                    style = MaterialTheme.typography.bodySmall
                )
            }
            Text(
                text = "${formatCompactTokens(tokens)} · ${(share * 100f).roundToInt()}%",
                color = du.textMuted,
                style = MaterialTheme.typography.labelSmall,
                fontFamily = FontFamily.Monospace
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(4.dp)
                .clip(RoundedCornerShape(ThemeTokens.RadiusPill))
                .background(du.bgCode)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(share.coerceIn(0f, 1f))
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(ThemeTokens.RadiusPill))
                    .background(color)
            )
        }
    }
}

@Composable
private fun TokenBreakdownLine(
    label: String,
    value: String,
    valueColor: Color = MaterialTheme.deepUpgrade.textPrimary
) {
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
            color = valueColor,
            style = MaterialTheme.typography.labelMedium,
            fontFamily = FontFamily.Monospace
        )
    }
}

@Composable
private fun weekdayShortLabel(dayKey: String): String {
    val dayOfWeek = runCatching { java.time.LocalDate.parse(dayKey).dayOfWeek.value }.getOrNull() ?: return ""
    return when (dayOfWeek) {
        1 -> tr("Пн", "Mon")
        2 -> tr("Вт", "Tue")
        3 -> tr("Ср", "Wed")
        4 -> tr("Чт", "Thu")
        5 -> tr("Пт", "Fri")
        6 -> tr("Сб", "Sat")
        else -> tr("Вс", "Sun")
    }
}

private fun formatTokenCount(tokens: Long): String {
    val raw = tokens.coerceAtLeast(0L).toString()
    val sb = StringBuilder()
    for ((index, ch) in raw.withIndex()) {
        if (index > 0 && (raw.length - index) % 3 == 0) sb.append('\u202F')
        sb.append(ch)
    }
    return sb.toString()
}

private fun formatCompactShort(tokens: Long): String = when {
    tokens <= 0L -> ""
    tokens < 1_000L -> tokens.toString()
    tokens < 1_000_000L -> {
        val k = (tokens / 100f).roundToInt() / 10f
        if (k % 1f == 0f) "${k.toInt()}K" else "${k}K"
    }
    else -> {
        val m = (tokens / 100_000f).roundToInt() / 10f
        if (m % 1f == 0f) "${m.toInt()}M" else "${m}M"
    }
}

@Composable
private fun SettingsChoiceChip(label: String, selected: Boolean, onClick: () -> Unit) {
    val du = MaterialTheme.deepUpgrade
    val easeOut = remember { CubicBezierEasing(0.16f, 1f, 0.3f, 1f) }
    val bgColor by animateColorAsState(
        targetValue = if (selected) du.accentSoft else du.bgCode,
        animationSpec = tween(180, easing = easeOut),
        label = "chipBg"
    )
    val borderColor by animateColorAsState(
        targetValue = if (selected) du.borderDefault else du.borderSubtle,
        animationSpec = tween(180, easing = easeOut),
        label = "chipBorder"
    )
    Surface(
        shape = RoundedCornerShape(ThemeTokens.RadiusPill),
        color = bgColor,
        border = BorderStroke(1.dp, borderColor),
        modifier = Modifier
            .clip(RoundedCornerShape(ThemeTokens.RadiusPill))
            .clickable(onClick = onClick)
    ) {
        Text(
            text = label,
            color = if (selected) du.textPrimary else du.textMuted,
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
        )
    }
}

private fun buildHighlightedSnippet(
    prefix: String,
    snippet: String,
    query: String,
    highlightColor: Color
): AnnotatedString {
    val cleanQuery = query.trim()
    val tokens = if (snippet.contains(cleanQuery, ignoreCase = true)) {
        listOf(cleanQuery)
    } else {
        cleanQuery.split(Regex("\\s+")).filter { it.length >= 2 }
    }
    return buildAnnotatedString {
        append(prefix)
        if (tokens.isEmpty()) {
            append(snippet)
            return@buildAnnotatedString
        }
        val boldStyle = SpanStyle(color = highlightColor, fontWeight = FontWeight.SemiBold)
        var cursor = 0
        while (cursor < snippet.length) {
            var bestIdx = Int.MAX_VALUE
            var bestLen = 0
            tokens.forEach { tok ->
                val idx = snippet.indexOf(tok, startIndex = cursor, ignoreCase = true)
                if (idx >= 0 && idx < bestIdx) {
                    bestIdx = idx
                    bestLen = tok.length
                }
            }
            if (bestIdx == Int.MAX_VALUE || bestLen <= 0) {
                append(snippet.substring(cursor))
                break
            }
            if (bestIdx > cursor) {
                append(snippet.substring(cursor, bestIdx))
            }
            withStyle(boldStyle) {
                append(snippet.substring(bestIdx, bestIdx + bestLen))
            }
            cursor = bestIdx + bestLen
        }
    }
}

@Composable
fun WorkspacesScreen(
    workspaces: List<Workspace>,
    activeWorkspaceId: String?,
    sessions: List<ChatSession>,
    sessionWorkspaceMap: Map<String, String>,
    onSelectWorkspace: (String?) -> Unit,
    onCreateWorkspace: () -> Unit,
    onEditWorkspace: (Workspace) -> Unit,
    onDismiss: () -> Unit
) {
    val du = MaterialTheme.deepUpgrade
    val generalCount = remember(sessions, sessionWorkspaceMap) {
        sessions.count { sessionWorkspaceMap[it.id] == null }
    }
    val countsByWorkspace = remember(sessions, sessionWorkspaceMap) {
        sessions.mapNotNull { sessionWorkspaceMap[it.id] }.groupingBy { it }.eachCount()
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
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(40.dp)
                ) {
                    Icon(
                        imageVector = AppIcons.ExpandMore,
                        contentDescription = tr("Назад", "Back"),
                        tint = du.textPrimary,
                        modifier = Modifier.size(20.dp).rotate(90f)
                    )
                }
                Text(
                    text = tr("Пространства", "Workspaces"),
                    color = du.textPrimary,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                ModalPrimaryPill(tr("Создать", "New"), onClick = onCreateWorkspace)
            }

            HorizontalDivider(color = du.borderSubtle)

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                val generalActive = activeWorkspaceId == null
                Surface(
                    shape = RoundedCornerShape(ThemeTokens.RadiusLg),
                    color = if (generalActive) du.accentSoft else du.bgSurface,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(ThemeTokens.RadiusLg))
                        .clickable {
                            onSelectWorkspace(null)
                            onDismiss()
                        }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(ThemeTokens.RadiusMd))
                                .background(du.bgSurfaceSub),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = AppIcons.Folder,
                                contentDescription = null,
                                tint = du.textPrimary,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = tr("Общее", "General"),
                                color = du.textPrimary,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = tr(
                                    "Чаты без отдельного пространства · $generalCount",
                                    "Chats outside workspaces · $generalCount"
                                ),
                                color = du.textMuted,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        if (generalActive) {
                            Icon(
                                imageVector = AppIcons.Check,
                                contentDescription = tr("Активно", "Active"),
                                tint = du.textPrimary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                if (workspaces.isEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(ThemeTokens.RadiusLg),
                        color = du.bgSurface,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 18.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = tr("Пока нет пространств", "No workspaces yet"),
                                color = du.textPrimary,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = tr(
                                    "Пространства разделяют чаты, автопамять и системные инструкции по проектам.",
                                    "Workspaces isolate chats, auto-memory, and custom instructions per project."
                                ),
                                color = du.textMuted,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                } else {
                    workspaces.forEach { ws ->
                        val active = activeWorkspaceId == ws.id
                        val count = countsByWorkspace[ws.id] ?: 0
                        Surface(
                            shape = RoundedCornerShape(ThemeTokens.RadiusLg),
                            color = if (active) du.accentSoft else du.bgSurface,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(ThemeTokens.RadiusLg))
                                .clickable {
                                    onSelectWorkspace(ws.id)
                                    onDismiss()
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(start = 14.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(RoundedCornerShape(ThemeTokens.RadiusMd))
                                        .background(du.bgSurfaceSub),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = AppIcons.Folder,
                                        contentDescription = null,
                                        tint = du.textPrimary,
                                        modifier = Modifier.size(19.dp)
                                    )
                                }
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = ws.name,
                                            color = du.textPrimary,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                        Text(
                                            text = "· $count",
                                            color = du.textDim,
                                            style = MaterialTheme.typography.labelMedium
                                        )
                                    }
                                    val preview = ws.instructions.trim()
                                    Text(
                                        text = if (preview.isNotEmpty()) {
                                            preview
                                        } else {
                                            tr("Без инструкций", "No instructions")
                                        },
                                        color = du.textMuted,
                                        style = MaterialTheme.typography.bodySmall,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (active) {
                                    Icon(
                                        imageVector = AppIcons.Check,
                                        contentDescription = tr("Активно", "Active"),
                                        tint = du.textPrimary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                IconButton(
                                    onClick = { onEditWorkspace(ws) },
                                    modifier = Modifier.size(38.dp)
                                ) {
                                    Icon(
                                        imageVector = AppIcons.Settings,
                                        contentDescription = tr("Настроить пространство", "Configure workspace"),
                                        tint = du.textMuted,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun WorkspaceEditorModal(
    existing: Workspace?,
    onSave: (name: String, instructions: String) -> Unit,
    onDelete: (() -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val du = MaterialTheme.deepUpgrade
    var nameDraft by remember(existing?.id) { mutableStateOf(existing?.name.orEmpty()) }
    var instructionsDraft by remember(existing?.id) { mutableStateOf(existing?.instructions.orEmpty()) }

    DeepUpgradeModal(
        title = if (existing == null) tr("Новое пространство", "New workspace") else tr("Настройка пространства", "Workspace settings"),
        onDismiss = onDismiss
    ) {
        Text(
            text = tr("Название", "Name"),
            color = du.textMuted,
            style = MaterialTheme.typography.labelMedium
        )
        Surface(
            shape = RoundedCornerShape(ThemeTokens.RadiusMd),
            color = du.bgCode,
            border = BorderStroke(1.dp, du.borderSubtle),
            modifier = Modifier.fillMaxWidth()
        ) {
            Box(modifier = Modifier.padding(10.dp)) {
                if (nameDraft.isEmpty()) {
                    Text(
                        text = tr("Например: Бэкенд, Учёба, Личный проект", "Example: Backend, Study, Side Project"),
                        color = du.textDim,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                BasicTextField(
                    value = nameDraft,
                    onValueChange = { nameDraft = it },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = du.textPrimary),
                    cursorBrush = SolidColor(du.textPrimary),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        Text(
            text = tr("Инструкции пространства", "Workspace instructions"),
            color = du.textMuted,
            style = MaterialTheme.typography.labelMedium
        )
        Surface(
            shape = RoundedCornerShape(ThemeTokens.RadiusMd),
            color = du.bgCode,
            border = BorderStroke(1.dp, du.borderSubtle),
            modifier = Modifier.fillMaxWidth().heightIn(min = 110.dp)
        ) {
            Box(modifier = Modifier.padding(10.dp)) {
                if (instructionsDraft.isEmpty()) {
                    Text(
                        text = tr(
                            "Контекст, стек, правила или цели именно для этого пространства…",
                            "Context, stack, rules, or goals specific to this workspace…"
                        ),
                        color = du.textDim,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                BasicTextField(
                    value = instructionsDraft,
                    onValueChange = { instructionsDraft = it.take(TokenEconomy.MAX_WORKSPACE_INSTRUCTIONS_CHARS) },
                    textStyle = MaterialTheme.typography.bodySmall.copy(color = du.textPrimary),
                    cursorBrush = SolidColor(du.textPrimary),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 90.dp)
                )
            }
        }
        Text(
            text = "${instructionsDraft.length}/${TokenEconomy.MAX_WORKSPACE_INSTRUCTIONS_CHARS}",
            color = du.textDim,
            style = MaterialTheme.typography.labelSmall,
            fontFamily = FontFamily.Monospace
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (existing != null && onDelete != null) {
                ModalGhostButton(tr("Удалить", "Delete"), color = du.accentDanger, onClick = onDelete)
            }
            Spacer(Modifier.weight(1f))
            ModalGhostButton(tr("Отмена", "Cancel"), onClick = onDismiss)
            val cleanName = nameDraft.trim()
            ModalPrimaryPill(tr("Сохранить", "Save"), enabled = cleanName.isNotEmpty()) {
                onSave(cleanName, instructionsDraft.trim())
            }
        }
    }
}
