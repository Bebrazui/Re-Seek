package com.example.deepseekclient.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp
import java.util.concurrent.ConcurrentHashMap

internal data class ParsedSvgShape(
    val pathData: String,
    val filled: Boolean,
    val stroked: Boolean,
    val strokeWidth: Float
)

internal data class ParsedSvgDocument(
    val viewportWidth: Float,
    val viewportHeight: Float,
    val shapes: List<ParsedSvgShape>
)

/**
 * Минималистичный разборщик SVG-иконок коннекторов (<path>, <rect>, <circle>, <line>).
 * Не требует сторонних зависимостей и работает в Compose через встроенный addPathNodes().
 */
object SvgIconParser {
    private val cache = ConcurrentHashMap<String, ImageVector?>()
    private val TAG_RE = Regex("<(path|circle|rect|line)\\b([^>]*)/?>", RegexOption.IGNORE_CASE)
    private val SVG_OPEN_RE = Regex("<svg\\b([^>]*)>", RegexOption.IGNORE_CASE)
    private val ATTR_RE = Regex("""([A-Za-z_:][\w:.-]*)\s*=\s*(?:"([^"]*)"|'([^']*)')""")

    fun toImageVector(svgText: String?): ImageVector? {
        val trimmed = svgText?.trim()?.takeIf { it.isNotEmpty() && it.length <= 16_384 } ?: return null
        return cache.computeIfAbsent(trimmed) { raw ->
            runCatching {
                val doc = parseDocument(raw) ?: return@runCatching null
                ImageVector.Builder(
                    name = "ConnectorSvg",
                    defaultWidth = 16.dp,
                    defaultHeight = 16.dp,
                    viewportWidth = doc.viewportWidth,
                    viewportHeight = doc.viewportHeight
                ).apply {
                    doc.shapes.forEach { shape ->
                        val nodes = addPathNodes(shape.pathData)
                        addPath(
                            pathData = nodes,
                            fill = if (shape.filled) SolidColor(Color.Black) else null,
                            stroke = if (shape.stroked) SolidColor(Color.Black) else null,
                            strokeLineWidth = shape.strokeWidth,
                            strokeLineCap = StrokeCap.Round,
                            strokeLineJoin = StrokeJoin.Round
                        )
                    }
                }.build()
            }.getOrNull()
        }
    }

    internal fun parseDocument(svgText: String): ParsedSvgDocument? {
        val rootMatch = SVG_OPEN_RE.find(svgText) ?: return null
        val rootAttrs = parseAttributes(rootMatch.groupValues[1])
        val viewBoxParts = rootAttrs["viewBox"]
            ?.trim()
            ?.split(Regex("[\\s,]+"))
            ?.mapNotNull { it.toFloatOrNull() }
            .orEmpty()
        val vw = viewBoxParts.getOrNull(2)?.takeIf { it > 0f } ?: 16f
        val vh = viewBoxParts.getOrNull(3)?.takeIf { it > 0f } ?: 16f
        val defaultFill = rootAttrs["fill"] ?: "currentColor"
        val defaultStroke = rootAttrs["stroke"] ?: "none"
        val defaultStrokeWidth = rootAttrs["stroke-width"]?.toFloatOrNull() ?: 1.35f

        val shapes = ArrayList<ParsedSvgShape>()
        TAG_RE.findAll(svgText).forEach { m ->
            val tag = m.groupValues[1].lowercase()
            val attrs = parseAttributes(m.groupValues[2])
            val pathData = when (tag) {
                "path" -> attrs["d"]?.trim().orEmpty()
                "circle" -> circleToPath(
                    cx = attrs["cx"]?.toFloatOrNull() ?: return@forEach,
                    cy = attrs["cy"]?.toFloatOrNull() ?: return@forEach,
                    r = attrs["r"]?.toFloatOrNull()?.takeIf { it > 0f } ?: return@forEach
                )
                "rect" -> rectToPath(
                    x = attrs["x"]?.toFloatOrNull() ?: 0f,
                    y = attrs["y"]?.toFloatOrNull() ?: 0f,
                    w = attrs["width"]?.toFloatOrNull()?.takeIf { it > 0f } ?: return@forEach,
                    h = attrs["height"]?.toFloatOrNull()?.takeIf { it > 0f } ?: return@forEach,
                    rx = attrs["rx"]?.toFloatOrNull() ?: 0f
                )
                "line" -> {
                    val x1 = attrs["x1"]?.toFloatOrNull() ?: 0f
                    val y1 = attrs["y1"]?.toFloatOrNull() ?: 0f
                    val x2 = attrs["x2"]?.toFloatOrNull() ?: 0f
                    val y2 = attrs["y2"]?.toFloatOrNull() ?: 0f
                    "M$x1,$y1 L$x2,$y2"
                }
                else -> ""
            }
            if (pathData.isBlank()) return@forEach
            val fillAttr = (attrs["fill"] ?: defaultFill).trim().lowercase()
            val strokeAttr = (attrs["stroke"] ?: defaultStroke).trim().lowercase()
            val filled = fillAttr != "none" && fillAttr != "transparent"
            val stroked = strokeAttr != "none" && strokeAttr != "transparent"
            if (!filled && !stroked) return@forEach
            val sw = attrs["stroke-width"]?.toFloatOrNull() ?: defaultStrokeWidth
            shapes += ParsedSvgShape(
                pathData = pathData,
                filled = filled,
                stroked = stroked,
                strokeWidth = sw
            )
        }
        if (shapes.isEmpty()) return null
        return ParsedSvgDocument(vw, vh, shapes)
    }

    private fun parseAttributes(raw: String): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        ATTR_RE.findAll(raw).forEach { m ->
            val v = if (m.groupValues[2].isNotEmpty() || raw.contains("${m.groupValues[1]}=\"\"")) {
                m.groupValues[2]
            } else {
                m.groupValues[3]
            }
            out[m.groupValues[1]] = v
        }
        return out
    }

    private fun circleToPath(cx: Float, cy: Float, r: Float): String =
        "M${cx - r},$cy a$r,$r 0 1,0 ${r * 2},0 a$r,$r 0 1,0 ${-r * 2},0"

    private fun rectToPath(x: Float, y: Float, w: Float, h: Float, rx: Float): String {
        val r = rx.coerceIn(0f, minOf(w, h) / 2f)
        if (r <= 0.01f) {
            return "M$x,$y h$w v$h h${-w} Z"
        }
        return "M${x + r},$y h${w - 2 * r} a$r,$r 0 0 1 $r,$r v${h - 2 * r} a$r,$r 0 0 1 ${-r},$r h${-(w - 2 * r)} a$r,$r 0 0 1 ${-r},${-r} v${-(h - 2 * r)} a$r,$r 0 0 1 $r,${-r} Z"
    }
}
