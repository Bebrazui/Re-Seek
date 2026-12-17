package com.example.deepseekclient.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.deepseekclient.data.AgentToolEvent
import com.example.deepseekclient.data.ChatBlockType
import com.example.deepseekclient.data.ChatStreamBlock
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

data class ChatMessage(
    val text: String,
    val fromUser: Boolean,
    val thinking: String = "",
    val searchSummary: String = "",
    val messageId: Int? = null,
    val parentId: Int? = null,
    val regenerateMessageId: Int? = null,
    val feedback: String? = null,
    val status: String = "FINISHED",
    val toolEvents: List<AgentToolEvent> = emptyList(),
    val attachmentPreviews: List<MessageAttachmentPreview> = emptyList(),
    val blocks: List<ChatStreamBlock> = emptyList()
)

@Composable
fun MessageBubble(
    message: ChatMessage,
    isStreaming: Boolean = false,
    onRegenerate: (() -> Unit)? = null,
    onContinue: (() -> Unit)? = null,
    onResume: (() -> Unit)? = null,
    onEdit: (() -> Unit)? = null,
    isSpeaking: Boolean = false,
    onToggleSpeak: (() -> Unit)? = null
) {
    val du = MaterialTheme.deepUpgrade
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    var copied by remember { mutableStateOf(false) }

    val revealAlpha = remember { Animatable(0f) }
    val revealOffset = remember { Animatable(5f) }
    LaunchedEffect(Unit) {
        val spec = tween<Float>(durationMillis = 220, easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f))
        launch { revealAlpha.animateTo(1f, spec) }
        launch { revealOffset.animateTo(0f, spec) }
    }

    var expandedBlockKeys by rememberSaveable(
        message.regenerateMessageId ?: message.messageId,
        message.fromUser
    ) { mutableStateOf("") }
    fun isBlockExpanded(key: String): Boolean =
        expandedBlockKeys.split(',').any { it == key }
    fun toggleBlock(key: String) {
        val currentSet = expandedBlockKeys.split(',').filter { it.isNotEmpty() }.toMutableSet()
        if (!currentSet.add(key)) currentSet.remove(key)
        expandedBlockKeys = currentSet.joinToString(",")
    }

    fun copyMessageText() {
        if (message.text.isBlank()) return
        clipboard.setText(AnnotatedString(message.text))
        copied = true
        scope.launch {
            delay(1400)
            copied = false
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(revealAlpha.value)
            .offset { IntOffset(0, revealOffset.value.dp.toPx().roundToInt()) }
    ) {
        if (message.fromUser) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (message.attachmentPreviews.isNotEmpty()) {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        message.attachmentPreviews.forEach { item ->
                            Surface(
                                shape = RoundedCornerShape(ThemeTokens.RadiusLg),
                                color = du.bgCode,
                                border = BorderStroke(1.dp, du.borderSubtle),
                                modifier = Modifier.size(74.dp)
                            ) {
                                if (item.isImage && item.preview != null) {
                                    Image(
                                        bitmap = item.preview,
                                        contentDescription = null,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(ThemeTokens.RadiusLg))
                                    )
                                } else {
                                    Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                                        Icon(
                                            imageVector = if (item.isImage) AppIcons.Photo else AppIcons.Paperclip,
                                            contentDescription = null,
                                            tint = du.textMuted,
                                            modifier = Modifier.size(24.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (message.text.isNotBlank()) {
                    Surface(
                        modifier = Modifier.widthIn(max = 316.dp),
                        shape = RoundedCornerShape(ThemeTokens.RadiusXl),
                        color = if (du.isDark) du.bgSurface else du.bgSurfaceSub,
                        border = BorderStroke(1.dp, du.borderSubtle)
                    ) {
                        SelectionContainer {
                            Text(
                                text = message.text,
                                color = du.textPrimary,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                            )
                        }
                    }
                }
            }

            if (!isStreaming && message.messageId != null) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    MessageActionIcon(
                        icon = if (copied) AppIcons.Check else AppIcons.Copy,
                        description = tr("Копировать", "Copy"),
                        tint = if (copied) du.accentOk else du.textDim,
                        onClick = ::copyMessageText
                    )
                    onEdit?.let {
                        MessageActionIcon(
                            icon = AppIcons.Edit,
                            description = tr("Изменить", "Edit"),
                            tint = du.textDim,
                            onClick = it
                        )
                    }
                }
            }
        } else {
            val easeOut = remember { CubicBezierEasing(0.16f, 1f, 0.3f, 1f) }
            val renderedBlocks = remember(
                message.blocks,
                message.thinking,
                message.searchSummary,
                message.toolEvents,
                message.text
            ) {
                val base = if (message.blocks.isNotEmpty()) {
                    message.blocks
                } else {
                    buildList {
                        if (message.thinking.isNotBlank()) add(ChatStreamBlock(ChatBlockType.THINK, message.thinking))
                        if (message.searchSummary.isNotBlank()) add(ChatStreamBlock(ChatBlockType.SEARCH, message.searchSummary))
                        if (message.text.isNotBlank()) add(ChatStreamBlock(ChatBlockType.RESPONSE, message.text))
                    }
                }
                if (message.toolEvents.isEmpty() || base.any { it.type == ChatBlockType.TOOL }) {
                    base
                } else {
                    val toolBlocks = message.toolEvents.map { ev ->
                        ChatStreamBlock(ChatBlockType.TOOL, "", toolEvent = ev)
                    }
                    val firstRespIdx = base.indexOfFirst { it.type == ChatBlockType.RESPONSE }
                    if (firstRespIdx >= 0) {
                        base.subList(0, firstRespIdx) + toolBlocks + base.subList(firstRespIdx, base.size)
                    } else {
                        base + toolBlocks
                    }
                }
            }
            val hasAnyContent = renderedBlocks.any { it.text.isNotBlank() || it.toolEvent != null } ||
                message.toolEvents.isNotEmpty() ||
                message.text.isNotBlank()
            val waitingForStream = isStreaming && !hasAnyContent

            Column(modifier = Modifier.fillMaxWidth()) {
                AnimatedContent(
                    targetState = waitingForStream,
                    transitionSpec = {
                        (fadeIn(tween(220, easing = easeOut)) togetherWith
                            fadeOut(tween(120, easing = easeOut)))
                            .using(SizeTransform(clip = false))
                    },
                    label = "streamStageTransition"
                ) { isWaiting ->
                    if (isWaiting) {
                        StencilProcessingLabel(text = tr("Обработка...", "Thinking..."))
                    } else {
                        val lastResponseIdx = renderedBlocks.indexOfLast { it.type == ChatBlockType.RESPONSE }
                        val timelineItems = remember(renderedBlocks) { groupTimelineBlocks(renderedBlocks) }

                        Column(modifier = Modifier.fillMaxWidth()) {
                            timelineItems.forEachIndexed { itemIdx, item ->
                                if (itemIdx > 0) {
                                    Spacer(Modifier.height(6.dp))
                                }

                                when (item) {
                                    is TimelineItem.SingleProcess -> {
                                        val icon = processBlockIcon(item.block)
                                        val title = processBlockTitle(item.block)
                                        val key = "proc_${item.blockIndex}"
                                        val canExpand = processBlockCanExpand(item.block)
                                        val iconTint = processBlockIconTint(item.block)
                                        CompactDisclosureBlock(
                                            icon = icon,
                                            title = title,
                                            expanded = isBlockExpanded(key),
                                            onToggle = { toggleBlock(key) },
                                            iconTint = iconTint,
                                            expandable = canExpand
                                        ) {
                                            ProcessBlockBody(item.block)
                                        }
                                    }
                                    is TimelineItem.WorkGroup -> {
                                        val groupKey = "work_${item.startIndex}"
                                        val thinkTotal = item.entries.count { it.block.type == ChatBlockType.THINK }
                                        val searchTotal = item.entries.count { it.block.type == ChatBlockType.SEARCH }
                                        var thinkOrdinal = 0
                                        var searchOrdinal = 0
                                        val hasFailure = item.entries.any { it.block.toolEvent?.ok == false }
                                        CompactDisclosureBlock(
                                            icon = AppIcons.Work,
                                            title = tr("Работа", "Work"),
                                            expanded = isBlockExpanded(groupKey),
                                            onToggle = { toggleBlock(groupKey) },
                                            iconTint = if (hasFailure) du.accentDanger else du.textDim
                                        ) {
                                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                                item.entries.forEach { entry ->
                                                    val childTitle = when (entry.block.type) {
                                                        ChatBlockType.THINK -> {
                                                            thinkOrdinal++
                                                            val base = tr("Рассуждение", "Thinking")
                                                            if (thinkTotal > 1) "$base $thinkOrdinal" else base
                                                        }
                                                        ChatBlockType.SEARCH -> {
                                                            searchOrdinal++
                                                            val base = tr("Поиск", "Search")
                                                            if (searchTotal > 1) "$base $searchOrdinal" else base
                                                        }
                                                        ChatBlockType.TOOL -> buildToolTitle(entry.block.toolEvent)
                                                        ChatBlockType.RESPONSE -> ""
                                                    }
                                                    val childKey = "proc_${entry.blockIndex}"
                                                    CompactDisclosureBlock(
                                                        icon = processBlockIcon(entry.block),
                                                        title = childTitle,
                                                        expanded = isBlockExpanded(childKey),
                                                        onToggle = { toggleBlock(childKey) },
                                                        iconTint = processBlockIconTint(entry.block),
                                                        expandable = processBlockCanExpand(entry.block)
                                                    ) {
                                                        ProcessBlockBody(entry.block)
                                                    }
                                                }
                                            }
                                        }
                                    }
                                    is TimelineItem.Response -> {
                                        val blockStreaming = isStreaming && item.blockIndex == lastResponseIdx
                                        if (blockStreaming) {
                                            MarkdownContent(text = item.block.text, isStreaming = true)
                                        } else {
                                            SelectionContainer {
                                                MarkdownContent(text = item.block.text, isStreaming = false)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                AnimatedVisibility(
                    visible = !isStreaming && message.messageId != null,
                    enter = fadeIn(tween(220, easing = easeOut)) + expandVertically(tween(220, easing = easeOut)),
                    exit = fadeOut(tween(140, easing = easeOut)) + shrinkVertically(tween(160, easing = easeOut))
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        MessageActionIcon(
                            icon = if (copied) AppIcons.Check else AppIcons.Copy,
                            description = tr("Копировать", "Copy"),
                            tint = if (copied) du.accentOk else du.textDim,
                            onClick = ::copyMessageText
                        )
                        onRegenerate?.let {
                            MessageActionIcon(
                                icon = AppIcons.Refresh,
                                description = tr("Повторить", "Regenerate"),
                                tint = du.textDim,
                                onClick = it
                            )
                        }
                        if (message.status.equals("INCOMPLETE", ignoreCase = true)) {
                            onContinue?.let {
                                MessageActionIcon(
                                    icon = AppIcons.Play,
                                    description = tr("Продолжить", "Continue"),
                                    tint = du.textDim,
                                    onClick = it
                                )
                            }
                        }
                        onResume?.let {
                            MessageActionIcon(
                                icon = AppIcons.Play,
                                description = tr("Докачать", "Resume"),
                                tint = du.accentWarn,
                                onClick = it
                            )
                        }

                        Spacer(Modifier.weight(1f))

                        onToggleSpeak?.let { toggleSpeak ->
                            MessageActionIcon(
                                icon = if (isSpeaking) AppIcons.Stop else AppIcons.VolumeUp,
                                description = if (isSpeaking) {
                                    tr("Остановить озвучку", "Stop audio")
                                } else {
                                    tr("Озвучить", "Speak")
                                },
                                tint = if (isSpeaking) du.textPrimary else du.textDim,
                                onClick = toggleSpeak
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StencilProcessingLabel(text: String) {
    val du = MaterialTheme.deepUpgrade
    val stencilReveal = remember { Animatable(0f) }
    var textWidthPx by remember { mutableStateOf(240f) }

    LaunchedEffect(Unit) {
        stencilReveal.animateTo(
            targetValue = 1f,
            animationSpec = tween(
                durationMillis = 520,
                easing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)
            )
        )
    }

    val infinite = rememberInfiniteTransition(label = "processingShimmer")
    val shimmerProgress by infinite.animateFloat(
        initialValue = -0.35f,
        targetValue = 1.35f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = 1450,
                easing = CubicBezierEasing(0.4f, 0f, 0.2f, 1f)
            ),
            repeatMode = RepeatMode.Restart
        ),
        label = "shimmerOffset"
    )

    val baseColor = if (du.isDark) du.textMuted else Color(0xFF666666)
    val highlightColor = Color.White
    val center = textWidthPx * shimmerProgress
    val bandHalfWidth = (textWidthPx * 0.28f).coerceAtLeast(42f)

    val shimmerBrush = Brush.linearGradient(
        colors = listOf(baseColor, highlightColor, baseColor),
        start = Offset(center - bandHalfWidth, 0f),
        end = Offset(center + bandHalfWidth, 0f)
    )

    Box(
        modifier = Modifier
            .padding(vertical = 4.dp)
            .onSizeChanged { size ->
                textWidthPx = size.width.toFloat().coerceAtLeast(1f)
            }
            .drawWithContent {
                val clipRight = size.width * stencilReveal.value
                clipRect(right = clipRight) {
                    this@drawWithContent.drawContent()
                }
            }
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium.copy(
                brush = shimmerBrush,
                fontWeight = FontWeight.Medium
            ),
            maxLines = 1,
            softWrap = false
        )
    }
}

@Composable
private fun MessageActionIcon(
    icon: ImageVector,
    description: String,
    tint: Color,
    onClick: () -> Unit
) {
    IconButton(
        onClick = onClick,
        modifier = Modifier.size(30.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = description,
            tint = tint,
            modifier = Modifier.size(15.dp)
        )
    }
}

internal data class IndexedProcessBlock(
    val blockIndex: Int,
    val block: ChatStreamBlock
)

internal sealed interface TimelineItem {
    data class SingleProcess(val blockIndex: Int, val block: ChatStreamBlock) : TimelineItem
    data class WorkGroup(val startIndex: Int, val entries: List<IndexedProcessBlock>) : TimelineItem
    data class Response(val blockIndex: Int, val block: ChatStreamBlock) : TimelineItem
}

internal fun groupTimelineBlocks(blocks: List<ChatStreamBlock>): List<TimelineItem> {
    val out = ArrayList<TimelineItem>(blocks.size)
    val pendingProcess = ArrayList<IndexedProcessBlock>()

    fun flushProcess() {
        when (pendingProcess.size) {
            0 -> Unit
            1 -> {
                val single = pendingProcess[0]
                out += TimelineItem.SingleProcess(single.blockIndex, single.block)
            }
            else -> out += TimelineItem.WorkGroup(pendingProcess[0].blockIndex, pendingProcess.toList())
        }
        pendingProcess.clear()
    }

    blocks.forEachIndexed { idx, block ->
        when (block.type) {
            ChatBlockType.THINK, ChatBlockType.SEARCH, ChatBlockType.TOOL ->
                pendingProcess += IndexedProcessBlock(idx, block)
            ChatBlockType.RESPONSE -> {
                flushProcess()
                out += TimelineItem.Response(idx, block)
            }
        }
    }
    flushProcess()
    return out
}

private fun processBlockIcon(block: ChatStreamBlock): ImageVector = when (block.type) {
    ChatBlockType.THINK -> AppIcons.Think
    ChatBlockType.SEARCH -> AppIcons.Globe
    ChatBlockType.TOOL -> resolveToolIcon(block.toolEvent)
    ChatBlockType.RESPONSE -> AppIcons.Work
}

private fun resolveToolIcon(event: AgentToolEvent?): ImageVector {
    if (event == null) return AppIcons.Terminal
    SvgIconParser.toImageVector(event.iconSvg)?.let { return it }
    val tool = event.tool
    return when {
        tool.startsWith("memory.") -> AppIcons.Think
        tool == "read" || tool == "write" || tool == "edit" -> AppIcons.FileDoc
        '.' in tool -> AppIcons.Connectors
        else -> AppIcons.Terminal
    }
}

private fun processBlockTitle(block: ChatStreamBlock): String = when (block.type) {
    ChatBlockType.THINK -> AppI18n.s("Рассуждение", "Thinking")
    ChatBlockType.SEARCH -> AppI18n.s("Поиск", "Search")
    ChatBlockType.TOOL -> buildToolTitle(block.toolEvent)
    ChatBlockType.RESPONSE -> ""
}

private fun buildToolTitle(event: AgentToolEvent?): String {
    if (event == null) return AppI18n.s("Инструмент", "Tool")
    return when {
        event.running -> "${event.title} · ${AppI18n.s("выполняется…", "running…")}"
        !event.ok -> "${event.title} · ${event.summary.ifBlank { AppI18n.s("ошибка", "error") }}"
        else -> event.title
    }
}

private fun processBlockCanExpand(block: ChatStreamBlock): Boolean = when (block.type) {
    ChatBlockType.TOOL -> block.toolEvent?.detail?.isNotBlank() == true
    ChatBlockType.THINK, ChatBlockType.SEARCH -> block.text.isNotBlank()
    ChatBlockType.RESPONSE -> false
}

@Composable
private fun processBlockIconTint(block: ChatStreamBlock): Color {
    val du = MaterialTheme.deepUpgrade
    return if (block.type == ChatBlockType.TOOL && block.toolEvent?.ok == false) {
        du.accentDanger
    } else {
        du.textDim
    }
}

@Composable
private fun ProcessBlockBody(block: ChatStreamBlock) {
    val du = MaterialTheme.deepUpgrade
    if (block.type == ChatBlockType.TOOL) {
        val detail = block.toolEvent?.detail.orEmpty()
        if (detail.isNotBlank()) {
            SelectionContainer {
                Text(
                    text = detail,
                    color = du.textMuted,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.5.sp,
                    lineHeight = 16.sp
                )
            }
        }
    } else {
        SelectionContainer {
            Text(
                text = block.text,
                color = du.textMuted,
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}

@Composable
private fun CompactDisclosureBlock(
    icon: ImageVector,
    title: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    iconTint: Color = Color.Unspecified,
    expandable: Boolean = true,
    content: @Composable () -> Unit
) {
    val du = MaterialTheme.deepUpgrade
    val easeOut = remember { CubicBezierEasing(0.16f, 1f, 0.3f, 1f) }
    val resolvedIconTint = if (iconTint == Color.Unspecified) du.textDim else iconTint
    val arrowRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = tween(220, easing = easeOut),
        label = "collapseArrow"
    )
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(ThemeTokens.RadiusSm))
                .clickable(enabled = expandable, onClick = onToggle)
                .padding(vertical = 4.dp, horizontal = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = resolvedIconTint,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = title,
                color = du.textMuted,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
            if (expandable) {
                Icon(
                    imageVector = AppIcons.ExpandMore,
                    contentDescription = title,
                    tint = du.textDim,
                    modifier = Modifier.size(13.dp).rotate(arrowRotation)
                )
            }
        }
        AnimatedVisibility(
            visible = expanded && expandable,
            enter = fadeIn(tween(200, easing = easeOut)) + expandVertically(tween(240, easing = easeOut)),
            exit = fadeOut(tween(150, easing = easeOut)) + shrinkVertically(tween(180, easing = easeOut))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 8.dp, top = 4.dp, bottom = 2.dp)
                    .drawWithContent {
                        drawContent()
                        drawLine(
                            color = du.borderSubtle,
                            start = Offset(0f, 2f),
                            end = Offset(0f, size.height - 2f),
                            strokeWidth = 1.5.dp.toPx()
                        )
                    }
                    .padding(start = 10.dp)
            ) {
                content()
            }
        }
    }
}
