package com.example.deepseekclient.assist

import android.content.Intent
import android.graphics.Color as AndroidColor
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.sin

class AssistOverlayActivity : ComponentActivity() {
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
                        onOpenFullApp = { sessionId, widgetAction ->
                            openMainApp(sessionId, widgetAction)
                        },
                        onClose = { finishSilently() }
                    )
                }
            }
        }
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
    onOpenFullApp: (sessionId: String?, widgetAction: String?) -> Unit,
    onClose: () -> Unit
) {
    val du = MaterialTheme.deepUpgrade
    val context = androidx.compose.ui.platform.LocalContext.current
    val container = remember(context) { (context.applicationContext as DeepSeekApplication).container }
    val scope = rememberCoroutineScope()
    val focusRequester = remember { FocusRequester() }
    val responseScroll = rememberScrollState()

    var dockVisible by remember { mutableStateOf(false) }
    val meshProgress = remember { Animatable(0f) }

    var prompt by remember { mutableStateOf("") }
    var sentPrompt by remember { mutableStateOf<String?>(null) }
    var responseText by remember { mutableStateOf("") }
    var thinkingText by remember { mutableStateOf("") }
    var errorText by remember { mutableStateOf<String?>(null) }
    var streaming by remember { mutableStateOf(false) }
    var thinkingEnabled by remember { mutableStateOf(false) }
    var searchEnabled by remember { mutableStateOf(false) }
    var activeSession by remember { mutableStateOf<ChatSession?>(null) }
    var streamJob by remember { mutableStateOf<Job?>(null) }

    val isAuthenticated = remember {
        container.sessions.bearerToken()?.isNotBlank() == true
    }

    fun dismissAnimated() {
        streamJob?.cancel()
        scope.launch {
            dockVisible = false
            delay(160)
            onClose()
        }
    }

    fun sendQuickPrompt() {
        val text = prompt.trim()
        if (text.isEmpty() || streaming) return
        prompt = ""
        sentPrompt = text
        responseText = ""
        thinkingText = ""
        errorText = null
        streaming = true
        streamJob?.cancel()
        streamJob = scope.launch {
            try {
                val sess = activeSession ?: container.chatRepo.createSession().also { activeSession = it }
                container.chatRepo.sendReduced(
                    session = sess,
                    prompt = text,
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
            }
        }
    }

    BackHandler { dismissAnimated() }

    LaunchedEffect(Unit) {
        dockVisible = true
        meshProgress.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 820, easing = CubicBezierEasing(0.18f, 0.9f, 0.24f, 1f))
        )
    }

    LaunchedEffect(responseText) {
        if (responseText.isNotEmpty()) {
            responseScroll.scrollTo(responseScroll.maxValue)
        }
    }

    val easeOut = remember { CubicBezierEasing(0.16f, 1f, 0.3f, 1f) }
    val dockBg = Color(0xFF101113)
    val dockBorder = Color(0xFF2B2D31)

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

        // Signature Re:seek deforming wireframe mesh that ripples up on open and dissolves away.
        if (meshProgress.value in 0.001f..0.995f) {
            DeformingMeshReveal(
                progress = meshProgress.value,
                lineColor = Color(0xFFE5E7EB),
                modifier = Modifier.fillMaxSize()
            )
        }

        AnimatedVisibility(
            visible = dockVisible,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 14.dp, vertical = 14.dp),
            enter = slideInVertically(tween(240, easing = easeOut)) { it / 3 } +
                fadeIn(tween(200, easing = easeOut)),
            exit = slideOutVertically(tween(150, easing = easeOut)) { it / 4 } +
                fadeOut(tween(130, easing = easeOut))
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 560.dp)
                    .animateContentSize(tween(220, easing = easeOut)),
                shape = RoundedCornerShape(20.dp),
                color = dockBg,
                border = BorderStroke(1.dp, dockBorder)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 11.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // Compact architectural top hairline bar
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "re:seek",
                            color = Color(0xFF9A9FA6),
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
                                color = Color(0xFFF1F2F4),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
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
                                tint = Color(0xFF8B9097),
                                modifier = Modifier.size(13.dp)
                            )
                        }
                    }

                    if (!isAuthenticated) {
                        HorizontalDivider(color = Color(0xFF222428))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = tr("Войдите в DeepSeek в приложении", "Sign in to DeepSeek in the app"),
                                color = Color(0xFFD0D3D8),
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = { onOpenFullApp(null, null) }) {
                                Text(tr("Войти", "Sign in"), color = Color(0xFFF3F4F6))
                            }
                        }
                    } else {
                        AnimatedVisibility(
                            visible = sentPrompt != null || errorText != null,
                            enter = fadeIn(tween(180)) + expandVertically(tween(200, easing = easeOut)),
                            exit = fadeOut(tween(120)) + shrinkVertically(tween(140))
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                HorizontalDivider(color = Color(0xFF222428))
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(max = 260.dp)
                                        .verticalScroll(responseScroll),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    sentPrompt?.let { q ->
                                        Text(
                                            text = q,
                                            color = Color(0xFF8B9097),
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
                                            color = Color(0xFF9A9FA6),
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

                    HorizontalDivider(color = Color(0xFF222428))

                    // Input row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .padding(vertical = 4.dp)
                        ) {
                            if (prompt.isEmpty()) {
                                Text(
                                    text = tr("Быстрый запрос...", "Quick prompt..."),
                                    color = Color(0xFF7B8088),
                                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 16.sp)
                                )
                            }
                            BasicTextField(
                                value = prompt,
                                onValueChange = { prompt = it },
                                textStyle = MaterialTheme.typography.bodyMedium.copy(
                                    color = Color(0xFFF3F4F6),
                                    fontSize = 16.sp
                                ),
                                cursorBrush = SolidColor(Color(0xFFF3F4F6)),
                                maxLines = 4,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .focusRequester(focusRequester)
                            )
                        }

                        if (!streaming && prompt.isBlank()) {
                            IconButton(
                                onClick = { onOpenFullApp(null, ReSeekWidgetActions.ACTION_TEMP_CHAT) },
                                modifier = Modifier.size(34.dp)
                            ) {
                                Icon(
                                    imageVector = AppIcons.Incognito,
                                    contentDescription = tr("Временный чат", "Temporary chat"),
                                    tint = Color(0xFFB7BCC3),
                                    modifier = Modifier.size(17.dp)
                                )
                            }
                            Surface(
                                shape = RoundedCornerShape(11.dp),
                                color = Color(0xFF1D1F23),
                                border = BorderStroke(1.dp, Color(0xFF2F3238)),
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(RoundedCornerShape(11.dp))
                                    .clickable {
                                        onOpenFullApp(null, ReSeekWidgetActions.ACTION_LIVE_VOICE)
                                    }
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = AppIcons.VoiceLive,
                                        contentDescription = tr("Голосовой режим", "Live voice"),
                                        tint = Color(0xFFF1F2F4),
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        } else {
                            Surface(
                                shape = RoundedCornerShape(11.dp),
                                color = Color(0xFFF1F2F4),
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(RoundedCornerShape(11.dp))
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

/**
 * Draws a monochrome tactical wireframe grid rising from the bottom edge with a radial
 * wave deformation that sweeps upward and fades out completely.
 */
@Composable
private fun DeformingMeshReveal(
    progress: Float,
    lineColor: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas

        // Envelope: quick fade-in, smooth dissolve to 0 by progress = 1f.
        val fadeInEnv = (progress / 0.16f).coerceIn(0f, 1f)
        val fadeOutEnv = ((1f - progress) / 0.45f).coerceIn(0f, 1f)
        val globalAlpha = fadeInEnv * fadeOutEnv * 0.36f
        if (globalAlpha <= 0.003f) return@Canvas

        val cols = 12
        val rows = 14
        val meshTop = h * 0.36f
        val meshHeight = h - meshTop
        val originX = w * 0.5f
        val originY = h * 0.96f
        val maxRadius = hypot(w * 0.65f, meshHeight * 1.15f)
        val waveRadius = progress * maxRadius
        val waveBand = maxRadius * 0.24f
        val maxWarp = 26.dp.toPx() * (1f - progress * 0.45f)

        fun displaced(col: Int, row: Int): Offset {
            val baseX = (col.toFloat() / cols) * w
            val baseY = meshTop + (row.toFloat() / rows) * meshHeight
            val dx = baseX - originX
            val dy = baseY - originY
            val dist = hypot(dx, dy).coerceAtLeast(1f)
            val delta = dist - waveRadius
            val gaussian = exp(-(delta * delta) / (2f * waveBand * waveBand))
            val ripple = sin((delta / (waveBand * 0.35f)).toDouble()).toFloat()
            val push = gaussian * (0.75f + 0.25f * ripple) * maxWarp
            return Offset(
                x = baseX + (dx / dist) * push,
                y = baseY + (dy / dist) * push - gaussian * maxWarp * 0.35f
            )
        }

        val strokeWidth = 1.dp.toPx()
        val path = Path()

        // Horizontal deformed grid lines
        for (r in 0..rows) {
            val rowFrac = r.toFloat() / rows
            val rowAlpha = globalAlpha * (0.25f + 0.75f * rowFrac)
            path.reset()
            for (c in 0..cols) {
                val p = displaced(c, r)
                if (c == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y)
            }
            drawPath(path, color = lineColor.copy(alpha = rowAlpha), style = Stroke(width = strokeWidth))
        }

        // Vertical deformed grid lines
        for (c in 0..cols) {
            val edgeDist = 1f - kotlin.math.abs((c.toFloat() / cols) - 0.5f) * 1.4f
            val colAlpha = globalAlpha * edgeDist.coerceIn(0.2f, 1f)
            path.reset()
            for (r in 0..rows) {
                val p = displaced(c, r)
                if (r == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y)
            }
            drawPath(path, color = lineColor.copy(alpha = colAlpha), style = Stroke(width = strokeWidth))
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
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = if (active) Color(0xFF232529) else Color.Transparent,
        border = BorderStroke(
            1.dp,
            if (active) Color(0xFF3E4148) else Color(0xFF232529)
        ),
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (active) Color(0xFFF1F2F4) else Color(0xFF8B9097),
                modifier = Modifier.size(12.dp)
            )
            Text(
                text = label,
                color = if (active) Color(0xFFF1F2F4) else Color(0xFFA0A5AC),
                style = MaterialTheme.typography.labelSmall
            )
        }
    }
}
