package com.example.deepseekclient.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/** Launch splash with stroke-draw logo animation only. */
@Composable
fun SplashOverlay(
    visible: Boolean,
    onFinished: () -> Unit
) {
    val du = MaterialTheme.deepUpgrade
    val drawProgress = remember { Animatable(0f) }
    var dismissed by remember { mutableStateOf(false) }

    LaunchedEffect(visible) {
        if (!visible || dismissed) return@LaunchedEffect
        // Ждём завершения первичной компоновки, чтобы холодный старт не съел первые кадры анимации.
        withFrameNanos { }
        withFrameNanos { }
        drawProgress.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 720, easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f))
        )
        delay(180)
        dismissed = true
        onFinished()
    }

    AnimatedVisibility(
        visible = visible && !dismissed,
        exit = fadeOut(tween(durationMillis = 300, easing = CubicBezierEasing(0.4f, 0f, 0.2f, 1f)))
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(du.bgPage),
            contentAlignment = Alignment.Center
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
        }
    }
}
