package com.example.deepseekclient.data

import okhttp3.Request

data class AuthOperationResult(
    val statusCode: Int,
    val successful: Boolean,
    val bizCode: Int? = null,
    val message: String? = null
)

sealed interface DeepSeekLoginOutcome {
    data class Authenticated(val userId: String) : DeepSeekLoginOutcome
    data class MfaRequired(val userId: String) : DeepSeekLoginOutcome
    data class MfaCodeRequired(val mfaSessionId: String) : DeepSeekLoginOutcome
    data class MfaSignatureRequired(val mfaSessionId: String, val mfaChallenge: String) : DeepSeekLoginOutcome
    data class Rejected(val bizCode: Int? = null, val message: String? = null) : DeepSeekLoginOutcome
}

data class DeepSeekLoginResult(val statusCode: Int, val outcome: DeepSeekLoginOutcome)

data class DeepSeekAccountState(
    val userId: String,
    val email: String?,
    val mobileNumber: String?,
    val authenticated: Boolean,
    val mfaPending: Boolean
)

class DeepSeekAuthRepository(
    private val transport: DeepSeekTransport,
    private val requests: DeepSeekAuthRequests,
    private val protocol: ChatProtocolAdapter = ChatProtocolAdapter(),
    private val sessions: DeepSeekAuthSessionStore? = null,
    private val mfaDevices: MfaTrustedDeviceManager? = null
) {
    suspend fun loginEmailPassword(
        email: String,
        password: String,
        credentialId: String? = mfaDevices?.credentialId()
    ): DeepSeekLoginResult = executeLogin(requests.loginEmailPassword(email, password, credentialId))

    suspend fun loginPhonePassword(
        mobile: String,
        password: String,
        areaCode: String? = null,
        credentialId: String? = mfaDevices?.credentialId()
    ): DeepSeekLoginResult = executeLogin(requests.loginPhonePassword(mobile, password, areaCode, credentialId))

    suspend fun loginBySms(mobileNumber: String, smsVerificationCode: String, areaCode: String?): DeepSeekLoginResult =
        executeLogin(requests.loginBySms(mobileNumber, smsVerificationCode, areaCode))

    suspend fun createMfaVerificationCode(
        mfaSessionId: String,
        captchaMethod: CaptchaMethod = CaptchaMethod.NONE
    ): AuthOperationResult =
        execute(requests.mfaCreateVerificationCode(mfaSessionId, captchaMethod))

    suspend fun checkMfaVerificationCode(mfaSessionId: String, verificationCode: String): DeepSeekLoginResult =
        executeLogin(requests.mfaCheckVerificationCode(mfaSessionId, verificationCode))

    suspend fun verifyMfaSignature(mfaSessionId: String, mfaChallenge: String): DeepSeekLoginResult {
        val devices = mfaDevices ?: return DeepSeekLoginResult(0, DeepSeekLoginOutcome.MfaSignatureRequired(mfaSessionId, mfaChallenge))
        val credId = devices.credentialId()
            ?: return DeepSeekLoginResult(0, DeepSeekLoginOutcome.MfaCodeRequired(mfaSessionId))
        val signature = devices.signVerify(mfaChallenge, mfaSessionId, credId)
            ?: return DeepSeekLoginResult(0, DeepSeekLoginOutcome.MfaCodeRequired(mfaSessionId))
        return executeLogin(requests.mfaVerifySignature(mfaSessionId, signature))
    }

    suspend fun createEmailVerificationCode(
        email: String,
        locale: String,
        scenario: String,
        captchaMethod: CaptchaMethod = CaptchaMethod.HCAPTCHA
    ): AuthOperationResult =
        execute(requests.createEmailVerificationCode(email, locale, scenario, captchaMethod = captchaMethod))

    suspend fun checkEmailVerificationCode(email: String, code: String): AuthOperationResult =
        execute(requests.checkEmailVerificationCode(email, code))

    suspend fun registerEmail(payload: EmailRegistration): AuthOperationResult = execute(requests.registerEmail(payload))

    suspend fun createSmsVerificationCode(
        payload: CreateSmsCodePayload,
        captchaMethod: CaptchaMethod = CaptchaMethod.HCAPTCHA
    ): AuthOperationResult =
        execute(requests.createSmsVerificationCode(payload, captchaMethod))

    suspend fun checkSmsVerificationCode(payload: CheckSmsCodePayload): AuthOperationResult =
        execute(requests.checkSmsVerificationCode(payload))

    suspend fun currentUser(): AuthOperationResult = execute(protocol.buildCurrentUserRequest())

    fun currentSession(): DeepSeekAccountState? = sessions?.read()?.let { session ->
        DeepSeekAccountState(
            userId = session.userId,
            email = session.email,
            mobileNumber = session.mobileNumber,
            authenticated = session.isAuthenticated,
            mfaPending = !session.mfaTicket.isNullOrBlank()
        )
    }

    fun signOut() {
        sessions?.clear()
        (transport.cookieJar as? ClearableCookieJar)?.clear()
    }

    suspend fun logout(): AuthOperationResult {
        return try {
            execute(protocol.buildLogoutRequest())
        } finally {
            signOut()
        }
    }

    private suspend fun executeLogin(request: Request): DeepSeekLoginResult = transport.execute(request).use { response ->
        val body = response.body?.string().orEmpty()
        val rotatedKeyHeader = response.header("x-request-encryption-public-key")
            ?: response.header("x-encryption-public-key")
        if (!rotatedKeyHeader.isNullOrBlank()) {
            DeepSeekAuthKey.updatePublicKeyBase64(rotatedKeyHeader)
        }
        if (!response.isSuccessful) {
            val isKeyMismatch = request.header("x-request-encryption-key") != null &&
                isEncryptionRejection(response.code, body)
            val msg = if (isKeyMismatch) {
                "Сервер отклонил зашифрованный запрос (HTTP ${response.code} — возможно, обновился RSA-ключ шифрования)"
            } else {
                "HTTP ${response.code}: ${body.take(180).ifBlank { "пустой ответ" }}"
            }
            return DeepSeekLoginResult(
                response.code,
                DeepSeekLoginOutcome.Rejected(message = msg)
            )
        }
        val parsed = try {
            DeepSeekAuthResponseParser.parseLoginStep(body)
        } catch (e: Exception) {
            val ctype = response.header("Content-Type") ?: "-"
            val snippet = body.take(180).ifBlank { "<пустое тело, Content-Length=${response.header("Content-Length") ?: "?"}>" }
            return DeepSeekLoginResult(
                response.code,
                DeepSeekLoginOutcome.Rejected(
                    message = "HTTP ${response.code} ($ctype) на ${request.url.encodedPath}: $snippet (${e.message})"
                )
            )
        }
        when (parsed) {
            is DeepSeekParsedLogin.BizRejected ->
                DeepSeekLoginResult(response.code, DeepSeekLoginOutcome.Rejected(parsed.bizCode, parsed.message))
            is DeepSeekParsedLogin.MfaChallenge -> {
                val challenge = parsed.mfaChallenge
                if (challenge != null && mfaDevices != null) {
                    val sigResult = verifyMfaSignature(parsed.mfaSessionId, challenge)
                    if (sigResult.outcome !is DeepSeekLoginOutcome.MfaCodeRequired) return sigResult
                }
                val outcome = if (challenge != null) {
                    DeepSeekLoginOutcome.MfaSignatureRequired(parsed.mfaSessionId, challenge)
                } else {
                    DeepSeekLoginOutcome.MfaCodeRequired(parsed.mfaSessionId)
                }
                DeepSeekLoginResult(response.code, outcome)
            }
            is DeepSeekParsedLogin.Authenticated -> {
                val payload = parsed.payload
                var activeTicket = payload.mfaTicket
                if (!activeTicket.isNullOrBlank()) {
                    val enrolled = if (mfaDevices != null) enrollTrustedDevice(activeTicket, payload.token) else false
                    if (enrolled || verifyTokenActive(payload.token)) {
                        activeTicket = null
                    }
                }
                sessions?.save(
                    DeepSeekAuthSession(payload.token, payload.userId, payload.email, payload.mobileNumber, activeTicket)
                )
                runCatching {
                    android.util.Log.i(
                        "DeepSeekAuth",
                        "${request.url.encodedPath} -> http=${response.code} authed=${activeTicket == null} ticketLeft=${activeTicket != null}"
                    )
                }
                val outcome = if (activeTicket.isNullOrBlank()) {
                    DeepSeekLoginOutcome.Authenticated(payload.userId)
                } else {
                    DeepSeekLoginOutcome.MfaRequired(payload.userId)
                }
                DeepSeekLoginResult(response.code, outcome)
            }
        }
    }

    suspend fun resumePendingSessionIfNeeded(): Boolean {
        val store = sessions ?: return false
        val session = store.read() ?: return false
        val token = session.token?.takeIf { it.isNotBlank() } ?: return false
        if (session.isAuthenticated) return true
        val ticket = session.mfaTicket
        val enrolled = if (!ticket.isNullOrBlank() && mfaDevices != null) {
            enrollTrustedDevice(ticket, token)
        } else false
        if (enrolled || verifyTokenActive(token)) {
            store.save(session.copy(mfaTicket = null))
            return true
        }
        return false
    }

    private suspend fun verifyTokenActive(bearerToken: String): Boolean {
        return try {
            val req = protocol.buildCurrentUserRequest().newBuilder()
                .header("Authorization", "Bearer $bearerToken")
                .build()
            transport.execute(req).use { resp ->
                val rawBody = resp.body?.string().orEmpty()
                val res = parseOperationResult(resp.code, resp.isSuccessful, rawBody)
                runCatching {
                    android.util.Log.i(
                        "DeepSeekAuth",
                        "/api/v0/users/current check -> http=${resp.code} ok=${res.successful} biz=${res.bizCode}"
                    )
                }
                res.successful
            }
        } catch (_: Exception) {
            false
        }
    }

    private suspend fun enrollTrustedDevice(mfaTicket: String, bearerToken: String): Boolean {
        val devices = mfaDevices ?: return false
        val pubKey = devices.ensureKeyPairAndPublicKeyBase64() ?: return false
        val regBody = transport.execute(
            requests.mfaTrustedDeviceRegister(mfaTicket, pubKey, bearerToken = bearerToken)
        ).use { resp ->
            val body = resp.body?.string().orEmpty()
            runCatching {
                android.util.Log.i("DeepSeekAuth", "trusted_device/register -> http=${resp.code} bodyLen=${body.length}")
            }
            if (!resp.isSuccessful) return false
            body
        }
        val reg = try {
            MfaResponseParser.parseTrustedDeviceRegister(regBody)
        } catch (e: Exception) {
            runCatching { android.util.Log.w("DeepSeekAuth", "trusted_device/register parse failed: ${e.message}") }
            return false
        }
        val sig = devices.signRegister(reg.mfaChallenge, reg.mfaTicket, reg.credentialId) ?: return false
        val verifyBody = transport.execute(
            requests.mfaTrustedDeviceVerify(reg.mfaTicket, sig, bearerToken = bearerToken)
        ).use { resp ->
            val body = resp.body?.string().orEmpty()
            runCatching {
                android.util.Log.i("DeepSeekAuth", "trusted_device/verify -> http=${resp.code} bodyLen=${body.length}")
            }
            if (!resp.isSuccessful) return false
            body
        }
        return try {
            val verified = MfaResponseParser.parseTrustedDeviceVerify(verifyBody)
            devices.saveCredentialId(verified.credentialId)
            true
        } catch (_: Exception) {
            false
        }
    }

    private suspend fun execute(request: Request): AuthOperationResult = transport.execute(request).use { response ->
        val rawBody = response.body?.string().orEmpty()
        val parsed = parseOperationResult(response.code, response.isSuccessful, rawBody)
        runCatching {
            android.util.Log.i(
                "DeepSeekAuth",
                "${request.url.encodedPath} -> http=${response.code} ok=${parsed.successful} biz=${parsed.bizCode} msg=${parsed.message}"
            )
        }
        parsed
    }

    private fun parseOperationResult(statusCode: Int, httpOk: Boolean, rawBody: String): AuthOperationResult {
        if (rawBody.isBlank()) {
            return AuthOperationResult(statusCode, httpOk, message = if (httpOk) null else "HTTP $statusCode: пустой ответ")
        }
        return try {
            val root = org.json.JSONObject(rawBody)
            val topCode = if (root.has("code") && !root.isNull("code")) root.optInt("code") else 0
            val data = root.optJSONObject("data")
            val bizCode = if (data != null && data.has("biz_code") && !data.isNull("biz_code")) {
                data.optInt("biz_code")
            } else null
            val msg = data?.optString("biz_msg")?.takeIf { it.isNotBlank() && it != "null" }
                ?: root.optString("msg").takeIf { it.isNotBlank() && it != "null" }
                ?: if (!httpOk) "HTTP $statusCode: ${rawBody.take(180)}" else null
            val ok = httpOk && topCode == 0 && (bizCode == null || bizCode == 0)
            AuthOperationResult(statusCode, ok, bizCode ?: if (topCode != 0) topCode else null, msg)
        } catch (_: Exception) {
            AuthOperationResult(statusCode, httpOk, message = if (httpOk) null else "HTTP $statusCode: ${rawBody.take(180)}")
        }
    }

    private fun isEncryptionRejection(statusCode: Int, body: String): Boolean {
        if (statusCode != 400 && statusCode != 422 && statusCode != 403) return false
        val lower = body.lowercase()
        return lower.contains("decrypt") ||
            lower.contains("encryption") ||
            lower.contains("rsa") ||
            lower.contains("cipher") ||
            lower.contains("x-request-encryption-key")
    }
}
