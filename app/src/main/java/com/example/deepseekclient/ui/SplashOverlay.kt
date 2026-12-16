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
import androidx.compose.foundation.Canvas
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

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
        val drawJob = launch {
            delay(80)
            drawProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 780, easing = CubicBezierEasing(0.65f, 0f, 0.35f, 1f))
            )
        }
        val titleJob = launch {
            delay(420)
            titleAlpha.animateTo(1f, tween(durationMillis = 450))
        }
        val barJob = launch {
            delay(600)
            barAlpha.animateTo(1f, tween(durationMillis = 400))
        }
        drawJob.join()
        titleJob.join()
        barJob.join()
        delay(220)
        dismissed = true
        onFinished()
    }

    AnimatedVisibility(
        visible = visible && !dismissed,
        exit = fadeOut(tween(durationMillis = 360, easing = CubicBezierEasing(0.4f, 0f, 0.2f, 1f)))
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
                Canvas(modifier = Modifier.size(width = 74.dp, height = 86.dp)) {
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
                    val measure = PathMeasure()
                    measure.setPath(fullPath, false)
                    val segment = Path()
                    measure.getSegment(0f, measure.length * drawProgress.value, segment, true)
                    drawPath(
                        path = segment,
                        color = du.textPrimary,
                        style = Stroke(
                            width = 3.966f * sx,
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round
                        )
                    )
                }

                Text(
                    text = "DeepUpgrade",
                    color = du.textMuted,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    letterSpacing = 3.sp,
                    modifier = Modifier.alpha(titleAlpha.value)
                )

                Box(
                    modifier = Modifier
                        .alpha(barAlpha.value)
                        .width(132.dp)
                        .height(2.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(du.borderDefault)
                ) {
                    val trackPx = 132.dp
                    Box(
                        modifier = Modifier
                            .offset { IntOffset((slideOffset * trackPx.toPx()).roundToInt(), 0) }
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
