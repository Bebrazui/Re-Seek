package com.example.deepseekclient.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.ishumei.smantifraud.ShumeiOfficialBridge
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class ShumeiState(
    val deviceId: String = "",
    val region: String = "GLOBAL",
    val rid: String = ""
)

/**
 * Integrates the official `ShumeiOfficialBridge` (`shumei.dex` + `libsmsdk.so`)
 * and stores user-supplied or SDK-issued Shumei values in AES-256-GCM encrypted prefs.
 * Never fabricates synthetic IDs or risk tokens when missing.
 */
class ShumeiPreferencesStore(context: Context) : ShumeiDeviceIdentityProvider {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences("deepseek_shumei_store", Context.MODE_PRIVATE)
    private val alias = "deepseek.mobile.shumei.v1"
    private val lock = Any()

    fun read(): ShumeiState = synchronized(lock) {
        val blob = prefs.getString("blob", null) ?: return ShumeiState()
        try {
            val raw = Base64.decode(blob, Base64.NO_WRAP)
            require(raw.size > 12)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(128, raw.copyOfRange(0, 12)))
            val json = JSONObject(String(cipher.doFinal(raw.copyOfRange(12, raw.size)), Charsets.UTF_8))
            ShumeiState(
                deviceId = json.optString("device_id"),
                region = json.optString("region", "GLOBAL").ifBlank { "GLOBAL" },
                rid = json.optString("rid")
            )
        } catch (_: Exception) {
            prefs.edit().remove("blob").commit()
            ShumeiState()
        }
    }

    fun save(state: ShumeiState) {
        synchronized(lock) {
            val json = JSONObject()
                .put("device_id", state.deviceId.trim())
                .put("region", state.region.trim().ifBlank { "GLOBAL" })
                .put("rid", state.rid.trim())
                .toString()
                .toByteArray(Charsets.UTF_8)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, secretKey())
            val encrypted = cipher.iv + cipher.doFinal(json)
            check(prefs.edit().putString("blob", Base64.encodeToString(encrypted, Base64.NO_WRAP)).commit())
        }
    }

    fun sdkDeviceIdOrNull(): String? =
        ShumeiOfficialBridge.currentDeviceIdOrNull()
            ?: runCatching {
                val clazz = Class.forName("com.ishumei.smantifraud.SmAntiFraud")
                (clazz.getMethod("getDeviceId").invoke(null) as? String)
                    ?.trim()
                    ?.takeIf { it.isNotBlank() && !it.startsWith("D") }
            }.getOrNull()

    suspend fun initializeOfficialSdk(hostUrl: String = DeepSeekSdkConfig.SHUMEI_HOST_EUR): Result<String> {
        sdkDeviceIdOrNull()?.let { existing ->
            persistDeviceIdIfNew(existing)
            return Result.success(existing)
        }
        return withContext(Dispatchers.IO) {
            val deferred = CompletableDeferred<Result<String>>()
            val ok = ShumeiOfficialBridge.initialize(
                appContext,
                DeepSeekSdkConfig.SHUMEI_ORGANIZATION,
                DeepSeekSdkConfig.SHUMEI_PUBLIC_KEY,
                hostUrl,
                object : ShumeiOfficialBridge.InitListener {
                    override fun onDeviceId(deviceId: String) {
                        val trimmed = deviceId.trim()
                        if (trimmed.isNotBlank() && !trimmed.startsWith("D")) {
                            persistDeviceIdIfNew(trimmed)
                            deferred.complete(Result.success(trimmed))
                        } else {
                            deferred.complete(Result.failure(AuthPrerequisiteMissing("Ошибка Shumei SDK: $trimmed")))
                        }
                    }

                    override fun onError(code: Int, detail: String) {
                        deferred.complete(Result.failure(AuthPrerequisiteMissing("Ошибка Shumei SDK ($code): $detail")))
                    }
                }
            )
            if (!ok && !deferred.isCompleted) {
                return@withContext Result.failure(
                    AuthPrerequisiteMissing("Сбой запуска Shumei SDK: ${ShumeiOfficialBridge.lastStatus()}")
                )
            }
            val res = withTimeoutOrNull(7000L) { deferred.await() }
            if (res != null) return@withContext res
            val polled = sdkDeviceIdOrNull()
            if (polled != null) {
                persistDeviceIdIfNew(polled)
                Result.success(polled)
            } else {
                val detail = ShumeiOfficialBridge.lastStatus().ifBlank { "таймаут ответа сервера Shumei" }
                Result.failure(AuthPrerequisiteMissing("Shumei ID не получен: $detail"))
            }
        }
    }

    private fun persistDeviceIdIfNew(deviceId: String) {
        val current = read()
        if (current.deviceId != deviceId) {
            save(current.copy(deviceId = deviceId))
        }
    }

    override suspend fun genuineDeviceId(): String {
        val resolved = sdkDeviceIdOrNull() ?: read().deviceId.trim()
        if (resolved.isNotBlank()) return resolved
        val fetched = initializeOfficialSdk().getOrElse { err ->
            throw AuthPrerequisiteMissing(err.message ?: "Требуется действительный Shumei device ID")
        }
        if (fetched.isBlank()) {
            throw AuthPrerequisiteMissing("Требуется действительный Shumei device ID")
        }
        return fetched
    }

    fun requireVerification(): ShumeiVerification {
        val current = read()
        if (current.rid.isBlank()) {
            throw AuthPrerequisiteMissing("Для этого действия требуется Shumei rid и region")
        }
        return ShumeiVerification(region = current.region.ifBlank { "GLOBAL" }, rid = current.rid)
    }

    fun savedRegion(): String = read().region.trim().ifBlank { "GLOBAL" }

    fun verificationOrNull(): ShumeiVerification? {
        val current = read()
        if (current.rid.isBlank()) return null
        return ShumeiVerification(region = current.region.ifBlank { "GLOBAL" }, rid = current.rid)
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
