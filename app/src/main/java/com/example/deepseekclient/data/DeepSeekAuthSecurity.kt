package com.example.deepseekclient.data

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.security.PublicKey
import java.security.KeyFactory
import java.security.spec.X509EncodedKeySpec
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.OAEPParameterSpec
import javax.crypto.spec.PSource
import javax.crypto.spec.SecretKeySpec
import java.security.spec.MGF1ParameterSpec

/**
 * Mirrors the APK's RequestBodyEncryption envelope (ccd.m + wj9): AES-128-CBC,
 * random 16-byte IV, RSA-OAEP SHA-256/MGF1-SHA256 wrapping key||IV.
 * The embedded RSA public key is the one provisioned by the official APK network plugin.
 */
object DeepSeekAuthKey {
    // RSA public key recovered from the official APK network plugin setup (g3a.java).
    private const val X509_BASE64 = "MIIBIjANBgkqhkiG9w0BAQEFAAOCAQ8AMIIBCgKCAQEA0RLAhx1TOJhAQBHS1LHXlnkfOg86O+uhsmKWNNkmugVrRqO6cl13SnjBs2otRYZGJd50xpBG4We2i6/oCJCwxA/49YZfIwaeDmTx+WBIN7qrwhwP7vGCi6Osesmn/Ddgdye6mifYkRpRMonQjGY6VPaUMTw1jjOAIKph5YZn0bDVmGLvs5eH6CoQYHM5/Z1Nfhj36VL28eZi3elJHoz/L6Tzi2wY1rCYqYHfepq3Ysy8y5Y5BeFJXN60RYLlbs+MRC+2kyJqcfApUnn1O/W2om9dhxc6Rc5dqas1YB4X4CWCttrKk/suhpIx9zpQY9kqtotbe5zweYaKv0rCVeqx8wIDAQAB"
    fun publicKey(): PublicKey {
        val encoded = java.util.Base64.getDecoder().decode(X509_BASE64)
        return KeyFactory.getInstance("RSA").generatePublic(X509EncodedKeySpec(encoded))
    }
}

class DeepSeekBodyEncryptor(private val publicKey: PublicKey = DeepSeekAuthKey.publicKey()) {
    data class EncryptedBody(val body: RequestBody, val wrappedKey: String)

    fun encrypt(plainText: String): EncryptedBody {
        val random = SecureRandom()
        val aesKey = ByteArray(16).also(random::nextBytes)
        val iv = ByteArray(16).also(random::nextBytes)
        val wrappedMaterial = aesKey + iv

        val rsa = Cipher.getInstance("RSA/ECB/OAEPPadding")
        rsa.init(
            Cipher.ENCRYPT_MODE,
            publicKey,
            OAEPParameterSpec("SHA-256", "MGF1", MGF1ParameterSpec.SHA256, PSource.PSpecified.DEFAULT)
        )
        val wrapped = Base64.getEncoder().encodeToString(rsa.doFinal(wrappedMaterial))

        val aes = Cipher.getInstance("AES/CBC/PKCS5Padding")
        aes.init(Cipher.ENCRYPT_MODE, SecretKeySpec(aesKey, "AES"), IvParameterSpec(iv))
        val encrypted = aes.doFinal(plainText.toByteArray(Charsets.UTF_8))
        return EncryptedBody(encrypted.toRequestBody("application/json; charset=utf-8".toMediaType()), wrapped)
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



