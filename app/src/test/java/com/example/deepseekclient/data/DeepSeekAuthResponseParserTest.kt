package com.example.deepseekclient.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeepSeekAuthResponseParserTest {
    @Test fun parsesOfficialLoginBizDataAndUserToken() {
        val parsed = DeepSeekAuthResponseParser.parseLogin(
            """{"data":{"biz_code":0,"biz_data":{"user":{"token":"secret-token","id":"user-7","email":"a@example.test","mobile_number":"+10000000000"}}}}"""
        )
        assertEquals("user-7", parsed.userId)
        assertEquals("a@example.test", parsed.email)
        assertEquals("+10000000000", parsed.mobileNumber)
        assertEquals("secret-token", parsed.token)
        assertEquals(null, parsed.mfaTicket)
    }

    @Test fun parsesOptionalMfaTicketAndMarksSessionUnauthenticated() {
        val parsed = DeepSeekAuthResponseParser.parseLogin(
            """{"data":{"biz_data":{"user":{"token":"secret-token","id":"user-8"},"mfa_ticket":"pending-ticket"}}}"""
        )
        assertEquals("pending-ticket", parsed.mfaTicket)
        val session = DeepSeekAuthSession(parsed.token, parsed.userId, parsed.email, parsed.mobileNumber, parsed.mfaTicket)
        assertFalse(session.isAuthenticated)
    }

    @Test fun sessionWithoutMfaIsAuthenticated() {
        assertTrue(DeepSeekAuthSession("token", "id", null, null, null).isAuthenticated)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsResponseWithoutToken() {
        DeepSeekAuthResponseParser.parseLogin("""{"data":{"biz_data":{"user":{"id":"user-9"}}}}""")
    }

    @Test fun parsesMfaChallengeStepAndTrustedDeviceResponses() {
        val sigStep = DeepSeekAuthResponseParser.parseLoginStep(
            """{"data":{"biz_code":13,"biz_data":{"mfa_session_id":"mfa-s1","mfa_challenge":"chal-1"}}}"""
        ) as DeepSeekParsedLogin.MfaChallenge
        assertEquals("mfa-s1", sigStep.mfaSessionId)
        assertEquals("chal-1", sigStep.mfaChallenge)

        val codeStep = DeepSeekAuthResponseParser.parseLoginStep(
            """{"data":{"biz_code":14,"biz_data":{"mfa_session_id":"mfa-s2"}}}"""
        ) as DeepSeekParsedLogin.MfaChallenge
        assertEquals("mfa-s2", codeStep.mfaSessionId)
        assertEquals(null, codeStep.mfaChallenge)

        val reg = MfaResponseParser.parseTrustedDeviceRegister(
            """{"data":{"biz_data":{"mfa_ticket":"t1","credential_id":"c1","mfa_challenge":"mc1"}}}"""
        )
        assertEquals("c1", reg.credentialId)
        assertEquals(
            "mc1\nt1\nc1\nregister",
            String(MfaTrustedDeviceManager.buildRegisterSigningPayload("mc1", "t1", "c1"), Charsets.UTF_8)
        )
        assertEquals(
            "mc1\nms1\nc1\nverify",
            String(MfaTrustedDeviceManager.buildVerifySigningPayload("mc1", "ms1", "c1"), Charsets.UTF_8)
        )
    }
}
