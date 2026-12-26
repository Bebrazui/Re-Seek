package com.example.deepseekclient.ui

import android.annotation.SuppressLint
import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.ViewGroup
import android.webkit.ConsoleMessage
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.deepseekclient.data.AuthPrerequisiteMissing
import com.example.deepseekclient.data.DeepSeekSdkConfig
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

class InteractiveHCaptchaCoordinator(
    private val siteKey: String = DeepSeekSdkConfig.HCAPTCHA_SITE_KEY,
    private val locale: String = "ru"
) {
    var isVisible by mutableStateOf(false)
        private set
    private var activeRqData by mutableStateOf<String?>(null)
    private var pending: CompletableDeferred<String>? = null

    suspend fun awaitToken(rqData: String? = null): String = withContext(Dispatchers.Main.immediate) {
        pending?.cancel()
        activeRqData = rqData?.takeIf { it.isNotBlank() }
        val deferred = CompletableDeferred<String>()
        pending = deferred
        isVisible = true
        try {
            deferred.await()
        } finally {
            isVisible = false
            activeRqData = null
            if (pending === deferred) pending = null
        }
    }

    internal fun onSuccess(token: String) {
        pending?.complete(token)
        isVisible = false
    }

    internal fun onFailure(reason: String) {
        pending?.completeExceptionally(AuthPrerequisiteMissing(reason))
        isVisible = false
    }

    internal fun onCancel() {
        pending?.completeExceptionally(AuthPrerequisiteMissing(AppI18n.s("Проверка hCaptcha отменена", "hCaptcha verification cancelled")))
        isVisible = false
    }

    internal fun currentSiteKey(): String = siteKey
    internal fun currentLocale(): String = locale
    internal fun currentRqData(): String? = activeRqData
}

private class HCaptchaJsBridge(
    private val mainHandler: Handler,
    private val siteKey: String,
    private val locale: String,
    private val rqData: String?,
    private val onLoaded: () -> Unit,
    private val onPass: (String) -> Unit,
    private val onError: (Int) -> Unit
) {
    @JavascriptInterface
    fun getConfig(): String = JSONObject()
        .put("siteKey", siteKey)
        .put("locale", locale)
        .put("size", "normal")
        .put("orientation", "portrait")
        .put("theme", "light")
        .put("sentry", false)
        .put("jsSrc", "https://js.hcaptcha.com/1/api.js")
        .put("host", "$siteKey.android-sdk.hcaptcha.com")
        .apply { if (!rqData.isNullOrBlank()) put("rqdata", rqData) }
        .toString()

    @JavascriptInterface
    fun onLoaded() {
        mainHandler.post { onLoaded.invoke() }
    }

    @JavascriptInterface
    fun onOpen() {
        mainHandler.post { onLoaded.invoke() }
    }

    @JavascriptInterface
    fun onPass(token: String) {
        mainHandler.post { onPass.invoke(token) }
    }

    @JavascriptInterface
    fun onError(code: Int) {
        mainHandler.post { onError.invoke(code) }
    }
}

@Composable
internal fun CaptchaDialogFrame(
    title: String,
    loading: Boolean,
    error: String?,
    onDismiss: () -> Unit,
    content: @Composable () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth().padding(ThemeTokens.SpacingMd),
            shape = RoundedCornerShape(ThemeTokens.RadiusLg),
            color = colors.surface
        ) {
            Column(modifier = Modifier.padding(ThemeTokens.SpacingMd)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onSurface
                    )
                    TextButton(onClick = onDismiss) {
                        Text(tr("Отмена", "Cancel"))
                    }
                }
                if (loading) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(ThemeTokens.SpacingSm))
                }
                error?.let { msg ->
                    Text(
                        text = msg,
                        color = colors.error,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(bottom = ThemeTokens.SpacingSm)
                    )
                }
                Box(modifier = Modifier.fillMaxWidth().height(ThemeTokens.CaptchaHeight)) {
                    content()
                }
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun HCaptchaDialog(coordinator: InteractiveHCaptchaCoordinator) {
    if (!coordinator.isVisible) return

    var loading by remember { mutableStateOf(true) }
    var webError by remember { mutableStateOf<String?>(null) }
    val siteKey = coordinator.currentSiteKey()
    val hostUrl = "https://$siteKey.android-sdk.hcaptcha.com"

    CaptchaDialogFrame(
        title = tr("Проверка безопасности", "Security check"),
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
                    settings.loadWithOverviewMode = true
                    settings.cacheMode = WebSettings.LOAD_DEFAULT
                    settings.setGeolocationEnabled(false)
                    settings.allowFileAccess = false
                    settings.allowContentAccess = false
                    webChromeClient = object : WebChromeClient() {
                        override fun onConsoleMessage(msg: ConsoleMessage): Boolean {
                            Log.d("DeepSeekCaptcha", "hCaptcha JS [${msg.messageLevel()}]: ${msg.message()}")
                            return true
                        }
                    }
                    webViewClient = object : WebViewClient() {
                        override fun onReceivedError(
                            view: WebView?,
                            request: WebResourceRequest?,
                            error: WebResourceError?
                        ) {
                            Log.w(
                                "DeepSeekCaptcha",
                                "hCaptcha WebView error code=${error?.errorCode} desc=${error?.description} main=${request?.isForMainFrame}"
                            )
                            if (request?.isForMainFrame == true) {
                                loading = false
                                webError = AppI18n.s(
                                    "Не удалось загрузить виджет проверки (${error?.description ?: "сеть"})",
                                    "Failed to load verification widget (${error?.description ?: "network"})"
                                )
                            }
                        }
                    }
                    val bridge = HCaptchaJsBridge(
                        mainHandler = Handler(Looper.getMainLooper()),
                        siteKey = siteKey,
                        locale = coordinator.currentLocale(),
                        rqData = coordinator.currentRqData(),
                        onLoaded = {
                            Log.i("DeepSeekCaptcha", "hCaptcha loaded")
                            loading = false
                        },
                        onPass = { token ->
                            Log.i("DeepSeekCaptcha", "hCaptcha passed tokenLen=${token.length}")
                            coordinator.onSuccess(token)
                        },
                        onError = { code ->
                            Log.w("DeepSeekCaptcha", "hCaptcha error code=$code")
                            loading = false
                            if (code == 30) {
                                coordinator.onCancel()
                            } else {
                                coordinator.onFailure(
                                    AppI18n.s("Ошибка проверки hCaptcha (код $code)", "hCaptcha error (code $code)")
                                )
                            }
                        }
                    )
                    addJavascriptInterface(bridge, "JSInterface")
                    loadDataWithBaseURL(null, HCAPTCHA_HTML, "text/html", "UTF-8", null)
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

private const val HCAPTCHA_HTML = """<!DOCTYPE HTML>
<html lang="ru">
<head>
  <meta charset="utf-8"/>
  <meta name="viewport" content="width=device-width, initial-scale=1, user-scalable=no"/>
  <style>
    * { padding: 0; margin: 0; box-sizing: border-box; }
    html, body { width: 100%; height: 100%; background: transparent; }
    body { display: flex; align-items: center; justify-content: center; }
    #hcaptcha-container { display: flex; justify-content: center; }
  </style>
</head>
<body>
<div id="hcaptcha-container"></div>
<script type="text/javascript">
  var BridgeObject = window.JSInterface;
  var bridgeConfig = JSON.parse(BridgeObject.getConfig());
  var hCaptchaID = null;
  function onHcaptchaLoaded() {
    try {
      hCaptchaID = hcaptcha.render('hcaptcha-container', {
        sitekey: bridgeConfig.siteKey,
        size: bridgeConfig.size,
        theme: bridgeConfig.theme,
        callback: function(token) { BridgeObject.onPass(token); },
        'chalexpired-callback': function() { BridgeObject.onError(15); },
        'close-callback': function() { BridgeObject.onError(30); },
        'error-callback': function(err) {
          switch (err) {
            case 'rate-limited': BridgeObject.onError(31); break;
            case 'network-error': BridgeObject.onError(7); break;
            case 'invalid-data': BridgeObject.onError(8); break;
            case 'challenge-error': BridgeObject.onError(9); break;
            case 'internal-error': BridgeObject.onError(10); break;
            default: console.error(err); BridgeObject.onError(29); break;
          }
        },
        'open-callback': function() { BridgeObject.onOpen(); }
      });
      if (bridgeConfig.rqdata) {
        hcaptcha.setData(hCaptchaID, { rqdata: bridgeConfig.rqdata });
      }
      BridgeObject.onLoaded();
    } catch (e) {
      BridgeObject.onError(29);
    }
  }
  (function() {
    var src = bridgeConfig.jsSrc + '?render=explicit&onload=onHcaptchaLoaded&recaptchacompat=off&hl='
      + encodeURIComponent(bridgeConfig.locale)
      + '&host=' + encodeURIComponent(bridgeConfig.host);
    var s = document.createElement('script');
    s.async = true;
    s.src = src;
    s.onerror = function() { BridgeObject.onError(7); };
    document.head.appendChild(s);
  })();
</script>
</body>
</html>"""
