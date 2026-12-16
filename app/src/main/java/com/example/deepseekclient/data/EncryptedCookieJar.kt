package com.example.deepseekclient.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import org.json.JSONArray
import org.json.JSONObject
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Persists session cookies only as AES-GCM ciphertext under an Android Keystore key. */
class EncryptedCookieJar(context: Context) : ClearableCookieJar {
    private val prefs = context.applicationContext.getSharedPreferences("deepseek_session", Context.MODE_PRIVATE)
    private val lock = Any()
    private val cookies = mutableListOf<Cookie>()
    private var loaded = false
    private val alias = "deepseek.mobile.session.cookies.v1"

    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) = synchronized(lock) {
        loadLocked()
        val now = System.currentTimeMillis()
        this.cookies.removeAll { it.expiresAt < now }
        cookies.forEach { incoming ->
            this.cookies.removeAll {
                it.name == incoming.name && it.domain == incoming.domain && it.path == incoming.path
            }
            if (incoming.expiresAt >= now) this.cookies += incoming
        }
        persistLocked()
    }

    override fun loadForRequest(url: HttpUrl): List<Cookie> = synchronized(lock) {
        loadLocked()
        val now = System.currentTimeMillis()
        cookies.removeAll { it.expiresAt < now }
        cookies.filter { it.matches(url) }
    }

    override fun clear() = synchronized(lock) {
        cookies.clear()
        loaded = true
        prefs.edit().remove("blob").apply()
    }

    private fun loadLocked() {
        if (loaded) return
        loaded = true
        val blob = prefs.getString("blob", null) ?: return
        try {
            val encrypted = Base64.decode(blob, Base64.NO_WRAP)
            require(encrypted.size > 12) { "Invalid cookie ciphertext" }
            val iv = encrypted.copyOfRange(0, 12)
            val ciphertext = encrypted.copyOfRange(12, encrypted.size)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(128, iv))
            val json = JSONArray(String(cipher.doFinal(ciphertext), Charsets.UTF_8))
            for (i in 0 until json.length()) {
                val item = json.getJSONObject(i)
                val builder = Cookie.Builder()
                    .name(item.getString("name"))
                    .value(item.getString("value"))
                    .path(item.getString("path"))
                if (item.optBoolean("host_only")) builder.hostOnlyDomain(item.getString("domain"))
                else builder.domain(item.getString("domain"))
                if (item.optBoolean("persistent")) builder.expiresAt(item.getLong("expires_at"))
                if (item.optBoolean("secure")) builder.secure()
                if (item.optBoolean("http_only")) builder.httpOnly()
                cookies += builder.build()
            }
        } catch (_: Exception) {
            cookies.clear()
            prefs.edit().remove("blob").apply()
        }
    }

    private fun persistLocked() {
        val json = JSONArray()
        cookies.forEach { cookie ->
            json.put(JSONObject().apply {
                put("name", cookie.name)
                put("value", cookie.value)
                put("domain", cookie.domain)
                put("host_only", cookie.hostOnly)
                put("path", cookie.path)
                put("persistent", cookie.persistent)
                if (cookie.persistent) put("expires_at", cookie.expiresAt)
                put("secure", cookie.secure)
                put("http_only", cookie.httpOnly)
            })
        }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        val encrypted = cipher.iv + cipher.doFinal(json.toString().toByteArray(Charsets.UTF_8))
        prefs.edit().putString("blob", Base64.encodeToString(encrypted, Base64.NO_WRAP)).apply()
    }

    private fun secretKey(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        try {
            (keyStore.getKey(alias, null) as? SecretKey)?.let { return it }
        } catch (_: Exception) {
            keyStore.deleteEntry(alias)
            prefs.edit().remove("blob").apply()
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



