package com.example.deepseekclient.assist

import android.content.Intent
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.deepseekclient.DeepSeekApplication
import com.example.deepseekclient.MainActivity
import com.example.deepseekclient.data.ChatSession
import com.example.deepseekclient.data.DeepSeekChatEvent
import com.example.deepseekclient.data.ServerLimitErrorParser
import com.example.deepseekclient.ui.AppI18n
import com.example.deepseekclient.ui.AppIcons
import com.example.deepseekclient.ui.DeepSeekTheme
import com.example.deepseekclient.ui.LocalIsEnglish
import com.example.deepseekclient.ui.MarkdownContent
import com.example.deepseekclient.ui.ThemeTokens
import com.example.deepseekclient.ui.deepUpgrade
import com.example.deepseekclient.ui.tr
import com.example.deepseekclient.widget.ReSeekWidgetActions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.sin

class AssistOverlayActivity : ComponentActivity() {
    private val replayNonce = mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        disableOpenTransition()
        super.onCreate(savedInstanceState)
        val container = (application as DeepSeekApplication).container
        val isDark = container.uiPrefs.isDarkTheme()
        val appLang = container.uiPrefs.appLanguage()
        val isEnglish = AppI18n.resolveIsEnglish(appLang)
        AppI18n.isEnglish = isEnglish

        setContent {
            SideEffect {
                val barStyle = if (isDark) {
                    SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                } else {
                    SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                }
                enableEdgeToEdge(statusBarStyle = barStyle, navigationBarStyle = barStyle)
            }
            CompositionLocalProvider(LocalIsEnglish provides isEnglish) {
                DeepSeekTheme(darkTheme = isDark) {
                    AssistOverlayContent(
                        replayKey = replayNonce.intValue,
                        hostVisible = true,
                        onOpenFullApp = { sessionId, widgetAction ->
                            openMainApp(sessionId, widgetAction)
                        },
                        onClose = { finishSilently() }
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        replayNonce.intValue++
    }

    private fun openMainApp(sessionId: String?, widgetAction: String?) {
        val intent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            if (!sessionId.isNullOrBlank()) {
                putExtra(EXTRA_OPEN_SESSION_ID, sessionId)
            }
            if (!widgetAction.isNullOrBlank()) {
                putExtra(ReSeekWidgetActions.EXTRA_ACTION, widgetAction)
            }
        }
        startActivity(intent)
        finishSilently()
    }

    @Suppress("DEPRECATION")
    private fun disableOpenTransition() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            overrideActivityTransition(OVERRIDE_TRANSITION_OPEN, 0, 0)
        } else {
            overridePendingTransition(0, 0)
        }
    }

    @Suppress("DEPRECATION")
    private fun finishSilently() {
        finish()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0)
        } else {
            overridePendingTransition(0, 0)
        }
    }

    companion object {
        const val EXTRA_OPEN_SESSION_ID = "reseek_open_session_id"
    }
}

@Composable
internal fun AssistOverlayContent(
    replayKey: Int = 0,
    hostVisible: Boolean = true,
    onOpenFullApp: (sessionId: String?, widgetAction: String?) -> Unit,
    onClose: () -> Unit
) {
    val du = MaterialTheme.deepUpgrade
    val density = LocalDensity.current
    val context = androidx.compose.ui.platform.LocalContext.current
    val container = remember(context) { (context.applicationContext as DeepSeekApplication).container }
    val scope = rememberCoroutineScope()
    val focusRequester = remember { FocusRequester() }
    val responseScroll = rememberScrollState()

    val dockProgress = remember { Animatable(0f) }
    val meshProgress = remember { Animatable(0f) }
    var closing by remember { mutableStateOf(false) }

    var prompt by remember { mutableStateOf("") }
    var sentPrompt by remember { mutableStateOf<String?>(null) }
    var responseText by remember { mutableStateOf("") }
    var thinkingText by remember { mutableStateOf("") }
    var errorText by remember { mutableStateOf<String?>(null) }
    var streaming by remember { mutableStateOf(false) }
    var autoFollowBottom by remember { mutableStateOf(true) }
    var scrollSettleKey by remember { mutableIntStateOf(0) }
    var thinkingEnabled by remember { mutableStateOf(false) }
    var searchEnabled by remember { mutableStateOf(false) }
    var activeSession by remember { mutableStateOf<ChatSession?>(null) }
    var streamJob by remember { mutableStateOf<Job?>(null) }
    var attachedFileId by remember { mutableStateOf<String?>(null) }
    var attachedFileName by remember { mutableStateOf<String?>(null) }
    var uploadingAttachment by remember { mutableStateOf(false) }

    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        uploadingAttachment = true
        errorText = null
        scope.launch {
            runCatching {
                val (name, _) = container.fileUploadRepo.resolveLocalFileInfo(uri)
                attachedFileName = name
                container.fileUploadRepo.uploadFromUri(uri, thinkingEnabled = thinkingEnabled)
            }.onSuccess { dto ->
                attachedFileId = dto.id
                attachedFileName = dto.fileName.ifBlank { attachedFileName ?: "файл" }
            }.onFailure { e ->
                attachedFileId = null
                attachedFileName = null
                errorText = e.message ?: AppI18n.s("Не удалось загрузить файл", "Failed to upload file")
            }
            uploadingAttachment = false
        }
    }

    val isAuthenticated = remember {
        container.sessions.bearerToken()?.isNotBlank() == true
    }

    val easeOut = remember { CubicBezierEasing(0.16f, 1f, 0.3f, 1f) }
    val easeIn = remember { CubicBezierEasing(0.4f, 0f, 1f, 1f) }

    fun dismissAnimated() {
        if (closing) return
        closing = true
        streamJob?.cancel()
        scope.launch {
            launch {
                meshProgress.animateTo(
                    targetValue = 0f,
                    animationSpec = tween(durationMillis = 220, easing = easeIn)
                )
            }
            dockProgress.animateTo(
                targetValue = 0f,
                animationSpec = tween(durationMillis = 200, easing = easeIn)
            )
            onClose()
            closing = false
        }
    }

    fun sendQuickPrompt() {
        val text = prompt.trim()
        val refIds = listOfNotNull(attachedFileId)
        if ((text.isEmpty() && refIds.isEmpty()) || streaming || uploadingAttachment) return
        val sendText = text.ifEmpty { AppI18n.s("Изучи прикреплённый файл.", "Analyze the attached file.") }
        prompt = ""
        attachedFileId = null
        attachedFileName = null
        sentPrompt = sendText
        responseText = ""
        thinkingText = ""
        errorText = null
        autoFollowBottom = true
        scrollSettleKey++
        streaming = true
        streamJob?.cancel()
        streamJob = scope.launch {
            try {
                val sess = activeSession ?: container.chatRepo.createSession().also { activeSession = it }
                container.chatRepo.sendReduced(
                    session = sess,
                    prompt = sendText,
                    refFileIds = refIds,
                    thinkingEnabled = thinkingEnabled,
                    searchEnabled = searchEnabled
                ) { event, snapshot ->
                    when (event) {
                        is DeepSeekChatEvent.Ready -> {
                            event.responseMessageId?.let { id ->
                                activeSession = activeSession?.copy(currentMessageId = id)
                            }
                        }
                        is DeepSeekChatEvent.Toast -> {
                            errorText = event.content
                        }
                        else -> Unit
                    }
                    responseText = snapshot.responseText
                    thinkingText = snapshot.thinkingText
                }
            } catch (_: CancellationException) {
                // user stopped or dismissed
            } catch (e: Exception) {
                val limit = ServerLimitErrorParser.parseException(e)
                errorText = if (limit != null) {
                    if (AppI18n.isEnglish) "${limit.titleEn}: ${limit.detailEn}" else "${limit.titleRu}: ${limit.detailRu}"
                } else {
                    e.message ?: AppI18n.s("Не удалось получить ответ", "Failed to get response")
                }
            } finally {
                streaming = false
                scrollSettleKey++
            }
        }
    }

    BackHandler { dismissAnimated() }

    // Replay entrance and deforming mesh on every host invocation (including VoiceInteractionSession.onShow).
    LaunchedEffect(replayKey, hostVisible) {
        if (!hostVisible) {
            closing = false
            dockProgress.snapTo(0f)
            meshProgress.snapTo(0f)
            return@LaunchedEffect
        }
        closing = false
        dockProgress.snapTo(0f)
        meshProgress.snapTo(0f)
        launch {
            dockProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 420, easing = easeOut)
            )
        }
        meshProgress.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 980, easing = CubicBezierEasing(0.16f, 0.88f, 0.24f, 1f))
        )
    }

    val scrollFollowConnection = remember(responseScroll) {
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
                if (source == NestedScrollSource.UserInput && !responseScroll.canScrollForward) {
                    autoFollowBottom = true
                }
                return Offset.Zero
            }
        }
    }

    // Frame-paced exponentially damped auto-scroll matching ChatScreen.kt; pauses on user scroll up.
    LaunchedEffect(responseScroll, streaming, autoFollowBottom, scrollSettleKey) {
        if (!autoFollowBottom) return@LaunchedEffect
        val maxPxPerSec = with(density) { 640.dp.toPx() }
        var lastNanos = 0L
        var settledFrames = 0
        while (isActive && autoFollowBottom) {
            val now = withFrameNanos { it }
            val dt = if (lastNanos == 0L) 0.016f else ((now - lastNanos) / 1_000_000_000f).coerceIn(0.004f, 0.05f)
            lastNanos = now
            if (responseScroll.isScrollInProgress) continue
            val remaining = (responseScroll.maxValue - responseScroll.value).toFloat().coerceAtLeast(0f)
            if (remaining > 0.5f) {
                settledFrames = 0
                val damped = remaining * (1f - exp((-dt * 12f).toDouble()).toFloat())
                val maxStep = (maxPxPerSec * dt).coerceAtLeast(remaining * 0.25f)
                val step = damped.coerceIn(1f, maxStep).coerceAtMost(remaining)
                try {
                    responseScroll.scroll(MutatePriority.Default) {
                        scrollBy(step)
                    }
                } catch (e: CancellationException) {
                    if (!isActive) throw e
                }
            } else if (!streaming) {
                settledFrames++
                if (settledFrames >= 8) break
            }
        }
    }

    val p = dockProgress.value
    val headerAlpha = stageProgress(p, 0.06f, 0.52f)
    val dividerScaleX = stageProgress(p, 0.12f, 0.62f)
    val inputAlpha = stageProgress(p, 0.18f, 0.72f)
    val dockLiftPx = with(density) { 40.dp.toPx() }
    val rowLiftPx = with(density) { 7.dp.toPx() }

    val dockBg = du.bgPage
    val dockBorder = du.borderDefault
    val dividerColor = du.borderSubtle
    val meshLineColor = if (du.isDark) du.textPrimary else du.textBody

    Box(modifier = Modifier.fillMaxSize()) {
        // Transparent tap-outside area to dismiss without dimming the underlying screen.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = ::dismissAnimated
                )
        )

        // Signature Re:seek curved perspective wireframe mesh with dual travelling waves.
        if (meshProgress.value in 0.001f..0.996f) {
            DeformingMeshReveal(
                progress = meshProgress.value,
                dockReveal = p,
                lineColor = meshLineColor,
                modifier = Modifier.fillMaxSize()
            )
        }

        if (p > 0.002f) {
            Surface(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .imePadding()
                    .padding(horizontal = ThemeTokens.SpacingMd, vertical = ThemeTokens.SpacingMd)
                    .fillMaxWidth()
                    .widthIn(max = 560.dp)
                    .graphicsLayer {
                        val inv = 1f - p
                        translationY = inv * dockLiftPx
                        rotationX = inv * 10f
                        cameraDistance = 14f
                        transformOrigin = TransformOrigin(0.5f, 1f)
                        alpha = (p / 0.45f).coerceIn(0f, 1f)
                    }
                    .animateContentSize(tween(220, easing = easeOut)),
                shape = RoundedCornerShape(ThemeTokens.RadiusXl),
                color = dockBg,
                border = BorderStroke(1.dp, dockBorder)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = ThemeTokens.SpacingMd + 2.dp, vertical = ThemeTokens.SpacingMd),
                    verticalArrangement = Arrangement.spacedBy(ThemeTokens.SpacingSm + 2.dp)
                ) {
                    // Compact architectural top hairline bar
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .graphicsLayer {
                                alpha = headerAlpha
                                translationY = (1f - headerAlpha) * rowLiftPx
                            },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "re:seek",
                            color = du.textMuted,
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontFamily = FontFamily.Monospace,
                                letterSpacing = 0.6.sp
                            ),
                            fontWeight = FontWeight.Medium
                        )
                        Spacer(Modifier.weight(1f))
                        AssistModeChip(
                            icon = AppIcons.Think,
                            label = tr("Думать", "Think"),
                            active = thinkingEnabled,
                            onClick = { thinkingEnabled = !thinkingEnabled }
                        )
                        AssistModeChip(
                            icon = AppIcons.Globe,
                            label = tr("Поиск", "Search"),
                            active = searchEnabled,
                            onClick = { searchEnabled = !searchEnabled }
                        )
                        if (activeSession != null) {
                            Text(
                                text = tr("В чат", "Open"),
                                color = du.textPrimary,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(ThemeTokens.RadiusSm))
                                    .clickable { onOpenFullApp(activeSession?.id, null) }
                                    .padding(horizontal = 7.dp, vertical = 4.dp)
                            )
                        }
                        IconButton(
                            onClick = ::dismissAnimated,
                            modifier = Modifier.size(26.dp)
                        ) {
                            Icon(
                                imageVector = AppIcons.Close,
                                contentDescription = tr("Закрыть", "Close"),
                                tint = du.textMuted,
                                modifier = Modifier.size(13.dp)
                            )
                        }
                    }

                    if (!isAuthenticated) {
                        AnimatedHairlineDivider(color = dividerColor, progress = dividerScaleX)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .graphicsLayer { alpha = inputAlpha },
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = tr("Войдите в DeepSeek в приложении", "Sign in to DeepSeek in the app"),
                                color = du.textBody,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = { onOpenFullApp(null, null) }) {
                                Text(tr("Войти", "Sign in"), color = du.textPrimary)
                            }
                        }
                    } else {
                        AnimatedVisibility(
                            visible = sentPrompt != null || errorText != null,
                            enter = fadeIn(tween(200, easing = easeOut)) + expandVertically(tween(240, easing = easeOut)),
                            exit = fadeOut(tween(130)) + shrinkVertically(tween(160))
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(ThemeTokens.SpacingSm)
                            ) {
                                AnimatedHairlineDivider(color = dividerColor, progress = dividerScaleX)
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(max = 260.dp)
                                        .nestedScroll(scrollFollowConnection)
                                        .verticalScroll(responseScroll),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    sentPrompt?.let { q ->
                                        Text(
                                            text = q,
                                            color = du.textMuted,
                                            style = MaterialTheme.typography.labelMedium,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    if (streaming && responseText.isEmpty()) {
                                        Text(
                                            text = if (thinkingText.isNotBlank()) {
                                                tr("Размышляю...", "Thinking...")
                                            } else {
                                                tr("Отвечаю...", "Responding...")
                                            },
                                            color = du.textMuted,
                                            style = MaterialTheme.typography.bodySmall
                                        )
                                    }
                                    if (responseText.isNotEmpty()) {
                                        MarkdownContent(text = responseText, isStreaming = streaming)
                                    }
                                    errorText?.let { err ->
                                        Text(
                                            text = err,
                                            color = du.accentDanger,
                                            style = MaterialTheme.typography.bodySmall
                                        )
                                    }
                                }
                            }
                        }
                    }

                    AnimatedHairlineDivider(color = dividerColor, progress = dividerScaleX)

                    if (attachedFileName != null || uploadingAttachment) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = AppIcons.Paperclip,
                                contentDescription = null,
                                tint = du.textMuted,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = if (uploadingAttachment) {
                                    tr("Загрузка: ${attachedFileName ?: "файл"}…", "Uploading: ${attachedFileName ?: "file"}…")
                                } else {
                                    attachedFileName.orEmpty()
                                },
                                color = du.textBody,
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            if (!uploadingAttachment) {
                                IconButton(
                                    onClick = {
                                        attachedFileId = null
                                        attachedFileName = null
                                    },
                                    modifier = Modifier.size(22.dp)
                                ) {
                                    Icon(
                                        imageVector = AppIcons.Close,
                                        contentDescription = tr("Убрать", "Remove"),
                                        tint = du.textMuted,
                                        modifier = Modifier.size(12.dp)
                                    )
                                }
                            }
                        }
                    }

                    // Input row
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .graphicsLayer {
                                alpha = inputAlpha
                                translationY = (1f - inputAlpha) * rowLiftPx
                            },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(ThemeTokens.SpacingSm)
                    ) {
                        IconButton(
                            onClick = { filePicker.launch(arrayOf("image/*", "*/*")) },
                            enabled = isAuthenticated && !streaming && !uploadingAttachment,
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                imageVector = AppIcons.Add,
                                contentDescription = tr("Прикрепить файл или фото", "Attach file or photo"),
                                tint = du.textMuted,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .padding(vertical = ThemeTokens.SpacingXs)
                        ) {
                            if (prompt.isEmpty()) {
                                Text(
                                    text = tr("Быстрый запрос...", "Quick prompt..."),
                                    color = du.textDim,
                                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 16.sp)
                                )
                            }
                            BasicTextField(
                                value = prompt,
                                onValueChange = { prompt = it },
                                textStyle = MaterialTheme.typography.bodyMedium.copy(
                                    color = du.textPrimary,
                                    fontSize = 16.sp
                                ),
                                cursorBrush = SolidColor(du.textPrimary),
                                maxLines = 4,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .focusRequester(focusRequester)
                            )
                        }

                        if (!streaming && prompt.isBlank() && attachedFileId == null) {
                            IconButton(
                                onClick = { onOpenFullApp(null, ReSeekWidgetActions.ACTION_TEMP_CHAT) },
                                modifier = Modifier.size(34.dp)
                            ) {
                                Icon(
                                    imageVector = AppIcons.Incognito,
                                    contentDescription = tr("Временный чат", "Temporary chat"),
                                    tint = du.textBody,
                                    modifier = Modifier.size(17.dp)
                                )
                            }
                            Surface(
                                shape = RoundedCornerShape(ThemeTokens.RadiusMd),
                                color = du.bgSurface,
                                border = BorderStroke(1.dp, du.borderDefault),
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(RoundedCornerShape(ThemeTokens.RadiusMd))
                                    .clickable {
                                        onOpenFullApp(null, ReSeekWidgetActions.ACTION_LIVE_VOICE)
                                    }
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = AppIcons.VoiceLive,
                                        contentDescription = tr("Голосовой режим", "Live voice"),
                                        tint = du.textPrimary,
                                        modifier = Modifier.size(ThemeTokens.IconSm)
                                    )
                                }
                            }
                        } else {
                            Surface(
                                shape = RoundedCornerShape(ThemeTokens.RadiusMd),
                                color = du.textPrimary,
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(RoundedCornerShape(ThemeTokens.RadiusMd))
                                    .clickable(enabled = isAuthenticated) {
                                        if (streaming) {
                                            streamJob?.cancel()
                                            streaming = false
                                        } else {
                                            sendQuickPrompt()
                                        }
                                    }
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = if (streaming) AppIcons.Stop else AppIcons.Send,
                                        contentDescription = if (streaming) tr("Стоп", "Stop") else tr("Отправить", "Send"),
                                        tint = dockBg,
                                        modifier = Modifier.size(15.dp)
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

private fun stageProgress(progress: Float, start: Float, end: Float): Float {
    val t = ((progress - start) / (end - start)).coerceIn(0f, 1f)
    return 1f - (1f - t) * (1f - t) * (1f - t)
}

@Composable
private fun AnimatedHairlineDivider(
    color: Color,
    progress: Float
) {
    HorizontalDivider(
        color = color.copy(alpha = color.alpha * progress),
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = progress.coerceIn(0f, 1f)
                transformOrigin = TransformOrigin(0.5f, 0.5f)
            }
    )
}

/**
 * Draws a monochrome perspective wireframe field rising from the bottom edge with dual
 * travelling wave crests, subtle node ticks on the active front, and a center-outward
 * ground hairline sweep before dissolving cleanly to transparent.
 */
@Composable
private fun DeformingMeshReveal(
    progress: Float,
    dockReveal: Float,
    lineColor: Color,
    modifier: Modifier = Modifier
) {
    val cols = 16
    val rows = 14
    val count = (rows + 1) * (cols + 1)
    val gridX = remember { FloatArray(count) }
    val gridY = remember { FloatArray(count) }
    val energy = remember { FloatArray(count) }
    val path = remember { Path() }

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas

        // Quick smooth rise, long graceful dissolve to zero.
        val fadeInEnv = (progress / 0.14f).coerceIn(0f, 1f)
        val fadeOutEnv = ((1f - progress) / 0.48f).coerceIn(0f, 1f)
        val globalAlpha = fadeInEnv * fadeOutEnv * fadeOutEnv * 0.46f
        if (globalAlpha <= 0.002f) return@Canvas

        val meshTop = h * 0.30f
        val meshHeight = h - meshTop
        val originX = w * 0.5f
        val originY = h * 0.985f
        val maxRadius = hypot(w * 0.68f, meshHeight * 1.18f)
        val waveRadius = progress * maxRadius
        val waveBand = maxRadius * 0.21f
        val echoRadius = (progress - 0.18f).coerceAtLeast(0f) * maxRadius
        val echoBand = waveBand * 0.85f
        val maxWarp = 28.dp.toPx() * (1f - progress * 0.42f)

        for (r in 0..rows) {
            val v = r.toFloat() / rows
            // Gentle perspective compression toward the upper horizon.
            val depthY = meshTop + v.pow(1.42f) * meshHeight
            val rowSpread = 0.72f + 0.28f * v
            for (c in 0..cols) {
                val u = (c.toFloat() / cols) - 0.5f
                val baseX = originX + u * w * 1.16f * rowSpread
                val dx = baseX - originX
                val dy = depthY - originY
                val dist = hypot(dx, dy).coerceAtLeast(1f)

                val d1 = dist - waveRadius
                val g1 = exp(-(d1 * d1) / (2f * waveBand * waveBand))
                val r1 = sin((d1 / (waveBand * 0.34f)).toDouble()).toFloat()

                val d2 = dist - echoRadius
                val g2 = if (progress > 0.18f) {
                    exp(-(d2 * d2) / (2f * echoBand * echoBand)) * 0.45f
                } else 0f

                val crest = (g1 + g2).coerceIn(0f, 1.2f)
                val push = (g1 * (0.72f + 0.28f * r1) + g2 * 0.55f) * maxWarp * (0.35f + 0.65f * v)
                val idx = r * (cols + 1) + c
                gridX[idx] = baseX + (dx / dist) * push
                gridY[idx] = depthY + (dy / dist) * push - crest * maxWarp * 0.42f
                energy[idx] = g1
            }
        }

        val baseStroke = 0.85.dp.toPx()
        val crestStroke = 1.2.dp.toPx()

        // Horizontal perspective contours
        for (r in 0..rows) {
            val v = r.toFloat() / rows
            var rowPeak = 0f
            path.reset()
            for (c in 0..cols) {
                val idx = r * (cols + 1) + c
                val x = gridX[idx]
                val y = gridY[idx]
                if (energy[idx] > rowPeak) rowPeak = energy[idx]
                if (c == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            val depthAlpha = (0.14f + 0.86f * v)
            val lineAlpha = (globalAlpha * depthAlpha * (0.58f + 0.68f * rowPeak)).coerceIn(0f, 0.55f)
            drawPath(
                path = path,
                color = lineColor.copy(alpha = lineAlpha),
                style = Stroke(width = baseStroke + (crestStroke - baseStroke) * rowPeak)
            )
        }

        // Radial vertical ribs converging subtly toward the top horizon
        for (c in 0..cols) {
            val u = (c.toFloat() / cols) - 0.5f
            val edgeFade = (1f - abs(u) * 1.45f).coerceIn(0.18f, 1f)
            var colPeak = 0f
            path.reset()
            for (r in 0..rows) {
                val idx = r * (cols + 1) + c
                if (energy[idx] > colPeak) colPeak = energy[idx]
                if (r == 0) path.moveTo(gridX[idx], gridY[idx]) else path.lineTo(gridX[idx], gridY[idx])
            }
            val lineAlpha = (globalAlpha * edgeFade * (0.50f + 0.65f * colPeak)).coerceIn(0f, 0.50f)
            drawPath(
                path = path,
                color = lineColor.copy(alpha = lineAlpha),
                style = Stroke(width = baseStroke)
            )
        }

        // Crisp hairline cross-ticks strictly along the passing primary wave crest
        val tickHalf = 2.4.dp.toPx()
        val tickStroke = 1.dp.toPx()
        for (r in 1 until rows) {
            for (c in 1 until cols) {
                val idx = r * (cols + 1) + c
                val e = energy[idx]
                if (e > 0.72f) {
                    val tickAlpha = (globalAlpha * ((e - 0.72f) / 0.28f) * 1.35f).coerceIn(0f, 0.55f)
                    val cx = gridX[idx]
                    val cy = gridY[idx]
                    drawLine(
                        color = lineColor.copy(alpha = tickAlpha),
                        start = Offset(cx - tickHalf, cy),
                        end = Offset(cx + tickHalf, cy),
                        strokeWidth = tickStroke,
                        cap = StrokeCap.Round
                    )
                    drawLine(
                        color = lineColor.copy(alpha = tickAlpha),
                        start = Offset(cx, cy - tickHalf),
                        end = Offset(cx, cy + tickHalf),
                        strokeWidth = tickStroke,
                        cap = StrokeCap.Round
                    )
                }
            }
        }

        // Subtle center-outward ground hairline aligned with the dock seat as it settles in.
        val sweep = (dockReveal / 0.72f).coerceIn(0f, 1f)
        val sweepFade = ((1f - progress) / 0.55f).coerceIn(0f, 1f) * sweep
        if (sweepFade > 0.01f) {
            val halfSpan = (w * 0.44f) * sweep
            val lineY = h - 2.dp.toPx()
            drawLine(
                color = lineColor.copy(alpha = 0.34f * sweepFade),
                start = Offset(originX - halfSpan, lineY),
                end = Offset(originX + halfSpan, lineY),
                strokeWidth = 1.25.dp.toPx(),
                cap = StrokeCap.Round
            )
        }
    }
}

@Composable
private fun AssistModeChip(
    icon: ImageVector,
    label: String,
    active: Boolean,
    onClick: () -> Unit
) {
    val du = MaterialTheme.deepUpgrade
    Surface(
        shape = RoundedCornerShape(ThemeTokens.RadiusSm + 1.dp),
        color = if (active) du.bgSurfaceSub else Color.Transparent,
        border = BorderStroke(
            1.dp,
            if (active) du.borderFocus else du.borderSubtle
        ),
        modifier = Modifier
            .clip(RoundedCornerShape(ThemeTokens.RadiusSm + 1.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(ThemeTokens.SpacingXs)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (active) du.textPrimary else du.textMuted,
                modifier = Modifier.size(12.dp)
            )
            Text(
                text = label,
                color = if (active) du.textPrimary else du.textMuted,
                style = MaterialTheme.typography.labelSmall
            )
        }
    }
}
