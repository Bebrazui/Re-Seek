package com.example.deepseekclient.ui

import android.net.Uri
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.deepseekclient.data.SearchCitation

private sealed interface MdBlock {
    data class Heading(val level: Int, val text: String) : MdBlock
    data class Paragraph(val text: String) : MdBlock
    data class Quote(val text: String) : MdBlock
    data class ListItem(val bullet: String, val text: String) : MdBlock
    data class CodeBlock(val lang: String, val code: String) : MdBlock
    data class Table(val headers: List<String>, val rows: List<List<String>>) : MdBlock
    data object Divider : MdBlock
}

@Composable
fun MarkdownContent(
    text: String,
    isStreaming: Boolean = false,
    citations: List<SearchCitation> = emptyList(),
    modifier: Modifier = Modifier
) {
    val du = MaterialTheme.deepUpgrade
    val rawSource = remember(text, isStreaming) {
        if (isStreaming) stripTrailingIncompleteCitation(text) else text
    }
    val displaySource = rememberStreamPacedText(rawSource, isStreaming)
    val (stablePrefix, tailSource) = remember(displaySource, isStreaming) {
        if (isStreaming) splitStableMarkdownPrefix(displaySource) else "" to displaySource
    }
    val stableBlocks = remember(stablePrefix) {
        if (stablePrefix.isEmpty()) emptyList() else parseMarkdownBlocks(stablePrefix)
    }
    val tailBlocks = remember(tailSource) {
        if (tailSource.isEmpty()) emptyList() else parseMarkdownBlocks(tailSource)
    }
    val blocks = remember(stableBlocks, tailBlocks) {
        if (stableBlocks.isEmpty()) tailBlocks else stableBlocks + tailBlocks
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        blocks.forEachIndexed { idx, block ->
            val isActiveTail = isStreaming && idx == blocks.lastIndex
            key(idx) {
                StreamingBlockFadeIn(enabled = isStreaming) {
                    when (block) {
                        is MdBlock.Heading -> {
                            val fontSize = when (block.level) {
                                1 -> 20.sp
                                2 -> 18.sp
                                3 -> 16.sp
                                else -> 14.5.sp
                            }
                            val rendered = rememberInlineMarkdown(block.text, du, citations)
                            Text(
                                text = if (isActiveTail) applyTailWordFade(rendered, du.textPrimary) else rendered,
                                color = du.textPrimary,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = fontSize,
                                lineHeight = fontSize * 1.35f
                            )
                        }
                        is MdBlock.Paragraph -> {
                            val links = remember(block.text) { extractAlpineFileLinks(block.text) }
                            if (links.size == 1 && isSingleFileLink(block.text)) {
                                AlpineFileCard(
                                    label = links.first().label,
                                    path = links.first().path
                                )
                            } else {
                                val rendered = rememberInlineMarkdown(block.text, du, citations)
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(
                                        text = if (isActiveTail) applyTailWordFade(rendered, du.textBody) else rendered,
                                        color = du.textBody,
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                    links.forEach { link ->
                                        AlpineFileCard(
                                            label = link.label,
                                            path = link.path,
                                            modifier = Modifier.padding(top = 2.dp)
                                        )
                                    }
                                }
                            }
                        }
                        is MdBlock.Quote -> {
                            val rendered = rememberInlineMarkdown(block.text, du, citations)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(IntrinsicSize.Min)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .width(2.5.dp)
                                        .fillMaxHeight()
                                        .background(du.borderFocus, RoundedCornerShape(2.dp))
                                )
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    text = if (isActiveTail) applyTailWordFade(rendered, du.textMuted) else rendered,
                                    color = du.textMuted,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                        }
                        is MdBlock.ListItem -> {
                            val links = remember(block.text) { extractAlpineFileLinks(block.text) }
                            val rendered = rememberInlineMarkdown(block.text, du, citations)
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(start = 4.dp),
                                    verticalAlignment = Alignment.Top
                                ) {
                                    Text(
                                        text = block.bullet,
                                        color = du.textMuted,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium,
                                        modifier = Modifier.padding(end = 8.dp)
                                    )
                                    Text(
                                        text = if (isActiveTail) applyTailWordFade(rendered, du.textBody) else rendered,
                                        color = du.textBody,
                                        style = MaterialTheme.typography.bodyMedium,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                links.forEach { link ->
                                    AlpineFileCard(
                                        label = link.label,
                                        path = link.path,
                                        modifier = Modifier.padding(start = 4.dp)
                                    )
                                }
                            }
                        }
                        is MdBlock.Divider -> {
                            HorizontalDivider(color = du.borderSubtle, modifier = Modifier.padding(vertical = 2.dp))
                        }
                        is MdBlock.CodeBlock -> {
                            val artifactKind = ArtifactDetector.detect(block.lang, block.code)
                            if (artifactKind != null) {
                                ArtifactCodeBlock(
                                    kind = artifactKind,
                                    lang = block.lang,
                                    code = block.code,
                                    isStreaming = isStreaming
                                )
                            } else {
                                MarkdownCodeBlock(
                                    lang = block.lang,
                                    code = block.code,
                                    isStreaming = isActiveTail
                                )
                            }
                        }
                        is MdBlock.Table -> {
                            MarkdownTable(headers = block.headers, rows = block.rows, citations = citations)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun rememberStreamPacedText(source: String, isStreaming: Boolean): String {
    if (!isStreaming) return source
    val latestSource by rememberUpdatedState(source)
    var shownFloat by remember { mutableFloatStateOf(source.length.toFloat()) }

    if (source.length < shownFloat.toInt()) {
        shownFloat = source.length.toFloat()
    }

    LaunchedEffect(Unit) {
        var lastNanos = 0L
        while (isActive) {
            val now = withFrameNanos { it }
            val dt = if (lastNanos == 0L) 0.016f else ((now - lastNanos) / 1_000_000_000f).coerceIn(0.004f, 0.05f)
            lastNanos = now
            val target = latestSource.length
            if (target < shownFloat.toInt()) {
                shownFloat = target.toFloat()
            } else if (shownFloat < target.toFloat()) {
                shownFloat = computeNextStreamShown(shownFloat, target, dt)
            }
        }
    }

    val shownInt = shownFloat.toInt().coerceIn(0, source.length)
    return if (shownInt == source.length) source else source.substring(0, shownInt)
}

internal fun computeNextStreamShown(shown: Float, target: Int, dtSec: Float): Float {
    val targetF = target.toFloat()
    if (targetF <= shown) return targetF
    val lag = targetF - shown
    val charsPerSec = when {
        lag > 120f -> maxOf(150f, lag * 6.5f)
        lag > 24f -> (lag * 5.2f).coerceIn(110f, 480f)
        else -> maxOf(85f, lag * 6.5f)
    }
    return (shown + charsPerSec * dtSec).coerceAtMost(targetF)
}

internal fun applyTailWordFade(
    text: AnnotatedString,
    baseColor: Color,
    tailWords: Int = 4
): AnnotatedString {
    if (text.length < 4 || tailWords <= 0) return text
    val raw = text.text
    val ranges = ArrayList<IntRange>(tailWords)
    var i = raw.lastIndex
    while (i >= 0 && ranges.size < tailWords) {
        while (i >= 0 && raw[i].isWhitespace()) i--
        if (i < 0) break
        val end = i + 1
        while (i >= 0 && !raw[i].isWhitespace()) i--
        ranges.add((i + 1) until end)
    }
    if (ranges.isEmpty()) return text
    val denom = (ranges.size - 1).coerceAtLeast(1).toFloat()
    return buildAnnotatedString {
        append(text)
        ranges.forEachIndexed { rank, range ->
            // rank 0 is the newest word at the end of the block
            val alpha = if (ranges.size == 1) 0.42f else (0.34f + (rank / denom) * 0.58f).coerceIn(0.34f, 0.92f)
            addStyle(
                style = SpanStyle(color = baseColor.copy(alpha = alpha)),
                start = range.first,
                end = range.last + 1
            )
        }
    }
}

internal fun splitStableMarkdownPrefix(raw: String): Pair<String, String> {
    if (raw.isEmpty()) return "" to ""
    val normalized = if ('\r' in raw) raw.replace("\r\n", "\n") else raw
    var inFence = false
    var lastSplit = 0
    var pos = 0
    val len = normalized.length
    while (pos < len) {
        val nl = normalized.indexOf('\n', pos)
        val lineEnd = if (nl == -1) len else nl
        val trimmed = normalized.substring(pos, lineEnd).trim()
        if (trimmed.startsWith("```")) {
            inFence = !inFence
        } else if (!inFence && trimmed.isEmpty() && nl != -1) {
            lastSplit = nl + 1
        }
        if (nl == -1) break
        pos = nl + 1
    }
    if (lastSplit <= 0 || lastSplit >= len) return "" to normalized
    return normalized.substring(0, lastSplit) to normalized.substring(lastSplit)
}

@Composable
private fun StreamingBlockFadeIn(
    enabled: Boolean,
    content: @Composable () -> Unit
) {
    if (!enabled) {
        content()
        return
    }
    val alpha = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        alpha.animateTo(1f, tween(160, easing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)))
    }
    Box(modifier = Modifier.graphicsLayer { this.alpha = alpha.value }) {
        content()
    }
}

@Composable
private fun MarkdownCodeBlock(
    lang: String,
    code: String,
    isStreaming: Boolean = false
) {
    val du = MaterialTheme.deepUpgrade
    var highlighted by remember(lang, du.isDark) {
        mutableStateOf(CodeSyntaxHighlighter.highlight(code, lang, du.isDark))
    }
    var lastHighlightMs by remember(lang, du.isDark) {
        mutableLongStateOf(System.currentTimeMillis())
    }

    LaunchedEffect(code, lang, du.isDark, isStreaming) {
        if (!isStreaming) {
            highlighted = CodeSyntaxHighlighter.highlight(code, lang, du.isDark)
            lastHighlightMs = System.currentTimeMillis()
            return@LaunchedEffect
        }
        val elapsed = System.currentTimeMillis() - lastHighlightMs
        if (elapsed >= 140L) {
            highlighted = CodeSyntaxHighlighter.highlight(code, lang, du.isDark)
            lastHighlightMs = System.currentTimeMillis()
        } else {
            delay(140L - elapsed)
            highlighted = CodeSyntaxHighlighter.highlight(code, lang, du.isDark)
            lastHighlightMs = System.currentTimeMillis()
        }
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(ThemeTokens.RadiusMd),
        color = du.bgCode,
        border = BorderStroke(1.dp, du.borderSubtle)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(du.bgSurface)
                    .padding(start = 12.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = lang.ifBlank { "code" },
                    color = du.textMuted,
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace
                )
                CodeBlockActionButtons(
                    code = code,
                    lang = lang,
                    buttonSize = 28.dp,
                    iconSize = 14.dp
                )
            }
            HorizontalDivider(color = du.borderSubtle)
            SelectionContainer {
                Text(
                    text = highlighted,
                    color = du.textPrimary,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.5.sp,
                    lineHeight = 18.sp,
                    softWrap = false,
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                )
            }
        }
    }
}

@Composable
private fun MarkdownTable(
    headers: List<String>,
    rows: List<List<String>>,
    citations: List<SearchCitation> = emptyList()
) {
    val du = MaterialTheme.deepUpgrade
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(ThemeTokens.RadiusMd),
        color = du.bgSurface,
        border = BorderStroke(1.dp, du.borderSubtle)
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val colCount = headers.size.coerceAtLeast(1)
            val minColWidth = 112.dp
            val fitWidth = maxWidth / colCount
            val colWidth = if (fitWidth > minColWidth) fitWidth else minColWidth
            val needsScroll = fitWidth < minColWidth
            val contentModifier = if (needsScroll) {
                Modifier.horizontalScroll(rememberScrollState())
            } else {
                Modifier.fillMaxWidth()
            }
            Column(modifier = contentModifier) {
                Row(
                    modifier = (if (needsScroll) Modifier else Modifier.fillMaxWidth())
                        .background(du.bgSurfaceSub)
                ) {
                    headers.forEach { cell ->
                        Text(
                            text = rememberInlineMarkdown(cell, du, citations),
                            color = du.textPrimary,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.width(colWidth).padding(horizontal = 10.dp, vertical = 7.dp)
                        )
                    }
                }
                rows.forEach { row ->
                    HorizontalDivider(color = du.borderSubtle)
                    Row(modifier = if (needsScroll) Modifier else Modifier.fillMaxWidth()) {
                        for (c in headers.indices) {
                            val cell = row.getOrNull(c).orEmpty()
                            Text(
                                text = rememberInlineMarkdown(cell, du, citations),
                                color = du.textBody,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.width(colWidth).padding(horizontal = 10.dp, vertical = 7.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun rememberInlineMarkdown(
    source: String,
    du: DeepUpgradePalette,
    citations: List<SearchCitation> = emptyList()
): AnnotatedString =
    remember(source, du.bgCode, du.textPrimary, du.textBody, du.textMuted, citations) {
        parseInlineMarkdown(source, du, citations)
    }

private val CITATION_TAG_RE = Regex("""^\[(?:citation|reference):(\d+)]""", RegexOption.IGNORE_CASE)
private val TRAILING_PARTIAL_CITATION_RE = Regex("""\[(?:c(?:i(?:t(?:a(?:t(?:i(?:o(?:n(?::\d*)?)?)?)?)?)?)?)?|r(?:e(?:f(?:e(?:r(?:e(?:n(?:c(?:e(?::\d*)?)?)?)?)?)?)?)?)?)$""", RegexOption.IGNORE_CASE)

internal fun stripTrailingIncompleteCitation(raw: String): String =
    TRAILING_PARTIAL_CITATION_RE.replace(raw, "")

internal fun resolveCitation(num: Int, citations: List<SearchCitation>): SearchCitation? =
    citations.firstOrNull { it.index == num }
        ?: citations.getOrNull(num)
        ?: citations.getOrNull(num - 1)

internal fun parseInlineMarkdown(
    source: String,
    du: DeepUpgradePalette,
    citations: List<SearchCitation> = emptyList(),
    depth: Int = 0
): AnnotatedString = buildAnnotatedString {
    appendInlineMarkdown(this, source, du, citations, depth)
}

private fun appendInlineMarkdown(
    builder: AnnotatedString.Builder,
    source: String,
    du: DeepUpgradePalette,
    citations: List<SearchCitation>,
    depth: Int
): Unit = with(builder) {
    var i = 0
    val len = source.length
    val canRecurse = depth < 4
    val linkStyles = TextLinkStyles(
        style = SpanStyle(color = du.textPrimary, textDecoration = TextDecoration.Underline)
    )
    val citationLinkStyles = TextLinkStyles(
        style = SpanStyle(
            fontFamily = FontFamily.Monospace,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            color = du.textPrimary,
            background = du.bgCode,
            baselineShift = BaselineShift(0.22f)
        )
    )

    while (i < len) {
        // Inline code: `...`
        if (source[i] == '`') {
            val end = source.indexOf('`', i + 1)
            if (end > i + 1) {
                pushStyle(
                    SpanStyle(
                        fontFamily = FontFamily.Monospace,
                        background = du.bgCode,
                        color = du.textPrimary,
                        fontSize = 13.5.sp
                    )
                )
                append(" ${source.substring(i + 1, end)} ")
                pop()
                i = end + 1
                continue
            }
        }

        // Bold + Italic: ***...***
        if (i + 2 < len && source.startsWith("***", i)) {
            val end = source.indexOf("***", i + 3)
            if (end > i + 3) {
                pushStyle(SpanStyle(fontWeight = FontWeight.Bold, fontStyle = FontStyle.Italic, color = du.textPrimary))
                val inner = source.substring(i + 3, end)
                if (canRecurse) appendInlineMarkdown(this, inner, du, citations, depth + 1) else append(inner)
                pop()
                i = end + 3
                continue
            }
        }

        // Bold: **...**
        if (i + 1 < len && source.startsWith("**", i)) {
            val end = source.indexOf("**", i + 2)
            if (end > i + 2) {
                pushStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = du.textPrimary))
                val inner = source.substring(i + 2, end)
                if (canRecurse) appendInlineMarkdown(this, inner, du, citations, depth + 1) else append(inner)
                pop()
                i = end + 2
                continue
            }
        }

        // Strikethrough: ~~...~~
        if (i + 1 < len && source.startsWith("~~", i)) {
            val end = source.indexOf("~~", i + 2)
            if (end > i + 2) {
                pushStyle(SpanStyle(textDecoration = TextDecoration.LineThrough, color = du.textMuted))
                val inner = source.substring(i + 2, end)
                if (canRecurse) appendInlineMarkdown(this, inner, du, citations, depth + 1) else append(inner)
                pop()
                i = end + 2
                continue
            }
        }

        // Italic: *...*
        if (source[i] == '*' && (i + 1 < len && !source[i + 1].isWhitespace())) {
            val end = source.indexOf('*', i + 1)
            if (end > i + 1 && !source[end - 1].isWhitespace()) {
                pushStyle(SpanStyle(fontStyle = FontStyle.Italic))
                val inner = source.substring(i + 1, end)
                if (canRecurse) appendInlineMarkdown(this, inner, du, citations, depth + 1) else append(inner)
                pop()
                i = end + 1
                continue
            }
        }

        // Search citation badge: [reference:0] / [citation:1]
        if (source[i] == '!' && i + 1 < len && source[i + 1] == '[') {
            val closeBracket = source.indexOf(']', i + 2)
            if (closeBracket > i + 1 && closeBracket + 1 < len && source[closeBracket + 1] == '(') {
                val closeParen = source.indexOf(')', closeBracket + 2)
                if (closeParen > closeBracket + 2) {
                    val label = source.substring(i + 2, closeBracket)
                    val url = source.substring(closeBracket + 2, closeParen).trim()
                    if (isAlpineFilePath(url)) {
                        pushStyle(
                            SpanStyle(
                                color = du.textPrimary,
                                textDecoration = TextDecoration.Underline
                            )
                        )
                        append(label.ifBlank { url.substringAfterLast('/') })
                        pop()
                        i = closeParen + 1
                        continue
                    }
                }
            }
        }

        if (source[i] == '[') {
            val citeMatch = CITATION_TAG_RE.find(source.substring(i, minOf(len, i + 24)))
            if (citeMatch != null) {
                val rawNum = citeMatch.groupValues[1].toIntOrNull()
                val displayNum = if (rawNum != null) {
                    if (citeMatch.value.startsWith("[reference:", ignoreCase = true) && rawNum == 0) 1 else rawNum
                } else {
                    1
                }
                val resolved = rawNum?.let { resolveCitation(it, citations) }
                val badgeText = " $displayNum "
                if (resolved != null && (resolved.url.startsWith("http://") || resolved.url.startsWith("https://"))) {
                    pushLink(LinkAnnotation.Url(url = resolved.url, styles = citationLinkStyles))
                    append(badgeText)
                    pop()
                } else {
                    pushStyle(
                        SpanStyle(
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = du.textMuted,
                            background = du.bgCode,
                            baselineShift = BaselineShift(0.22f)
                        )
                    )
                    append(badgeText)
                    pop()
                }
                i += citeMatch.value.length
                continue
            }

            val closeBracket = source.indexOf(']', i + 1)
            if (closeBracket > i + 1 && closeBracket + 1 < len && source[closeBracket + 1] == '(') {
                val closeParen = source.indexOf(')', closeBracket + 2)
                if (closeParen > closeBracket + 2) {
                    val label = source.substring(i + 1, closeBracket)
                    val url = source.substring(closeBracket + 2, closeParen).trim()
                    if (url.startsWith("http://") || url.startsWith("https://")) {
                        pushLink(LinkAnnotation.Url(url = url, styles = linkStyles))
                        append(label)
                        pop()
                        i = closeParen + 1
                        continue
                    }
                    if (isAlpineFilePath(url)) {
                        pushStyle(
                            SpanStyle(
                                color = du.textPrimary,
                                textDecoration = TextDecoration.Underline
                            )
                        )
                        append(label)
                        pop()
                        i = closeParen + 1
                        continue
                    }
                }
            }
        }

        append(source[i])
        i++
    }
}

private fun parseMarkdownBlocks(raw: String): List<MdBlock> {
    val lines = raw.replace("\r\n", "\n").split('\n')
    val blocks = mutableListOf<MdBlock>()
    val paraBuf = mutableListOf<String>()

    fun flushPara() {
        if (paraBuf.isNotEmpty()) {
            blocks += MdBlock.Paragraph(paraBuf.joinToString("\n"))
            paraBuf.clear()
        }
    }

    var idx = 0
    while (idx < lines.size) {
        val line = lines[idx]
        val trimmed = line.trim()

        // Code fence ```lang
        if (trimmed.startsWith("```")) {
            flushPara()
            val lang = trimmed.removePrefix("```").trim()
            val codeLines = mutableListOf<String>()
            idx++
            while (idx < lines.size && !lines[idx].trim().startsWith("```")) {
                codeLines += lines[idx]
                idx++
            }
            blocks += MdBlock.CodeBlock(lang, codeLines.joinToString("\n"))
            if (idx < lines.size) idx++
            continue
        }

        if (trimmed.isEmpty()) {
            flushPara()
            idx++
            continue
        }

        // Divider --- or ***
        if (trimmed == "---" || trimmed == "***" || trimmed == "___") {
            flushPara()
            blocks += MdBlock.Divider
            idx++
            continue
        }

        // Heading # ...
        val hashCount = trimmed.takeWhile { it == '#' }.length
        if (hashCount in 1..6 && trimmed.getOrNull(hashCount) == ' ') {
            flushPara()
            blocks += MdBlock.Heading(hashCount, trimmed.substring(hashCount + 1).trim())
            idx++
            continue
        }

        // Table detection: | a | b | followed by |---|---|
        if (trimmed.startsWith("|") && idx + 1 < lines.size && isTableSeparator(lines[idx + 1])) {
            flushPara()
            val headers = splitTableRow(trimmed)
            val rows = mutableListOf<List<String>>()
            idx += 2
            while (idx < lines.size && lines[idx].trim().startsWith("|")) {
                rows += splitTableRow(lines[idx].trim())
                idx++
            }
            blocks += MdBlock.Table(headers, rows)
            continue
        }

        // Quote > ...
        if (trimmed.startsWith(">")) {
            flushPara()
            val quoteLines = mutableListOf<String>()
            while (idx < lines.size && lines[idx].trim().startsWith(">")) {
                quoteLines += lines[idx].trim().removePrefix(">").trimStart()
                idx++
            }
            blocks += MdBlock.Quote(quoteLines.joinToString("\n"))
            continue
        }

        // Unordered list - or *
        if ((trimmed.startsWith("- ") || trimmed.startsWith("* ")) && trimmed.length > 2) {
            flushPara()
            blocks += MdBlock.ListItem("•", trimmed.substring(2).trim())
            idx++
            continue
        }

        // Ordered list 1. ...
        val dotIdx = trimmed.indexOf(". ")
        if (dotIdx in 1..3 && trimmed.substring(0, dotIdx).all { it.isDigit() }) {
            flushPara()
            blocks += MdBlock.ListItem(trimmed.substring(0, dotIdx + 1), trimmed.substring(dotIdx + 2).trim())
            idx++
            continue
        }

        paraBuf += line
        idx++
    }
    flushPara()
    return blocks
}

private fun isTableSeparator(line: String): Boolean {
    val t = line.trim()
    if (!t.startsWith("|")) return false
    val cells = splitTableRow(t)
    return cells.isNotEmpty() && cells.all { cell ->
        val c = cell.trim().replace(":", "")
        c.isNotEmpty() && c.all { it == '-' }
    }
}

private fun splitTableRow(line: String): List<String> =
    line.trim().trim('|').split('|').map { it.trim() }

private data class MdFileLink(val label: String, val path: String)

private val MD_FILE_LINK_RE = Regex("!?\\[([^\\]]*)]\\(([^)\\s]+)\\)")

private fun extractAlpineFileLinks(source: String): List<MdFileLink> =
    MD_FILE_LINK_RE.findAll(source)
        .mapNotNull { match ->
            val path = normalizeAlpineUrl(match.groupValues[2])
            if (!isAlpineFilePath(path)) return@mapNotNull null
            val label = match.groupValues[1].trim().ifBlank {
                path.substringAfterLast('/').ifBlank { AppI18n.s("файл", "file") }
            }
            MdFileLink(label = label, path = path)
        }
        .distinctBy { it.path }
        .toList()

private fun isSingleFileLink(source: String): Boolean {
    val match = MD_FILE_LINK_RE.matchEntire(source.trim()) ?: return false
    return isAlpineFilePath(match.groupValues[2])
}

private fun normalizeAlpineUrl(raw: String): String {
    val trimmed = raw
        .trim()
        .removePrefix("<")
        .removeSuffix(">")
        .trim()
        .removePrefix("file://")
        .removePrefix("alpine://")
    return runCatching { Uri.decode(trimmed) }.getOrDefault(trimmed)
}

private fun isAlpineFilePath(raw: String): Boolean {
    val path = normalizeAlpineUrl(raw)
    return path.startsWith("/app_files/") ||
        path == "/app_files" ||
        path.startsWith("/sdcard/") ||
        path == "/sdcard" ||
        path.startsWith("/storage/emulated/0/") ||
        path.startsWith("/root/") ||
        path.startsWith("/home/") ||
        path.startsWith("/tmp/") ||
        path.startsWith("/opt/") ||
        path.startsWith("/var/")
}
