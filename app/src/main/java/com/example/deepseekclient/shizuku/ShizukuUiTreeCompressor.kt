package com.example.deepseekclient.shizuku

import java.util.Locale

data class UiNodeCompact(
    val id: Int,
    val label: String,
    val kind: String?,
    val clickable: Boolean,
    val cx: Int,
    val cy: Int
)

data class CompressedScreen(
    val packageName: String?,
    val elements: List<UiNodeCompact>,
    val compactText: String,
    val totalMatched: Int
)

/**
 * Compresses verbose Android `uiautomator dump` XML (often 20-60 KB) into a tiny
 * indexed element map (~1-2 KB) so the LLM can control the phone with minimal tokens.
 */
object ShizukuUiTreeCompressor {
    private val NODE_RE = Regex("<node\\s+([^>]+?)/?>")
    private val ATTR_RE = Regex("""([a-zA-Z0-9_-]+)="([^"]*)"""")
    private val BOUNDS_RE = Regex("""\[(\d+),(\d+)]\[(\d+),(\d+)]""")

    fun compress(
        xml: String,
        filter: String? = null,
        maxItems: Int = 45,
        maxChars: Int = 2400
    ): CompressedScreen {
        val cleanFilter = filter?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotEmpty() }
        val limit = maxItems.coerceIn(5, 80)
        val seen = HashSet<String>()
        val elements = ArrayList<UiNodeCompact>(limit)
        var detectedPackage: String? = null
        var totalMatched = 0

        NODE_RE.findAll(xml).forEach { match ->
            val attrs = HashMap<String, String>(12)
            ATTR_RE.findAll(match.groupValues[1]).forEach { attr ->
                attrs[attr.groupValues[1]] = unescapeXml(attr.groupValues[2])
            }
            if (detectedPackage == null) {
                val pkg = attrs["package"].orEmpty().trim()
                if (pkg.isNotEmpty() && pkg != "com.android.systemui") {
                    detectedPackage = pkg
                }
            }
            val boundsMatch = BOUNDS_RE.find(attrs["bounds"].orEmpty()) ?: return@forEach
            val x1 = boundsMatch.groupValues[1].toIntOrNull() ?: return@forEach
            val y1 = boundsMatch.groupValues[2].toIntOrNull() ?: return@forEach
            val x2 = boundsMatch.groupValues[3].toIntOrNull() ?: return@forEach
            val y2 = boundsMatch.groupValues[4].toIntOrNull() ?: return@forEach
            if (x2 - x1 <= 2 || y2 - y1 <= 2) return@forEach
            if (attrs["enabled"] == "false") return@forEach

            val text = attrs["text"].orEmpty().trim()
            val desc = attrs["content-desc"].orEmpty().trim()
            val resIdTail = attrs["resource-id"].orEmpty().substringAfterLast('/').trim()
            val cls = attrs["class"].orEmpty()
            val clickable = attrs["clickable"] == "true"
            val checkable = attrs["checkable"] == "true"
            val checked = attrs["checked"] == "true"
            val isEdit = cls.contains("EditText", ignoreCase = true)
            val isSwitch = cls.contains("Switch", ignoreCase = true) ||
                cls.contains("CheckBox", ignoreCase = true) ||
                cls.contains("Toggle", ignoreCase = true)

            val rawLabel = when {
                text.isNotEmpty() && desc.isNotEmpty() && !desc.equals(text, ignoreCase = true) ->
                    "$text (${desc.take(32)})"
                text.isNotEmpty() -> text
                desc.isNotEmpty() -> desc
                (clickable || isEdit || isSwitch) && resIdTail.isNotEmpty() -> "#$resIdTail"
                else -> ""
            }.replace(Regex("\\s+"), " ").trim().take(64)

            if (rawLabel.isEmpty()) return@forEach
            if (!clickable && !isEdit && !isSwitch && !checkable && rawLabel.length < 2) return@forEach

            if (cleanFilter != null) {
                val hay = "$rawLabel $resIdTail $cls".lowercase(Locale.ROOT)
                if (cleanFilter !in hay) return@forEach
            }

            val cx = (x1 + x2) / 2
            val cy = (y1 + y2) / 2
            val dedupKey = "${rawLabel.lowercase(Locale.ROOT)}@${cx / 16},${cy / 16}"
            if (!seen.add(dedupKey)) return@forEach

            totalMatched++
            if (elements.size >= limit) return@forEach

            val kind = when {
                isEdit -> "edit"
                isSwitch || checkable -> if (checked) "on" else "off"
                else -> null
            }

            elements.add(
                UiNodeCompact(
                    id = elements.size,
                    label = rawLabel,
                    kind = kind,
                    clickable = clickable || isEdit || isSwitch || checkable,
                    cx = cx,
                    cy = cy
                )
            )
        }

        val out = buildString {
            detectedPackage?.let { append("APP: ").append(it).append('\n') }
            if (elements.isEmpty()) {
                append(if (cleanFilter != null) "(no elements matching \"$cleanFilter\")" else "(empty screen)")
            } else {
                for (el in elements) {
                    val line = buildString {
                        append('[').append(el.id).append("] ")
                        if (el.kind != null) append('[').append(el.kind).append("] ")
                        append('"').append(el.label).append('"')
                        if (el.clickable && el.kind == null) append(" (tap)")
                        append(" @").append(el.cx).append(',').append(el.cy)
                    }
                    if (length + line.length + 2 > maxChars) {
                        append("...(+").append(totalMatched - el.id).append(" more)")
                        break
                    }
                    append(line).append('\n')
                }
                if (totalMatched > elements.size && !endsWith("more)")) {
                    append("...(+").append(totalMatched - elements.size).append(" more)")
                }
            }
        }.trimEnd()

        return CompressedScreen(
            packageName = detectedPackage,
            elements = elements,
            compactText = out,
            totalMatched = totalMatched
        )
    }

    private fun unescapeXml(s: String): String = s
        .replace("&quot;", "\"")
        .replace("&amp;", "&")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&apos;", "'")
}
