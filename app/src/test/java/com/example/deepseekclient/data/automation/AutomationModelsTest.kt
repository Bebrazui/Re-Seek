package com.example.deepseekclient.data.automation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class AutomationModelsTest {
    @Test fun roundTripsAndNormalizesRuleJson() {
        val raw = AutomationRule(
            id = "r1",
            title = "  Утро  ",
            prompt = "  Проверь статус  ",
            enabled = true,
            scheduleType = AutomationScheduleType.DAILY_TIME,
            intervalMinutes = 5, // clamped to >= 15
            hour = 29, // clamped to 23
            minute = 75, // clamped to 59
            thinkingEnabled = true,
            searchEnabled = false,
            agentEnabled = true,
            checkUrl = "https://example.com/feed.json",
            checkKeyword = "release"
        ).normalized()
        assertEquals(15, raw.intervalMinutes)
        assertEquals(23, raw.hour)
        assertEquals(59, raw.minute)
        val restored = AutomationRule.fromJson(raw.toJson())
        assertEquals(raw, restored)
    }

    @Test fun preCheckSkipsUnchangedAndMissingKeyword() {
        val base = AutomationRule(
            id = "c1",
            title = "RSS",
            prompt = "Summarize",
            checkUrl = "https://example.com/rss",
            checkKeyword = "release"
        )
        val noMatch = AutomationPreCheck.evaluate(base, 200, "nothing interesting")
        assertTrue(noMatch is PreCheckOutcome.Skip && noMatch.status == "SKIPPED_NO_MATCH")

        val firstRun = AutomationPreCheck.evaluate(base, 200, "new release 2.0")
        assertTrue(firstRun is PreCheckOutcome.Run)
        val hash = (firstRun as PreCheckOutcome.Run).newHash

        val unchanged = AutomationPreCheck.evaluate(base.copy(lastCheckHash = hash), 200, "new release 2.0")
        assertTrue(unchanged is PreCheckOutcome.Skip && unchanged.status == "SKIPPED_UNCHANGED")

        val changed = AutomationPreCheck.evaluate(base.copy(lastCheckHash = hash), 200, "new release 2.1")
        assertTrue(changed is PreCheckOutcome.Run)

        val httpErr = AutomationPreCheck.evaluate(base, 503, "new release 2.1")
        assertTrue(httpErr is PreCheckOutcome.Skip && httpErr.status == "CHECK_HTTP_503")
    }

    @Test fun safeHttpsUrlRejectsCleartextAndShortValues() {
        assertTrue(AutomationPreCheck.isSafeHttpsUrl("https://api.github.com/repos/a/b"))
        assertFalse(AutomationPreCheck.isSafeHttpsUrl("http://example.com"))
        assertFalse(AutomationPreCheck.isSafeHttpsUrl("file:///etc/passwd"))
        assertFalse(AutomationPreCheck.isSafeHttpsUrl("https://"))
    }

    @Test fun nextDailyTriggerRollsToTomorrowWhenTimePassed() {
        val zone = ZoneId.of("UTC")
        val morning = ZonedDateTime.of(2026, 12, 20, 7, 30, 0, 0, zone).toInstant().toEpochMilli()
        val sameDay = AutomationScheduleMath.nextDailyTriggerMillis(8, 0, morning, zone)
        assertEquals(
            ZonedDateTime.of(2026, 12, 20, 8, 0, 0, 0, zone).toInstant().toEpochMilli(),
            sameDay
        )

        val evening = ZonedDateTime.of(2026, 12, 20, 9, 0, 0, 0, zone).toInstant().toEpochMilli()
        val nextDay = AutomationScheduleMath.nextDailyTriggerMillis(8, 0, evening, zone)
        assertEquals(
            ZonedDateTime.of(2026, 12, 21, 8, 0, 0, 0, zone).toInstant().toEpochMilli(),
            nextDay
        )
    }
}
