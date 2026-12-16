package com.example.deepseekclient.data

import java.util.Base64
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Challenge payload returned by `/api/v0/chat/create_pow_challenge` (`ServerChatChallenge` / `f6a.java`).
 */
data class ServerChatChallenge(
    val algorithm: String,
    val challenge: String,
    val salt: String,
    val signature: String,
    val difficulty: Long,
    val expireAt: Long,
    val expireAfter: Long,
    val targetPath: String?
)

object ServerChatChallengeParser {
    fun parse(responseBody: String): ServerChatChallenge {
        if (responseBody.isBlank()) {
            throw IllegalStateException("Challenge response is empty")
        }
        val root = JSONObject(responseBody)
        val topCode = if (root.has("code") && !root.isNull("code")) root.optInt("code", 0) else 0
        val data = root.optJSONObject("data") ?: root
        val bizCode = if (data.has("biz_code") && !data.isNull("biz_code")) data.optInt("biz_code", 0) else 0
        if (topCode != 0 || bizCode != 0) {
            val msg = data.optString("biz_msg").takeIf { it.isNotBlank() && it != "null" }
                ?: root.optString("msg").takeIf { it.isNotBlank() && it != "null" }
                ?: responseBody.take(180)
            throw IllegalStateException("Challenge rejected (${if (bizCode != 0) bizCode else topCode}): $msg")
        }
        val bizData = data.optJSONObject("biz_data") ?: data
        val c = bizData.optJSONObject("challenge") ?: bizData.optJSONObject("guest_challenge") ?: bizData
        val algorithm = c.optString("algorithm").takeIf { it.isNotBlank() }
            ?: throw IllegalArgumentException("Challenge response missing algorithm: ${responseBody.take(180)}")
        val challenge = c.optString("challenge").takeIf { it.isNotBlank() }
            ?: throw IllegalArgumentException("Challenge response missing challenge")
        val salt = c.optString("salt").takeIf { it.isNotBlank() }
            ?: throw IllegalArgumentException("Challenge response missing salt")
        val signature = c.optString("signature").takeIf { it.isNotBlank() }
            ?: throw IllegalArgumentException("Challenge response missing signature")
        return ServerChatChallenge(
            algorithm = algorithm,
            challenge = challenge,
            salt = salt,
            signature = signature,
            difficulty = c.getLong("difficulty"),
            expireAt = c.getLong("expire_at"),
            expireAfter = c.getLong("expire_after"),
            targetPath = c.optString("target_path").takeIf { it.isNotBlank() && it != "null" }
        )
    }
}

/**
 * Pure Kotlin implementation of `DeepSeekHashV1` recovered from `librscrypto.so` (`sub_19bc0` + `sub_1a7e8`)
 * and `vf0.java` (`base = "${salt}_${expireAt}_"`).
 */
object DeepSeekHashV1 {
    private const val RATE_BYTES = 136
    private const val DIGEST_BYTES = 32

    private val ROUND_CONSTANTS = longArrayOf(
        0x0000000000000001L, 0x0000000000008082L, -0x7fffffffffff7f76L, -0x7fffffff7fff8000L,
        0x000000000000808bL, 0x0000000080000001L, -0x7fffffff7fff7f7fL, -0x7fffffffffff7ff7L,
        0x000000000000008aL, 0x0000000000000088L, 0x0000000080008009L, 0x000000008000000aL,
        0x000000008000808bL, -0x7fffffffffffff75L, -0x7fffffffffff7f77L, -0x7fffffffffff7ffdL,
        -0x7fffffffffff7ffeL, -0x7fffffffffffff80L, 0x000000000000800aL, -0x7fffffff7ffffff6L,
        -0x7fffffff7fff7f7fL, -0x7fffffffffff7f80L, 0x0000000080000001L, -0x7fffffff7fff7ff8L
    )

    private val RHO_OFFSETS = intArrayOf(
        0, 1, 62, 28, 27,
        36, 44, 6, 55, 20,
        3, 10, 43, 25, 39,
        41, 45, 15, 21, 8,
        18, 2, 61, 56, 14
    )

    private val PI_LANES = intArrayOf(
        0, 6, 12, 18, 24,
        3, 9, 10, 16, 22,
        1, 7, 13, 19, 20,
        4, 5, 11, 17, 23,
        2, 8, 14, 15, 21
    )

    /** Computes the 23-round SHA3-256 (`RC[1..23]`) digest matching `librscrypto.so` `sub_19bc0` + `sub_1a7e8`. */
    fun digest(input: ByteArray): ByteArray {
        val state = LongArray(25)
        var offset = 0
        while (offset + RATE_BYTES <= input.size) {
            xorBlock(state, input, offset, RATE_BYTES)
            keccakP23(state)
            offset += RATE_BYTES
        }
        val tail = ByteArray(RATE_BYTES)
        val remaining = input.size - offset
        if (remaining > 0) System.arraycopy(input, offset, tail, 0, remaining)
        tail[remaining] = (tail[remaining].toInt() xor 0x06).toByte()
        tail[RATE_BYTES - 1] = (tail[RATE_BYTES - 1].toInt() xor 0x80).toByte()
        xorBlock(state, tail, 0, RATE_BYTES)
        keccakP23(state)

        val out = ByteBuffer.allocate(DIGEST_BYTES).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until 4) out.putLong(state[i])
        return out.array()
    }

    /**
     * Searches `nonce` in `0 until difficulty` such that `digest("${salt}_${expireAt}_$nonce")`
     * matches [challengeHex]. Returns `-1` when parameters are invalid or no match is found.
     */
    fun solve(salt: String, expireAt: Long, challengeHex: String, difficulty: Long): Long {
        if (difficulty < 1L) return -1L
        val target = decodeHex(challengeHex) ?: return -1L
        if (target.size != DIGEST_BYTES) return -1L
        val base = "${salt}_${expireAt}_".toByteArray(Charsets.UTF_8)

        // Pre-absorb full 136-byte prefix blocks once, mirroring `sub_19bc0` optimization.
        val baseState = LongArray(25)
        val fullBytes = (base.size / RATE_BYTES) * RATE_BYTES
        var off = 0
        while (off < fullBytes) {
            xorBlock(baseState, base, off, RATE_BYTES)
            keccakP23(baseState)
            off += RATE_BYTES
        }
        val baseTailLen = base.size - fullBytes
        val workState = LongArray(25)
        val block = ByteArray(RATE_BYTES)

        for (nonce in 0L until difficulty) {
            System.arraycopy(baseState, 0, workState, 0, 25)
            val nonceBytes = nonce.toString().toByteArray(Charsets.US_ASCII)
            if (baseTailLen + nonceBytes.size < RATE_BYTES) {
                block.fill(0)
                if (baseTailLen > 0) System.arraycopy(base, fullBytes, block, 0, baseTailLen)
                System.arraycopy(nonceBytes, 0, block, baseTailLen, nonceBytes.size)
                val pos = baseTailLen + nonceBytes.size
                block[pos] = (block[pos].toInt() xor 0x06).toByte()
                block[RATE_BYTES - 1] = (block[RATE_BYTES - 1].toInt() xor 0x80).toByte()
                xorBlock(workState, block, 0, RATE_BYTES)
                keccakP23(workState)
            } else {
                val combined = ByteArray(baseTailLen + nonceBytes.size)
                if (baseTailLen > 0) System.arraycopy(base, fullBytes, combined, 0, baseTailLen)
                System.arraycopy(nonceBytes, 0, combined, baseTailLen, nonceBytes.size)
                var pos = 0
                while (pos + RATE_BYTES <= combined.size) {
                    xorBlock(workState, combined, pos, RATE_BYTES)
                    keccakP23(workState)
                    pos += RATE_BYTES
                }
                block.fill(0)
                val rem = combined.size - pos
                if (rem > 0) System.arraycopy(combined, pos, block, 0, rem)
                block[rem] = (block[rem].toInt() xor 0x06).toByte()
                block[RATE_BYTES - 1] = (block[RATE_BYTES - 1].toInt() xor 0x80).toByte()
                xorBlock(workState, block, 0, RATE_BYTES)
                keccakP23(workState)
            }
            if (matchesDigest(workState, target)) return nonce
        }
        return -1L
    }

    fun encodeAuthedSolution(challenge: ServerChatChallenge, answer: Long, targetPath: String): String {
        val json = JSONObject().apply {
            put("algorithm", challenge.algorithm)
            put("challenge", challenge.challenge)
            put("salt", challenge.salt)
            put("signature", challenge.signature)
            put("answer", answer)
            put("target_path", targetPath)
        }.toString()
        return Base64.getEncoder().encodeToString(json.toByteArray(Charsets.UTF_8))
    }

    fun encodeGuestSolution(salt: String, answer: Long): String {
        val json = JSONObject().apply {
            put("salt", salt)
            put("answer", answer)
        }.toString()
        return Base64.getEncoder().encodeToString(json.toByteArray(Charsets.UTF_8))
    }

    private fun matchesDigest(state: LongArray, target: ByteArray): Boolean {
        for (wordIdx in 0 until 4) {
            val word = state[wordIdx]
            val baseByte = wordIdx * 8
            for (b in 0 until 8) {
                if (((word ushr (b * 8)) and 0xffL).toByte() != target[baseByte + b]) return false
            }
        }
        return true
    }

    private fun decodeHex(hex: String): ByteArray? {
        if (hex.isEmpty() || (hex.length and 1) != 0) return null
        val out = ByteArray(hex.length / 2)
        for (i in out.indices) {
            val hi = Character.digit(hex[i * 2], 16)
            val lo = Character.digit(hex[i * 2 + 1], 16)
            if (hi < 0 || lo < 0) return null
            out[i] = ((hi shl 4) or lo).toByte()
        }
        return out
    }

    private fun xorBlock(state: LongArray, data: ByteArray, offset: Int, len: Int) {
        val words = len / 8
        for (i in 0 until words) {
            val idx = offset + i * 8
            val word = (data[idx].toLong() and 0xffL) or
                ((data[idx + 1].toLong() and 0xffL) shl 8) or
                ((data[idx + 2].toLong() and 0xffL) shl 16) or
                ((data[idx + 3].toLong() and 0xffL) shl 24) or
                ((data[idx + 4].toLong() and 0xffL) shl 32) or
                ((data[idx + 5].toLong() and 0xffL) shl 40) or
                ((data[idx + 6].toLong() and 0xffL) shl 48) or
                ((data[idx + 7].toLong() and 0xffL) shl 56)
            state[i] = state[i] xor word
        }
    }

    private fun keccakP23(state: LongArray) {
        val c = LongArray(5)
        val b = LongArray(25)
        for (round in 1 until 24) {
            for (x in 0 until 5) {
                c[x] = state[x] xor state[x + 5] xor state[x + 10] xor state[x + 15] xor state[x + 20]
            }
            for (x in 0 until 5) {
                val d = c[(x + 4) % 5] xor java.lang.Long.rotateLeft(c[(x + 1) % 5], 1)
                for (y in 0 until 25 step 5) state[x + y] = state[x + y] xor d
            }
            for (i in 0 until 25) {
                val src = PI_LANES[i]
                b[i] = java.lang.Long.rotateLeft(state[src], RHO_OFFSETS[src])
            }
            for (y in 0 until 25 step 5) {
                for (x in 0 until 5) {
                    state[y + x] = b[y + x] xor (b[y + (x + 1) % 5].inv() and b[y + (x + 2) % 5])
                }
            }
            state[0] = state[0] xor ROUND_CONSTANTS[round]
        }
    }
}

/**
 * Live [ChatProofProvider] backed by `POST /api/v0/chat/create_pow_challenge` and [DeepSeekHashV1].
 */
class DeepSeekChatProofProvider(
    private val transport: DeepSeekTransport,
    private val baseUrl: String = "https://chat.deepseek.com",
    private val targetPath: String = "/api/v0/chat/completion",
    private val headerContextProvider: () -> ClientHeaderContext = { ClientHeaderContext() }
) : ChatProofProvider {
    private data class CachedProof(val value: String, val createdAtMs: Long)

    private val lock = Any()
    private var cached: CachedProof? = null
    private var inFlight: CompletableDeferred<String>? = null

    override suspend fun proofForCompletion(): String? {
        val fresh = synchronized(lock) {
            val item = cached
            cached = null
            item?.takeIf { System.currentTimeMillis() - it.createdAtMs <= PREWARM_TTL_MS }?.value
        }
        if (fresh != null) return fresh

        val pending = synchronized(lock) { inFlight }
        if (pending != null) {
            val awaited = runCatching { pending.await() }.getOrNull()
            if (!awaited.isNullOrBlank()) {
                val consumed = synchronized(lock) {
                    val item = cached
                    if (item != null && item.value == awaited) {
                        cached = null
                        true
                    } else {
                        false
                    }
                }
                if (consumed) return awaited
            }
        }
        return proofForPath(targetPath)
    }

    override suspend fun prewarmCompletionProof() {
        val needStart = synchronized(lock) {
            val validCached = cached?.let { System.currentTimeMillis() - it.createdAtMs <= PREWARM_TTL_MS } == true
            if (validCached || inFlight != null) {
                false
            } else {
                inFlight = CompletableDeferred()
                true
            }
        }
        if (!needStart) return

        val deferred = synchronized(lock) { inFlight } ?: return
        try {
            val value = proofForPath(targetPath).orEmpty()
            synchronized(lock) {
                if (value.isNotBlank()) {
                    cached = CachedProof(value, System.currentTimeMillis())
                }
                inFlight = null
            }
            deferred.complete(value)
        } catch (t: Throwable) {
            synchronized(lock) { inFlight = null }
            deferred.completeExceptionally(t)
        }
    }

    override suspend fun proofForPath(targetPath: String): String? {
        val payload = JSONObject().put("target_path", targetPath).toString()
        val request = Request.Builder()
            .url("${baseUrl.trimEnd('/')}/api/v0/chat/create_pow_challenge")
            .post(payload.toRequestBody("application/json; charset=utf-8".toMediaType()))
            .header("Accept", "application/json")
            .withClientHeaders(headerContextProvider())
            .build()
        val challenge = transport.execute(request).use { response ->
            if (!response.isSuccessful) throw response.toHttpStatusException()
            val body = response.body?.string().orEmpty()
            runCatching {
                android.util.Log.i("DeepSeekHttp", "create_pow_challenge http=${response.code} len=${body.length} snippet=${body.take(160)}")
            }
            ServerChatChallengeParser.parse(body)
        }
        if (challenge.algorithm != "DeepSeekHashV1") {
            throw IllegalStateException("Unsupported PoW algorithm: ${challenge.algorithm}")
        }
        val answer = withContext(Dispatchers.Default) {
            DeepSeekHashV1.solve(challenge.salt, challenge.expireAt, challenge.challenge, challenge.difficulty)
        }
        if (answer < 0L) throw IllegalStateException("Failed to solve PoW within difficulty ${challenge.difficulty}")
        return DeepSeekHashV1.encodeAuthedSolution(challenge, answer, targetPath)
    }

    private companion object {
        const val PREWARM_TTL_MS = 22_000L
    }
}

/**
 * Live [AuthChallengeProvider] backed by `POST /api/v0/users/create_guest_challenge` (`yeb.smali` / `vc5.java`)
 * and [DeepSeekHashV1].
 */
class DeepSeekGuestPowProvider(
    private val transport: DeepSeekTransport,
    private val baseUrl: String = "https://chat.deepseek.com",
    private val headerContextProvider: () -> ClientHeaderContext = { ClientHeaderContext() }
) : AuthChallengeProvider {
    override suspend fun guestPowResponse(path: String): String {
        val payload = JSONObject().put("target_path", path).toString()
        val request = Request.Builder()
            .url("${baseUrl.trimEnd('/')}/api/v0/users/create_guest_challenge")
            .post(payload.toRequestBody("application/json; charset=utf-8".toMediaType()))
            .header("Accept", "application/json")
            .withClientHeaders(headerContextProvider())
            .build()
        val challenge = transport.execute(request).use { response ->
            if (!response.isSuccessful) throw response.toHttpStatusException()
            ServerChatChallengeParser.parse(response.body?.string().orEmpty())
        }
        if (challenge.algorithm != "DeepSeekHashV1") {
            throw IllegalStateException("Unsupported GuestPow algorithm: ${challenge.algorithm}")
        }
        val answer = DeepSeekHashV1.solve(challenge.salt, challenge.expireAt, challenge.challenge, challenge.difficulty)
        if (answer < 0L) throw IllegalStateException("Failed to solve GuestPow within difficulty ${challenge.difficulty}")
        return DeepSeekHashV1.encodeGuestSolution(challenge.salt, answer)
    }
}
