package com.example.deepseekclient.data

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject

/** Fields match CreateEmailVerificationCodeRequest serializer yh3.java. */
data class CreateEmailCodePayload(
    val email: String,
    val locale: String,
    val shumei: ShumeiVerification?,
    val hcaptchaToken: String?,
    val deviceId: String,
    val scenario: String,
    val turnstileToken: String? = null
) {
    fun toJson() = JSONObject().apply {
        put("email", email)
        put("locale", locale)
        put("shumei_verification", shumei?.toJson() ?: JSONObject.NULL)
        put("hcaptcha_token", hcaptchaToken?.takeIf { it.isNotBlank() } ?: JSONObject.NULL)
        turnstileToken?.takeIf { it.isNotBlank() }?.let { put("turnstile_token", it) }
        put("device_id", deviceId)
        put("scenario", scenario)
    }
}

data class ShumeiVerification(val region: String, val rid: String) {
    fun toJson() = JSONObject().put("region", region).put("rid", rid)
}

data class CheckEmailCodePayload(val email: String, val code: String) {
    fun toJson() = JSONObject().put("email", email).put("email_verification_code", code)
}

/** Fields match CreateSmsVerificationCodeRequest serializer ni3.java. */
data class CreateSmsCodePayload(
    val mobileNumber: String,
    val ticket: String? = null,
    val locale: String,
    val shumei: ShumeiVerification?,
    val hcaptchaToken: String?,
    val deviceId: String,
    val scenario: String,
    val platform: String = "android"
) {
    fun toJson() = JSONObject().apply {
        put("mobile_number", mobileNumber)
        ticket?.takeIf { it.isNotBlank() }?.let { put("ticket", it) }
        put("locale", locale)
        put("shumei_verification", shumei?.toJson() ?: JSONObject.NULL)
        put("hcaptcha_token", hcaptchaToken?.takeIf { it.isNotBlank() } ?: JSONObject.NULL)
        put("device_id", deviceId)
        put("os", platform)
        put("scenario", scenario)
    }
}

data class CheckSmsCodePayload(
    val areaCode: String,
    val mobileNumber: String,
    val ticket: String,
    val smsCode: String,
    val scenario: String
) {
    fun toJson() = JSONObject().apply {
        put("area_code", areaCode)
        put("mobile_number", mobileNumber)
        put("ticket", ticket)
        put("sms_verification_code", smsCode)
        put("scenario", scenario)
    }
}

/** Captcha mode used by official APK (`dt1.java` + `dt0.rememberCaptchaProvider`). */
enum class CaptchaMethod { NONE, HCAPTCHA, SHUMEI }

/** Real tokens and Shumei identity must come from the official human-verification integrations. */
interface AuthHumanVerificationProvider {
    suspend fun shumeiVerification(): ShumeiVerification
    suspend fun hcaptchaToken(): String
    suspend fun deviceId(): String
}

/** Exact email registration payload from di9/bi9/gi9/ei9. */
data class EmailRegistration(
    val region: String,
    val locale: String,
    val deviceId: String,
    val email: String,
    val emailVerificationCode: String,
    val password: String
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("region", region)
        put("locale", locale)
        put("os", "android")
        put("device_id", deviceId)
        put("payload", JSONObject().apply {
            put("email", email)
            put("email_verification_code", emailVerificationCode)
            put("password", password)
        })
    }
}


/** Email/password login DTO from UsersLoginWithEmailAndPwdRequest (s2c.java). */
data class EmailPasswordLogin(
    val email: String,
    val password: String,
    val deviceId: String,
    val platform: String = "android",
    val credentialId: String? = null
) {
    fun toJson() = JSONObject().apply {
        put("email", email)
        put("password", password)
        put("device_id", deviceId)
        put("os", platform)
        credentialId?.takeIf { it.isNotBlank() }?.let { put("credential_id", it) }
    }
}

/** Phone/password login DTO from UsersLoginWithPhoneAndPwdRequest (v2c.java). */
data class PhonePasswordLogin(
    val mobile: String,
    val password: String,
    val deviceId: String,
    val areaCode: String? = null,
    val platform: String = "android",
    val credentialId: String? = null
) {
    fun toJson() = JSONObject().apply {
        put("mobile", mobile)
        areaCode?.takeIf { it.isNotBlank() }?.let { put("area_code", it) }
        put("password", password)
        put("device_id", deviceId)
        put("os", platform)
        credentialId?.takeIf { it.isNotBlank() }?.let { put("credential_id", it) }
    }
}

/** SMS login DTO from UsersLoginByMobileSmsRequest (m2c.java). */
data class SmsLogin(
    val mobileNumber: String,
    val smsVerificationCode: String,
    val areaCode: String?,
    val deviceId: String,
    val platform: String = "android"
) {
    fun toJson() = JSONObject().apply {
        put("mobile_number", mobileNumber)
        put("sms_verification_code", smsVerificationCode)
        put("area_code", areaCode ?: JSONObject.NULL)
        put("device_id", deviceId)
        put("os", platform)
    }
}
class DeepSeekAuthRequests(
    private val baseUrl: String = "https://chat.deepseek.com",
    private val encryptor: DeepSeekBodyEncryptor = DeepSeekBodyEncryptor(),
    private val challenges: AuthChallengeProvider,
    private val humanVerification: AuthHumanVerificationProvider,
    private val headerContextProvider: () -> ClientHeaderContext = { ClientHeaderContext() }
) {
    private fun encryptedRequest(path: String, json: JSONObject, guestPow: String? = null): Request {
        val encrypted = encryptor.encrypt(json.toString())
        return Request.Builder()
            .url(baseUrl.trimEnd('/') + path)
            .post(encrypted.body)
            .header("Content-Type", encrypted.body.contentType().toString())
            .header("Accept", "application/json")
            .header("x-request-encryption-key", encrypted.wrappedKey)
            .apply { guestPow?.takeIf { it.isNotBlank() }?.let { header("X-DS-Guest-Pow-Response", it) } }
            .withClientHeaders(headerContextProvider())
            .build()
    }

    /**
     * Password login uses /users/login and the encrypted body allowlist.
     * The APK's GuestPow allowlist does not include this route.
     */
    suspend fun loginEmailPassword(email: String, password: String, credentialId: String? = null): Request {
        require(email.isNotBlank() && password.isNotBlank())
        val deviceId = humanVerification.deviceId()
        if (deviceId.isBlank()) throw AuthPrerequisiteMissing("Genuine device ID is unavailable")
        return encryptedRequest("/api/v0/users/login", EmailPasswordLogin(email, password, deviceId, credentialId = credentialId).toJson())
    }

    suspend fun loginPhonePassword(
        mobile: String,
        password: String,
        areaCode: String? = null,
        credentialId: String? = null
    ): Request {
        require(mobile.isNotBlank() && password.isNotBlank())
        val deviceId = humanVerification.deviceId()
        if (deviceId.isBlank()) throw AuthPrerequisiteMissing("Genuine device ID is unavailable")
        return encryptedRequest(
            "/api/v0/users/login",
            PhonePasswordLogin(mobile, password, deviceId, areaCode, credentialId = credentialId).toJson()
        )
    }

    /** SMS login is separately routed and requires the APK's GuestPow request hook. */
    suspend fun loginBySms(mobileNumber: String, smsVerificationCode: String, areaCode: String?): Request {
        require(mobileNumber.isNotBlank() && smsVerificationCode.isNotBlank())
        val deviceId = humanVerification.deviceId()
        if (deviceId.isBlank()) throw AuthPrerequisiteMissing("Genuine device ID is unavailable")
        val path = "/api/v0/users/login_by_mobile_sms"
        val pow = challenges.guestPowResponse(path)
        if (pow.isBlank()) throw AuthPrerequisiteMissing("Server GuestPow challenge is required")
        val payload = SmsLogin(mobileNumber, smsVerificationCode, areaCode, deviceId)
        return encryptedRequest(path, payload.toJson(), pow)
    }
    suspend fun createEmailVerificationCode(
        email: String,
        locale: String,
        scenario: String,
        turnstileToken: String? = null,
        captchaMethod: CaptchaMethod = CaptchaMethod.HCAPTCHA
    ): Request {
        require(email.isNotBlank() && locale.isNotBlank() && scenario.isNotBlank())
        val shumei = if (captchaMethod == CaptchaMethod.SHUMEI) humanVerification.shumeiVerification() else null
        val hcaptcha = if (captchaMethod == CaptchaMethod.HCAPTCHA) {
            humanVerification.hcaptchaToken().also {
                if (it.isBlank()) throw AuthPrerequisiteMissing("Требуется токен hCaptcha")
            }
        } else null
        val payload = CreateEmailCodePayload(
            email, locale, shumei, hcaptcha, humanVerification.deviceId(), scenario, turnstileToken
        )
        val path = "/api/v0/users/create_email_verification_code"
        val pow = challenges.guestPowResponse(path)
        if (pow.isBlank()) throw AuthPrerequisiteMissing("Server GuestPow challenge is required")
        return encryptedRequest(path, payload.toJson(), pow)
    }

    suspend fun checkEmailVerificationCode(email: String, code: String): Request {
        require(email.isNotBlank() && code.isNotBlank())
        return encryptedRequest("/api/v0/users/check_email_code", CheckEmailCodePayload(email, code).toJson())
    }

    suspend fun registerEmail(payload: EmailRegistration): Request {
        require(payload.email.isNotBlank() && payload.emailVerificationCode.isNotBlank())
        require(payload.password.isNotBlank())
        val deviceId = humanVerification.deviceId()
        if (deviceId.isBlank()) throw AuthPrerequisiteMissing("Genuine device ID is unavailable")
        val path = "/api/v0/users/register"
        val pow = challenges.guestPowResponse(path)
        if (pow.isBlank()) throw AuthPrerequisiteMissing("Server GuestPow challenge is required")
        return encryptedRequest(path, payload.copy(deviceId = deviceId).toJson(), pow)
    }

    suspend fun createSmsVerificationCode(
        payload: CreateSmsCodePayload,
        captchaMethod: CaptchaMethod = CaptchaMethod.HCAPTCHA
    ): Request {
        require(payload.mobileNumber.isNotBlank())
        val path = "/api/v0/users/create_sms_verification_code"
        val pow = challenges.guestPowResponse(path)
        if (pow.isBlank()) throw AuthPrerequisiteMissing("Server GuestPow challenge is required")
        val verifiedPayload = payload.copy(
            shumei = if (captchaMethod == CaptchaMethod.SHUMEI) humanVerification.shumeiVerification() else null,
            hcaptchaToken = if (captchaMethod == CaptchaMethod.HCAPTCHA) humanVerification.hcaptchaToken().also { if (it.isBlank()) throw AuthPrerequisiteMissing("Требуется токен hCaptcha") } else null,
            deviceId = humanVerification.deviceId()
        )
        return encryptedRequest(path, verifiedPayload.toJson(), pow)
    }

    suspend fun checkSmsVerificationCode(payload: CheckSmsCodePayload): Request {
        require(payload.areaCode.isNotBlank() && payload.mobileNumber.isNotBlank())
        require(payload.ticket.isNotBlank() && payload.smsCode.isNotBlank())
        return encryptedRequest("/api/v0/users/check_sms_code", payload.toJson())
    }

    /** MFA routes recovered from vna.smali, yeb.smali, un7.java, do7.java, mo7.java, hn7.java and bn7.java. */
    fun mfaTrustedDeviceRegister(
        mfaTicket: String,
        mfaPublicKey: String,
        algorithm: String = "ES256",
        bearerToken: String? = null
    ): Request {
        require(mfaTicket.isNotBlank() && mfaPublicKey.isNotBlank())
        val json = JSONObject()
            .put("mfa_ticket", mfaTicket)
            .put("mfa_public_key", mfaPublicKey)
            .put("mfa_algorithm", algorithm)
            .toString()
        return plainJsonRequest("/api/v0/users/mfa/trusted_device/register", json, bearerToken)
    }

    fun mfaTrustedDeviceVerify(
        mfaTicket: String,
        mfaSignature: String,
        bearerToken: String? = null
    ): Request {
        require(mfaTicket.isNotBlank() && mfaSignature.isNotBlank())
        val json = JSONObject().put("mfa_ticket", mfaTicket).put("mfa_signature", mfaSignature).toString()
        return plainJsonRequest("/api/v0/users/mfa/trusted_device/verify", json, bearerToken)
    }

    fun mfaVerifySignature(mfaSessionId: String, mfaSignature: String?): Request {
        require(mfaSessionId.isNotBlank())
        val json = JSONObject().put("mfa_session_id", mfaSessionId).put("mfa_signature", mfaSignature ?: JSONObject.NULL).toString()
        return plainJsonRequest("/api/v0/users/mfa/verify_signature", json)
    }

    suspend fun mfaCreateVerificationCode(
        mfaSessionId: String,
        captchaMethod: CaptchaMethod = CaptchaMethod.NONE,
        turnstileToken: String? = null
    ): Request {
        require(mfaSessionId.isNotBlank())
        val deviceId = humanVerification.deviceId()
        if (deviceId.isBlank()) throw AuthPrerequisiteMissing("Genuine device ID is unavailable")
        val path = "/api/v0/users/mfa/create_verification_code"
        val json = JSONObject().apply {
            put("mfa_session_id", mfaSessionId)
            put("shumei_device_id", deviceId)
            when (captchaMethod) {
                CaptchaMethod.NONE -> Unit
                CaptchaMethod.HCAPTCHA -> {
                    val token = humanVerification.hcaptchaToken()
                    if (token.isBlank()) throw AuthPrerequisiteMissing("Требуется токен hCaptcha")
                    put("hcaptcha_token", token)
                }
                CaptchaMethod.SHUMEI -> {
                    val shumei = humanVerification.shumeiVerification()
                    if (shumei.rid.isBlank()) throw AuthPrerequisiteMissing("Требуется Shumei rid")
                    put("shumei_verification", shumei.toJson())
                }
            }
            turnstileToken?.takeIf { it.isNotBlank() }?.let { put("turnstile_token", it) }
        }.toString()
        val pow = challenges.guestPowResponse(path)
        runCatching {
            android.util.Log.i("DeepSeekAuth", "build $path captcha=$captchaMethod powLen=${pow.length}")
        }
        return Request.Builder()
            .url(baseUrl.trimEnd('/') + path)
            .post(json.toRequestBody("application/json; charset=utf-8".toMediaType()))
            .header("Accept", "application/json")
            .apply { if (pow.isNotBlank()) header("X-DS-Guest-Pow-Response", pow) }
            .withClientHeaders(headerContextProvider())
            .build()
    }

    fun mfaCheckVerificationCode(mfaSessionId: String, verificationCode: String): Request {
        require(mfaSessionId.isNotBlank() && verificationCode.isNotBlank())
        val json = JSONObject()
            .put("mfa_session_id", mfaSessionId)
            .put("verification_code", verificationCode)
            .toString()
        return plainJsonRequest("/api/v0/users/mfa/check_verification_code", json)
    }

    private fun plainJsonRequest(path: String, json: String, bearerToken: String? = null): Request = Request.Builder()
        .url(baseUrl.trimEnd('/') + path)
        .post(json.toRequestBody("application/json; charset=utf-8".toMediaType()))
        .header("Accept", "application/json")
        .apply {
            bearerToken?.takeIf { it.isNotBlank() }?.let { header("Authorization", "Bearer $it") }
        }
        .withClientHeaders(headerContextProvider())
        .build()
}








