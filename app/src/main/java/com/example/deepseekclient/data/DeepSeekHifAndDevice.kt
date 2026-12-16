package com.example.deepseekclient.data

import android.content.Context
import android.os.Build
import android.provider.Settings
import okhttp3.Request
import org.json.JSONObject
import java.security.MessageDigest
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Public SDK integration configuration extracted from `dia.java` and `cw.java` in DeepSeek 2.10.1.
 */
object DeepSeekSdkConfig {
    const val SHUMEI_ORGANIZATION = "P9usCUBauxft8eAmUXaZ"
    const val SHUMEI_APP_ID = "default"
    const val SHUMEI_HOST_EUR = "https://api-device-eur.fengkongcloud.com"
    const val SHUMEI_HOST_FALLBACK = "https://fp-sa-it-acc.fengkongcloud.com"
    const val SHUMEI_PUBLIC_KEY =
        "MIIDLzCCAhegAwIBAgIBMDANBgkqhkiG9w0BAQUFADAyMQswCQYDVQQGEwJDTjELMAkGA1UECwwCU00xFjAUBgNVBAMMDWUuaXNodW1laS5jb20wHhcNMjQwNjA3MDMwMDAzWhcNNDQwNjAyMDMwMDAzWjAyMQswCQYDVQQGEwJDTjELMAkGA1UECwwCU00xFjAUBgNVBAMMDWUuaXNodW1laS5jb20wggEiMA0GCSqGSIb3DQEBAQUAA4IBDwAwggEKAoIBAQCKfwaYlymHTceYtmqrrmToS9l2p7YTSHULqjOdVEqGlyB+I36vkxL+EnKaiMm2BXuIYP1u/Qthi20s1urH/a0EublyCdp2iuX2gn2zzBSmNaUd0OgLxBAF8VnlU0eUblDnuHemZ6Jl4AWWzAJJ96UrWjUFNLW5jnnuWWvPlzTJeOUCRYLJJlyelZ0yKTbKFxeHg3bXpl2kubJX4mxI4aAoFf/o3o4EmuZJlRFXSEEZNy2f48zHN3KnKw35LBZ/0ZKWo99d8jbe/5nGYyjBVXqHdysPTqDT8SjhC/e3D1EV8eUA0LdPbFJeqdtw8gt42GtMu220vYoxZFEPd5TMUWUnAgMBAAGjUDBOMB0GA1UdDgQWBBTI2FDJXm6+ZzH+14fKyE6HeA/jPTAfBgNVHSMEGDAWgBTI2FDJXm6+ZzH+14fKyE6HeA/jPTAMBgNVHRMEBTADAQH/MA0GCSqGSIb3DQEBBQUAA4IBAQB5a9tIKmwYZcoGAsU3AddF+mWLjdhmlzN5ixgoJErNmm4DMMV8yv8NXsAHe+KLn8viC1SSUhJAy0wPHenETXPIKnpBApPyxpD2jPkaRmuisUA5l6lIRJ9Z6KYfigl20oQWHByFz8t+wTq04ahIyJvGUZAmSdLeD4UAtN2UXwuxYsemerU9QP5aQzsOIcp3bDyz1zzKPRYt0gGAk8AkTlTokstekWxLAQFMqOM0Ob0zatQmlMDVBT51m2clobgLB9pYBCdi+gXKDaddz3oNnvFrFx2oFEe6wA9neHONAjxBs9m8MyrU32TcA8ZiECpzCTcvD2RXWw6v1oD07XQmZudy"
    const val HCAPTCHA_SITE_KEY = "352e5376-f2cc-43fe-a744-e51640449610"
}

data class HifQueryResult(val value: String, val ttlSeconds: Int)

data class HifMetadata(
    val dliq: String? = null,
    val leim: String? = null
)

/** Parses `HifQueryBizData` (`ag5`/`cg5`/`fg5.java`) + `x-hif-ttl` response header (`ic0.java`). */
object HifQueryResponseParser {
    fun parse(responseBody: String, ttlHeader: String?): HifQueryResult {
        val root = JSONObject(responseBody)
        val data = root.optJSONObject("data") ?: root
        val bizData = data.optJSONObject("biz_data") ?: data
        val value = bizData.optString("value").takeIf { it.isNotBlank() && it != "null" }
            ?: throw IllegalArgumentException("HIF response missing value")
        val ttl = ttlHeader?.trim()?.toIntOrNull()?.takeIf { it > 0 } ?: 0
        return HifQueryResult(value = value, ttlSeconds = ttl)
    }
}

class DeepSeekHifClient(
    private val transport: DeepSeekTransport,
    private val dliqUrl: String = "https://hif-dliq.deepseek.com/query",
    private val leimUrl: String = "https://hif-leim.deepseek.com/query"
) {
    @Volatile private var dliqValue: String? = null
    @Volatile private var dliqExpiresAtMs: Long = 0L
    @Volatile private var leimValue: String? = null
    @Volatile private var leimExpiresAtMs: Long = 0L

    fun currentMetadata(): HifMetadata = HifMetadata(dliq = dliqValue, leim = leimValue)

    suspend fun refreshIfExpired(nowMs: Long = System.currentTimeMillis()): HifMetadata {
        if (dliqValue == null || nowMs >= dliqExpiresAtMs) {
            fetch(dliqUrl)?.let { res ->
                dliqValue = res.value
                dliqExpiresAtMs = if (res.ttlSeconds > 0) nowMs + res.ttlSeconds * 1000L else Long.MAX_VALUE
            }
        }
        if (leimValue == null || nowMs >= leimExpiresAtMs) {
            fetch(leimUrl)?.let { res ->
                leimValue = res.value
                leimExpiresAtMs = if (res.ttlSeconds > 0) nowMs + res.ttlSeconds * 1000L else Long.MAX_VALUE
            }
        }
        return currentMetadata()
    }

    private suspend fun fetch(url: String): HifQueryResult? {
        val request = Request.Builder().url(url).get().withClientHeaders().build()
        return try {
            transport.execute(request).use { response ->
                if (!response.isSuccessful) return null
                val body = response.body?.string().orEmpty()
                HifQueryResponseParser.parse(body, response.header("x-hif-ttl"))
            }
        } catch (_: Exception) {
            null
        }
    }
}

/**
 * Mirrors `i04.java` (`x-device-id` header derivation): AES/CBC/PKCS5Padding with zero IV
 * and `MD5(packageName)` key over `"${androidId}_${brand}"`.
 */
class LocalAppDeviceIdProvider(context: Context) {
    private val appContext = context.applicationContext
    @Volatile private var cached: String? = null

    fun deviceId(): String? {
        cached?.let { return it }
        val androidId = try {
            Settings.Secure.getString(appContext.contentResolver, Settings.Secure.ANDROID_ID)
        } catch (_: Throwable) {
            null
        } ?: return null
        val derived = deriveDeviceId(androidId, Build.BRAND.orEmpty(), appContext.packageName)
        if (derived.isNotBlank()) cached = derived
        return derived.takeIf { it.isNotBlank() }
    }

    companion object {
        fun deriveDeviceId(androidId: String, brand: String, packageName: String): String {
            if (androidId.isBlank() || packageName.isBlank()) return ""
            val keyBytes = MessageDigest.getInstance("MD5").digest(packageName.toByteArray(Charsets.UTF_8))
            val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
            cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(keyBytes, "AES"), IvParameterSpec(ByteArray(16)))
            val encrypted = cipher.doFinal("${androidId}_$brand".toByteArray(Charsets.UTF_8))
            return Base64.getEncoder().encodeToString(encrypted).trim()
        }
    }
}
