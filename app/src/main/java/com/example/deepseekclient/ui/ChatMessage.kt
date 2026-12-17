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
    onFeedback: ((String?) -> Unit)? = null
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

    var expandedBlockKeys by rememberSaveable(message.messageId, message.fromUser) { mutableStateOf("") }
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
                        description = "Копировать",
                        tint = if (copied) du.accentOk else du.textDim,
                        onClick = ::copyMessageText
                    )
                    onEdit?.let {
                        MessageActionIcon(
                            icon = AppIcons.Edit,
                            description = "Изменить",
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
                message.text
            ) {
                if (message.blocks.isNotEmpty()) {
                    message.blocks
                } else {
                    buildList {
                        if (message.thinking.isNotBlank()) add(ChatStreamBlock(ChatBlockType.THINK, message.thinking))
                        if (message.searchSummary.isNotBlank()) add(ChatStreamBlock(ChatBlockType.SEARCH, message.searchSummary))
                        if (message.text.isNotBlank()) add(ChatStreamBlock(ChatBlockType.RESPONSE, message.text))
                    }
                }
            }
            val hasAnyContent = renderedBlocks.any { it.text.isNotBlank() } ||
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
                        StencilProcessingLabel(text = "Обработка...")
                    } else {
                        val lastResponseIdx = renderedBlocks.indexOfLast { it.type == ChatBlockType.RESPONSE }
                        val firstResponseIdx = renderedBlocks.indexOfFirst { it.type == ChatBlockType.RESPONSE }
                        val timelineItems = remember(renderedBlocks) { groupTimelineBlocks(renderedBlocks) }
                        var toolsRendered = false

                        Column(modifier = Modifier.fillMaxWidth()) {
                            timelineItems.forEachIndexed { itemIdx, item ->
                                val showToolsHere = message.toolEvents.isNotEmpty() &&
                                    !toolsRendered &&
                                    item is TimelineItem.Response &&
                                    item.blockIndex == firstResponseIdx
                                if (showToolsHere) {
                                    toolsRendered = true
                                    if (itemIdx > 0) Spacer(Modifier.height(6.dp))
                                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        message.toolEvents.forEach { ev ->
                                            ToolEventCard(ev)
                                        }
                                    }
                                    Spacer(Modifier.height(6.dp))
                                } else if (itemIdx > 0) {
                                    Spacer(Modifier.height(6.dp))
                                }

                                when (item) {
                                    is TimelineItem.SingleProcess -> {
                                        val icon = processBlockIcon(item.block.type)
                                        val title = processBlockTitle(item.block.type)
                                        val key = "proc_${item.blockIndex}"
                                        CompactDisclosureBlock(
                                            icon = icon,
                                            title = title,
                                            expanded = isBlockExpanded(key),
                                            onToggle = { toggleBlock(key) }
                                        ) {
                                            SelectionContainer {
                                                Text(
                                                    text = item.block.text,
                                                    color = du.textMuted,
                                                    style = MaterialTheme.typography.bodySmall
                                                )
                                            }
                                        }
                                    }
                                    is TimelineItem.WorkGroup -> {
                                        val groupKey = "work_${item.startIndex}"
                                        val thinkTotal = item.entries.count { it.block.type == ChatBlockType.THINK }
                                        val searchTotal = item.entries.count { it.block.type == ChatBlockType.SEARCH }
                                        var thinkOrdinal = 0
                                        var searchOrdinal = 0
                                        CompactDisclosureBlock(
                                            icon = AppIcons.Work,
                                            title = "Работа",
                                            expanded = isBlockExpanded(groupKey),
                                            onToggle = { toggleBlock(groupKey) }
                                        ) {
                                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                                item.entries.forEach { entry ->
                                                    val childTitle = when (entry.block.type) {
                                                        ChatBlockType.THINK -> {
                                                            thinkOrdinal++
                                                            if (thinkTotal > 1) "Рассуждение $thinkOrdinal" else "Рассуждение"
                                                        }
                                                        ChatBlockType.SEARCH -> {
                                                            searchOrdinal++
                                                            if (searchTotal > 1) "Поиск $searchOrdinal" else "Поиск"
                                                        }
                                                        ChatBlockType.RESPONSE -> ""
                                                    }
                                                    val childKey = "proc_${entry.blockIndex}"
                                                    CompactDisclosureBlock(
                                                        icon = processBlockIcon(entry.block.type),
                                                        title = childTitle,
                                                        expanded = isBlockExpanded(childKey),
                                                        onToggle = { toggleBlock(childKey) }
                                                    ) {
                                                        SelectionContainer {
                                                            Text(
                                                                text = entry.block.text,
                                                                color = du.textMuted,
                                                                style = MaterialTheme.typography.bodySmall
                                                            )
                                                        }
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

                            if (message.toolEvents.isNotEmpty() && !toolsRendered) {
                                if (timelineItems.isNotEmpty()) Spacer(Modifier.height(6.dp))
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    message.toolEvents.forEach { ev ->
                                        ToolEventCard(ev)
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
                            description = "Копировать",
                            tint = if (copied) du.accentOk else du.textDim,
                            onClick = ::copyMessageText
                        )
                        onRegenerate?.let {
                            MessageActionIcon(
                                icon = AppIcons.Refresh,
                                description = "Повторить",
                                tint = du.textDim,
                                onClick = it
                            )
                        }
                        if (message.status.equals("INCOMPLETE", ignoreCase = true)) {
                            onContinue?.let {
                                MessageActionIcon(
                                    icon = AppIcons.Play,
                                    description = "Продолжить",
                                    tint = du.textDim,
                                    onClick = it
                                )
                            }
                        }
                        onResume?.let {
                            MessageActionIcon(
                                icon = AppIcons.Play,
                                description = "Докачать",
                                tint = du.accentWarn,
                                onClick = it
                            )
                        }

                        Spacer(Modifier.weight(1f))

                        onFeedback?.let { sendFeedback ->
                            val liked = message.feedback == "LIKE"
                            val disliked = message.feedback == "DISLIKE"
                            MessageActionIcon(
                                icon = AppIcons.ThumbUp,
                                description = "Нравится",
                                tint = if (liked) du.textPrimary else du.textDim,
                                onClick = { sendFeedback(if (liked) null else "LIKE") }
                            )
                            MessageActionIcon(
                                icon = AppIcons.ThumbDown,
                                description = "Не нравится",
                                tint = if (disliked) du.accentDanger else du.textDim,
                                onClick = { sendFeedback(if (disliked) null else "DISLIKE") }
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

@Composable
private fun ToolEventCard(event: AgentToolEvent) {
    val du = MaterialTheme.deepUpgrade
    val easeOut = remember { CubicBezierEasing(0.16f, 1f, 0.3f, 1f) }
    var expanded by remember { mutableStateOf(false) }
    val arrowRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = tween(220, easing = easeOut),
        label = "toolExpand"
    )
    val statusColor = when {
        event.running -> du.textMuted
        event.ok -> du.accentOk
        else -> du.accentDanger
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(ThemeTokens.RadiusMd),
        color = du.bgSurface,
        border = BorderStroke(1.dp, du.borderSubtle)
    ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(enabled = event.detail.isNotBlank()) { expanded = !expanded },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = AppIcons.Terminal,
                    contentDescription = null,
                    tint = statusColor,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = event.title,
                    color = du.textPrimary,
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = event.summary,
                    color = statusColor,
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    softWrap = false
                )
                if (event.detail.isNotBlank()) {
                    Icon(
                        imageVector = AppIcons.ExpandMore,
                        contentDescription = null,
                        tint = du.textMuted,
                        modifier = Modifier.size(14.dp).rotate(arrowRotation)
                    )
                }
            }
            AnimatedVisibility(
                visible = expanded && event.detail.isNotBlank(),
                enter = fadeIn(tween(200, easing = easeOut)) + expandVertically(tween(220, easing = easeOut)),
                exit = fadeOut(tween(140, easing = easeOut)) + shrinkVertically(tween(160, easing = easeOut))
            ) {
                Column {
                    Spacer(Modifier.height(6.dp))
                    Surface(
                        shape = RoundedCornerShape(ThemeTokens.RadiusSm),
                        color = du.bgCode,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        SelectionContainer {
                            Text(
                                text = event.detail,
                                color = du.textMuted,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.5.sp,
                                lineHeight = 16.sp,
                                modifier = Modifier.padding(8.dp)
                            )
                        }
                    }
                }
            }
        }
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
            ChatBlockType.THINK, ChatBlockType.SEARCH -> pendingProcess += IndexedProcessBlock(idx, block)
            ChatBlockType.RESPONSE -> {
                flushProcess()
                out += TimelineItem.Response(idx, block)
            }
        }
    }
    flushProcess()
    return out
}

private fun processBlockIcon(type: ChatBlockType): ImageVector = when (type) {
    ChatBlockType.THINK -> AppIcons.Think
    ChatBlockType.SEARCH -> AppIcons.Globe
    ChatBlockType.RESPONSE -> AppIcons.Work
}

private fun processBlockTitle(type: ChatBlockType): String = when (type) {
    ChatBlockType.THINK -> "Рассуждение"
    ChatBlockType.SEARCH -> "Поиск"
    ChatBlockType.RESPONSE -> ""
}

@Composable
private fun CompactDisclosureBlock(
    icon: ImageVector,
    title: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    content: @Composable () -> Unit
) {
    val du = MaterialTheme.deepUpgrade
    val easeOut = remember { CubicBezierEasing(0.16f, 1f, 0.3f, 1f) }
    val arrowRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = tween(220, easing = easeOut),
        label = "collapseArrow"
    )
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(ThemeTokens.RadiusSm))
                .clickable(onClick = onToggle)
                .padding(vertical = 4.dp, horizontal = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = du.textDim,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = title,
                color = du.textMuted,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                softWrap = false
            )
            Icon(
                imageVector = AppIcons.ExpandMore,
                contentDescription = title,
                tint = du.textDim,
                modifier = Modifier.size(13.dp).rotate(arrowRotation)
            )
        }
        AnimatedVisibility(
            visible = expanded,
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
