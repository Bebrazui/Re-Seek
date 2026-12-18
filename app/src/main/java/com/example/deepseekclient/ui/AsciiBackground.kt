package com.example.deepseekclient.ui

import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.sqrt

private val ASCII_GLYPHS = arrayOf("·", ":", "+", ".", "×", "∘")
private const val RIPPLE_DURATION_MS = 900L

@Stable
class AsciiTouchController {
    var touchX: Float = -9999f
    var touchY: Float = -9999f
    var pressed: Boolean = false
    val drawTick = mutableLongStateOf(0L)

    fun updateTouch(x: Float, y: Float, isDown: Boolean) {
        touchX = if (isDown) x else -9999f
        touchY = if (isDown) y else -9999f
        pressed = isDown
        drawTick.longValue++
    }
}

/**
 * Interactive 120fps-friendly ASCII background adapted from DeepUpgrade UI.
 * Static grid is cached into an offscreen Bitmap so idle frames/scroll cost a single drawBitmap.
 */
@Composable
fun AsciiBackground(
    isEmpty: Boolean,
    rippleTrigger: Int,
    touchController: AsciiTouchController,
    modifier: Modifier = Modifier
) {
    val du = MaterialTheme.deepUpgrade
    val density = LocalDensity.current
    val stepPx = with(density) { 18.dp.toPx() }
    val radiusPx = with(density) { 135.dp.toPx() }
    val waveBandPx = with(density) { 96.dp.toPx() }
    val pushMaxPx = with(density) { 5.5.dp.toPx() }
    val textSizePx = with(density) { 11.dp.toPx() }

    val paint = remember(textSizePx) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.MONOSPACE
            textAlign = Paint.Align.CENTER
            textSize = textSizePx
        }
    }

    var viewSize by remember { mutableIntStateOf(0) }
    var sizePx by remember { mutableStateOf(IntSize.Zero) }

    val isLight = !du.isDark
    val baseColor = du.textPrimary
    val baseAlpha = if (isLight) {
        if (isEmpty) 0.085f else 0.052f
    } else {
        if (isEmpty) 0.036f else 0.022f
    }
    val rgbColor = baseColor.toArgb() and 0x00FFFFFF

    val cachedBitmap = remember(sizePx, rgbColor, baseAlpha, stepPx, textSizePx) {
        if (sizePx.width <= 1 || sizePx.height <= 1) return@remember null
        val bmp = Bitmap.createBitmap(sizePx.width, sizePx.height, Bitmap.Config.ARGB_8888)
        val c = AndroidCanvas(bmp)
        val aByte = (baseAlpha * 255f).toInt().coerceIn(0, 255)
        paint.color = (aByte shl 24) or rgbColor
        val cols = ceil(sizePx.width / stepPx).toInt()
        val rows = ceil(sizePx.height / stepPx).toInt()
        for (r in 0 until rows) {
            val y0 = r * stepPx + stepPx * 0.5f
            for (col in 0 until cols) {
                val x0 = col * stepPx + stepPx * 0.5f
                val seed = ((col * 73856093) xor (r * 19349663)) and 0x7fffffff
                val idx = seed % ASCII_GLYPHS.size
                c.drawText(ASCII_GLYPHS[idx], x0, y0, paint)
            }
        }
        bmp
    }

    var rippleStartNanos by remember { mutableLongStateOf(0L) }
    var frameNanos by remember { mutableLongStateOf(0L) }

    LaunchedEffect(rippleTrigger) {
        if (rippleTrigger <= 0) return@LaunchedEffect
        val start = withFrameNanos { it }
        rippleStartNanos = start
        val durationNanos = RIPPLE_DURATION_MS * 1_000_000L
        while (true) {
            val now = withFrameNanos { it }
            frameNanos = now
            if (now - start >= durationNanos) {
                rippleStartNanos = 0L
                break
            }
        }
    }

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .onSizeChanged {
                if (it != sizePx) {
                    sizePx = it
                    viewSize = it.width xor it.height
                }
            }
    ) {
        @Suppress("UNUSED_VARIABLE")
        val animTick = frameNanos
        @Suppress("UNUSED_VARIABLE")
        val touchTick = touchController.drawTick.longValue

        val width = size.width
        val height = size.height
        if (width <= 1f || height <= 1f) return@Canvas

        val bmp = cachedBitmap
        drawIntoCanvas { canvas ->
            val native = canvas.nativeCanvas
            if (bmp != null && !bmp.isRecycled) {
                native.drawBitmap(bmp, 0f, 0f, null)
            }

            val rippleElapsedMs = if (rippleStartNanos > 0L && animTick >= rippleStartNanos) {
                (animTick - rippleStartNanos) / 1_000_000L
            } else {
                RIPPLE_DURATION_MS + 1L
            }
            val rippleActive = rippleStartNanos > 0L && rippleElapsedMs < RIPPLE_DURATION_MS
            val hasTouch = isEmpty && touchController.pressed && touchController.touchX >= 0f && touchController.touchY >= 0f
            if (!rippleActive && !hasTouch) return@drawIntoCanvas

            val rippleT = if (rippleActive) rippleElapsedMs.toFloat() / RIPPLE_DURATION_MS else 1f
            val rippleEased = 1f - (1f - rippleT).pow(2.2f)
            val maxRadius = hypot(width, height) * 0.72f
            val waveRadius = rippleEased * maxRadius
            val waveFade = if (rippleActive) (1f - rippleT).pow(1.5f) else 0f
            val rippleOriginX = width * 0.5f
            val rippleOriginY = height * 0.78f

            val cols = ceil(width / stepPx).toInt()
            val rows = ceil(height / stepPx).toInt()
            val radiusSq = radiusPx * radiusPx

            for (r in 0 until rows) {
                val y0 = r * stepPx + stepPx * 0.5f
                if (!rippleActive && hasTouch && abs(y0 - touchController.touchY) > radiusPx) continue
                for (c in 0 until cols) {
                    val x0 = c * stepPx + stepPx * 0.5f
                    if (!rippleActive && hasTouch && abs(x0 - touchController.touchX) > radiusPx) continue

                    val seed = ((c * 73856093) xor (r * 19349663)) and 0x7fffffff
                    var idx = seed % ASCII_GLYPHS.size
                    var boost = 0f
                    var x = x0
                    var y = y0

                    if (hasTouch) {
                        val dx = x0 - touchController.touchX
                        val dy = y0 - touchController.touchY
                        val distSq = dx * dx + dy * dy
                        if (distSq < radiusSq) {
                            val factor = 1f - sqrt(distSq) / radiusPx
                            boost += factor * factor * if (isLight) 0.21f else 0.12f
                            if (factor > 0.45f) idx = (idx + 2) % ASCII_GLYPHS.size
                        }
                    }

                    if (rippleActive) {
                        val rx = x0 - rippleOriginX
                        val ry = y0 - rippleOriginY
                        val rDist = hypot(rx, ry)
                        val ringDelta = abs(rDist - waveRadius)
                        if (ringDelta < waveBandPx) {
                            val crest = cos((ringDelta / waveBandPx) * (Math.PI * 0.5)).toFloat()
                            val pulse = crest * crest * waveFade
                            boost += pulse * if (isLight) 0.26f else 0.20f
                            if (rDist > 1f) {
                                val push = pulse * pushMaxPx
                                x += (rx / rDist) * push
                                y += (ry / rDist) * push
                            }
                            if (pulse > 0.25f) idx = (idx + 3) % ASCII_GLYPHS.size
                        }
                    }

                    if (boost > 0.004f) {
                        val aByte = ((boost).coerceIn(0f, 1f) * 255f).toInt().coerceIn(0, 255)
                        paint.color = (aByte shl 24) or rgbColor
                        native.drawText(ASCII_GLYPHS[idx], x, y, paint)
                    }
                }
            }
        }
    }
}
