package com.example.deepseekclient.data

import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DeepSeekTransportAuthTest {
    @Test fun attachesBearerTokenToAuthenticatedApiCalls() {
        val transport = DeepSeekTransport(authTokenProvider = { "test-session-token" })
        val request = Request.Builder().url("https://chat.deepseek.com/api/v0/users/current").get().build()
        assertEquals("Bearer test-session-token", transport.authenticatedRequest(request).header("Authorization"))
    }

    @Test fun doesNotAttachBearerTokenToPasswordLogin() {
        val transport = DeepSeekTransport(authTokenProvider = { "test-session-token" })
        val request = Request.Builder().url("https://chat.deepseek.com/api/v0/users/login").post(ByteArray(0).toRequestBody()).build()
        assertNull(transport.authenticatedRequest(request).header("Authorization"))
    }

    @Test fun doesNotSendDeepSeekTokenToOtherHosts() {
        val transport = DeepSeekTransport(authTokenProvider = { "test-session-token" })
        val request = Request.Builder().url("https://example.com/api/v0/users/current").get().build()
        assertNull(transport.authenticatedRequest(request).header("Authorization"))
    }

    @Test fun preservesExplicitAuthorizationHeader() {
        val transport = DeepSeekTransport(authTokenProvider = { "stored-token" })
        val request = Request.Builder().url("https://chat.deepseek.com/api/v0/users/current")
            .header("Authorization", "Bearer explicit-token").get().build()
        assertEquals("Bearer explicit-token", transport.authenticatedRequest(request).header("Authorization"))
    }

    @Test fun scopesBearerTokenToConfiguredBaseUrlHost() {
        val transport = DeepSeekTransport(baseUrl = "https://staging.example.test", authTokenProvider = { "test-token" })
        val matching = Request.Builder().url("https://staging.example.test/api/v0/users/current").get().build()
        val other = Request.Builder().url("https://chat.deepseek.com/api/v0/users/current").get().build()
        assertEquals("Bearer test-token", transport.authenticatedRequest(matching).header("Authorization"))
        assertNull(transport.authenticatedRequest(other).header("Authorization"))
    }
}

