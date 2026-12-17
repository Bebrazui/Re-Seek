package com.example.deepseekclient.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Launch splash adapted from DeepUpgrade UI (stroke-draw logo + wordmark + slim progress track). */
@Composable
fun SplashOverlay(
    visible: Boolean,
    onFinished: () -> Unit
) {
    val du = MaterialTheme.deepUpgrade
    val drawProgress = remember { Animatable(0f) }
    val titleAlpha = remember { Animatable(0f) }
    val barAlpha = remember { Animatable(0f) }
    var dismissed by remember { mutableStateOf(false) }

    LaunchedEffect(visible) {
        if (!visible || dismissed) return@LaunchedEffect
        // Ждём завершения первичной компоновки, чтобы холодный старт не съел первые кадры анимации.
        withFrameNanos { }
        withFrameNanos { }
        val drawJob = launch {
            drawProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 720, easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f))
            )
        }
        val titleJob = launch {
            delay(320)
            titleAlpha.animateTo(1f, tween(durationMillis = 380, easing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)))
        }
        val barJob = launch {
            delay(460)
            barAlpha.animateTo(1f, tween(durationMillis = 340, easing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)))
        }
        drawJob.join()
        titleJob.join()
        barJob.join()
        delay(180)
        dismissed = true
        onFinished()
    }

    AnimatedVisibility(
        visible = visible && !dismissed,
        exit = fadeOut(tween(durationMillis = 300, easing = CubicBezierEasing(0.4f, 0f, 0.2f, 1f)))
    ) {
        val barTransition = rememberInfiniteTransition(label = "splashBar")
        val slideOffset by barTransition.animateFloat(
            initialValue = -0.38f,
            targetValue = 1.0f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1050, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "splashSlide"
        )

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(du.bgPage),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier.offset { IntOffset(0, (-6).dp.roundToPx()) },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(width = 74.dp, height = 86.dp)
                        .drawWithCache {
                            val sx = size.width / 19.83f
                            val sy = size.height / 23.23f
                            val fullPath = Path().apply {
                                moveTo(1.983f * sx, 1.983f * sy)
                                lineTo(1.983f * sx, 13.315f * sy)
                                cubicTo(
                                    1.983f * sx, 17.696f * sy,
                                    5.534f * sx, 21.247f * sy,
                                    9.915f * sx, 21.247f * sy
                                )
                                cubicTo(
                                    14.296f * sx, 21.247f * sy,
                                    17.847f * sx, 17.696f * sy,
                                    17.847f * sx, 13.315f * sy
                                )
                                lineTo(17.847f * sx, 6.516f * sy)
                                cubicTo(
                                    17.847f * sx, 4.012f * sy,
                                    15.818f * sx, 1.983f * sy,
                                    13.315f * sx, 1.983f * sy
                                )
                                cubicTo(
                                    10.811f * sx, 1.983f * sy,
                                    8.782f * sx, 4.012f * sy,
                                    8.782f * sx, 6.516f * sy
                                )
                                lineTo(8.782f * sx, 12.182f * sy)
                            }
                            val measure = PathMeasure().apply { setPath(fullPath, false) }
                            val totalLen = measure.length
                            val segment = Path()
                            val stroke = Stroke(
                                width = 3.966f * sx,
                                cap = StrokeCap.Round,
                                join = StrokeJoin.Round
                            )
                            onDrawBehind {
                                val progress = drawProgress.value
                                if (progress > 0f) {
                                    segment.reset()
                                    measure.getSegment(0f, totalLen * progress, segment, true)
                                    drawPath(
                                        path = segment,
                                        color = du.textPrimary,
                                        style = stroke
                                    )
                                }
                            }
                        }
                )

                Text(
                    text = "Re:seek",
                    color = du.textMuted,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    letterSpacing = 3.sp,
                    modifier = Modifier.graphicsLayer { alpha = titleAlpha.value }
                )

                Box(
                    modifier = Modifier
                        .graphicsLayer { alpha = barAlpha.value }
                        .width(132.dp)
                        .height(2.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(du.borderDefault)
                ) {
                    val trackWidthPx = 132.dp
                    Box(
                        modifier = Modifier
                            .graphicsLayer {
                                translationX = slideOffset * trackWidthPx.toPx()
                            }
                            .fillMaxHeight()
                            .fillMaxWidth(0.38f)
                            .clip(RoundedCornerShape(2.dp))
                            .background(du.textPrimary.copy(alpha = 0.8f))
                    )
                }
            }
        }
    }
}
