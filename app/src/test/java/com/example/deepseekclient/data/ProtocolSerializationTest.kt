package com.example.deepseekclient.data

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class ProtocolSerializationTest {
    @Test fun completionUsesRecoveredWireKeys() {
        val json = CompletionPayload("session", null, "hello", false, "device").toJson()
        assertEquals("session", json.getString("chat_session_id"))
        assertEquals("hello", json.getString("prompt"))
        assertTrue(json.isNull("parent_message_id"))
        assertEquals(0, json.getJSONArray("ref_file_ids").length())
        assertFalse(json.getBoolean("thinking_enabled"))
        assertFalse(json.getBoolean("search_enabled"))
        assertTrue(json.isNull("audio_id"))
        assertTrue(json.isNull("client_stream_id"))
        assertEquals("device", json.getString("shumei_device_id"))
        assertFalse(json.has("device_id"))
    }

    @Test fun emailRegistrationNestsCredentialsUnderPayload() {
        val json = EmailRegistration("NL", "en", "device", "test@example.invalid", "123456", "test-password").toJson()
        val payload = json.getJSONObject("payload")
        assertEquals("android", json.getString("os"))
        assertEquals("test@example.invalid", payload.getString("email"))
        assertEquals("123456", payload.getString("email_verification_code"))
        assertEquals("test-password", payload.getString("password"))
        assertFalse(json.has("password"))
    }

    @Test fun emailVerificationUsesExactSerializerKeys() {
        val json = CreateEmailCodePayload(
            "test@example.invalid", "en", ShumeiVerification("NL", "rid-value"),
            "hcaptcha-token", "device-id", "register"
        ).toJson()
        assertEquals("NL", json.getJSONObject("shumei_verification").getString("region"))
        assertEquals("rid-value", json.getJSONObject("shumei_verification").getString("rid"))
        assertEquals("hcaptcha-token", json.getString("hcaptcha_token"))
        assertEquals("device-id", json.getString("device_id"))
        assertEquals("register", json.getString("scenario"))
        assertFalse(json.has("turnstile_token"))
    }

    @Test fun smsVerificationUsesExactSerializerKeys() {
        val json = CreateSmsCodePayload(
            "612345678", "ticket", "en", ShumeiVerification("NL", "rid"),
            "hcaptcha", "device", "register"
        ).toJson()
        assertEquals("612345678", json.getString("mobile_number"))
        assertEquals("ticket", json.getString("ticket"))
        assertEquals("android", json.getString("os"))
        assertEquals("register", json.getString("scenario"))
    }

    @Test fun chatSessionParserReadsServerChatSession() {
        val session = ChatSessionParser.parse(
            """{"data":{"chat_session":{"id":"session-123","title":"New chat","current_message_id":41,"model_type":"deepseek"},"ttl_seconds":3600}}"""
        )
        assertEquals("session-123", session.id)
        assertEquals("New chat", session.title)
        assertEquals(41, session.currentMessageId)
        assertEquals("deepseek", session.modelType)
        assertEquals(3600, session.ttlSeconds)
    }

    @Test fun bundledRsaKeyParses() {
        assertEquals("RSA", DeepSeekAuthKey.publicKey().algorithm)
    }

    @Test fun emailVerificationRequestRequiresServerProofAndEncryptsBody() = runBlocking {
        val auth = DeepSeekAuthRequests(
            challenges = object : AuthChallengeProvider {
                override suspend fun guestPowResponse(path: String) = "server-issued-proof"
            },
            humanVerification = object : AuthHumanVerificationProvider {
                override suspend fun shumeiVerification() = ShumeiVerification("NL", "rid")
                override suspend fun hcaptchaToken() = "captcha-token"
                override suspend fun deviceId() = "device-id"
            }
        )
        val request = auth.createEmailVerificationCode("test@example.invalid", "en", "register")
        assertEquals("/api/v0/users/create_email_verification_code", request.url.encodedPath)
        assertEquals("server-issued-proof", request.header("X-DS-Guest-Pow-Response"))
        assertNotNull(request.header("x-request-encryption-key"))
        assertTrue(request.body!!.contentLength() > 0)
    }

    @Test fun emailCodeCheckIsEncryptedButDoesNotRequestGuestPow() = runBlocking {
        val auth = DeepSeekAuthRequests(
            challenges = object : AuthChallengeProvider {
                override suspend fun guestPowResponse(path: String) = error("GuestPow not used for code check")
            },
            humanVerification = object : AuthHumanVerificationProvider {
                override suspend fun shumeiVerification() = error("No Shumei required")
                override suspend fun hcaptchaToken() = error("No captcha required")
                override suspend fun deviceId() = error("No device ID required")
            }
        )
        val request = auth.checkEmailVerificationCode("test@example.invalid", "123456")
        assertEquals("/api/v0/users/check_email_code", request.url.encodedPath)
        assertNull(request.header("X-DS-Guest-Pow-Response"))
        assertNotNull(request.header("x-request-encryption-key"))
    }

    @Test fun recoveredLoginDtosUseExpectedWireKeys() {
        val email = EmailPasswordLogin("fixture@example.invalid", "fixture", "device").toJson()
        assertEquals("fixture@example.invalid", email.getString("email"))
        assertEquals("device", email.getString("device_id"))
        assertEquals("android", email.getString("os"))

        val phone = PhonePasswordLogin("612345678", "fixture", "device", "+31").toJson()
        assertEquals("612345678", phone.getString("mobile"))
        assertEquals("+31", phone.getString("area_code"))
        assertEquals("android", phone.getString("os"))

        val sms = SmsLogin("612345678", "123456", null, "device").toJson()
        assertEquals("123456", sms.getString("sms_verification_code"))
        assertEquals("android", sms.getString("os"))
        assertTrue(sms.isNull("area_code"))
    }

    @Test fun protocolRequestsAttachRecoveredClientHeaders() {
        val adapter = ChatProtocolAdapter()
        val request = adapter.buildCompletionRequest(
            CompletionPayload("session-1", null, "hi", false, "shumei-1")
        )
        assertEquals("android", request.header("x-client-platform"))
        assertEquals("2.10.1", request.header("x-client-version"))
        assertEquals("com.deepseek.chat", request.header("x-client-bundle-id"))
        assertEquals("https://chat.deepseek.com/", request.header("Referer"))
        assertTrue(request.header("User-Agent")?.startsWith("DeepSeek/2.10.1 Android/") == true)
        assertNotNull(request.header("x-client-locale"))
        assertNotNull(request.header("x-client-timezone-offset"))
        assertEquals("POST", adapter.buildLogoutRequest().method)
        assertEquals("/api/v0/users/logout", adapter.buildLogoutRequest().url.encodedPath)

        val history = adapter.buildHistoryMessagesRequest("sess-9", "default", 3, 99)
        assertEquals("/api/v0/chat/history_messages", history.url.encodedPath)
        assertEquals("sess-9", history.url.queryParameter("chat_session_id"))
        assertEquals("3", history.url.queryParameter("cache_version"))

        val stop = adapter.buildStopStreamRequest("sess-9", 12)
        assertEquals("/api/v0/chat/stop_stream", stop.url.encodedPath)

        val resume = adapter.buildResumeStreamRequest("sess-9", 12, "text")
        assertEquals("/api/v0/chat/resume_stream", resume.url.encodedPath)
        assertEquals("text/event-stream", resume.header("Accept"))
    }

    @Test fun serializesSecondaryChatOpsHifAndDeviceIdHeaders() {
        val adapter = ChatProtocolAdapter {
            ClientHeaderContext(
                deviceId = "dev-header-1",
                hif = HifMetadata(dliq = "dliq-val", leim = "leim-val")
            )
        }
        val regen = adapter.buildRegenerateRequest(
            RegeneratePayload("s1", 9, thinkingEnabled = true, searchEnabled = false, shumeiDeviceId = "sm1", verbosity = "high")
        )
        assertEquals("/api/v0/chat/regenerate", regen.url.encodedPath)
        assertEquals("dev-header-1", regen.header("x-device-id"))
        assertEquals("dliq-val", regen.header("x-hif-dliq"))
        assertEquals("leim-val", regen.header("x-hif-leim"))

        val editJson = EditMessagePayload("s1", 4, "edited", "sm1", action = "edit").toJson()
        assertEquals(4, editJson.getInt("message_id"))
        assertEquals("edit", editJson.getString("action"))

        val contJson = ContinuePayload("s1", 5, fallbackToResume = true, shumeiDeviceId = "sm1").toJson()
        assertTrue(contJson.getBoolean("fallback_to_resume"))

        val fbJson = MessageFeedbackPayload("s1", 5, "GOOD", "other", "ok").toJson()
        assertEquals("GOOD", fbJson.getString("feedback_type"))
        assertEquals("other", fbJson.getString("feedback_tag"))

        val hif = HifQueryResponseParser.parse("""{"data":{"biz_data":{"value":"hv-1"}}}""", "120")
        assertEquals("hv-1", hif.value)
        assertEquals(120, hif.ttlSeconds)

        val derived = LocalAppDeviceIdProvider.deriveDeviceId("1234567890abcdef", "Pixel", "com.deepseek.chat")
        assertTrue(derived.isNotBlank())

        val smsWithoutTicket = CreateSmsCodePayload(
            "+79991112233", null, "ru", ShumeiVerification("eu", "rid-1"), "hc", "dev", "login"
        ).toJson()
        assertFalse(smsWithoutTicket.has("ticket"))

        val history = ChatHistoryParser.parse(
            """{"data":{"biz_data":{"chat_session":{"id":"s-h1","title":"Loaded","current_message_id":2},"chat_messages":[{"message_id":1,"parent_id":null,"role":"USER","fragments":[{"type":"REQUEST","content":"hi"}]},{"message_id":2,"parent_id":1,"role":"ASSISTANT","feedback":"LIKE","fragments":[{"type":"THINK","content":"step"},{"type":"RESPONSE","content":"hello"}]}]}}}"""
        )
        assertEquals("s-h1", history.session.id)
        assertEquals(2, history.messages.size)
        assertEquals("USER", history.messages[0].role)
        assertEquals("hi", history.messages[0].content)
        assertEquals("step", history.messages[1].thinking)
        assertEquals("hello", history.messages[1].content)
        assertEquals("LIKE", history.messages[1].feedback)

        val page = ChatSessionParser.parsePage(
            """{"data":{"biz_data":{"chat_sessions":[{"id":"s1","title":"First","pinned":true,"updated_at":1700000.125}],"has_more":true}}}"""
        )
        assertEquals(1, page.sessions.size)
        assertEquals("s1", page.sessions[0].id)
        assertTrue(page.sessions[0].pinned)
        assertTrue(page.hasMore)

        val fetchReq = adapter.buildFetchSessionPageRequest(cursorPinned = false, cursorUpdatedAt = 1700000.125)
        assertEquals("/api/v0/chat_session/fetch_page", fetchReq.url.encodedPath)
        assertEquals("false", fetchReq.url.queryParameter("lte_cursor.pinned"))
        assertEquals("1700000.125", fetchReq.url.queryParameter("lte_cursor.updated_at"))

        val delReq = adapter.buildDeleteSessionRequest("s1")
        assertEquals("/api/v0/chat_session/delete", delReq.url.encodedPath)

        val nullableVerify = CreateEmailCodePayload("a@b.c", "ru", null, null, "dev", "register").toJson()
        assertTrue(nullableVerify.isNull("shumei_verification"))
        assertTrue(nullableVerify.isNull("hcaptcha_token"))
    }

    @Test fun mfaCreateVerificationCodeUsesSingleChosenCaptchaProvider() = runBlocking {
        val auth = DeepSeekAuthRequests(
            challenges = object : AuthChallengeProvider {
                override suspend fun guestPowResponse(path: String) = "guest-pow"
            },
            humanVerification = object : AuthHumanVerificationProvider {
                override suspend fun shumeiVerification() = ShumeiVerification("GLOBAL", "rid-only")
                override suspend fun hcaptchaToken() = "hcaptcha-only"
                override suspend fun deviceId() = "dev-1"
            }
        )
        fun bodyJson(req: okhttp3.Request): org.json.JSONObject {
            val buf = okio.Buffer()
            req.body!!.writeTo(buf)
            return org.json.JSONObject(buf.readUtf8())
        }

        val noneJson = bodyJson(auth.mfaCreateVerificationCode("mfa-1", CaptchaMethod.NONE))
        assertEquals("mfa-1", noneJson.getString("mfa_session_id"))
        assertEquals("dev-1", noneJson.getString("shumei_device_id"))
        assertFalse(noneJson.has("hcaptcha_token"))
        assertFalse(noneJson.has("shumei_verification"))

        val hcapReq = auth.mfaCreateVerificationCode("mfa-1", CaptchaMethod.HCAPTCHA)
        assertEquals("guest-pow", hcapReq.header("X-DS-Guest-Pow-Response"))
        val hcapJson = bodyJson(hcapReq)
        assertEquals("hcaptcha-only", hcapJson.getString("hcaptcha_token"))
        assertFalse(hcapJson.has("shumei_verification"))

        val smJson = bodyJson(auth.mfaCreateVerificationCode("mfa-1", CaptchaMethod.SHUMEI))
        assertEquals("rid-only", smJson.getJSONObject("shumei_verification").getString("rid"))
        assertFalse(smJson.has("hcaptcha_token"))

        val regReq = auth.mfaTrustedDeviceRegister("t-1", "pk-1", bearerToken = "user-jwt")
        assertEquals("Bearer user-jwt", regReq.header("Authorization"))
        val verifyReq = auth.mfaTrustedDeviceVerify("t-1", "sig-1", bearerToken = "user-jwt")
        assertEquals("Bearer user-jwt", verifyReq.header("Authorization"))
    }
}
