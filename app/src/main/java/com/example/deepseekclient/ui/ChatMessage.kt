package com.example.deepseekclient.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateContentSize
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
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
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
import com.example.deepseekclient.data.ChatUiBlock
import com.example.deepseekclient.data.SearchCitation
import com.example.deepseekclient.data.UiBlockAnswer
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@Immutable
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
    val blocks: List<ChatStreamBlock> = emptyList(),
    val citations: List<SearchCitation> = emptyList(),
    val uiBlocks: List<ChatUiBlock> = emptyList()
)

private fun saveImageBitmapToGallery(
    context: android.content.Context,
    bitmap: androidx.compose.ui.graphics.ImageBitmap,
    rawName: String?
): Boolean = runCatching {
    val safeBase = rawName
        ?.substringBeforeLast('.')
        ?.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        ?.takeIf { it.isNotBlank() }
        ?: "reseek_${System.currentTimeMillis()}"
    val fileName = "$safeBase.jpg"
    val androidBitmap = bitmap.asAndroidBitmap()
    val values = android.content.ContentValues().apply {
        put(android.provider.MediaStore.Images.Media.DISPLAY_NAME, fileName)
        put(android.provider.MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
            put(android.provider.MediaStore.Images.Media.RELATIVE_PATH, android.os.Environment.DIRECTORY_PICTURES + "/ReSeek")
            put(android.provider.MediaStore.Images.Media.IS_PENDING, 1)
        }
    }
    val resolver = context.contentResolver
    val uri = resolver.insert(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
        ?: return@runCatching false
    val ok = resolver.openOutputStream(uri)?.use { out ->
        androidBitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG, 92, out)
    } ?: false
    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
        values.clear()
        values.put(android.provider.MediaStore.Images.Media.IS_PENDING, 0)
        resolver.update(uri, values, null, null)
    }
    ok
}.getOrDefault(false)

@Composable
fun MessageBubble(
    message: ChatMessage,
    isStreaming: Boolean = false,
    autoExpandThinking: Boolean = true,
    onRegenerate: (() -> Unit)? = null,
    onContinue: (() -> Unit)? = null,
    onResume: (() -> Unit)? = null,
    onEdit: (() -> Unit)? = null,
    onQuote: (() -> Unit)? = null,
    isSpeaking: Boolean = false,
    onToggleSpeak: (() -> Unit)? = null,
    uiActionsEnabled: Boolean = true,
    onUiBlockAction: ((blockId: String, answer: UiBlockAnswer) -> Unit)? = null
) {
    val du = MaterialTheme.deepUpgrade
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val context = androidx.compose.ui.platform.LocalContext.current
    var copied by remember { mutableStateOf(false) }
    var viewingAttachment by remember { mutableStateOf<MessageAttachmentPreview?>(null) }
    var savingAttachment by remember { mutableStateOf(false) }
    val savedToast = tr("Сохранено", "Saved")
    val saveFailedToast = tr("Ошибка сохранения", "Save failed")

    viewingAttachment?.let { att ->
        val bmp = att.preview
        if (bmp != null) {
            FullscreenImageViewer(
                bitmap = bmp,
                title = att.fileName?.takeIf { it.isNotBlank() } ?: tr("Фото", "Photo"),
                saving = savingAttachment,
                onSave = {
                    if (!savingAttachment) {
                        savingAttachment = true
                        scope.launch {
                            val saved = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                saveImageBitmapToGallery(context, bmp, att.fileName)
                            }
                            savingAttachment = false
                            android.widget.Toast.makeText(
                                context,
                                if (saved) savedToast else saveFailedToast,
                                android.widget.Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
                },
                onDismiss = { viewingAttachment = null }
            )
        }
    }

    val revealAlpha = remember { Animatable(0f) }
    val revealOffset = remember { Animatable(5f) }
    LaunchedEffect(Unit) {
        val spec = tween<Float>(durationMillis = 220, easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f))
        launch { revealAlpha.animateTo(1f, spec) }
        launch { revealOffset.animateTo(0f, spec) }
    }

    var blockStateSpec by rememberSaveable(
        message.regenerateMessageId ?: message.messageId,
        message.fromUser
    ) { mutableStateOf("") }
    val blockStates = remember(blockStateSpec) { parseDisclosureStates(blockStateSpec) }
    val manualOverrides = remember(
        message.regenerateMessageId ?: message.messageId,
        message.fromUser
    ) { mutableStateMapOf<String, BlockDisclosureState>() }
    fun cycleThinkingBlock(key: String, currentState: BlockDisclosureState) {
        val next = LinkedHashMap(parseDisclosureStates(blockStateSpec))
        val updated = nextThinkingState(currentState)
        manualOverrides[key] = updated
        if (updated == BlockDisclosureState.Closed) next.remove(key) else next[key] = updated
        blockStateSpec = encodeDisclosureStates(next)
    }
    fun toggleFullBlock(key: String, currentState: BlockDisclosureState) {
        val next = LinkedHashMap(parseDisclosureStates(blockStateSpec))
        val updated = if (currentState == BlockDisclosureState.Closed) BlockDisclosureState.Full else BlockDisclosureState.Closed
        manualOverrides[key] = updated
        if (updated == BlockDisclosureState.Closed) next.remove(key) else next[key] = updated
        blockStateSpec = encodeDisclosureStates(next)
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
                                modifier = Modifier
                                    .size(74.dp)
                                    .then(
                                        if (item.isImage && item.preview != null) {
                                            Modifier.clickable { viewingAttachment = item }
                                        } else {
                                            Modifier
                                        }
                                    )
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
                        modifier = Modifier.widthIn(max = 328.dp),
                        shape = RoundedCornerShape(20.dp),
                        color = if (du.isDark) du.bgSurface else du.bgSurfaceSub
                    ) {
                        SelectionContainer {
                            Text(
                                text = message.text,
                                color = du.textPrimary,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 11.dp)
                            )
                        }
                    }
                }
            }

            androidx.compose.animation.AnimatedVisibility(
                visible = !isStreaming && message.messageId != null,
                enter = fadeIn(tween(180)) + expandVertically(tween(180)),
                exit = fadeOut(tween(120)) + shrinkVertically(tween(120))
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    MessageActionIcon(
                        icon = if (copied) AppIcons.Check else AppIcons.Copy,
                        description = tr("Копировать", "Copy"),
                        tint = if (copied) du.accentOk else du.textDim,
                        onClick = ::copyMessageText
                    )
                    onQuote?.takeIf { message.text.isNotBlank() }?.let { quote ->
                        MessageActionIcon(
                            icon = AppIcons.Quote,
                            description = tr("Цитировать", "Quote"),
                            tint = du.textDim,
                            onClick = quote
                        )
                    }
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
                    val lastRespIdx = message.blocks.indexOfLast { it.type == ChatBlockType.RESPONSE }
                    val blocksRespLen = message.blocks
                        .filter { it.type == ChatBlockType.RESPONSE }
                        .sumOf { it.text.length }
                    when {
                        message.text.isNotBlank() && lastRespIdx < 0 ->
                            message.blocks + ChatStreamBlock(ChatBlockType.RESPONSE, message.text)
                        message.text.length > blocksRespLen + 4 && lastRespIdx >= 0 ->
                            message.blocks.toMutableList().apply {
                                this[lastRespIdx] = this[lastRespIdx].copy(text = message.text)
                            }
                        else -> message.blocks
                    }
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
                message.text.isNotBlank() ||
                message.uiBlocks.isNotEmpty()
            val waitingForStream = isStreaming && !hasAnyContent

            Column(modifier = Modifier.fillMaxWidth().animateContentSize(animationSpec = tween(220, easing = easeOut))) {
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

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .then(if (!isStreaming) Modifier.animateContentSize(tween(180, easing = easeOut)) else Modifier)
                        ) {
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
                                        val isThinking = item.block.type == ChatBlockType.THINK
                                        val isSearch = item.block.type == ChatBlockType.SEARCH
                                        val activeTail = isStreaming && itemIdx == timelineItems.lastIndex
                                        val blockState = resolveEffectiveDisclosureState(
                                            savedState = if (isThinking) blockStates[key] else blockStates[key]?.let { BlockDisclosureState.Full },
                                            manualOverride = manualOverrides[key],
                                            autoExpand = autoExpandThinking && isThinking && canExpand,
                                            active = activeTail,
                                            autoState = BlockDisclosureState.Compact
                                        )
                                        CompactDisclosureBlock(
                                            icon = icon,
                                            title = title,
                                            state = blockState,
                                            onToggle = {
                                                if (isThinking) cycleThinkingBlock(key, blockState) else toggleFullBlock(key, blockState)
                                            },
                                            iconTint = iconTint,
                                            expandable = canExpand,
                                            shimmering = activeTail && (isThinking || isSearch)
                                        ) { compact ->
                                            ProcessBlockBody(item.block, compact)
                                        }
                                    }
                                    is TimelineItem.WorkGroup -> {
                                        val groupKey = "work_${item.startIndex}"
                                        val groupActive = isStreaming && itemIdx == timelineItems.lastIndex
                                        val groupState = resolveEffectiveDisclosureState(
                                            savedState = blockStates[groupKey]?.let { BlockDisclosureState.Full },
                                            manualOverride = manualOverrides[groupKey],
                                            autoExpand = autoExpandThinking,
                                            active = groupActive,
                                            autoState = BlockDisclosureState.Full
                                        )
                                        val planOrWaveCount = item.entries.count {
                                            it.block.type == ChatBlockType.SEARCH && isResearchMetaBlock(it.block.text)
                                        }
                                        val searchTotal = item.entries.count { it.block.type == ChatBlockType.SEARCH } - planOrWaveCount
                                        var searchOrdinal = 0
                                        val hasFailure = item.entries.any { it.block.toolEvent?.ok == false }
                                        val workTitle = if (searchTotal > 1) {
                                            "${tr("Работа", "Work")} · $searchTotal"
                                        } else {
                                            tr("Работа", "Work")
                                        }
                                        CompactDisclosureBlock(
                                            icon = AppIcons.Work,
                                            title = workTitle,
                                            state = groupState,
                                            onToggle = { toggleFullBlock(groupKey, groupState) },
                                            iconTint = if (hasFailure) du.accentDanger else du.textDim,
                                            shimmering = groupActive
                                        ) { _ ->
                                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                                val lastBlockIndex = item.entries.lastOrNull()?.blockIndex
                                                item.entries.forEach { entry ->
                                                    val childTitle = when (entry.block.type) {
                                                        ChatBlockType.THINK -> tr("Рассуждение", "Thinking")
                                                        ChatBlockType.SEARCH -> {
                                                            val metaTitle = researchMetaBlockTitle(entry.block.text)
                                                            if (metaTitle != null) {
                                                                metaTitle
                                                            } else {
                                                                searchOrdinal++
                                                                val queryHint = extractSearchQueryHint(entry.block.text)
                                                                val base = tr("Поиск", "Search")
                                                                val prefix = if (searchTotal > 1) "$base $searchOrdinal" else base
                                                                if (queryHint != null) "$prefix · $queryHint" else prefix
                                                            }
                                                        }
                                                        ChatBlockType.TOOL -> buildToolTitle(entry.block.toolEvent)
                                                        ChatBlockType.RESPONSE, ChatBlockType.UI -> ""
                                                    }
                                                    val childKey = "proc_${entry.blockIndex}"
                                                    val childThinking = entry.block.type == ChatBlockType.THINK
                                                    val childSearch = entry.block.type == ChatBlockType.SEARCH
                                                    val childCanExpand = processBlockCanExpand(entry.block)
                                                    val childActive = groupActive && (childThinking || childSearch) && entry.blockIndex == lastBlockIndex
                                                    val childState = resolveEffectiveDisclosureState(
                                                        savedState = if (childThinking) blockStates[childKey] else blockStates[childKey]?.let { BlockDisclosureState.Full },
                                                        manualOverride = manualOverrides[childKey],
                                                        autoExpand = autoExpandThinking && childThinking && childCanExpand,
                                                        active = childActive,
                                                        autoState = BlockDisclosureState.Compact
                                                    )
                                                    CompactDisclosureBlock(
                                                        icon = processBlockIcon(entry.block),
                                                        title = childTitle,
                                                        state = childState,
                                                        onToggle = {
                                                            if (childThinking) cycleThinkingBlock(childKey, childState) else toggleFullBlock(childKey, childState)
                                                        },
                                                        iconTint = processBlockIconTint(entry.block),
                                                        expandable = childCanExpand,
                                                        shimmering = childActive
                                                    ) { compact ->
                                                        ProcessBlockBody(entry.block, compact)
                                                    }
                                                }
                                            }
                                        }
                                    }
                                    is TimelineItem.UiCard -> {
                                        val canInteract = uiActionsEnabled && !isStreaming && onUiBlockAction != null
                                        Box(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                                            ChatUiBlockCard(
                                                block = item.uiBlock,
                                                enabled = canInteract && !item.uiBlock.resolved,
                                                onAction = { answer ->
                                                    onUiBlockAction?.invoke(item.uiBlock.id, answer)
                                                }
                                            )
                                        }
                                    }
                                    is TimelineItem.Response -> {
                                        val blockStreaming = isStreaming && item.blockIndex == lastResponseIdx
                                        if (blockStreaming) {
                                            MarkdownContent(
                                                text = item.block.text,
                                                isStreaming = true,
                                                citations = message.citations
                                            )
                                        } else {
                                            SelectionContainer {
                                                MarkdownContent(
                                                    text = item.block.text,
                                                    isStreaming = false,
                                                    citations = message.citations
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            if (!isStreaming && message.citations.isNotEmpty()) {
                                val uriHandler = LocalUriHandler.current
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 8.dp)
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    message.citations.take(12).forEachIndexed { idx, cite ->
                                        val label = cite.siteName.ifBlank { cite.title }.take(22)
                                        Surface(
                                            shape = RoundedCornerShape(ThemeTokens.RadiusPill),
                                            color = du.bgSurface,
                                            border = BorderStroke(1.dp, du.borderSubtle),
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(ThemeTokens.RadiusPill))
                                                .clickable {
                                                    runCatching { uriHandler.openUri(cite.url) }
                                                }
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                                            ) {
                                                Text(
                                                    text = "${cite.index.takeIf { it > 0 } ?: (idx + 1)}",
                                                    color = du.textPrimary,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontFamily = FontFamily.Monospace,
                                                    fontWeight = FontWeight.Medium
                                                )
                                                Text(
                                                    text = label,
                                                    color = du.textMuted,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            if (message.uiBlocks.isNotEmpty() && timelineItems.none { it is TimelineItem.UiCard }) {
                                val canInteract = uiActionsEnabled && !isStreaming && onUiBlockAction != null
                                Column(
                                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    message.uiBlocks.forEach { block ->
                                        ChatUiBlockCard(
                                            block = block,
                                            enabled = canInteract && !block.resolved,
                                            onAction = { answer ->
                                                onUiBlockAction?.invoke(block.id, answer)
                                            }
                                        )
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
                        onQuote?.takeIf { message.text.isNotBlank() }?.let { quote ->
                            MessageActionIcon(
                                icon = AppIcons.Quote,
                                description = tr("Цитировать", "Quote"),
                                tint = du.textDim,
                                onClick = quote
                            )
                        }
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
    val highlightColor = du.textPrimary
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
        modifier = Modifier.size(36.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = description,
            tint = tint,
            modifier = Modifier.size(18.dp)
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
    data class UiCard(val blockIndex: Int, val uiBlock: ChatUiBlock) : TimelineItem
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
            ChatBlockType.UI -> {
                val card = block.uiBlock
                if (card != null) {
                    flushProcess()
                    out += TimelineItem.UiCard(idx, card)
                }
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
    ChatBlockType.RESPONSE, ChatBlockType.UI -> AppIcons.Work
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
    ChatBlockType.RESPONSE, ChatBlockType.UI -> ""
}

private fun buildToolTitle(event: AgentToolEvent?): String {
    if (event == null) return AppI18n.s("Инструмент", "Tool")
    return when {
        event.running -> "${event.title} · ${AppI18n.s("выполняется…", "running…")}"
        !event.ok -> "${event.title} · ${event.summary.ifBlank { AppI18n.s("ошибка", "error") }}"
        else -> event.title
    }
}

private fun researchMetaBlockTitle(text: String): String? {
    val firstLine = text.lineSequence().firstOrNull()?.trim().orEmpty()
    return when {
        firstLine.startsWith("План исследования") -> firstLine.take(40)
        firstLine.startsWith("Волна уточнений") -> firstLine.take(40)
        else -> null
    }
}

private fun isResearchMetaBlock(text: String): Boolean = researchMetaBlockTitle(text) != null

private fun extractSearchQueryHint(text: String): String? {
    val firstLine = text.lineSequence().firstOrNull()?.trim().orEmpty()
    if (!firstLine.startsWith("Запрос:")) return null
    val query = firstLine.removePrefix("Запрос:").trim()
    if (query.isEmpty()) return null
    return if (query.length > 36) query.take(36).trimEnd() + "…" else query
}

private fun processBlockCanExpand(block: ChatStreamBlock): Boolean = when (block.type) {
    ChatBlockType.TOOL -> block.toolEvent?.detail?.isNotBlank() == true
    ChatBlockType.THINK, ChatBlockType.SEARCH -> block.text.isNotBlank()
    ChatBlockType.RESPONSE, ChatBlockType.UI -> false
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
private fun ProcessBlockBody(block: ChatStreamBlock, compact: Boolean = false) {
    val du = MaterialTheme.deepUpgrade
    when {
        block.type == ChatBlockType.TOOL -> {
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
        }
        block.type == ChatBlockType.THINK && compact -> ThinkingCompactText(block.text)
        block.type == ChatBlockType.THINK -> ThinkingFullText(block.text)
        else -> {
            SelectionContainer {
                Text(
                    text = block.text,
                    color = du.textMuted,
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
    }
}

@Composable
private fun ThinkingCompactText(text: String) {
    val du = MaterialTheme.deepUpgrade
    val snippet = remember(text) { compactThinkingSnippet(text) }
    val scrollState = rememberScrollState()
    val viewportHeight = with(LocalDensity.current) {
        (MaterialTheme.typography.bodySmall.lineHeight * THINKING_COMPACT_LINES.toFloat()).toDp()
    }
    LaunchedEffect(scrollState, snippet) {
        snapshotFlow { scrollState.maxValue }.collect { max ->
            scrollState.scrollTo(max)
        }
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(viewportHeight)
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                drawRect(
                    brush = Brush.verticalGradient(
                        colorStops = arrayOf(
                            0f to Color.Transparent,
                            0.14f to Color.Black,
                            0.86f to Color.Black,
                            1f to Color.Transparent
                        ),
                        startY = 0f,
                        endY = size.height
                    ),
                    blendMode = BlendMode.DstIn
                )
            }
    ) {
        Text(
            text = snippet.ifEmpty { " " },
            color = du.textMuted,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(scrollState, enabled = false)
        )
    }
}

@Composable
private fun ThinkingFullText(text: String) {
    val du = MaterialTheme.deepUpgrade
    val chunks = remember(text) { chunkTextForDisplay(text) }
    SelectionContainer {
        Column(modifier = Modifier.fillMaxWidth()) {
            chunks.forEachIndexed { index, raw ->
                // Drop the boundary line break: the next Text already starts on a new line.
                val chunk = if (index < chunks.lastIndex) {
                    raw.removeSuffix("\n").removeSuffix("\r")
                } else {
                    raw
                }
                Text(
                    text = chunk.ifEmpty { " " },
                    color = du.textMuted,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
private fun ShimmerTitleText(
    text: String,
    shimmering: Boolean,
    modifier: Modifier = Modifier
) {
    if (!shimmering) {
        Text(
            text = text,
            color = MaterialTheme.deepUpgrade.textMuted,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = modifier
        )
        return
    }
    val du = MaterialTheme.deepUpgrade
    var textWidthPx by remember { mutableStateOf(200f) }
    val infinite = rememberInfiniteTransition(label = "titleShimmer")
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
        label = "titleShimmerOffset"
    )
    val baseColor = if (du.isDark) du.textMuted else Color(0xFF666666)
    val center = textWidthPx * shimmerProgress
    val bandHalfWidth = (textWidthPx * 0.32f).coerceAtLeast(38f)
    val shimmerBrush = Brush.linearGradient(
        colors = listOf(baseColor, Color.White, baseColor),
        start = Offset(center - bandHalfWidth, 0f),
        end = Offset(center + bandHalfWidth, 0f)
    )
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall.copy(
            brush = shimmerBrush,
            fontWeight = FontWeight.Medium
        ),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier.onSizeChanged { size ->
            textWidthPx = size.width.toFloat().coerceAtLeast(1f)
        }
    )
}

@Composable
private fun CompactDisclosureBlock(
    icon: ImageVector,
    title: String,
    state: BlockDisclosureState,
    onToggle: () -> Unit,
    iconTint: Color = Color.Unspecified,
    expandable: Boolean = true,
    shimmering: Boolean = false,
    content: @Composable (compact: Boolean) -> Unit
) {
    val du = MaterialTheme.deepUpgrade
    val easeOut = remember { CubicBezierEasing(0.16f, 1f, 0.3f, 1f) }
    val resolvedIconTint = if (iconTint == Color.Unspecified) du.textDim else iconTint
    val effectiveState = if (expandable) state else BlockDisclosureState.Closed
    val arrowRotation by animateFloatAsState(
        targetValue = when (effectiveState) {
            BlockDisclosureState.Closed -> 0f
            BlockDisclosureState.Compact -> 90f
            BlockDisclosureState.Full -> 180f
        },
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
            ShimmerTitleText(
                text = title,
                shimmering = shimmering,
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
            visible = effectiveState != BlockDisclosureState.Closed,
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
                content(effectiveState == BlockDisclosureState.Compact)
            }
        }
    }
}

internal enum class BlockDisclosureState { Closed, Compact, Full }

internal fun nextThinkingState(current: BlockDisclosureState): BlockDisclosureState = when (current) {
    BlockDisclosureState.Closed -> BlockDisclosureState.Compact
    BlockDisclosureState.Compact -> BlockDisclosureState.Full
    BlockDisclosureState.Full -> BlockDisclosureState.Closed
}

internal fun resolveEffectiveDisclosureState(
    savedState: BlockDisclosureState?,
    manualOverride: BlockDisclosureState?,
    autoExpand: Boolean,
    active: Boolean,
    autoState: BlockDisclosureState
): BlockDisclosureState {
    if (manualOverride != null) return manualOverride
    if (savedState != null) return savedState
    return if (autoExpand && active) autoState else BlockDisclosureState.Closed
}

private fun parseDisclosureStates(spec: String): Map<String, BlockDisclosureState> {
    if (spec.isEmpty()) return emptyMap()
    val out = LinkedHashMap<String, BlockDisclosureState>()
    spec.split(',').forEach { token ->
        if (token.isEmpty()) return@forEach
        val sep = token.indexOf('=')
        if (sep < 0) {
            // Legacy saved expanded keys.
            out[token] = BlockDisclosureState.Full
        } else {
            val key = token.substring(0, sep)
            val state = when (token.substring(sep + 1)) {
                "1" -> BlockDisclosureState.Compact
                "2" -> BlockDisclosureState.Full
                else -> BlockDisclosureState.Closed
            }
            if (state != BlockDisclosureState.Closed) out[key] = state
        }
    }
    return out
}

private fun encodeDisclosureStates(states: Map<String, BlockDisclosureState>): String =
    states.entries.joinToString(",") { (key, state) ->
        val code = if (state == BlockDisclosureState.Compact) "1" else "2"
        "$key=$code"
    }

/** Keeps the newest part of a long thinking stream so the compact viewport can stay pinned to its end. */
internal fun compactThinkingSnippet(
    text: String,
    maxChars: Int = THINKING_COMPACT_SNIPPET_CHARS
): String {
    if (text.isEmpty() || maxChars <= 0) return ""
    var end = text.length
    while (end > 0 && text[end - 1].isWhitespace()) end--
    if (end == 0) return ""
    var start = (end - maxChars).coerceAtLeast(0)
    if (start > 0) {
        var boundary = -1
        for (i in start until end) {
            val c = text[i]
            if (c == '\n' || c == ' ') {
                boundary = i
                break
            }
        }
        if (boundary >= 0) start = boundary + 1
    }
    return text.substring(start, end)
}

/** Splits long thinking text into stable prefix-preserving chunks so streaming only relayouts the tail. */
internal fun chunkTextForDisplay(
    text: String,
    maxChars: Int = THINKING_FULL_CHUNK_CHARS
): List<String> {
    if (text.isEmpty()) return emptyList()
    if (maxChars <= 0 || text.length <= maxChars) return listOf(text)
    val chunks = ArrayList<String>((text.length + maxChars - 1) / maxChars)
    var start = 0
    while (start < text.length) {
        var end = minOf(start + maxChars, text.length)
        if (end < text.length) {
            val minBreak = start + (maxChars * 2 / 3)
            val newline = text.lastIndexOf('\n', end - 1)
            if (newline >= minBreak) end = newline + 1
            if (end < text.length && end > start && Character.isHighSurrogate(text[end - 1])) end++
        }
        chunks += text.substring(start, end)
        start = end
    }
    return chunks
}

private const val THINKING_COMPACT_LINES = 6
private const val THINKING_COMPACT_SNIPPET_CHARS = 1400
private const val THINKING_FULL_CHUNK_CHARS = 1800
