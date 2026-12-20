package com.example.deepseekclient.assist

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.service.voice.VoiceInteractionService
import android.service.voice.VoiceInteractionSession
import android.service.voice.VoiceInteractionSessionService
import android.view.View
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.example.deepseekclient.DeepSeekApplication
import com.example.deepseekclient.MainActivity
import com.example.deepseekclient.ui.AppI18n
import com.example.deepseekclient.ui.DeepSeekTheme
import com.example.deepseekclient.ui.LocalIsEnglish
import com.example.deepseekclient.widget.ReSeekWidgetActions

class ReSeekVoiceInteractionService : VoiceInteractionService()

class ReSeekVoiceInteractionSessionService : VoiceInteractionSessionService() {
    override fun onNewSession(args: Bundle?): VoiceInteractionSession =
        ReSeekVoiceInteractionSession(this)
}

/**
 * Renders the floating assistant directly inside Android's native TYPE_VOICE_INTERACTION window
 * so invoking Re:seek as the Digital Assistant never plays an Activity launch animation.
 */
class ReSeekVoiceInteractionSession(
    private val appContext: Context
) : VoiceInteractionSession(appContext) {
    private val owner = SessionComposeOwner()
    private val showNonce = mutableIntStateOf(0)
    private val hostVisible = mutableStateOf(false)

    override fun onCreate() {
        super.onCreate()
        owner.onCreate()
    }

    override fun onCreateContentView(): View {
        val container = (appContext.applicationContext as DeepSeekApplication).container
        val isDark = container.uiPrefs.isDarkTheme()
        val isEnglish = AppI18n.resolveIsEnglish(container.uiPrefs.appLanguage())
        AppI18n.isEnglish = isEnglish

        return ComposeView(appContext).apply {
            setViewTreeLifecycleOwner(owner)
            setViewTreeViewModelStoreOwner(owner)
            setViewTreeSavedStateRegistryOwner(owner)
            setContent {
                CompositionLocalProvider(LocalIsEnglish provides isEnglish) {
                    DeepSeekTheme(darkTheme = isDark) {
                        AssistOverlayContent(
                            replayKey = showNonce.intValue,
                            hostVisible = hostVisible.value,
                            onOpenFullApp = { sessionId, widgetAction ->
                                openMainApp(sessionId, widgetAction)
                                hide()
                            },
                            onClose = { hide() }
                        )
                    }
                }
            }
        }
    }

    override fun onShow(args: Bundle?, showFlags: Int) {
        super.onShow(args, showFlags)
        owner.onResume()
        showNonce.intValue++
        hostVisible.value = true
    }

    override fun onHide() {
        hostVisible.value = false
        super.onHide()
        owner.onPause()
    }

    override fun onDestroy() {
        owner.onDestroy()
        super.onDestroy()
    }

    private fun openMainApp(sessionId: String?, widgetAction: String?) {
        val intent = Intent(appContext, MainActivity::class.java).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP
            )
            if (!sessionId.isNullOrBlank()) {
                putExtra(AssistOverlayActivity.EXTRA_OPEN_SESSION_ID, sessionId)
            }
            if (!widgetAction.isNullOrBlank()) {
                putExtra(ReSeekWidgetActions.EXTRA_ACTION, widgetAction)
            }
        }
        runCatching { appContext.startActivity(intent) }
    }
}

private class SessionComposeOwner : LifecycleOwner, ViewModelStoreOwner, SavedStateRegistryOwner {
    private val lifecycleRegistry = LifecycleRegistry(this)
    private val savedStateController = SavedStateRegistryController.create(this)
    override val viewModelStore: ViewModelStore = ViewModelStore()
    override val lifecycle: Lifecycle get() = lifecycleRegistry
    override val savedStateRegistry: SavedStateRegistry get() = savedStateController.savedStateRegistry

    fun onCreate() {
        savedStateController.performRestore(null)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_START)
    }

    fun onResume() {
        if (lifecycleRegistry.currentState != Lifecycle.State.RESUMED) {
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
        }
    }

    fun onPause() {
        if (lifecycleRegistry.currentState == Lifecycle.State.RESUMED) {
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
        }
    }

    fun onDestroy() {
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        viewModelStore.clear()
    }
}
