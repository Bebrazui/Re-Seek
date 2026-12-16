package com.example.deepseekclient.data

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

class DeepSeekPowSolverTest {
    @Test fun solvesSelfConsistent23RoundKeccakChallenge() {
        val salt = "test-salt"
        val expireAt = 1700000000L
        val targetNonce = 7L
        val digest = DeepSeekHashV1.digest("${salt}_${expireAt}_$targetNonce".toByteArray(Charsets.UTF_8))
        val challengeHex = digest.joinToString("") { "%02x".format(it) }

        val solved = DeepSeekHashV1.solve(salt, expireAt, challengeHex, difficulty = 20L)
        assertEquals(targetNonce, solved)
    }

    @Test fun returnsMinusOneWhenDifficultyTooLowOrChallengeInvalid() {
        val digest = DeepSeekHashV1.digest("s_1_5".toByteArray(Charsets.UTF_8))
        val challengeHex = digest.joinToString("") { "%02x".format(it) }
        assertEquals(-1L, DeepSeekHashV1.solve("s", 1L, challengeHex, difficulty = 3L))
        assertEquals(-1L, DeepSeekHashV1.solve("s", 1L, "abc", difficulty = 10L))
        assertEquals(-1L, DeepSeekHashV1.solve("s", 1L, challengeHex, difficulty = 0L))
    }

    @Test fun solvesParallelBatchAboveThreshold() {
        val salt = "parallel-salt"
        val expireAt = 1700001234L
        val targetNonce = 9_123L
        val digest = DeepSeekHashV1.digest("${salt}_${expireAt}_$targetNonce".toByteArray(Charsets.UTF_8))
        val challengeHex = digest.joinToString("") { "%02x".format(it) }

        val solved = DeepSeekHashV1.solve(salt, expireAt, challengeHex, difficulty = 12_000L)
        assertEquals(targetNonce, solved)
    }

    @Test fun solvesRealLiveGuestChallengeVector() {
        val solved = DeepSeekHashV1.solve(
            salt = "dc1b297e7bf27601f778",
            expireAt = 1797164734265L,
            challengeHex = "5e3cdfab91eaa912fb27406862653b3004c0f12a2f38a72b4e62b81141a92df0",
            difficulty = 20L
        )
        assertEquals(15L, solved)
    }

    @Test fun parsesServerChatChallengeAndEncodesBase64Solution() {
        val challenge = ServerChatChallengeParser.parse(
            """{"data":{"biz_data":{"challenge":{"algorithm":"DeepSeekHashV1","challenge":"0011","salt":"s1","signature":"sig1","difficulty":100,"expire_at":1234,"expire_after":300,"target_path":"/api/v0/chat/completion"}}}}"""
        )
        assertEquals("DeepSeekHashV1", challenge.algorithm)
        assertEquals(100L, challenge.difficulty)
        assertEquals(1234L, challenge.expireAt)

        val encoded = DeepSeekHashV1.encodeAuthedSolution(challenge, 42L, "/api/v0/chat/completion")
        val decoded = JSONObject(String(Base64.getDecoder().decode(encoded), Charsets.UTF_8))
        assertEquals("DeepSeekHashV1", decoded.getString("algorithm"))
        assertEquals(42L, decoded.getLong("answer"))
        assertEquals("sig1", decoded.getString("signature"))
        assertEquals("/api/v0/chat/completion", decoded.getString("target_path"))

        val guest = JSONObject(String(Base64.getDecoder().decode(DeepSeekHashV1.encodeGuestSolution("s1", 9L)), Charsets.UTF_8))
        assertEquals("s1", guest.getString("salt"))
        assertEquals(9L, guest.getLong("answer"))
        assertTrue(guest.length() == 2)
    }

    @Test(expected = IllegalStateException::class)
    fun rejectsServerChallengeWithNonZeroBizCode() {
        ServerChatChallengeParser.parse("""{"code":0,"msg":"","data":{"biz_code":40001,"biz_msg":"RATE_LIMIT","biz_data":null}}""")
    }
}
