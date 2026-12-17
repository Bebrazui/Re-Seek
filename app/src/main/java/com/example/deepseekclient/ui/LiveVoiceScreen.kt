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
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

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
    val rawLevel = when (state.phase) {
        LiveVoicePhase.SPEAKING -> state.speakerLevel
        LiveVoicePhase.LISTENING -> state.micLevel
        else -> 0f
    }.coerceIn(0f, 1f)
    val smoothLevel by animateFloatAsState(
        targetValue = rawLevel,
        animationSpec = tween(durationMillis = 70, easing = easeOut),
        label = "voiceLevel"
    )

    val phaseText = when (state.phase) {
        LiveVoicePhase.LISTENING -> if (state.userTranscript.isNotBlank()) tr("Слушаю…", "Listening…") else tr("Говорите…", "Speak…")
        LiveVoicePhase.PROCESSING -> tr("Обработка…", "Thinking…")
        LiveVoicePhase.SPEAKING -> tr("Отвечает…", "Speaking…")
        LiveVoicePhase.MUTED -> tr("Микрофон выключен", "Mic muted")
        LiveVoicePhase.ERROR -> tr("Ошибка голоса", "Voice error")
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
                .padding(horizontal = 20.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = tr("Голосовой режим", "Live Voice"),
                    color = du.textPrimary,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                IconButton(onClick = onClose, modifier = Modifier.size(36.dp)) {
                    Icon(
                        imageVector = AppIcons.Close,
                        contentDescription = tr("Закрыть", "Close"),
                        tint = du.textMuted,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            Spacer(Modifier.height(18.dp))

            AnimatedContent(
                targetState = phaseText,
                transitionSpec = {
                    fadeIn(tween(180, easing = easeOut)) togetherWith
                        fadeOut(tween(120, easing = easeOut))
                },
                label = "voicePhaseText"
            ) { label ->
                Text(
                    text = label,
                    color = if (state.phase == LiveVoicePhase.ERROR) du.accentDanger else du.textMuted,
                    style = MaterialTheme.typography.labelLarge
                )
            }

            AnimatedVisibility(
                visible = state.timingSummary.isNotBlank(),
                enter = fadeIn(tween(180, easing = easeOut)) + expandVertically(tween(200, easing = easeOut)),
                exit = fadeOut(tween(120, easing = easeOut)) + shrinkVertically(tween(140, easing = easeOut))
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = state.timingSummary,
                        color = du.textDim,
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                        textAlign = TextAlign.Center
                    )
                }
            }

            Spacer(Modifier.height(26.dp))

            VoiceLevelBars(
                level = smoothLevel,
                speaking = state.phase == LiveVoicePhase.SPEAKING,
                muted = state.phase == LiveVoicePhase.MUTED || state.phase == LiveVoicePhase.ERROR,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(92.dp)
            )

            Spacer(Modifier.height(24.dp))

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                AnimatedVisibility(
                    visible = !state.errorText.isNullOrBlank(),
                    enter = fadeIn(tween(200, easing = easeOut)) + expandVertically(tween(220, easing = easeOut)),
                    exit = fadeOut(tween(140, easing = easeOut)) + shrinkVertically(tween(160, easing = easeOut))
                ) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(ThemeTokens.RadiusLg),
                        color = du.bgSurface,
                        border = BorderStroke(1.dp, du.accentDanger)
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = state.errorText.orEmpty(),
                                color = du.accentDanger,
                                style = MaterialTheme.typography.bodySmall
                            )
                            Text(
                                text = tr("Повторить", "Retry"),
                                color = du.textPrimary,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.clickable(onClick = onRetryListening)
                            )
                        }
                    }
                }

                AnimatedVisibility(
                    visible = state.userTranscript.isNotBlank(),
                    enter = fadeIn(tween(200, easing = easeOut)) + expandVertically(tween(220, easing = easeOut)),
                    exit = fadeOut(tween(140, easing = easeOut)) + shrinkVertically(tween(160, easing = easeOut))
                ) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(ThemeTokens.RadiusLg),
                        color = du.bgSurface,
                        border = BorderStroke(1.dp, du.borderSubtle)
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Text(
                                text = tr("Вы", "You"),
                                color = du.textDim,
                                style = MaterialTheme.typography.labelSmall
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = state.userTranscript,
                                color = du.textPrimary,
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                }

                AnimatedContent(
                    targetState = state.assistantSubtitle.isNotBlank(),
                    transitionSpec = {
                        (fadeIn(tween(200, easing = easeOut)) togetherWith
                            fadeOut(tween(140, easing = easeOut)))
                            .using(SizeTransform(clip = false))
                    },
                    label = "voiceAssistantBlock"
                ) { hasSubtitle ->
                    if (hasSubtitle) {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(ThemeTokens.RadiusLg),
                            color = du.bgCode,
                            border = BorderStroke(1.dp, du.borderSubtle)
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Text(
                                    text = tr("Ответ", "Reply"),
                                    color = du.textDim,
                                    style = MaterialTheme.typography.labelSmall
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = state.assistantSubtitle,
                                    color = du.textBody,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                        }
                    } else if (state.userTranscript.isBlank() && state.errorText.isNullOrBlank()) {
                        Text(
                            text = tr(
                                "Скажите фразу и сделайте короткую паузу — ответ озвучится автоматически.",
                                "Speak and pause briefly — the reply will play automatically."
                            ),
                            color = du.textDim,
                            style = MaterialTheme.typography.bodySmall,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 20.dp)
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 14.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                LiveControlButton(
                    icon = if (state.muted) AppIcons.MicOff else AppIcons.Mic,
                    label = if (state.muted) tr("Включить", "Unmute") else tr("Тише", "Mute"),
                    emphasized = state.muted,
                    onClick = onToggleMute
                )

                when {
                    state.phase == LiveVoicePhase.SPEAKING || state.phase == LiveVoicePhase.PROCESSING -> {
                        LiveControlButton(
                            icon = AppIcons.Stop,
                            label = tr("Перебить", "Interrupt"),
                            emphasized = true,
                            onClick = onInterrupt
                        )
                    }
                    state.phase == LiveVoicePhase.LISTENING && state.userTranscript.isNotBlank() -> {
                        LiveControlButton(
                            icon = AppIcons.Send,
                            label = tr("Отправить", "Send"),
                            emphasized = true,
                            onClick = onSendNow
                        )
                    }
                }

                LiveControlButton(
                    icon = AppIcons.Close,
                    label = tr("Выйти", "Exit"),
                    emphasized = false,
                    onClick = onClose
                )
            }
        }
    }
}

@Composable
private fun VoiceLevelBars(
    level: Float,
    speaking: Boolean,
    muted: Boolean,
    modifier: Modifier = Modifier
) {
    val du = MaterialTheme.deepUpgrade
    val barColor = when {
        muted -> du.borderDefault
        speaking -> du.textPrimary
        else -> du.textBody
    }
    val weights = listOf(0.32f, 0.56f, 0.80f, 1.0f, 0.80f, 0.56f, 0.32f)

    Canvas(modifier = modifier) {
        val barWidth = 8.dp.toPx()
        val gap = 10.dp.toPx()
        val totalWidth = weights.size * barWidth + (weights.size - 1) * gap
        val startX = (size.width - totalWidth) / 2f
        val minHeight = 8.dp.toPx()
        val maxHeight = size.height * 0.88f

        weights.forEachIndexed { idx, w ->
            val h = if (muted) {
                minHeight
            } else {
                (minHeight + (maxHeight - minHeight) * level * w).coerceIn(minHeight, maxHeight)
            }
            val left = startX + idx * (barWidth + gap)
            val top = (size.height - h) / 2f
            drawRoundRect(
                color = barColor,
                topLeft = Offset(left, top),
                size = Size(barWidth, h),
                cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
            )
        }
    }
}

@Composable
private fun LiveControlButton(
    icon: ImageVector,
    label: String,
    emphasized: Boolean,
    onClick: () -> Unit
) {
    val du = MaterialTheme.deepUpgrade
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Surface(
            shape = CircleShape,
            color = if (emphasized) du.textPrimary else du.bgSurface,
            border = if (emphasized) null else BorderStroke(1.dp, du.borderDefault),
            modifier = Modifier
                .size(54.dp)
                .clip(CircleShape)
                .clickable(onClick = onClick)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = if (emphasized) du.bgPage else du.textPrimary,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
        Text(
            text = label,
            color = du.textMuted,
            style = MaterialTheme.typography.labelSmall
        )
    }
}
