package com.example.deepseekclient.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import okhttp3.CookieJar
import org.json.JSONObject
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

interface ClearableCookieJar : CookieJar {
    fun clear()
}

data class DeepSeekAuthSession(
    val token: String?,
    val userId: String,
    val email: String?,
    val mobileNumber: String?,
    val mfaTicket: String?
) {
    val isAuthenticated: Boolean get() = !token.isNullOrBlank() && mfaTicket.isNullOrBlank()
}

interface DeepSeekAuthSessionStore {
    fun save(session: DeepSeekAuthSession)
    fun read(): DeepSeekAuthSession?
    fun bearerToken(): String? = read()?.takeIf { it.isAuthenticated }?.token
    fun clear()
}

/** AES-256-GCM encrypted SharedPreferences payload; key material remains in Android Keystore. */
class EncryptedAuthSessionStore(context: Context) : DeepSeekAuthSessionStore {
    private val prefs = context.applicationContext.getSharedPreferences("deepseek_auth_session", Context.MODE_PRIVATE)
    private val alias = "deepseek.mobile.auth.session.v1"
    private val lock = Any()

    override fun save(session: DeepSeekAuthSession) {
        synchronized(lock) {
            val json = JSONObject().apply {
                put("token", session.token ?: JSONObject.NULL)
                put("user_id", session.userId)
                put("email", session.email ?: JSONObject.NULL)
                put("mobile_number", session.mobileNumber ?: JSONObject.NULL)
                put("mfa_ticket", session.mfaTicket ?: JSONObject.NULL)
            }.toString().toByteArray(Charsets.UTF_8)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, secretKey())
            val encrypted = cipher.iv + cipher.doFinal(json)
            check(prefs.edit().putString("blob", Base64.encodeToString(encrypted, Base64.NO_WRAP)).commit())
        }
    }

    override fun read(): DeepSeekAuthSession? = synchronized(lock) {
        val blob = prefs.getString("blob", null) ?: return null
        try {
            val encrypted = Base64.decode(blob, Base64.NO_WRAP)
            require(encrypted.size > 12)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(128, encrypted.copyOfRange(0, 12)))
            val json = JSONObject(String(cipher.doFinal(encrypted.copyOfRange(12, encrypted.size)), Charsets.UTF_8))
            DeepSeekAuthSession(
                token = json.optString("token").takeUnless { it.isBlank() || it == "null" },
                userId = json.getString("user_id"),
                email = json.optString("email").takeUnless { it.isBlank() || it == "null" },
                mobileNumber = json.optString("mobile_number").takeUnless { it.isBlank() || it == "null" },
                mfaTicket = json.optString("mfa_ticket").takeUnless { it.isBlank() || it == "null" }
            )
        } catch (_: Exception) {
            prefs.edit().remove("blob").commit()
            null
        }
    }

    override fun clear() {
        synchronized(lock) { prefs.edit().remove("blob").commit() }
    }

    private fun secretKey(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        try {
            (keyStore.getKey(alias, null) as? SecretKey)?.let { return it }
        } catch (_: Exception) {
            keyStore.deleteEntry(alias)
        }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return generator.generateKey()
    }
}

data class DeepSeekLoginPayload(
    val token: String,
    val userId: String,
    val email: String?,
    val mobileNumber: String?,
    val mfaTicket: String?
)

/** Parses UsersLoginResponseBizData (r2c/p2c), ServerUserInfo (p7a/n7a) and MfaSessionResponseBizData (qn7/on7). */
sealed interface DeepSeekParsedLogin {
    data class Authenticated(val payload: DeepSeekLoginPayload) : DeepSeekParsedLogin
    data class MfaChallenge(val mfaSessionId: String, val mfaChallenge: String?) : DeepSeekParsedLogin
    data class BizRejected(val bizCode: Int, val message: String?) : DeepSeekParsedLogin
}

object DeepSeekAuthResponseParser {
    fun parseLoginStep(responseBody: String): DeepSeekParsedLogin {
        val root = JSONObject(responseBody)
        val envelope = root.optJSONObject("data") ?: root
        val bizCode = if (envelope.has("biz_code") && !envelope.isNull("biz_code")) envelope.optInt("biz_code", 0) else 0
        val bizData = envelope.optJSONObject("biz_data") ?: envelope
        if (bizCode == 13 || bizCode == 14) {
            val mfaSessionId = bizData.optString("mfa_session_id").takeIf { it.isNotBlank() && it != "null" }
                ?: throw IllegalArgumentException("MFA response missing mfa_session_id")
            val challenge = bizData.optString("mfa_challenge").takeUnless { it.isBlank() || it == "null" }
            return DeepSeekParsedLogin.MfaChallenge(mfaSessionId, challenge)
        }
        if (bizCode != 0) {
            val msg = envelope.optString("biz_msg").takeUnless { it.isBlank() || it == "null" }
                ?: root.optString("msg").takeUnless { it.isBlank() || it == "null" }
            return DeepSeekParsedLogin.BizRejected(bizCode, msg)
        }
        return DeepSeekParsedLogin.Authenticated(parseLogin(responseBody))
    }

    fun parseLogin(responseBody: String): DeepSeekLoginPayload {
        val root = JSONObject(responseBody)
        val envelope = root.optJSONObject("data") ?: root
        val bizData = envelope.optJSONObject("biz_data") ?: envelope
        val user = bizData.optJSONObject("user") ?: envelope.optJSONObject("user")
            ?: throw IllegalArgumentException("Login response does not contain a user")
        val token = user.optString("token").takeIf { it.isNotBlank() && it != "null" }
            ?: throw IllegalArgumentException("Login response does not contain a session token")
        val userId = user.optString("id").takeIf { it.isNotBlank() && it != "null" }
            ?: throw IllegalArgumentException("Login response does not contain a user ID")
        return DeepSeekLoginPayload(
            token = token,
            userId = userId,
            email = user.optString("email").takeUnless { it.isBlank() || it == "null" },
            mobileNumber = user.optString("mobile_number").takeUnless { it.isBlank() || it == "null" },
            mfaTicket = bizData.optString("mfa_ticket").takeUnless { it.isBlank() || it == "null" }
        )
    }
}


