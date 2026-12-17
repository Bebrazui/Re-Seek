package com.example.deepseekclient.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.example.deepseekclient.data.AuthOperationResult
import com.example.deepseekclient.data.CaptchaMethod
import com.example.deepseekclient.data.CreateSmsCodePayload
import com.example.deepseekclient.data.DeepSeekAuthRepository
import com.example.deepseekclient.data.DeepSeekLoginOutcome
import com.example.deepseekclient.data.DeepSeekLoginResult
import com.example.deepseekclient.data.EmailRegistration
import com.example.deepseekclient.data.ShumeiPreferencesStore
import com.example.deepseekclient.data.ShumeiState
import com.example.deepseekclient.data.ShumeiVerification
import kotlinx.coroutines.launch
import java.util.Locale

private enum class AuthTab {
    EMAIL,
    PHONE,
    SMS;

    fun label(isEnglish: Boolean): String = when (this) {
        EMAIL -> if (isEnglish) "Email" else "Почта"
        PHONE -> if (isEnglish) "Phone" else "Телефон"
        SMS -> if (isEnglish) "SMS" else "Код SMS"
    }
}

@Composable
fun AuthScreen(
    authRepo: DeepSeekAuthRepository,
    shumeiStore: ShumeiPreferencesStore,
    onSelectAppLanguage: (AppLanguage) -> Unit = {},
    onRequestShumeiCaptcha: (suspend (region: String) -> ShumeiVerification)? = null,
    onAuthenticated: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val du = MaterialTheme.deepUpgrade
    val isEnglish = LocalIsEnglish.current
    val initialShumei = remember { shumeiStore.read() }

    var selectedTab by rememberSaveable { mutableStateOf(AuthTab.EMAIL) }
    var registerMode by rememberSaveable { mutableStateOf(false) }
    var email by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var areaCode by rememberSaveable { mutableStateOf("+7") }
    var mobile by rememberSaveable { mutableStateOf("") }
    var smsCode by rememberSaveable { mutableStateOf("") }
    var regCode by rememberSaveable { mutableStateOf("") }
    val defaultRegion = remember { Locale.getDefault().country.ifBlank { "RU" } }

    var shumeiDeviceId by rememberSaveable {
        mutableStateOf(shumeiStore.sdkDeviceIdOrNull() ?: initialShumei.deviceId)
    }
    var shumeiRegion by rememberSaveable { mutableStateOf(initialShumei.region) }
    var shumeiRid by rememberSaveable { mutableStateOf(initialShumei.rid) }
    var sdkInitFailed by rememberSaveable { mutableStateOf(false) }

    var mfaSessionId by rememberSaveable { mutableStateOf<String?>(null) }
    var mfaChallenge by rememberSaveable { mutableStateOf<String?>(null) }
    var mfaOtpRequestedSession by rememberSaveable { mutableStateOf<String?>(null) }
    var mfaCode by rememberSaveable { mutableStateOf("") }
    var busy by rememberSaveable { mutableStateOf(false) }
    var errorMsg by rememberSaveable { mutableStateOf<String?>(null) }
    var infoMsg by rememberSaveable { mutableStateOf<String?>(null) }

    fun persistShumei() {
        shumeiStore.save(ShumeiState(shumeiDeviceId, shumeiRegion, shumeiRid))
    }

    suspend fun initShumeiSdkIfNeeded(force: Boolean = false) {
        if (!force && shumeiDeviceId.isNotBlank()) return
        sdkInitFailed = false
        shumeiStore.initializeOfficialSdk()
            .onSuccess { id ->
                shumeiDeviceId = id
                sdkInitFailed = false
                persistShumei()
            }
            .onFailure { err ->
                sdkInitFailed = shumeiDeviceId.isBlank()
                if (sdkInitFailed) {
                    errorMsg = err.message ?: AppI18n.s(
                        "Не удалось инициализировать защиту входа",
                        "Failed to initialize login security"
                    )
                }
            }
    }

    LaunchedEffect(Unit) {
        initShumeiSdkIfNeeded(force = false)
    }

    fun handleLoginResult(result: DeepSeekLoginResult) {
        when (val out = result.outcome) {
            is DeepSeekLoginOutcome.Authenticated -> onAuthenticated()
            is DeepSeekLoginOutcome.MfaRequired ->
                errorMsg = AppI18n.s(
                    "Требуется дополнительное подтверждение (HTTP ${result.statusCode})",
                    "Additional verification required (HTTP ${result.statusCode})"
                )
            is DeepSeekLoginOutcome.MfaCodeRequired -> {
                mfaSessionId = out.mfaSessionId
                mfaChallenge = null
                infoMsg = AppI18n.s("Отправляем код подтверждения…", "Sending verification code…")
            }
            is DeepSeekLoginOutcome.MfaSignatureRequired -> {
                mfaSessionId = out.mfaSessionId
                mfaChallenge = out.mfaChallenge
                infoMsg = AppI18n.s(
                    "Подтвердите вход устройством или одноразовым кодом",
                    "Confirm login with device key or one-time code"
                )
            }
            is DeepSeekLoginOutcome.Rejected ->
                errorMsg = out.message ?: AppI18n.s(
                    "Ошибка входа (HTTP ${result.statusCode}, код ${out.bizCode ?: "-"})",
                    "Sign-in error (HTTP ${result.statusCode}, code ${out.bizCode ?: "-"})"
                )
        }
    }

    fun handleOpResult(result: AuthOperationResult, successMessage: String, onSuccess: () -> Unit = {}) {
        if (result.successful) {
            infoMsg = successMessage
            onSuccess()
        } else {
            errorMsg = result.message ?: AppI18n.s(
                "Запрос отклонён (HTTP ${result.statusCode}, код ${result.bizCode ?: "-"})",
                "Request rejected (HTTP ${result.statusCode}, code ${result.bizCode ?: "-"})"
            )
        }
    }

    fun runTask(block: suspend () -> Unit) {
        scope.launch {
            busy = true
            errorMsg = null
            infoMsg = null
            if (shumeiDeviceId.isBlank()) {
                initShumeiSdkIfNeeded(force = true)
            } else {
                persistShumei()
            }
            try {
                block()
            } catch (e: Exception) {
                errorMsg = e.message ?: AppI18n.s("Сетевая ошибка", "Network error")
            } finally {
                busy = false
            }
        }
    }

    suspend fun requestMfaCodeWithFallback(sessionId: String) {
        val first = authRepo.createMfaVerificationCode(sessionId, CaptchaMethod.NONE)
        val needsCaptcha = !first.successful && (
            first.bizCode == 2 ||
                first.message?.contains("RECAPTCHA", ignoreCase = true) == true ||
                first.message?.contains("CAPTCHA", ignoreCase = true) == true
            )
        val sentMsg = AppI18n.s(
            "Одноразовый код отправлен на почту или телефон",
            "One-time code sent to email or phone"
        )
        if (needsCaptcha) {
            infoMsg = AppI18n.s("Подтвердите проверку для отправки кода", "Complete check to send code")
            handleOpResult(
                authRepo.createMfaVerificationCode(sessionId, CaptchaMethod.HCAPTCHA),
                sentMsg
            )
        } else {
            handleOpResult(first, sentMsg)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(du.bgPage)
    ) {
        Row(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .clip(RoundedCornerShape(ThemeTokens.RadiusPill))
                .background(du.bgSurface)
                .clickable {
                    onSelectAppLanguage(if (isEnglish) AppLanguage.RU else AppLanguage.EN)
                }
                .padding(horizontal = 11.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                imageVector = AppIcons.Globe,
                contentDescription = tr("Язык приложения", "App language"),
                tint = du.textMuted,
                modifier = Modifier.size(13.dp)
            )
            Text(
                text = if (isEnglish) "English" else "Русский",
                color = du.textBody,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Medium
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime).only(WindowInsetsSides.Bottom))
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AuthBrandMark()
                Text(
                    text = if (registerMode) tr("Создать аккаунт", "Create account") else tr("Вход в Re:seek", "Sign in to Re:seek"),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = du.textPrimary
                )
                Text(
                    text = if (mfaSessionId != null) {
                        tr("Подтверждение аккаунта DeepSeek", "Verify DeepSeek account")
                    } else if (registerMode) {
                        tr("Регистрация нового аккаунта DeepSeek", "Register a new DeepSeek account")
                    } else {
                        tr("Используйте аккаунт DeepSeek", "Use your DeepSeek account")
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = du.textMuted
                )
            }

            Spacer(Modifier.height(20.dp))

            val authEase = remember { CubicBezierEasing(0.16f, 1f, 0.3f, 1f) }
            AnimatedVisibility(
                visible = busy,
                enter = fadeIn(tween(180, easing = authEase)) + expandVertically(tween(200, easing = authEase)),
                exit = fadeOut(tween(140, easing = authEase)) + shrinkVertically(tween(160, easing = authEase))
            ) {
                Column {
                    LinearProgressIndicator(
                        color = du.textPrimary,
                        trackColor = du.bgCode,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(2.dp)
                            .clip(RoundedCornerShape(1.dp))
                    )
                    Spacer(Modifier.height(12.dp))
                }
            }

            AnimatedVisibility(
                visible = errorMsg != null,
                enter = fadeIn(tween(200, easing = authEase)) + expandVertically(tween(220, easing = authEase)),
                exit = fadeOut(tween(140, easing = authEase)) + shrinkVertically(tween(160, easing = authEase))
            ) {
                Column {
                    AuthStatusBanner(text = errorMsg.orEmpty(), isError = true)
                    if (sdkInitFailed) {
                        Spacer(Modifier.height(8.dp))
                        AuthSecondaryButton(
                            label = tr("Повторить инициализацию", "Retry initialization"),
                            enabled = !busy,
                            onClick = { runTask { initShumeiSdkIfNeeded(force = true) } }
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                }
            }

            AnimatedVisibility(
                visible = infoMsg != null,
                enter = fadeIn(tween(200, easing = authEase)) + expandVertically(tween(220, easing = authEase)),
                exit = fadeOut(tween(140, easing = authEase)) + shrinkVertically(tween(160, easing = authEase))
            ) {
                Column {
                    AuthStatusBanner(text = infoMsg.orEmpty(), isError = false)
                    Spacer(Modifier.height(12.dp))
                }
            }

            val activeMfaSession = mfaSessionId
            val activeMfaChallenge = mfaChallenge
            LaunchedEffect(activeMfaSession) {
                if (activeMfaSession != null && activeMfaChallenge == null && mfaOtpRequestedSession != activeMfaSession) {
                    mfaOtpRequestedSession = activeMfaSession
                    runTask { requestMfaCodeWithFallback(activeMfaSession) }
                }
            }

            AnimatedContent(
                targetState = activeMfaSession != null,
                transitionSpec = {
                    (fadeIn(tween(220, easing = authEase)) togetherWith
                        fadeOut(tween(150, easing = authEase)))
                        .using(SizeTransform(clip = false))
                },
                label = "authMfaMode"
            ) { isMfa ->
            if (isMfa && activeMfaSession != null) {
                MfaCard(
                    hasChallenge = activeMfaChallenge != null,
                    code = mfaCode,
                    onCodeChange = { mfaCode = it },
                    busy = busy,
                    onVerifySignature = {
                        val challenge = activeMfaChallenge ?: return@MfaCard
                        runTask {
                            handleLoginResult(authRepo.verifyMfaSignature(activeMfaSession, challenge))
                        }
                    },
                    onResendCode = {
                        runTask { requestMfaCodeWithFallback(activeMfaSession) }
                    },
                    onConfirmCode = {
                        runTask {
                            handleLoginResult(authRepo.checkMfaVerificationCode(activeMfaSession, mfaCode.trim()))
                        }
                    },
                    onBack = {
                        mfaSessionId = null
                        mfaChallenge = null
                        mfaOtpRequestedSession = null
                        mfaCode = ""
                    }
                )
            } else {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(ThemeTokens.RadiusXl),
                    color = du.bgSurface,
                    border = BorderStroke(1.dp, du.borderSubtle)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        if (!registerMode) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(ThemeTokens.RadiusMd))
                                    .background(du.bgCode)
                                    .padding(3.dp),
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                AuthTab.entries.forEach { tab ->
                                    val selected = selectedTab == tab
                                    val tabBg by animateColorAsState(
                                        targetValue = if (selected) du.bgSurfaceSub else du.bgCode,
                                        animationSpec = tween(180, easing = authEase),
                                        label = "authTabBg"
                                    )
                                    val tabFg by animateColorAsState(
                                        targetValue = if (selected) du.textPrimary else du.textMuted,
                                        animationSpec = tween(180, easing = authEase),
                                        label = "authTabFg"
                                    )
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(ThemeTokens.RadiusSm))
                                            .background(tabBg)
                                            .clickable {
                                                selectedTab = tab
                                                errorMsg = null
                                                infoMsg = null
                                            }
                                            .padding(vertical = 8.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = tab.label(isEnglish),
                                            color = tabFg,
                                            style = MaterialTheme.typography.labelLarge,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                }
                            }

                            AnimatedContent(
                                targetState = selectedTab,
                                transitionSpec = {
                                    (fadeIn(tween(200, easing = authEase)) togetherWith
                                        fadeOut(tween(140, easing = authEase)))
                                        .using(SizeTransform(clip = false))
                                },
                                label = "authTabContent"
                            ) { currentTab ->
                            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            when (currentTab) {
                                AuthTab.EMAIL -> {
                                    AuthTextField(
                                        value = email,
                                        onValueChange = { email = it },
                                        placeholder = tr("Электронная почта", "Email"),
                                        keyboardType = KeyboardType.Email,
                                        imeAction = ImeAction.Next
                                    )
                                    AuthTextField(
                                        value = password,
                                        onValueChange = { password = it },
                                        placeholder = tr("Пароль", "Password"),
                                        isPassword = true,
                                        keyboardType = KeyboardType.Password,
                                        imeAction = ImeAction.Done
                                    )
                                    AuthPrimaryButton(
                                        label = tr("Войти", "Sign in"),
                                        enabled = !busy && email.isNotBlank() && password.isNotBlank(),
                                        onClick = {
                                            runTask {
                                                handleLoginResult(authRepo.loginEmailPassword(email.trim(), password))
                                            }
                                        }
                                    )
                                }

                                AuthTab.PHONE -> {
                                    PhoneRow(
                                        areaCode = areaCode,
                                        onAreaCodeChange = { areaCode = it },
                                        mobile = mobile,
                                        onMobileChange = { mobile = it }
                                    )
                                    AuthTextField(
                                        value = password,
                                        onValueChange = { password = it },
                                        placeholder = tr("Пароль", "Password"),
                                        isPassword = true,
                                        keyboardType = KeyboardType.Password,
                                        imeAction = ImeAction.Done
                                    )
                                    AuthPrimaryButton(
                                        label = tr("Войти", "Sign in"),
                                        enabled = !busy && mobile.isNotBlank() && password.isNotBlank(),
                                        onClick = {
                                            runTask {
                                                handleLoginResult(
                                                    authRepo.loginPhonePassword(
                                                        mobile = mobile.trim(),
                                                        password = password,
                                                        areaCode = areaCode.trim().ifBlank { null }
                                                    )
                                                )
                                            }
                                        }
                                    )
                                }

                                AuthTab.SMS -> {
                                    PhoneRow(
                                        areaCode = areaCode,
                                        onAreaCodeChange = { areaCode = it },
                                        mobile = mobile,
                                        onMobileChange = { mobile = it }
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        AuthTextField(
                                            value = smsCode,
                                            onValueChange = { smsCode = it },
                                            placeholder = tr("Код из SMS", "SMS code"),
                                            keyboardType = KeyboardType.Number,
                                            imeAction = ImeAction.Done,
                                            modifier = Modifier.weight(1f)
                                        )
                                        AuthSecondaryButton(
                                            label = tr("Отправить", "Send"),
                                            enabled = !busy && mobile.isNotBlank(),
                                            fillWidth = false,
                                            onClick = {
                                                runTask {
                                                    val verification = if (shumeiRid.isBlank() && onRequestShumeiCaptcha != null) {
                                                        runCatching {
                                                            onRequestShumeiCaptcha(shumeiRegion.ifBlank { "GLOBAL" })
                                                        }.onSuccess { verified ->
                                                            shumeiRegion = verified.region
                                                            shumeiRid = verified.rid
                                                            persistShumei()
                                                        }.getOrNull()
                                                    } else null
                                                    val payload = CreateSmsCodePayload(
                                                        mobileNumber = "${areaCode.trim()}${mobile.trim()}",
                                                        ticket = null,
                                                        locale = "ru",
                                                        shumei = verification ?: ShumeiVerification(
                                                            shumeiRegion.ifBlank { "GLOBAL" },
                                                            shumeiRid
                                                        ),
                                                        hcaptchaToken = "",
                                                        deviceId = shumeiDeviceId,
                                                        scenario = "login"
                                                    )
                                                    handleOpResult(
                                                        authRepo.createSmsVerificationCode(payload),
                                                        AppI18n.s("SMS-код отправлен", "SMS code sent")
                                                    )
                                                }
                                            }
                                        )
                                    }
                                    AuthPrimaryButton(
                                        label = tr("Войти по коду", "Sign in with code"),
                                        enabled = !busy && mobile.isNotBlank() && smsCode.isNotBlank(),
                                        onClick = {
                                            runTask {
                                                handleLoginResult(
                                                    authRepo.loginBySms(
                                                        mobileNumber = mobile.trim(),
                                                        smsVerificationCode = smsCode.trim(),
                                                        areaCode = areaCode.trim().ifBlank { null }
                                                    )
                                                )
                                            }
                                        }
                                    )
                                }
                            }
                            }
                            }
                        } else {
                            AuthTextField(
                                value = email,
                                onValueChange = { email = it },
                                placeholder = tr("Электронная почта", "Email"),
                                keyboardType = KeyboardType.Email,
                                imeAction = ImeAction.Next
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                AuthTextField(
                                    value = regCode,
                                    onValueChange = { regCode = it },
                                    placeholder = tr("Код из письма", "Email code"),
                                    keyboardType = KeyboardType.Number,
                                    imeAction = ImeAction.Next,
                                    modifier = Modifier.weight(1f)
                                )
                                AuthSecondaryButton(
                                    label = tr("Отправить", "Send"),
                                    enabled = !busy && email.isNotBlank(),
                                    fillWidth = false,
                                    onClick = {
                                        runTask {
                                            handleOpResult(
                                                authRepo.createEmailVerificationCode(email.trim(), if (isEnglish) "en" else "ru", "register"),
                                                AppI18n.s("Код отправлен на почту", "Verification code sent to email")
                                            )
                                        }
                                    }
                                )
                            }
                            AuthTextField(
                                value = password,
                                onValueChange = { password = it },
                                placeholder = tr("Пароль", "Password"),
                                isPassword = true,
                                keyboardType = KeyboardType.Password,
                                imeAction = ImeAction.Done
                            )
                            AuthPrimaryButton(
                                label = tr("Создать аккаунт", "Create account"),
                                enabled = !busy && email.isNotBlank() && regCode.isNotBlank() && password.isNotBlank(),
                                onClick = {
                                    runTask {
                                        val reg = EmailRegistration(
                                            region = defaultRegion,
                                            locale = if (isEnglish) "en" else "ru",
                                            deviceId = shumeiDeviceId.trim(),
                                            email = email.trim(),
                                            emailVerificationCode = regCode.trim(),
                                            password = password
                                        )
                                        handleOpResult(
                                            authRepo.registerEmail(reg),
                                            AppI18n.s("Аккаунт создан, теперь можно войти", "Account created, you can sign in now")
                                        ) {
                                            registerMode = false
                                            selectedTab = AuthTab.EMAIL
                                        }
                                    }
                                }
                            )
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))

                Text(
                    text = if (registerMode) {
                        tr("Уже есть аккаунт? Войти", "Already have an account? Sign in")
                    } else {
                        tr("Нет аккаунта? Зарегистрироваться", "No account? Sign up")
                    },
                    color = du.textMuted,
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier
                        .clip(RoundedCornerShape(ThemeTokens.RadiusMd))
                        .clickable(enabled = !busy) {
                            registerMode = !registerMode
                            errorMsg = null
                            infoMsg = null
                        }
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                )
            }
            }
        }
    }
}

@Composable
private fun AuthBrandMark() {
    val du = MaterialTheme.deepUpgrade
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(RoundedCornerShape(ThemeTokens.RadiusLg))
            .background(du.bgSurface)
            .padding(11.dp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val sx = size.width / 19.83f
            val sy = size.height / 23.23f
            val path = Path().apply {
                moveTo(1.983f * sx, 1.983f * sy)
                lineTo(1.983f * sx, 13.315f * sy)
                cubicTo(1.983f * sx, 17.696f * sy, 5.534f * sx, 21.247f * sy, 9.915f * sx, 21.247f * sy)
                cubicTo(14.296f * sx, 21.247f * sy, 17.847f * sx, 17.696f * sy, 17.847f * sx, 13.315f * sy)
                lineTo(17.847f * sx, 6.516f * sy)
                cubicTo(17.847f * sx, 4.012f * sy, 15.818f * sx, 1.983f * sy, 13.315f * sx, 1.983f * sy)
                cubicTo(10.811f * sx, 1.983f * sy, 8.782f * sx, 4.012f * sy, 8.782f * sx, 6.516f * sy)
                lineTo(8.782f * sx, 12.182f * sy)
            }
            drawPath(
                path = path,
                color = du.textPrimary,
                style = Stroke(width = 3.4f * sx, cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
        }
    }
}

@Composable
private fun AuthTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    isPassword: Boolean = false,
    keyboardType: KeyboardType = KeyboardType.Text,
    imeAction: ImeAction = ImeAction.Next
) {
    val du = MaterialTheme.deepUpgrade
    var focused by remember { mutableStateOf(false) }
    Surface(
        shape = RoundedCornerShape(ThemeTokens.RadiusMd),
        color = du.bgCode,
        border = BorderStroke(1.dp, if (focused) du.borderFocus else du.borderSubtle),
        modifier = modifier
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 12.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            if (value.isEmpty()) {
                Text(
                    text = placeholder,
                    color = du.textDim,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                visualTransformation = if (isPassword) PasswordVisualTransformation() else VisualTransformation.None,
                keyboardOptions = KeyboardOptions(keyboardType = keyboardType, imeAction = imeAction),
                textStyle = MaterialTheme.typography.bodyMedium.copy(color = du.textPrimary),
                cursorBrush = SolidColor(du.textPrimary),
                modifier = Modifier
                    .fillMaxWidth()
                    .onFocusChanged { focused = it.isFocused }
            )
        }
    }
}

@Composable
private fun AuthPrimaryButton(
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val du = MaterialTheme.deepUpgrade
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(ThemeTokens.RadiusMd))
            .background(du.textPrimary.copy(alpha = if (enabled) 1f else 0.35f))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = du.bgPage,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            softWrap = false
        )
    }
}

@Composable
private fun AuthSecondaryButton(
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    fillWidth: Boolean = true
) {
    val du = MaterialTheme.deepUpgrade
    Surface(
        shape = RoundedCornerShape(ThemeTokens.RadiusMd),
        color = du.bgSurfaceSub,
        border = BorderStroke(1.dp, du.borderSubtle),
        modifier = modifier
            .let { if (fillWidth) it.fillMaxWidth() else it }
            .clip(RoundedCornerShape(ThemeTokens.RadiusMd))
            .clickable(enabled = enabled, onClick = onClick)
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                color = if (enabled) du.textPrimary else du.textDim,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

@Composable
private fun PhoneRow(
    areaCode: String,
    onAreaCodeChange: (String) -> Unit,
    mobile: String,
    onMobileChange: (String) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        AuthTextField(
            value = areaCode,
            onValueChange = onAreaCodeChange,
            placeholder = "+7",
            keyboardType = KeyboardType.Phone,
            imeAction = ImeAction.Next,
            modifier = Modifier.weight(0.26f)
        )
        AuthTextField(
            value = mobile,
            onValueChange = onMobileChange,
            placeholder = tr("Номер телефона", "Phone number"),
            keyboardType = KeyboardType.Phone,
            imeAction = ImeAction.Next,
            modifier = Modifier.weight(0.74f)
        )
    }
}

@Composable
private fun MfaCard(
    hasChallenge: Boolean,
    code: String,
    onCodeChange: (String) -> Unit,
    busy: Boolean,
    onVerifySignature: () -> Unit,
    onResendCode: () -> Unit,
    onConfirmCode: () -> Unit,
    onBack: () -> Unit
) {
    val du = MaterialTheme.deepUpgrade
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(ThemeTokens.RadiusXl),
        color = du.bgSurface,
        border = BorderStroke(1.dp, du.borderSubtle)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = tr("Подтверждение входа", "Verify sign-in"),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = du.textPrimary
            )
            if (hasChallenge) {
                AuthSecondaryButton(
                    label = tr("Подтвердить ключом устройства", "Verify with device key"),
                    enabled = !busy,
                    onClick = onVerifySignature
                )
            }
            AuthTextField(
                value = code,
                onValueChange = onCodeChange,
                placeholder = tr("Код подтверждения", "Verification code"),
                keyboardType = KeyboardType.Number,
                imeAction = ImeAction.Done
            )
            AuthPrimaryButton(
                label = tr("Подтвердить", "Confirm"),
                enabled = !busy && code.isNotBlank(),
                onClick = onConfirmCode
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = tr("Назад", "Back"),
                    color = du.textMuted,
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier
                        .clip(RoundedCornerShape(ThemeTokens.RadiusMd))
                        .clickable(enabled = !busy, onClick = onBack)
                        .padding(horizontal = 8.dp, vertical = 6.dp)
                )
                Text(
                    text = tr("Отправить код ещё раз", "Resend code"),
                    color = du.textMuted,
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier
                        .clip(RoundedCornerShape(ThemeTokens.RadiusMd))
                        .clickable(enabled = !busy, onClick = onResendCode)
                        .padding(horizontal = 8.dp, vertical = 6.dp)
                )
            }
        }
    }
}

@Composable
private fun AuthStatusBanner(text: String, isError: Boolean) {
    val du = MaterialTheme.deepUpgrade
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(ThemeTokens.RadiusMd),
        color = du.bgSurface,
        border = BorderStroke(1.dp, if (isError) du.accentDanger else du.accentOk)
    ) {
        Text(
            text = text,
            color = if (isError) du.accentDanger else du.accentOk,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(12.dp)
        )
    }
}
