package com.example.deepseekclient.data.connectors

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Токены коннекторов: AES-GCM под ключом Android Keystore с привязкой к allowlist хостов.
 * Подмена hosts в manifest.json не позволяет выпустить сохранённый токен на сторонний домен.
 */
class ConnectorSecretStore(context: Context) {
    sealed interface Lookup {
        data class Valid(val token: String) : Lookup
        data object Missing : Lookup
        data class HostMismatch(val boundHosts: List<String>, val currentHosts: List<String>) : Lookup
    }

    private val prefs = context.applicationContext
        .getSharedPreferences("connector_secrets", Context.MODE_PRIVATE)
    private val lock = Any()
    private val alias = "deepseek.mobile.connectors.v1"

    fun has(id: String): Boolean = prefs.contains(prefKey(id))

    fun getForHosts(
        id: String,
        currentHosts: List<String>,
        allowLegacyMigration: Boolean = false
    ): Lookup = synchronized(lock) {
        val plain = decryptPayload(id) ?: return Lookup.Missing
        val normalizedCurrent = normalizeHosts(currentHosts)
        val parsed = parseStoredPayload(plain)
        if (parsed == null) {
            // Запись старого формата без списка хостов: разрешаем автоматическую привязку
            // только для неизменённого встроенного манифеста.
            if (allowLegacyMigration && normalizedCurrent.isNotEmpty()) {
                encryptAndStore(id, plain, normalizedCurrent)
                return Lookup.Valid(plain)
            }
            return Lookup.HostMismatch(emptyList(), normalizedCurrent)
        }

        val (token, boundHosts) = parsed
        if (boundHosts.isEmpty() || normalizedCurrent.isEmpty()) {
            return Lookup.HostMismatch(boundHosts, normalizedCurrent)
        }
        val boundSet = boundHosts.toSet()
        val allMatch = normalizedCurrent.all { it in boundSet }
        return if (allMatch) {
            Lookup.Valid(token)
        } else {
            Lookup.HostMismatch(boundHosts, normalizedCurrent)
        }
    }

    fun get(id: String): String? = synchronized(lock) {
        val plain = decryptPayload(id) ?: return null
        return parseStoredPayload(plain)?.first ?: plain
    }

    fun put(id: String, token: String, allowedHosts: List<String> = emptyList()) = synchronized(lock) {
        val clean = token.trim()
        if (clean.isEmpty()) {
            prefs.edit().remove(prefKey(id)).apply()
            return
        }
        val normalizedHosts = normalizeHosts(allowedHosts)
        encryptAndStore(id, clean, normalizedHosts)
    }

    fun remove(id: String) = synchronized(lock) {
        prefs.edit().remove(prefKey(id)).apply()
    }

    private fun decryptPayload(id: String): String? {
        val blob = prefs.getString(prefKey(id), null) ?: return null
        return runCatching {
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

    private fun encryptAndStore(id: String, token: String, normalizedHosts: List<String>) {
        val payload = if (normalizedHosts.isNotEmpty()) {
            JSONObject().apply {
                put("v", 2)
                put("token", token)
                put("hosts", JSONArray(normalizedHosts))
            }.toString()
        } else {
            token
        }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        val encrypted = cipher.iv + cipher.doFinal(payload.toByteArray(Charsets.UTF_8))
        prefs.edit()
            .putString(prefKey(id), Base64.encodeToString(encrypted, Base64.NO_WRAP))
            .apply()
    }

    private fun parseStoredPayload(raw: String): Pair<String, List<String>>? {
        val trimmed = raw.trim()
        if (!trimmed.startsWith("{")) return null
        return runCatching {
            val obj = JSONObject(trimmed)
            val token = obj.optString("token")
            if (token.isBlank()) return null
            val arr = obj.optJSONArray("hosts") ?: JSONArray()
            val hosts = buildList {
                for (i in 0 until arr.length()) {
                    arr.optString(i).trim().lowercase().takeIf { it.isNotEmpty() }?.let(::add)
                }
            }
            token to hosts.distinct().sorted()
        }.getOrNull()
    }

    private fun normalizeHosts(hosts: List<String>): List<String> =
        hosts.map { it.trim().lowercase() }.filter { it.isNotEmpty() }.distinct().sorted()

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
