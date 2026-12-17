package com.example.deepseekclient.ui

import android.annotation.SuppressLint
import android.graphics.Color as AndroidColor
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

enum class ArtifactKind(val badge: String) {
    HTML("HTML"),
    SVG("SVG")
}

object ArtifactDetector {
    fun detect(lang: String, code: String): ArtifactKind? {
        val normLang = lang.trim().lowercase()
        val head = code.trimStart().take(160).lowercase()
        return when {
            normLang in setOf("html", "htm", "xhtml") -> ArtifactKind.HTML
            normLang == "svg" -> ArtifactKind.SVG
            (normLang.isEmpty() || normLang == "xml") && head.startsWith("<svg") -> ArtifactKind.SVG
            normLang.isEmpty() && (head.startsWith("<!doctype html") || head.startsWith("<html")) -> ArtifactKind.HTML
            else -> null
        }
    }

    fun buildHtmlDocument(kind: ArtifactKind, code: String, isDark: Boolean): String {
        val bgHex = if (isDark) "#111111" else "#FAFAFA"
        val fgHex = if (isDark) "#EAEAEA" else "#171717"
        return when (kind) {
            ArtifactKind.SVG -> """
                <!DOCTYPE html>
                <html>
                <head>
                  <meta charset="utf-8"/>
                  <meta name="viewport" content="width=device-width,initial-scale=1"/>
                  <style>
                    html,body{margin:0;padding:12px;background:$bgHex;color:$fgHex;min-height:100%;box-sizing:border-box;display:flex;align-items:center;justify-content:center;}
                    svg{max-width:100%;height:auto;display:block;}
                  </style>
                </head>
                <body>$code</body>
                </html>
            """.trimIndent()
            ArtifactKind.HTML -> {
                val head = code.trimStart().take(160).lowercase()
                if (head.startsWith("<!doctype") || head.startsWith("<html")) {
                    code
                } else {
                    """
                    <!DOCTYPE html>
                    <html>
                    <head>
                      <meta charset="utf-8"/>
                      <meta name="viewport" content="width=device-width,initial-scale=1"/>
                      <style>
                        html,body{margin:0;padding:12px;background:$bgHex;color:$fgHex;font-family:-apple-system,Roboto,sans-serif;box-sizing:border-box;}
                      </style>
                    </head>
                    <body>$code</body>
                    </html>
                    """.trimIndent()
                }
            }
        }
    }
}

@Composable
fun ArtifactCodeBlock(
    kind: ArtifactKind,
    lang: String,
    code: String,
    isStreaming: Boolean
) {
    val du = MaterialTheme.deepUpgrade
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    var copied by remember { mutableStateOf(false) }
    var showPreview by remember(isStreaming) { mutableStateOf(!isStreaming) }
    var fullscreenOpen by remember { mutableStateOf(false) }

    LaunchedEffect(isStreaming) {
        if (!isStreaming) showPreview = true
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
                    .padding(start = 10.dp, end = 6.dp, top = 5.dp, bottom = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = lang.ifBlank { kind.badge },
                    color = du.textPrimary,
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Medium
                )
                Spacer(Modifier.weight(1f))
                ArtifactModeToggle(
                    showPreview = showPreview,
                    onSelectPreview = { showPreview = true },
                    onSelectCode = { showPreview = false }
                )
                IconButton(
                    onClick = { fullscreenOpen = true },
                    modifier = Modifier.size(28.dp)
                ) {
                    Icon(
                        imageVector = AppIcons.Fullscreen,
                        contentDescription = tr("На весь экран", "Fullscreen"),
                        tint = du.textMuted,
                        modifier = Modifier.size(14.dp)
                    )
                }
                IconButton(
                    onClick = {
                        clipboard.setText(AnnotatedString(code))
                        copied = true
                        scope.launch {
                            delay(1400)
                            copied = false
                        }
                    },
                    modifier = Modifier.size(28.dp)
                ) {
                    Icon(
                        imageVector = if (copied) AppIcons.Check else AppIcons.Copy,
                        contentDescription = tr("Копировать код", "Copy code"),
                        tint = if (copied) du.accentOk else du.textMuted,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
            HorizontalDivider(color = du.borderSubtle)

            val artifactEase = remember { CubicBezierEasing(0.16f, 1f, 0.3f, 1f) }
            AnimatedContent(
                targetState = showPreview,
                transitionSpec = {
                    (fadeIn(tween(220, easing = artifactEase)) togetherWith
                        fadeOut(tween(140, easing = artifactEase)))
                        .using(SizeTransform(clip = false))
                },
                label = "artifactMode"
            ) { preview ->
            if (preview) {
                SandboxedArtifactWebView(
                    kind = kind,
                    code = code,
                    isDark = du.isDark,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(276.dp)
                )
            } else {
                SelectionContainer {
                    Text(
                        text = code,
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
    }

    if (fullscreenOpen) {
        FullscreenArtifactDialog(
            kind = kind,
            title = lang.ifBlank { kind.badge },
            code = code,
            onDismiss = { fullscreenOpen = false }
        )
    }
}

@Composable
private fun ArtifactModeToggle(
    showPreview: Boolean,
    onSelectPreview: () -> Unit,
    onSelectCode: () -> Unit
) {
    val du = MaterialTheme.deepUpgrade
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(ThemeTokens.RadiusSm))
            .background(du.bgCode)
            .padding(2.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ArtifactToggleSegment(
            icon = AppIcons.Eye,
            label = tr("Превью", "Preview"),
            selected = showPreview,
            onClick = onSelectPreview
        )
        ArtifactToggleSegment(
            icon = AppIcons.Code,
            label = tr("Код", "Code"),
            selected = !showPreview,
            onClick = onSelectCode
        )
    }
}

@Composable
private fun ArtifactToggleSegment(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val du = MaterialTheme.deepUpgrade
    val easeOut = remember { CubicBezierEasing(0.16f, 1f, 0.3f, 1f) }
    val bgColor by animateColorAsState(
        targetValue = if (selected) du.bgSurfaceSub else du.bgCode,
        animationSpec = tween(180, easing = easeOut),
        label = "artifactSegBg"
    )
    val fgColor by animateColorAsState(
        targetValue = if (selected) du.textPrimary else du.textDim,
        animationSpec = tween(180, easing = easeOut),
        label = "artifactSegFg"
    )
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(5.dp))
            .background(bgColor)
            .clickable(onClick = onClick)
            .padding(horizontal = 7.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = fgColor,
            modifier = Modifier.size(12.dp)
        )
        Text(
            text = label,
            color = fgColor,
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
            softWrap = false
        )
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun SandboxedArtifactWebView(
    kind: ArtifactKind,
    code: String,
    isDark: Boolean,
    modifier: Modifier = Modifier
) {
    val htmlDoc = remember(kind, code, isDark) {
        ArtifactDetector.buildHtmlDocument(kind, code, isDark)
    }
    var lastLoadedHtml by remember { mutableStateOf<String?>(null) }

    AndroidView(
        modifier = modifier,
        factory = { context ->
            WebView(context).apply {
                setBackgroundColor(if (isDark) AndroidColor.parseColor("#111111") else AndroidColor.parseColor("#FAFAFA"))
                settings.apply {
                    javaScriptEnabled = true
                    domStorageEnabled = false
                    allowFileAccess = false
                    allowContentAccess = false
                    @Suppress("DEPRECATION")
                    allowFileAccessFromFileURLs = false
                    @Suppress("DEPRECATION")
                    allowUniversalAccessFromFileURLs = false
                    cacheMode = WebSettings.LOAD_NO_CACHE
                    useWideViewPort = true
                    loadWithOverviewMode = true
                    setSupportZoom(true)
                    builtInZoomControls = true
                    displayZoomControls = false
                }
                webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                        val url = request?.url?.toString().orEmpty()
                        return !url.startsWith("https://artifact.local/")
                    }
                }
                loadDataWithBaseURL("https://artifact.local/", htmlDoc, "text/html", "utf-8", null)
                lastLoadedHtml = htmlDoc
            }
        },
        update = { webView ->
            webView.setBackgroundColor(if (isDark) AndroidColor.parseColor("#111111") else AndroidColor.parseColor("#FAFAFA"))
            if (lastLoadedHtml != htmlDoc) {
                lastLoadedHtml = htmlDoc
                webView.loadDataWithBaseURL("https://artifact.local/", htmlDoc, "text/html", "utf-8", null)
            }
        }
    )
}

@Composable
private fun FullscreenArtifactDialog(
    kind: ArtifactKind,
    title: String,
    code: String,
    onDismiss: () -> Unit
) {
    val du = MaterialTheme.deepUpgrade
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    var showPreview by remember { mutableStateOf(true) }
    var copied by remember { mutableStateOf(false) }
    val alpha = remember { Animatable(0f) }
    val offsetY = remember { Animatable(28f) }
    val easeOut = remember { CubicBezierEasing(0.16f, 1f, 0.3f, 1f) }
    LaunchedEffect(Unit) {
        launch { alpha.animateTo(1f, tween(220, easing = easeOut)) }
        launch { offsetY.animateTo(0f, tween(240, easing = easeOut)) }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    this.alpha = alpha.value
                    this.translationY = offsetY.value
                },
            color = du.bgPage
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    IconButton(onClick = onDismiss, modifier = Modifier.size(36.dp)) {
                        Icon(
                            imageVector = AppIcons.ArrowBack,
                            contentDescription = tr("Закрыть", "Close"),
                            tint = du.textPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Text(
                        text = title.uppercase(),
                        color = du.textPrimary,
                        style = MaterialTheme.typography.titleSmall,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier.weight(1f)
                    )
                    ArtifactModeToggle(
                        showPreview = showPreview,
                        onSelectPreview = { showPreview = true },
                        onSelectCode = { showPreview = false }
                    )
                    IconButton(
                        onClick = {
                            clipboard.setText(AnnotatedString(code))
                            copied = true
                            scope.launch {
                                delay(1400)
                                copied = false
                            }
                        },
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(
                            imageVector = if (copied) AppIcons.Check else AppIcons.Copy,
                            contentDescription = tr("Копировать", "Copy"),
                            tint = if (copied) du.accentOk else du.textMuted,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
                HorizontalDivider(color = du.borderSubtle)
                AnimatedContent(
                    targetState = showPreview,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    transitionSpec = {
                        fadeIn(tween(220, easing = easeOut)) togetherWith
                            fadeOut(tween(140, easing = easeOut))
                    },
                    label = "fullscreenArtifactMode"
                ) { preview ->
                if (preview) {
                    SandboxedArtifactWebView(
                        kind = kind,
                        code = code,
                        isDark = du.isDark,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    SelectionContainer {
                        Text(
                            text = code,
                            color = du.textPrimary,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.5.sp,
                            lineHeight = 18.sp,
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .horizontalScroll(rememberScrollState())
                                .padding(14.dp)
                        )
                    }
                }
                }
            }
        }
    }
}
