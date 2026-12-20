package com.example.deepseekclient.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Coordinates of the resting Re:seek logo on EmptyChatStage so SplashOverlay can fly into it. */
@Stable
class SplashLogoAnchor {
    var targetCenter by mutableStateOf<Offset?>(null)
    var targetWidthPx by mutableFloatStateOf(0f)
    var targetHeightPx by mutableFloatStateOf(0f)
    var splashHoldingLogo by mutableStateOf(true)
}

val LocalSplashLogoAnchor = compositionLocalOf<SplashLogoAnchor?> { null }

/** Shared Re:seek stroke mark used in both launch splash and empty chat screen. */
@Composable
fun ReSeekLogoMark(
    progress: Float = 1f,
    width: Dp = 74.dp,
    height: Dp = 86.dp,
    modifier: Modifier = Modifier
) {
    val du = MaterialTheme.deepUpgrade
    Box(
        modifier = modifier
            .size(width = width, height = height)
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
                    val clamped = progress.coerceIn(0f, 1f)
                    if (clamped > 0f) {
                        if (clamped >= 1f) {
                            drawPath(path = fullPath, color = du.textPrimary, style = stroke)
                        } else {
                            segment.reset()
                            measure.getSegment(0f, totalLen * clamped, segment, true)
                            drawPath(path = segment, color = du.textPrimary, style = stroke)
                        }
                    }
                }
            }
    )
}

/** Launch splash: draws the mark at center, then flies it cleanly onto EmptyChatStage's logo anchor. */
@Composable
fun SplashOverlay(
    visible: Boolean,
    onFinished: () -> Unit
) {
    val du = MaterialTheme.deepUpgrade
    val anchor = LocalSplashLogoAnchor.current
    val drawProgress = remember { Animatable(0f) }
    val bgAlpha = remember { Animatable(1f) }
    val flyProgress = remember { Animatable(0f) }
    var dismissed by remember { mutableStateOf(false) }

    LaunchedEffect(visible) {
        if (!visible || dismissed) return@LaunchedEffect
        anchor?.splashHoldingLogo = true
        // Wait for initial composition so cold start doesn't drop the opening frames.
        withFrameNanos { }
        withFrameNanos { }
        drawProgress.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 720, easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f))
        )
        delay(90)
        // Give EmptyChatStage one frame to report its final laid-out coordinates if it just mounted.
        withFrameNanos { }
        val hasTarget = anchor?.targetCenter != null &&
            (anchor.targetWidthPx > 0f) &&
            (anchor.targetHeightPx > 0f)
        if (hasTarget) {
            val flyEase = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
            val flyJob = launch {
                flyProgress.animateTo(1f, tween(durationMillis = 460, easing = flyEase))
            }
            val bgJob = launch {
                bgAlpha.animateTo(0f, tween(durationMillis = 360, easing = flyEase))
            }
            flyJob.join()
            bgJob.join()
            anchor?.splashHoldingLogo = false
            dismissed = true
            onFinished()
        } else {
            delay(100)
            anchor?.splashHoldingLogo = false
            dismissed = true
            onFinished()
        }
    }

    AnimatedVisibility(
        visible = visible && !dismissed,
        exit = fadeOut(tween(durationMillis = 260, easing = CubicBezierEasing(0.4f, 0f, 0.2f, 1f)))
    ) {
        val density = LocalDensity.current
        val startW = 74.dp
        val startH = 86.dp
        val startWPx = with(density) { startW.toPx() }
        val startHPx = with(density) { startH.toPx() }

        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val screenCenterX = constraints.maxWidth / 2f
            val screenCenterY = constraints.maxHeight / 2f
            val t = flyProgress.value
            val targetCenter = anchor?.targetCenter
            val endX = targetCenter?.x ?: screenCenterX
            val endY = targetCenter?.y ?: screenCenterY
            val endScaleX = if (targetCenter != null && anchor.targetWidthPx > 0f) {
                anchor.targetWidthPx / startWPx
            } else {
                1f
            }
            val endScaleY = if (targetCenter != null && anchor.targetHeightPx > 0f) {
                anchor.targetHeightPx / startHPx
            } else {
                1f
            }
            val cx = lerp(screenCenterX, endX, t)
            val cy = lerp(screenCenterY, endY, t)
            val sx = lerp(1f, endScaleX, t)
            val sy = lerp(1f, endScaleY, t)

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = bgAlpha.value }
                    .background(du.bgPage)
            )

            ReSeekLogoMark(
                progress = drawProgress.value,
                width = startW,
                height = startH,
                modifier = Modifier.graphicsLayer {
                    translationX = cx - startWPx / 2f
                    translationY = cy - startHPx / 2f
                    scaleX = sx
                    scaleY = sy
                }
            )
        }
    }
}
