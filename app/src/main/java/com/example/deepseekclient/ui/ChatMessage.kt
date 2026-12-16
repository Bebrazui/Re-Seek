package com.example.deepseekclient.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.ui.draw.drawWithContent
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
    val attachmentPreviews: List<MessageAttachmentPreview> = emptyList()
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

    var showThinking by rememberSaveable(message.messageId, message.fromUser) { mutableStateOf(true) }
    var showSearch by rememberSaveable(message.messageId, message.fromUser) { mutableStateOf(false) }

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
            val hasAnyContent = message.thinking.isNotBlank() ||
                message.searchSummary.isNotBlank() ||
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
                        Column(modifier = Modifier.fillMaxWidth()) {
                            AnimatedVisibility(
                                visible = message.thinking.isNotBlank(),
                                enter = fadeIn(tween(220, easing = easeOut)),
                                exit = fadeOut(tween(150))
                            ) {
                                CollapsibleSection(
                                    title = "Ход рассуждений",
                                    body = message.thinking,
                                    expanded = showThinking,
                                    onToggle = { showThinking = !showThinking }
                                )
                            }

                            AnimatedVisibility(
                                visible = message.searchSummary.isNotBlank(),
                                enter = fadeIn(tween(220, easing = easeOut)),
                                exit = fadeOut(tween(150))
                            ) {
                                CollapsibleSection(
                                    title = "Результаты поиска",
                                    body = message.searchSummary,
                                    expanded = showSearch,
                                    onToggle = { showSearch = !showSearch }
                                )
                            }

                            if (message.toolEvents.isNotEmpty()) {
                                Spacer(Modifier.height(6.dp))
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    message.toolEvents.forEach { ev ->
                                        ToolEventCard(ev)
                                    }
                                }
                            }

                            if (message.text.isNotBlank()) {
                                Column {
                                    if (message.thinking.isNotBlank() || message.searchSummary.isNotBlank() || message.toolEvents.isNotEmpty()) {
                                        Spacer(Modifier.height(6.dp))
                                    }
                                    if (isStreaming) {
                                        MarkdownContent(text = message.text, isStreaming = true)
                                    } else {
                                        SelectionContainer {
                                            MarkdownContent(text = message.text, isStreaming = false)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                if (!isStreaming && message.messageId != null) {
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
    var expanded by remember { mutableStateOf(false) }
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
                        imageVector = if (expanded) AppIcons.ExpandLess else AppIcons.ExpandMore,
                        contentDescription = null,
                        tint = du.textMuted,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
            if (expanded && event.detail.isNotBlank()) {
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

@Composable
private fun CollapsibleSection(
    title: String,
    body: String,
    expanded: Boolean,
    onToggle: () -> Unit
) {
    val du = MaterialTheme.deepUpgrade
    Surface(
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        shape = RoundedCornerShape(ThemeTokens.RadiusMd),
        color = du.bgSurface,
        border = BorderStroke(1.dp, du.borderSubtle)
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth().clickable(onClick = onToggle),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    color = du.textMuted,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Medium
                )
                Icon(
                    imageVector = if (expanded) AppIcons.ExpandLess else AppIcons.ExpandMore,
                    contentDescription = title,
                    tint = du.textMuted,
                    modifier = Modifier.size(ThemeTokens.IconSm)
                )
            }
            if (expanded) {
                Spacer(Modifier.height(6.dp))
                SelectionContainer {
                    Text(
                        text = body,
                        color = du.textMuted,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }
    }
}
