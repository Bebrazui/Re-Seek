package com.example.deepseekclient.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ServerQuotaStatusTest {
    @Test
    fun parsesUserChatStatusEnvelopeWithQuotasAndMute() {
        val json = """
            {
              "code": 0,
              "msg": "",
              "data": {
                "biz_code": 0,
                "biz_data": {
                  "generated_at": 1765970000.5,
                  "mute": {
                    "mute_until": 1765973600.0,
                    "msg": "Temporarily muted"
                  },
                  "quotas": [
                    {
                      "model_type": "deepseek_reasoner",
                      "is_exhausted": true,
                      "reset_at": 1765977200.0,
                      "msg": "Usage limit reached",
                      "alert": {
                        "show_key": "quota_r1",
                        "content": {
                          "title": "Limit reached",
                          "description": "Try again later"
                        }
                      }
                    },
                    {
                      "model_type": "deepseek_chat",
                      "is_exhausted": false
                    }
                  ]
                }
              }
            }
        """.trimIndent()

        val status = ServerQuotaParser.parseChatStatus(json, nowMs = 1_765_970_000_000L)
        assertEquals(1765970000.5, status.generatedAtSec!!, 0.01)
        assertNotNull(status.mute)
        assertTrue(status.mute!!.isActive(1_765_970_000_000L))
        assertEquals("Temporarily muted", status.mute!!.message)
        assertEquals(2, status.quotas.size)

        val r1 = status.quotas[0]
        assertEquals("deepseek_reasoner", r1.modelType)
        assertTrue(r1.isExhausted)
        assertEquals(1765977200.0, r1.resetAtSec!!, 0.01)
        assertEquals("Usage limit reached", r1.message)
        assertEquals("Limit reached", r1.alertTitle)
        assertEquals("Try again later", r1.alertDescription)

        assertFalse(status.quotas[1].isExhausted)
        assertEquals(1, status.exhaustedQuotas.size)
        assertEquals(1765973600.0, status.nearestResetAtSec(1_765_970_000_000L)!!, 0.01)
    }

    @Test
    fun classifiesBizCode29AndHttp429AndSessionLimits() {
        val biz29 = DeepSeekBizException(
            bizCode = 29,
            bizMessage = "usage_limit_reached",
            path = "/api/v0/chat/completion",
            rawBody = """{"code":0,"data":{"biz_code":29,"biz_msg":"usage_limit_reached"}}"""
        )
        val parsed29 = ServerLimitErrorParser.parseException(biz29)
        assertNotNull(parsed29)
        assertEquals(ServerLimitErrorKind.USAGE_LIMIT_REACHED, parsed29!!.kind)
        assertEquals(29, parsed29.bizCode)

        val http3 = HttpStatusException(
            statusCode = 400,
            path = "/api/v0/chat/completion",
            detail = """{"code":0,"data":{"biz_code":3,"biz_msg":"max message count"}}"""
        )
        val parsed3 = ServerLimitErrorParser.parseException(http3)
        assertNotNull(parsed3)
        assertEquals(ServerLimitErrorKind.SESSION_MESSAGE_LIMIT, parsed3!!.kind)

        val http10 = HttpStatusException(
            statusCode = 400,
            path = "/api/v0/chat/completion",
            detail = """{"code":0,"data":{"biz_code":10,"biz_msg":"session_file_limit_exceeded"}}"""
        )
        val parsed10 = ServerLimitErrorParser.parseException(http10)
        assertNotNull(parsed10)
        assertEquals(ServerLimitErrorKind.SESSION_FILE_LIMIT, parsed10!!.kind)

        val http429 = HttpStatusException(statusCode = 429, path = "/api/v0/chat/completion", detail = "Too Many Requests")
        val parsed429 = ServerLimitErrorParser.parseException(http429)
        assertNotNull(parsed429)
        assertEquals(ServerLimitErrorKind.RATE_LIMITED, parsed429!!.kind)

        val generic = HttpStatusException(statusCode = 500, path = "/api/v0/chat/completion", detail = "Internal error")
        assertNull(ServerLimitErrorParser.parseException(generic))
    }

    @Test
    fun formatsRemainingTimeCleanly() {
        val nowMs = 1_700_000_000_000L
        assertEquals("2ч 15м", ServerLimitErrorParser.formatRemainingTime((nowMs / 1000.0) + 8100.0, nowMs, isRussian = true))
        assertEquals("2h 15m", ServerLimitErrorParser.formatRemainingTime((nowMs / 1000.0) + 8100.0, nowMs, isRussian = false))
        assertNull(ServerLimitErrorParser.formatRemainingTime((nowMs / 1000.0) - 10.0, nowMs, isRussian = true))
    }

    @Test
    fun readsRemainingPercentFromQuotaMessage() {
        val json = """
            {"code":0,"msg":"","data":{"biz_code":0,"biz_msg":"","biz_data":{
              "generated_at":1797836805.497,"mute":null,
              "quotas":[{"model_type":null,"is_exhausted":false,"reset_at":1797872400.0,
                "msg":"You have 13% of today's quota remaining.","alert":null}]}}}
        """.trimIndent()
        val quota = ServerQuotaParser.parseChatStatus(json).quotas.single()
        assertEquals(13, quota.remainingPercent)
        assertFalse(quota.isExhausted)
        assertEquals(0, quota.copy(isExhausted = true).remainingPercent)
        assertNull(quota.copy(message = "Usage resets at 100% of nothing").remainingPercent)
        assertNull(quota.copy(message = null).remainingPercent)
    }}
