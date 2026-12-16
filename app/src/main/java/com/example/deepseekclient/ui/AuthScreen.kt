package com.example.deepseekclient.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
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

private enum class AuthTab(val title: String) {
    EMAIL("Почта"),
    PHONE("Телефон"),
    SMS("Код SMS"),
    REGISTER("Регистрация")
}

@Composable
fun AuthScreen(
    authRepo: DeepSeekAuthRepository,
    shumeiStore: ShumeiPreferencesStore,
    onRequestShumeiCaptcha: (suspend (region: String) -> ShumeiVerification)? = null,
    onAuthenticated: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val colors = MaterialTheme.colorScheme
    val initialShumei = shumeiStore.read()

    var selectedTab by rememberSaveable { mutableStateOf(AuthTab.EMAIL) }
    var email by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var areaCode by rememberSaveable { mutableStateOf("+7") }
    var mobile by rememberSaveable { mutableStateOf("") }
    var smsCode by rememberSaveable { mutableStateOf("") }
    var regCode by rememberSaveable { mutableStateOf("") }
    var regRegion by rememberSaveable {
        mutableStateOf(Locale.getDefault().country.ifBlank { "RU" })
    }

    var shumeiDeviceId by rememberSaveable {
        mutableStateOf(shumeiStore.sdkDeviceIdOrNull() ?: initialShumei.deviceId)
    }
    var shumeiRegion by rememberSaveable { mutableStateOf(initialShumei.region) }
    var shumeiRid by rememberSaveable { mutableStateOf(initialShumei.rid) }
    var showShumeiSection by rememberSaveable { mutableStateOf(shumeiDeviceId.isBlank()) }

    var mfaSessionId by rememberSaveable { mutableStateOf<String?>(null) }
    var mfaChallenge by rememberSaveable { mutableStateOf<String?>(null) }
    var mfaOtpRequestedSession by rememberSaveable { mutableStateOf<String?>(null) }
    var mfaCode by rememberSaveable { mutableStateOf("") }
    var busy by rememberSaveable { mutableStateOf(false) }
    var errorMsg by rememberSaveable { mutableStateOf<String?>(null) }
    var infoMsg by rememberSaveable { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        if (shumeiDeviceId.isBlank()) {
            shumeiStore.initializeOfficialSdk()
                .onSuccess { id ->
                    shumeiDeviceId = id
                    showShumeiSection = false
                }
                .onFailure { err ->
                    errorMsg = err.message
                }
        }
    }

    fun persistShumei() {
        shumeiStore.save(ShumeiState(shumeiDeviceId, shumeiRegion, shumeiRid))
    }

    fun handleLoginResult(result: DeepSeekLoginResult) {
        when (val out = result.outcome) {
            is DeepSeekLoginOutcome.Authenticated -> onAuthenticated()
            is DeepSeekLoginOutcome.MfaRequired ->
                errorMsg = "Требуется дополнительное подтверждение (HTTP ${result.statusCode})"
            is DeepSeekLoginOutcome.MfaCodeRequired -> {
                mfaSessionId = out.mfaSessionId
                mfaChallenge = null
                infoMsg = "Отправляем код подтверждения..."
            }
            is DeepSeekLoginOutcome.MfaSignatureRequired -> {
                mfaSessionId = out.mfaSessionId
                mfaChallenge = out.mfaChallenge
                infoMsg = "Подтвердите вход ключом устройства или кодом"
            }
            is DeepSeekLoginOutcome.Rejected ->
                errorMsg = out.message ?: "Ошибка входа (HTTP ${result.statusCode}, код ${out.bizCode ?: "-"})"
        }
    }

    fun handleOpResult(result: AuthOperationResult, successMessage: String, onSuccess: () -> Unit = {}) {
        if (result.successful) {
            infoMsg = successMessage
            onSuccess()
        } else {
            errorMsg = result.message ?: "Запрос отклонён (HTTP ${result.statusCode}, код ${result.bizCode ?: "-"})"
        }
    }

    fun runTask(block: suspend () -> Unit) {
        scope.launch {
            busy = true
            errorMsg = null
            infoMsg = null
            persistShumei()
            try {
                block()
            } catch (e: Exception) {
                errorMsg = e.message ?: "Сетевая ошибка"
            } finally {
                busy = false
            }
        }
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = colors.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime).only(WindowInsetsSides.Bottom))
                .verticalScroll(rememberScrollState())
                .padding(ThemeTokens.SpacingLg),
            verticalArrangement = Arrangement.spacedBy(ThemeTokens.SpacingMd)
        ) {
            Text(
                text = "Вход в DeepSeek",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
                color = colors.onBackground
            )

            if (busy) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            errorMsg?.let { msg ->
                StatusBanner(text = msg, isError = true)
            }
            infoMsg?.let { msg ->
                StatusBanner(text = msg, isError = false)
            }

            val activeMfaSession = mfaSessionId
            val activeMfaChallenge = mfaChallenge
            LaunchedEffect(activeMfaSession) {
                if (activeMfaSession != null && activeMfaChallenge == null && mfaOtpRequestedSession != activeMfaSession) {
                    mfaOtpRequestedSession = activeMfaSession
                    runTask {
                        val first = authRepo.createMfaVerificationCode(activeMfaSession, CaptchaMethod.NONE)
                        val needsCaptcha = !first.successful && (
                            first.bizCode == 2 ||
                                first.message?.contains("RECAPTCHA", ignoreCase = true) == true ||
                                first.message?.contains("CAPTCHA", ignoreCase = true) == true
                            )
                        if (needsCaptcha) {
                            infoMsg = "Для отправки кода подтвердите hCaptcha"
                            handleOpResult(
                                authRepo.createMfaVerificationCode(activeMfaSession, CaptchaMethod.HCAPTCHA),
                                "Одноразовый код отправлен на почту или телефон"
                            )
                        } else {
                            handleOpResult(first, "Одноразовый код отправлен на почту или телефон")
                        }
                    }
                }
            }
            if (activeMfaSession != null) {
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
                    onSendCodeHCaptcha = {
                        runTask {
                            handleOpResult(
                                authRepo.createMfaVerificationCode(activeMfaSession, CaptchaMethod.HCAPTCHA),
                                "Одноразовый код отправлен"
                            )
                        }
                    },
                    onSendCodeShumei = {
                        runTask {
                            handleOpResult(
                                authRepo.createMfaVerificationCode(activeMfaSession, CaptchaMethod.SHUMEI),
                                "Одноразовый код отправлен"
                            )
                        }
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
                ScrollableTabRow(
                    selectedTabIndex = selectedTab.ordinal,
                    containerColor = colors.surface,
                    edgePadding = 0.dp
                ) {
                    AuthTab.entries.forEach { tab ->
                        Tab(
                            selected = selectedTab == tab,
                            onClick = {
                                selectedTab = tab
                                errorMsg = null
                                infoMsg = null
                            },
                            text = { Text(tab.title) }
                        )
                    }
                }

                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(ThemeTokens.RadiusLg),
                    color = colors.surface,
                    border = BorderStroke(1.dp, colors.outline)
                ) {
                    Column(
                        modifier = Modifier.padding(ThemeTokens.SpacingLg),
                        verticalArrangement = Arrangement.spacedBy(ThemeTokens.SpacingMd)
                    ) {
                        when (selectedTab) {
                            AuthTab.EMAIL -> {
                                OutlinedTextField(
                                    value = email,
                                    onValueChange = { email = it },
                                    label = { Text("Электронная почта") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                OutlinedTextField(
                                    value = password,
                                    onValueChange = { password = it },
                                    label = { Text("Пароль") },
                                    singleLine = true,
                                    visualTransformation = PasswordVisualTransformation(),
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Button(
                                    onClick = {
                                        runTask {
                                            handleLoginResult(authRepo.loginEmailPassword(email.trim(), password))
                                        }
                                    },
                                    enabled = !busy && email.isNotBlank() && password.isNotBlank(),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text("Войти")
                                }
                            }

                            AuthTab.PHONE -> {
                                PhoneRow(
                                    areaCode = areaCode,
                                    onAreaCodeChange = { areaCode = it },
                                    mobile = mobile,
                                    onMobileChange = { mobile = it }
                                )
                                OutlinedTextField(
                                    value = password,
                                    onValueChange = { password = it },
                                    label = { Text("Пароль") },
                                    singleLine = true,
                                    visualTransformation = PasswordVisualTransformation(),
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Button(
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
                                    },
                                    enabled = !busy && mobile.isNotBlank() && password.isNotBlank(),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text("Войти")
                                }
                            }

                            AuthTab.SMS -> {
                                PhoneRow(
                                    areaCode = areaCode,
                                    onAreaCodeChange = { areaCode = it },
                                    mobile = mobile,
                                    onMobileChange = { mobile = it }
                                )
                                OutlinedButton(
                                    onClick = {
                                        runTask {
                                            val payload = CreateSmsCodePayload(
                                                mobileNumber = "${areaCode.trim()}${mobile.trim()}",
                                                ticket = null,
                                                locale = "ru",
                                                shumei = ShumeiVerification(shumeiRegion.ifBlank { "GLOBAL" }, shumeiRid),
                                                hcaptchaToken = "",
                                                deviceId = "",
                                                scenario = "login"
                                            )
                                            handleOpResult(
                                                authRepo.createSmsVerificationCode(payload),
                                                "SMS-код запрошен"
                                            )
                                        }
                                    },
                                    enabled = !busy && mobile.isNotBlank(),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text("Отправить код в SMS")
                                }
                                OutlinedTextField(
                                    value = smsCode,
                                    onValueChange = { smsCode = it },
                                    label = { Text("Код из SMS") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Button(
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
                                    },
                                    enabled = !busy && mobile.isNotBlank() && smsCode.isNotBlank(),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text("Войти по коду")
                                }
                            }

                            AuthTab.REGISTER -> {
                                OutlinedTextField(
                                    value = email,
                                    onValueChange = { email = it },
                                    label = { Text("Электронная почта") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                OutlinedTextField(
                                    value = regRegion,
                                    onValueChange = { regRegion = it },
                                    label = { Text("Код страны") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                OutlinedButton(
                                    onClick = {
                                        runTask {
                                            handleOpResult(
                                                authRepo.createEmailVerificationCode(email.trim(), "ru", "register"),
                                                "Код отправлен на почту"
                                            )
                                        }
                                    },
                                    enabled = !busy && email.isNotBlank(),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text("Получить код на почту")
                                }
                                OutlinedTextField(
                                    value = regCode,
                                    onValueChange = { regCode = it },
                                    label = { Text("Код из письма") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                OutlinedTextField(
                                    value = password,
                                    onValueChange = { password = it },
                                    label = { Text("Пароль") },
                                    singleLine = true,
                                    visualTransformation = PasswordVisualTransformation(),
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Button(
                                    onClick = {
                                        runTask {
                                            val reg = EmailRegistration(
                                                region = regRegion.trim().ifBlank { "RU" },
                                                locale = "ru",
                                                deviceId = shumeiDeviceId.trim(),
                                                email = email.trim(),
                                                emailVerificationCode = regCode.trim(),
                                                password = password
                                            )
                                            handleOpResult(
                                                authRepo.registerEmail(reg),
                                                "Аккаунт создан, теперь можно войти"
                                            ) {
                                                selectedTab = AuthTab.EMAIL
                                            }
                                        }
                                    },
                                    enabled = !busy && email.isNotBlank() && regCode.isNotBlank() && password.isNotBlank(),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text("Зарегистрироваться")
                                }
                            }
                        }
                    }
                }
            }

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(ThemeTokens.RadiusLg),
                color = colors.surface,
                border = BorderStroke(1.dp, colors.outline)
            ) {
                Column(modifier = Modifier.padding(ThemeTokens.SpacingMd)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showShumeiSection = !showShumeiSection },
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Параметры Shumei",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Medium,
                            color = colors.onSurface
                        )
                        Icon(
                            imageVector = if (showShumeiSection) AppIcons.ExpandLess else AppIcons.ExpandMore,
                            contentDescription = "Параметры Shumei",
                            tint = colors.onSurfaceVariant,
                            modifier = Modifier.size(ThemeTokens.IconMd)
                        )
                    }
                    if (showShumeiSection) {
                        Spacer(Modifier.height(ThemeTokens.SpacingSm))
                        Text(
                            text = if (shumeiStore.sdkDeviceIdOrNull() != null) {
                                "Официальный Shumei SDK активен; идентификатор получен автоматически."
                            } else {
                                "Идентификатор запрашивается через Shumei SDK; при сбое можно ввести вручную."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant
                        )
                        Spacer(Modifier.height(ThemeTokens.SpacingSm))
                        OutlinedButton(
                            onClick = {
                                runTask {
                                    shumeiStore.initializeOfficialSdk()
                                        .onSuccess { id ->
                                            shumeiDeviceId = id
                                            infoMsg = "Получен Shumei ID через SDK"
                                        }
                                        .onFailure { err ->
                                            errorMsg = err.message ?: "Ошибка Shumei SDK"
                                        }
                                }
                            },
                            enabled = !busy,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Получить Shumei ID через SDK")
                        }
                        Spacer(Modifier.height(ThemeTokens.SpacingSm))
                        OutlinedTextField(
                            value = shumeiDeviceId,
                            onValueChange = {
                                shumeiDeviceId = it
                                persistShumei()
                            },
                            label = { Text("Shumei device ID") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(ThemeTokens.SpacingSm))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(ThemeTokens.SpacingSm)
                        ) {
                            OutlinedTextField(
                                value = shumeiRegion,
                                onValueChange = {
                                    shumeiRegion = it
                                    persistShumei()
                                },
                                label = { Text("Регион") },
                                singleLine = true,
                                modifier = Modifier.weight(0.35f)
                            )
                            OutlinedTextField(
                                value = shumeiRid,
                                onValueChange = {
                                    shumeiRid = it
                                    persistShumei()
                                },
                                label = { Text("Shumei rid") },
                                singleLine = true,
                                modifier = Modifier.weight(0.65f)
                            )
                        }
                        if (onRequestShumeiCaptcha != null) {
                            Spacer(Modifier.height(ThemeTokens.SpacingSm))
                            OutlinedButton(
                                onClick = {
                                    runTask {
                                        val verified = onRequestShumeiCaptcha(shumeiRegion.ifBlank { "GLOBAL" })
                                        shumeiRegion = verified.region
                                        shumeiRid = verified.rid
                                        persistShumei()
                                        infoMsg = "Получен rid проверки Shumei"
                                    }
                                },
                                enabled = !busy,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Пройти капчу Shumei")
                            }
                        }
                    }
                }
            }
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
        horizontalArrangement = Arrangement.spacedBy(ThemeTokens.SpacingSm)
    ) {
        OutlinedTextField(
            value = areaCode,
            onValueChange = onAreaCodeChange,
            label = { Text("Код") },
            singleLine = true,
            modifier = Modifier.weight(0.3f)
        )
        OutlinedTextField(
            value = mobile,
            onValueChange = onMobileChange,
            label = { Text("Номер телефона") },
            singleLine = true,
            modifier = Modifier.weight(0.7f)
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
    onSendCodeHCaptcha: () -> Unit,
    onSendCodeShumei: () -> Unit,
    onConfirmCode: () -> Unit,
    onBack: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(ThemeTokens.RadiusLg),
        color = colors.surface,
        border = BorderStroke(1.dp, colors.outline)
    ) {
        Column(
            modifier = Modifier.padding(ThemeTokens.SpacingLg),
            verticalArrangement = Arrangement.spacedBy(ThemeTokens.SpacingMd)
        ) {
            Text(
                text = "Двухфакторная проверка",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = colors.onSurface
            )
            if (hasChallenge) {
                Button(
                    onClick = onVerifySignature,
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Подтвердить ключом устройства")
                }
            }
            OutlinedButton(
                onClick = onSendCodeHCaptcha,
                enabled = !busy,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Отправить код с hCaptcha")
            }
            TextButton(
                onClick = onSendCodeShumei,
                enabled = !busy,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Отправить код с Shumei")
            }
            OutlinedTextField(
                value = code,
                onValueChange = onCodeChange,
                label = { Text("Код подтверждения") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(ThemeTokens.SpacingSm)
            ) {
                TextButton(onClick = onBack, enabled = !busy) {
                    Text("Назад")
                }
                Spacer(Modifier.width(ThemeTokens.SpacingSm))
                Button(
                    onClick = onConfirmCode,
                    enabled = !busy && code.isNotBlank(),
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Подтвердить")
                }
            }
        }
    }
}

@Composable
private fun StatusBanner(text: String, isError: Boolean) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(ThemeTokens.RadiusMd),
        color = colors.surface,
        border = BorderStroke(1.dp, if (isError) colors.error else ThemeTokens.Success)
    ) {
        Text(
            text = text,
            color = if (isError) colors.error else ThemeTokens.Success,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(ThemeTokens.SpacingMd)
        )
    }
}
