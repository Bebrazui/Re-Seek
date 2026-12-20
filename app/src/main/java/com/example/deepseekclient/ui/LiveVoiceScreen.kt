package com.example.deepseekclient.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

enum class LiveVoicePhase {
    LISTENING,
    PROCESSING,
    SPEAKING,
    MUTED,
    ERROR
}

@Immutable
data class LiveVoiceUiState(
    val active: Boolean = false,
    val phase: LiveVoicePhase = LiveVoicePhase.LISTENING,
    val muted: Boolean = false,
    val micLevel: Float = 0f,
    val speakerLevel: Float = 0f,
    val userTranscript: String = "",
    val assistantSubtitle: String = "",
    val errorText: String? = null,
    val timingSummary: String = ""
)

@Composable
fun LiveVoiceScreen(
    state: LiveVoiceUiState,
    onToggleMute: () -> Unit,
    onSendNow: () -> Unit,
    onInterrupt: () -> Unit,
    onRetryListening: () -> Unit,
    onClose: () -> Unit
) {
    val du = MaterialTheme.deepUpgrade
    val easeOut = remember { CubicBezierEasing(0.16f, 1f, 0.3f, 1f) }
    var showCaptions by remember { mutableStateOf(true) }
    var callSeconds by remember(state.active) { mutableIntStateOf(0) }

    LaunchedEffect(state.active) {
        if (!state.active) return@LaunchedEffect
        callSeconds = 0
        while (true) {
            delay(1000L)
            callSeconds++
        }
    }

    val rawLevel = when (state.phase) {
        LiveVoicePhase.SPEAKING -> state.speakerLevel
        LiveVoicePhase.LISTENING -> state.micLevel
        else -> 0f
    }.coerceIn(0f, 1f)
    val smoothLevel by animateFloatAsState(
        targetValue = rawLevel,
        animationSpec = tween(durationMillis = 80, easing = easeOut),
        label = "callAudioLevel"
    )

    val phaseText = when (state.phase) {
        LiveVoicePhase.LISTENING -> if (state.userTranscript.isNotBlank()) tr("Слушает", "Listening") else tr("На связи", "Connected")
        LiveVoicePhase.PROCESSING -> tr("Думает", "Thinking")
        LiveVoicePhase.SPEAKING -> tr("Говорит", "Speaking")
        LiveVoicePhase.MUTED -> tr("Микрофон выключен", "Microphone muted")
        LiveVoicePhase.ERROR -> tr("Сбой связи", "Connection issue")
    }

    val minutes = callSeconds / 60
    val seconds = callSeconds % 60
    val timerText = "%02d:%02d".format(minutes, seconds)

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = du.bgPage
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 22.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Minimal call header: live call timer + captions toggle.
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = timerText,
                    color = du.textMuted,
                    style = MaterialTheme.typography.labelLarge,
                    fontFamily = FontFamily.Monospace
                )
                Surface(
                    shape = CircleShape,
                    color = if (showCaptions) du.bgSurfaceSub else Color.Transparent,
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .clickable { showCaptions = !showCaptions }
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = AppIcons.Captions,
                            contentDescription = if (showCaptions) {
                                tr("Скрыть субтитры", "Hide captions")
                            } else {
                                tr("Показать субтитры", "Show captions")
                            },
                            tint = if (showCaptions) du.textPrimary else du.textMuted,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            Spacer(Modifier.weight(0.55f))

            // Caller centerpiece with audio-reactive concentric rings (strictly driven by live audio level).
            CallAvatarStage(
                level = smoothLevel,
                speaking = state.phase == LiveVoicePhase.SPEAKING,
                muted = state.phase == LiveVoicePhase.MUTED || state.phase == LiveVoicePhase.ERROR
            )

            Spacer(Modifier.height(22.dp))

            Text(
                text = "DeepSeek",
                color = du.textPrimary,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold
            )

            Spacer(Modifier.height(6.dp))

            AnimatedContent(
                targetState = phaseText,
                transitionSpec = {
                    fadeIn(tween(180, easing = easeOut)) togetherWith
                        fadeOut(tween(120, easing = easeOut))
                },
                label = "callPhaseText"
            ) { label ->
                Text(
                    text = label,
                    color = if (state.phase == LiveVoicePhase.ERROR) du.accentDanger else du.textMuted,
                    style = MaterialTheme.typography.bodyMedium
                )
            }

            AnimatedVisibility(
                visible = state.timingSummary.isNotBlank(),
                enter = fadeIn(tween(160, easing = easeOut)) + expandVertically(tween(180, easing = easeOut)),
                exit = fadeOut(tween(120, easing = easeOut)) + shrinkVertically(tween(140, easing = easeOut))
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = state.timingSummary,
                        color = du.textDim,
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        textAlign = TextAlign.Center
                    )
                }
            }

            Spacer(Modifier.height(20.dp))

            // Captions / error stage (borderless, calm typography).
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                AnimatedVisibility(
                    visible = !state.errorText.isNullOrBlank(),
                    enter = fadeIn(tween(180, easing = easeOut)) + expandVertically(tween(200, easing = easeOut)),
                    exit = fadeOut(tween(120, easing = easeOut)) + shrinkVertically(tween(140, easing = easeOut))
                ) {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 12.dp),
                        shape = RoundedCornerShape(ThemeTokens.RadiusLg),
                        color = du.bgSurface
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = state.errorText.orEmpty(),
                                color = du.accentDanger,
                                style = MaterialTheme.typography.bodySmall,
                                textAlign = TextAlign.Center
                            )
                            Text(
                                text = tr("Повторить", "Retry"),
                                color = du.textPrimary,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(ThemeTokens.RadiusMd))
                                    .clickable(onClick = onRetryListening)
                                    .padding(horizontal = 12.dp, vertical = 4.dp)
                            )
                        }
                    }
                }

                if (showCaptions) {
                    AnimatedVisibility(
                        visible = state.userTranscript.isNotBlank(),
                        enter = fadeIn(tween(180, easing = easeOut)) + expandVertically(tween(200, easing = easeOut)),
                        exit = fadeOut(tween(120, easing = easeOut)) + shrinkVertically(tween(140, easing = easeOut))
                    ) {
                        Text(
                            text = state.userTranscript,
                            color = du.textMuted,
                            style = MaterialTheme.typography.bodyMedium,
                            textAlign = TextAlign.Center,
                            maxLines = 4,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }

                    AnimatedContent(
                        targetState = state.assistantSubtitle,
                        transitionSpec = {
                            (fadeIn(tween(180, easing = easeOut)) togetherWith
                                fadeOut(tween(120, easing = easeOut)))
                                .using(SizeTransform(clip = false))
                        },
                        label = "callAssistantCaption"
                    ) { subtitle ->
                        if (subtitle.isNotBlank()) {
                            Text(
                                text = subtitle,
                                color = du.textPrimary,
                                style = MaterialTheme.typography.bodyLarge,
                                textAlign = TextAlign.Center,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 8.dp, vertical = 8.dp)
                            )
                        } else if (state.userTranscript.isBlank() && state.errorText.isNullOrBlank()) {
                            Text(
                                text = tr(
                                    "Говорите и сделайте короткую паузу",
                                    "Speak and pause briefly"
                                ),
                                color = du.textDim,
                                style = MaterialTheme.typography.bodySmall,
                                textAlign = TextAlign.Center,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 8.dp)
                            )
                        }
                    }
                }
            }

            // Bottom call dock: Mute | (Interrupt / Send) | Hang up
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp, bottom = 22.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.Top
            ) {
                CallDockButton(
                    icon = if (state.muted) AppIcons.MicOff else AppIcons.Mic,
                    label = if (state.muted) tr("Микрофон выкл.", "Muted") else tr("Микрофон", "Mute"),
                    containerColor = if (state.muted) du.textPrimary else du.bgSurface,
                    contentColor = if (state.muted) du.bgPage else du.textPrimary,
                    onClick = onToggleMute
                )

                when {
                    state.phase == LiveVoicePhase.SPEAKING || state.phase == LiveVoicePhase.PROCESSING -> {
                        CallDockButton(
                            icon = AppIcons.Stop,
                            label = tr("Перебить", "Interrupt"),
                            containerColor = du.bgSurfaceSub,
                            contentColor = du.textPrimary,
                            onClick = onInterrupt
                        )
                    }
                    state.phase == LiveVoicePhase.LISTENING && state.userTranscript.isNotBlank() -> {
                        CallDockButton(
                            icon = AppIcons.Send,
                            label = tr("Отправить", "Send"),
                            containerColor = du.textPrimary,
                            contentColor = du.bgPage,
                            onClick = onSendNow
                        )
                    }
                }

                CallDockButton(
                    icon = AppIcons.PhoneOff,
                    label = tr("Завершить", "End"),
                    containerColor = du.accentDanger,
                    contentColor = Color.White,
                    onClick = onClose
                )
            }
        }
    }
}

@Composable
private fun CallAvatarStage(
    level: Float,
    speaking: Boolean,
    muted: Boolean
) {
    val du = MaterialTheme.deepUpgrade
    val activeLevel = if (muted) 0f else level.coerceIn(0f, 1f)
    val ringColor = if (speaking) du.textPrimary else du.textMuted

    Box(
        modifier = Modifier.size(196.dp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val baseRadius = 60.dp.toPx()

            // Subtle static boundary ring
            drawCircle(
                color = du.borderSubtle,
                radius = baseRadius + 10.dp.toPx(),
                center = center,
                style = Stroke(width = 1.dp.toPx())
            )

            // Real audio-level reactive concentric rings (hidden when silent/muted)
            if (activeLevel > 0.02f) {
                drawCircle(
                    color = ringColor.copy(alpha = (0.14f + activeLevel * 0.28f).coerceAtMost(0.42f)),
                    radius = baseRadius + (10f + activeLevel * 22f).dp.toPx(),
                    center = center,
                    style = Stroke(width = 1.5.dp.toPx())
                )
                drawCircle(
                    color = ringColor.copy(alpha = (0.06f + activeLevel * 0.16f).coerceAtMost(0.22f)),
                    radius = baseRadius + (20f + activeLevel * 38f).dp.toPx(),
                    center = center,
                    style = Stroke(width = 1.dp.toPx())
                )
            }
        }

        Surface(
            shape = CircleShape,
            color = if (speaking) du.bgSurfaceSub else du.bgSurface,
            modifier = Modifier.size(116.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = AppIcons.VoiceLive,
                    contentDescription = null,
                    tint = if (muted) du.textDim else du.textPrimary,
                    modifier = Modifier.size(44.dp)
                )
            }
        }
    }
}

@Composable
private fun CallDockButton(
    icon: ImageVector,
    label: String,
    containerColor: Color,
    contentColor: Color,
    onClick: () -> Unit
) {
    val du = MaterialTheme.deepUpgrade
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Surface(
            shape = CircleShape,
            color = containerColor,
            modifier = Modifier
                .size(62.dp)
                .clip(CircleShape)
                .clickable(onClick = onClick)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = contentColor,
                    modifier = Modifier.size(24.dp)
                )
            }
        }
        Text(
            text = label,
            color = du.textMuted,
            style = MaterialTheme.typography.labelMedium,
            textAlign = TextAlign.Center
        )
    }
}
