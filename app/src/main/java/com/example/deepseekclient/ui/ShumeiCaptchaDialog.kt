package com.example.deepseekclient.ui

import android.annotation.SuppressLint
import android.graphics.Color
import android.net.Uri
import android.util.Log
import android.view.ViewGroup
import android.webkit.ConsoleMessage
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import com.example.deepseekclient.data.AuthPrerequisiteMissing
import com.example.deepseekclient.data.DeepSeekSdkConfig
import com.example.deepseekclient.data.ShumeiVerification
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * Interactive Shumei slider captcha coordinator matching SmCaptchaWebView (`sha.java` / `rha.java`).
 * Resolves a genuine `(region, rid)` from `castatic.fengkongcloud.com` / `castatic-xjp.fengkongcloud.com`.
 */
class InteractiveShumeiCaptchaCoordinator {
    var isVisible by mutableStateOf(false)
        private set
    private var activeRegion by mutableStateOf("GLOBAL")
    private var activeDeviceId by mutableStateOf("")
    private var pending: CompletableDeferred<ShumeiVerification>? = null

    suspend fun awaitVerification(region: String = "GLOBAL", deviceId: String = ""): ShumeiVerification =
        withContext(Dispatchers.Main.immediate) {
            pending?.cancel()
            val normalizedRegion = if (region.equals("SG", ignoreCase = true)) "SG" else "GLOBAL"
            activeRegion = normalizedRegion
            activeDeviceId = deviceId.trim()
            val deferred = CompletableDeferred<ShumeiVerification>()
            pending = deferred
            isVisible = true
            try {
                deferred.await()
            } finally {
                isVisible = false
                if (pending === deferred) pending = null
            }
        }

    internal fun currentRegion(): String = activeRegion
    internal fun currentDeviceId(): String = activeDeviceId

    internal fun onResult(rid: String) {
        pending?.complete(ShumeiVerification(region = activeRegion, rid = rid))
        isVisible = false
    }

    internal fun onFailure(reason: String) {
        pending?.completeExceptionally(AuthPrerequisiteMissing(reason))
        isVisible = false
    }

    internal fun onCancel() {
        pending?.completeExceptionally(AuthPrerequisiteMissing(AppI18n.s("Проверка Shumei отменена", "Shumei verification cancelled")))
        isVisible = false
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun ShumeiCaptchaDialog(coordinator: InteractiveShumeiCaptchaCoordinator) {
    if (!coordinator.isVisible) return

    var loading by remember { mutableStateOf(true) }
    var webError by remember { mutableStateOf<String?>(null) }
    val region = coordinator.currentRegion()
    val deviceId = coordinator.currentDeviceId()
    val captchaUrl = if (region == "SG") {
        "https://castatic-xjp.fengkongcloud.com/pr/v1.0.4/index.html"
    } else {
        "https://castatic.fengkongcloud.com/pr/v1.0.4/index.html"
    }

    CaptchaDialogFrame(
        title = tr("Проверка Shumei", "Shumei verification"),
        loading = loading,
        error = webError,
        onDismiss = { coordinator.onCancel() }
    ) {
        var webViewRef by remember { mutableStateOf<WebView?>(null) }
        AndroidView(
            modifier = Modifier.fillMaxWidth().height(ThemeTokens.CaptchaHeight),
            factory = { ctx ->
                val wv = WebView(ctx).apply {
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                    setBackgroundColor(Color.TRANSPARENT)
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.cacheMode = WebSettings.LOAD_NO_CACHE
                    settings.allowFileAccess = false
                    settings.allowContentAccess = false
                    settings.setGeolocationEnabled(false)
                    settings.javaScriptCanOpenWindowsAutomatically = true
                    settings.loadsImagesAutomatically = true
                    isHorizontalScrollBarEnabled = false
                    isVerticalScrollBarEnabled = false
                    webChromeClient = object : WebChromeClient() {
                        override fun onConsoleMessage(msg: ConsoleMessage): Boolean {
                            Log.d("DeepSeekCaptcha", "Shumei JS [${msg.messageLevel()}]: ${msg.message()}")
                            return true
                        }
                    }
                    webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(
                            view: WebView?,
                            request: WebResourceRequest?
                        ): Boolean {
                            val uri = request?.url ?: return false
                            return handleShumeiScheme(
                                webView = view,
                                uri = uri,
                                region = region,
                                deviceId = deviceId,
                                onReady = {
                                    Log.i("DeepSeekCaptcha", "Shumei ready region=$region")
                                    loading = false
                                },
                                onSuccess = { rid ->
                                    Log.i("DeepSeekCaptcha", "Shumei passed ridLen=${rid.length}")
                                    coordinator.onResult(rid)
                                },
                                onClose = {
                                    Log.i("DeepSeekCaptcha", "Shumei closed")
                                    coordinator.onCancel()
                                },
                                onError = { code ->
                                    Log.w("DeepSeekCaptcha", "Shumei error code=$code")
                                    loading = false
                                    coordinator.onFailure("${AppI18n.s("Ошибка капчи Shumei (код", "Shumei captcha error (code")} $code)")
                                }
                            )
                        }

                        override fun onReceivedError(
                            view: WebView?,
                            request: WebResourceRequest?,
                            error: WebResourceError?
                        ) {
                            if (request?.isForMainFrame == true) {
                                loading = false
                                webError = AppI18n.s("Не удалось загрузить Shumei-капчу", "Failed to load Shumei captcha")
                            }
                        }
                    }
                    loadUrl(captchaUrl)
                }
                webViewRef = wv
                wv
            }
        )
        DisposableEffect(Unit) {
            onDispose { webViewRef?.destroy() }
        }
    }
}

private fun handleShumeiScheme(
    webView: WebView?,
    uri: Uri,
    region: String,
    deviceId: String,
    onReady: () -> Unit,
    onSuccess: (String) -> Unit,
    onClose: () -> Unit,
    onError: (Int) -> Unit
): Boolean {
    if (uri.scheme != "shumei") return false
    when (uri.authority) {
        "requestnativeparams" -> {
            val payload = buildNativeParamsJson(region, deviceId)
            val escaped = payload.replace("'", "\\'")
            webView?.evaluateJavascript("deliverNativeParams('$escaped')", null)
            return true
        }
        "onresult" -> {
            val rawData = uri.getQueryParameter("data") ?: return true
            try {
                val root = JSONObject(rawData)
                val method = root.optString("method")
                val body = if (root.has("content")) root.optJSONObject("content") ?: root else root
                when (method) {
                    "onInit", "onReady" -> onReady()
                    "onClose" -> onClose()
                    "onError" -> onError(body.optInt("code", 1006))
                    "onSuccess" -> {
                        val pass = body.optBoolean("pass", false)
                        val rid = body.optString("rid")
                        if (pass && rid.isNotBlank()) {
                            onSuccess(rid)
                        }
                    }
                }
            } catch (_: Exception) {
                onError(1006)
            }
            return true
        }
    }
    return true
}

private fun buildNativeParamsJson(region: String, deviceId: String): String {
    val isSg = region == "SG"
    val domain = if (isSg) "captcha-xjp.fengkongcloud.com" else "captcha.fengkongcloud.com"
    val data = JSONObject()
        .put("os", "android")
        .put("sdkver", "1.5.1")
        .apply {
            if (deviceId.isNotBlank()) put("deviceId", deviceId)
        }
    return JSONObject()
        .put("organization", DeepSeekSdkConfig.SHUMEI_ORGANIZATION)
        .put("appId", "overseas")
        .put("mode", "slide")
        .put("https", true)
        .put("lang", "en")
        .put("domains", JSONArray().put(domain))
        .put("captchaUuid", UUID.randomUUID().toString())
        .put("data", data)
        .toString()
}
