package com.example.deepseekclient.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import org.json.JSONObject
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class MfaTrustedDeviceRegistration(
    val mfaTicket: String,
    val credentialId: String,
    val mfaChallenge: String
)

data class MfaTrustedDeviceVerified(
    val credentialId: String,
    val expireAt: Long
)

object MfaResponseParser {
    fun parseTrustedDeviceRegister(responseBody: String): MfaTrustedDeviceRegistration {
        val biz = unwrapBizData(responseBody)
        return MfaTrustedDeviceRegistration(
            mfaTicket = biz.getString("mfa_ticket"),
            credentialId = biz.getString("credential_id"),
            mfaChallenge = biz.getString("mfa_challenge")
        )
    }

    fun parseTrustedDeviceVerify(responseBody: String): MfaTrustedDeviceVerified {
        val biz = unwrapBizData(responseBody)
        return MfaTrustedDeviceVerified(
            credentialId = biz.getString("credential_id"),
            expireAt = biz.getLong("expire_at")
        )
    }

    private fun unwrapBizData(body: String): JSONObject {
        val root = JSONObject(body)
        val data = root.optJSONObject("data") ?: root
        return data.optJSONObject("biz_data") ?: data
    }
}

/**
 * Mirrors `b1d.java` / `inb.java` / `jnb.java` / `sm8.java`: manages an Android Keystore
 * `secp256r1` ECDSA keypair (`alias = "mfa_device"`) and signs trusted-device register/verify payloads.
 */
class MfaTrustedDeviceManager(
    context: Context,
    private val keyAlias: String = "mfa_device"
) {
    private val prefs = context.applicationContext.getSharedPreferences("deepseek_mfa_device", Context.MODE_PRIVATE)
    private val credWrapAlias = "deepseek.mobile.mfa.cred.v1"
    private val lock = Any()

    fun credentialId(): String? = synchronized(lock) {
        val blob = prefs.getString("cred_blob", null) ?: return null
        try {
            val encrypted = Base64.getDecoder().decode(blob)
            require(encrypted.size > 12)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, wrapKey(), GCMParameterSpec(128, encrypted.copyOfRange(0, 12)))
            String(cipher.doFinal(encrypted.copyOfRange(12, encrypted.size)), Charsets.UTF_8)
                .takeIf { it.isNotBlank() }
        } catch (_: Exception) {
            prefs.edit().remove("cred_blob").apply()
            null
        }
    }

    fun saveCredentialId(credentialId: String) = synchronized(lock) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, wrapKey())
        val encrypted = cipher.iv + cipher.doFinal(credentialId.toByteArray(Charsets.UTF_8))
        prefs.edit().putString("cred_blob", Base64.getEncoder().encodeToString(encrypted)).apply()
    }

    fun clearCredentialId() = synchronized(lock) {
        prefs.edit().remove("cred_blob").apply()
    }

    fun ensureKeyPairAndPublicKeyBase64(): String? = synchronized(lock) {
        val keyPair = loadOrGenerateKeyPair() ?: return null
        return Base64.getEncoder().encodeToString(keyPair.public.encoded)
    }

    fun signRegister(mfaChallenge: String, mfaTicket: String, credentialId: String): String? =
        sign(buildRegisterSigningPayload(mfaChallenge, mfaTicket, credentialId))

    fun signVerify(mfaChallenge: String, mfaSessionId: String, credentialId: String): String? =
        sign(buildVerifySigningPayload(mfaChallenge, mfaSessionId, credentialId))

    private fun sign(payload: ByteArray): String? = synchronized(lock) {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val entry = keyStore.getEntry(keyAlias, null) as? KeyStore.PrivateKeyEntry ?: return null
        return try {
            val signature = Signature.getInstance("SHA256withECDSA")
            signature.initSign(entry.privateKey)
            signature.update(payload)
            Base64.getEncoder().encodeToString(signature.sign())
        } catch (_: KeyPermanentlyInvalidatedException) {
            keyStore.deleteEntry(keyAlias)
            clearCredentialId()
            null
        } catch (_: Exception) {
            null
        }
    }

    private fun loadOrGenerateKeyPair(): KeyPair? {
        return try {
            val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            val existing = keyStore.getEntry(keyAlias, null) as? KeyStore.PrivateKeyEntry
            if (existing != null) {
                KeyPair(existing.certificate.publicKey, existing.privateKey)
            } else {
                val generator = KeyPairGenerator.getInstance("EC", "AndroidKeyStore")
                generator.initialize(
                    KeyGenParameterSpec.Builder(keyAlias, KeyProperties.PURPOSE_SIGN)
                        .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
                        .setDigests(KeyProperties.DIGEST_SHA256)
                        .setUserAuthenticationRequired(false)
                        .build()
                )
                generator.generateKeyPair()
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun wrapKey(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        try {
            (keyStore.getKey(credWrapAlias, null) as? SecretKey)?.let { return it }
        } catch (_: Exception) {
            keyStore.deleteEntry(credWrapAlias)
        }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(credWrapAlias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return generator.generateKey()
    }

    companion object {
        fun buildRegisterSigningPayload(mfaChallenge: String, mfaTicket: String, credentialId: String): ByteArray =
            "$mfaChallenge\n$mfaTicket\n$credentialId\nregister".toByteArray(Charsets.UTF_8)

        fun buildVerifySigningPayload(mfaChallenge: String, mfaSessionId: String, credentialId: String): ByteArray =
            "$mfaChallenge\n$mfaSessionId\n$credentialId\nverify".toByteArray(Charsets.UTF_8)
    }
}
