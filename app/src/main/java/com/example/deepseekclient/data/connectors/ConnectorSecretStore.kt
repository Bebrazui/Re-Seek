package com.example.deepseekclient.data.connectors

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Токены коннекторов: AES-GCM под ключом Android Keystore.
 * Значения никогда не попадают в манифест, shell, лог или ответ модели.
 */
class ConnectorSecretStore(context: Context) {
    private val prefs = context.applicationContext
        .getSharedPreferences("connector_secrets", Context.MODE_PRIVATE)
    private val lock = Any()
    private val alias = "deepseek.mobile.connectors.v1"

    fun has(id: String): Boolean = prefs.contains(prefKey(id))

    fun get(id: String): String? = synchronized(lock) {
        val blob = prefs.getString(prefKey(id), null) ?: return null
        runCatching {
            val encrypted = Base64.decode(blob, Base64.NO_WRAP)
            require(encrypted.size > 12) { "Invalid connector ciphertext" }
            val iv = encrypted.copyOfRange(0, 12)
            val ciphertext = encrypted.copyOfRange(12, encrypted.size)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(128, iv))
            String(cipher.doFinal(ciphertext), Charsets.UTF_8)
        }.getOrElse {
            prefs.edit().remove(prefKey(id)).apply()
            null
        }
    }

    fun put(id: String, token: String) = synchronized(lock) {
        val clean = token.trim()
        if (clean.isEmpty()) {
            prefs.edit().remove(prefKey(id)).apply()
            return
        }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        val encrypted = cipher.iv + cipher.doFinal(clean.toByteArray(Charsets.UTF_8))
        prefs.edit()
            .putString(prefKey(id), Base64.encodeToString(encrypted, Base64.NO_WRAP))
            .apply()
    }

    fun remove(id: String) = synchronized(lock) {
        prefs.edit().remove(prefKey(id)).apply()
    }

    private fun prefKey(id: String): String = "token_$id"

    private fun secretKey(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        try {
            (keyStore.getKey(alias, null) as? SecretKey)?.let { return it }
        } catch (_: Exception) {
            keyStore.deleteEntry(alias)
        }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(
                alias,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return generator.generateKey()
    }
}
