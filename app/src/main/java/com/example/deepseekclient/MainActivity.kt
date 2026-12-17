package com.example.deepseekclient

import android.graphics.Color as AndroidColor
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.lifecycle.ViewModelProvider
import com.example.deepseekclient.ui.AppI18n
import com.example.deepseekclient.ui.AuthScreen
import com.example.deepseekclient.ui.ChatScreen
import com.example.deepseekclient.ui.ChatViewModel
import com.example.deepseekclient.ui.DeepSeekTheme
import com.example.deepseekclient.ui.HCaptchaDialog
import com.example.deepseekclient.ui.LocalIsEnglish
import com.example.deepseekclient.ui.ShumeiCaptchaDialog
import com.example.deepseekclient.ui.SplashOverlay

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestHighestRefreshRate()
        val container = (application as DeepSeekApplication).container
        val viewModel = ViewModelProvider(this, ChatViewModel.factory(container))[ChatViewModel::class.java]

        setContent {
            val isDark = viewModel.isDarkTheme
            val baseDensity = LocalDensity.current
            val scaledDensity = remember(baseDensity, viewModel.uiScale) {
                Density(
                    density = baseDensity.density * viewModel.uiScale,
                    fontScale = baseDensity.fontScale
                )
            }
            val isEnglish = viewModel.isEnglishUi
            SideEffect {
                AppI18n.isEnglish = isEnglish
                val barStyle = if (isDark) {
                    SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                } else {
                    SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                }
                enableEdgeToEdge(statusBarStyle = barStyle, navigationBarStyle = barStyle)
            }

            CompositionLocalProvider(
                LocalDensity provides scaledDensity,
                LocalIsEnglish provides isEnglish
            ) {
                DeepSeekTheme(darkTheme = isDark) {
                Box(modifier = Modifier.fillMaxSize()) {
                    val activeAccount = viewModel.account
                    if (activeAccount == null || !activeAccount.authenticated) {
                        AuthScreen(
                            authRepo = container.authRepo,
                            shumeiStore = container.shumeiStore,
                            onSelectAppLanguage = viewModel::selectAppLanguage,
                            onRequestShumeiCaptcha = { region ->
                                container.shumeiCaptchaCoordinator.awaitVerification(
                                    region = region,
                                    deviceId = container.shumeiStore.read().deviceId
                                )
                            },
                            onAuthenticated = viewModel::onAuthenticated
                        )
                    } else {
                        ChatScreen(
                            viewModel = viewModel,
                            accountLabel = activeAccount.email ?: activeAccount.mobileNumber ?: activeAccount.userId,
                            onLogout = viewModel::logout
                        )
                    }
                    HCaptchaDialog(coordinator = container.hcaptchaCoordinator)
                    ShumeiCaptchaDialog(coordinator = container.shumeiCaptchaCoordinator)
                    SplashOverlay(visible = viewModel.showSplash) {
                        viewModel.dismissSplash()
                    }
                }
            }
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun requestHighestRefreshRate() {
        val activeDisplay = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            display
        } else {
            windowManager.defaultDisplay
        } ?: return
        val maxMode = activeDisplay.supportedModes.maxByOrNull { it.refreshRate } ?: return
        if (maxMode.refreshRate > 60f) {
            window.attributes = window.attributes.apply {
                preferredDisplayModeId = maxMode.modeId
                preferredRefreshRate = maxMode.refreshRate
            }
        }
    }
}
