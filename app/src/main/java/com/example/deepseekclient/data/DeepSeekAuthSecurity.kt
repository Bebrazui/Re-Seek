package com.example.deepseekclient.data

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.security.KeyFactory
import java.security.PublicKey
import java.security.SecureRandom
import java.security.spec.MGF1ParameterSpec
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.OAEPParameterSpec
import javax.crypto.spec.PSource
import javax.crypto.spec.SecretKeySpec

/**
 * Envelope encryption for authentication and verification requests:
 * AES-128-CBC payload with a fresh 16-byte IV, wrapped by RSA-OAEP SHA-256 / MGF1-SHA256.
 */
object DeepSeekAuthKey {
    private const val DEFAULT_X509_BASE64 = "MIIBIjANBgkqhkiG9w0BAQEFAAOCAQ8AMIIBCgKCAQEA0RLAhx1TOJhAQBHS1LHXlnkfOg86O+uhsmKWNNkmugVrRqO6cl13SnjBs2otRYZGJd50xpBG4We2i6/oCJCwxA/49YZfIwaeDmTx+WBIN7qrwhwP7vGCi6Osesmn/Ddgdye6mifYkRpRMonQjGY6VPaUMTw1jjOAIKph5YZn0bDVmGLvs5eH6CoQYHM5/Z1Nfhj36VL28eZi3elJHoz/L6Tzi2wY1rCYqYHfepq3Ysy8y5Y5BeFJXN60RYLlbs+MRC+2kyJqcfApUnn1O/W2om9dhxc6Rc5dqas1YB4X4CWCttrKk/suhpIx9zpQY9kqtotbe5zweYaKv0rCVeqx8wIDAQAB"

    @Volatile
    private var activeBase64: String = DEFAULT_X509_BASE64

    @Volatile
    private var cachedKey: PublicKey? = null

    fun publicKey(): PublicKey {
        cachedKey?.let { return it }
        synchronized(this) {
            cachedKey?.let { return it }
            val parsed = parseX509Base64(activeBase64)
            cachedKey = parsed
            return parsed
        }
    }

    fun updatePublicKeyBase64(newBase64: String): Boolean = runCatching {
        val clean = newBase64
            .replace("-----BEGIN PUBLIC KEY-----", "")
            .replace("-----END PUBLIC KEY-----", "")
            .replace(Regex("\\s+"), "")
        require(clean.isNotEmpty())
        val parsed = parseX509Base64(clean)
        synchronized(this) {
            activeBase64 = clean
            cachedKey = parsed
        }
        true
    }.getOrDefault(false)

    fun resetDefaultKey() {
        synchronized(this) {
            activeBase64 = DEFAULT_X509_BASE64
            cachedKey = null
        }
    }

    private fun parseX509Base64(base64: String): PublicKey {
        val encoded = Base64.getDecoder().decode(base64)
        return KeyFactory.getInstance("RSA").generatePublic(X509EncodedKeySpec(encoded))
    }
}

class DeepSeekBodyEncryptor(
    private val publicKeyProvider: () -> PublicKey = DeepSeekAuthKey::publicKey
) {
    constructor(publicKey: PublicKey) : this({ publicKey })

    data class EncryptedBody(val body: RequestBody, val wrappedKey: String)

    fun encrypt(plainText: String): EncryptedBody {
        val aesKey = ByteArray(16)
        val iv = ByteArray(16)
        var wrappedMaterial: ByteArray? = null
        try {
            sharedRandom.nextBytes(aesKey)
            sharedRandom.nextBytes(iv)
            val material = ByteArray(aesKey.size + iv.size)
            System.arraycopy(aesKey, 0, material, 0, aesKey.size)
            System.arraycopy(iv, 0, material, aesKey.size, iv.size)
            wrappedMaterial = material

            val rsa = Cipher.getInstance("RSA/ECB/OAEPPadding")
            rsa.init(
                Cipher.ENCRYPT_MODE,
                publicKeyProvider(),
                OAEPParameterSpec("SHA-256", "MGF1", MGF1ParameterSpec.SHA256, PSource.PSpecified.DEFAULT)
            )
            val wrapped = Base64.getEncoder().encodeToString(rsa.doFinal(material))

            val aes = Cipher.getInstance("AES/CBC/PKCS5Padding")
            aes.init(Cipher.ENCRYPT_MODE, SecretKeySpec(aesKey, "AES"), IvParameterSpec(iv))
            val encrypted = aes.doFinal(plainText.toByteArray(Charsets.UTF_8))
            return EncryptedBody(encrypted.toRequestBody("application/json; charset=utf-8".toMediaType()), wrapped)
        } finally {
            aesKey.fill(0)
            iv.fill(0)
            wrappedMaterial?.fill(0)
        }
    }

    private companion object {
        val sharedRandom = SecureRandom()
    }
}

/** Server-issued security values are injected; no CAPTCHA/PoW/device value is fabricated. */
interface AuthChallengeProvider {
    suspend fun guestPowResponse(path: String): String
}

interface ShumeiDeviceIdentityProvider {
    suspend fun genuineDeviceId(): String
}

class AuthPrerequisiteMissing(message: String) : IllegalStateException(message)
