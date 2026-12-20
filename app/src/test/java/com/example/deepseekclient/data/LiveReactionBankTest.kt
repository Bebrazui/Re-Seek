package com.example.deepseekclient.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files

class LiveReactionBankTest {

    @Test
    fun matchesCommonSmallTalkAndAlternatesGreetings() {
        assertEquals("greet", LiveReactionBank.matchInstantReply("Привет", variantIndex = 0)?.key)
        assertEquals("greet_alt", LiveReactionBank.matchInstantReply("Привет!", variantIndex = 1)?.key)
        assertEquals("how_are_you", LiveReactionBank.matchInstantReply("Привет, как дела?")?.key)
        assertEquals("how_are_you", LiveReactionBank.matchInstantReply("Как ты?")?.key)
        assertEquals("what_doing", LiveReactionBank.matchInstantReply("Чё делаешь?")?.key)
        assertEquals("what_doing", LiveReactionBank.matchInstantReply("Чем занят")?.key)
        assertEquals("thanks", LiveReactionBank.matchInstantReply("Спасибо большое")?.key)
        assertEquals("greet", LiveReactionBank.matchInstantReply("Hello", variantIndex = 0)?.key)
    }

    @Test
    fun skipsRealTasksAndLongUtterances() {
        assertNull(LiveReactionBank.matchInstantReply("Привет, объясни мне квантовую физику"))
        assertNull(LiveReactionBank.matchInstantReply("Привет, напиши скрипт"))
        assertNull(LiveReactionBank.matchInstantReply("Привет, как дела у тебя сегодня вечером всё ли хорошо"))
        assertNull(LiveReactionBank.matchInstantReply("Спасибо, но расскажи подробнее про потоки"))
        assertNull(LiveReactionBank.matchInstantReply("   "))
    }

    @Test
    fun respectsCachedPredicateAndSavesLoadsClearsPcm() {
        val dir = Files.createTempDirectory("live_reactions_test").toFile()
        val mirrorDir = Files.createTempDirectory("live_reactions_mirror").toFile()
        try {
            val bank = LiveReactionBank(dir, mirrorDir)
            assertEquals(0, bank.readyCount())
            assertNull(bank.matchCached("Привет"))

            val fakePcm = ByteArray(1024) { (it % 127).toByte() }
            java.io.File(dir, "bc_ponyal.pcm").writeBytes(fakePcm)
            assertTrue(bank.savePcm("greet", fakePcm))
            assertTrue(bank.savePcm("bc_ugu", fakePcm))
            assertTrue(bank.savePcm("bc_aga", fakePcm))
            assertEquals(3, bank.readyCount())
            assertFalse(bank.isReady())

            assertEquals(3, bank.mirrorExistingToMirror())
            assertFalse(java.io.File(dir, "bc_ponyal.pcm").exists())
            assertTrue(java.io.File(mirrorDir, "greet.pcm").exists())

            assertEquals("greet", bank.matchCached("Привет", variantIndex = 1)?.key)
            assertEquals(1024, bank.loadPcm("greet")?.size)

            val firstBc = bank.pickBackchannel()?.first?.key
            val secondBc = bank.pickBackchannel()?.first?.key
            assertNotNull(firstBc)
            assertNotNull(secondBc)
            assertTrue(firstBc != secondBc)

            bank.clearAll()
            assertEquals(0, bank.readyCount())
            assertNull(bank.loadPcm("greet"))
            assertFalse(java.io.File(mirrorDir, "greet.pcm").exists())
        } finally {
            dir.deleteRecursively()
            mirrorDir.deleteRecursively()
        }
    }

    @Test
    fun stripsWavHeaderBeforeSaving() {
        val dir = Files.createTempDirectory("live_reactions_wav").toFile()
        try {
            val bank = LiveReactionBank(dir)
            val wav = ByteArray(44 + 800) { 1 }
            "RIFF".toByteArray().copyInto(wav, 0)
            "WAVE".toByteArray().copyInto(wav, 8)
            assertTrue(bank.savePcm("bc_tak", wav))
            assertEquals(800, bank.loadPcm("bc_tak")?.size)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun rejectsTinyAudioAndEstimatesDuration() {
        val dir = Files.createTempDirectory("live_reactions_tiny").toFile()
        try {
            val bank = LiveReactionBank(dir)
            assertFalse(bank.savePcm("bc_ugu", ByteArray(100)))
            assertEquals(1000L, LiveReactionBank.estimatePcmDurationMs(48_000, 24_000))
        } finally {
            dir.deleteRecursively()
        }
    }

    private fun LiveReactionBank.matchCached(text: String, variantIndex: Int = 0): LiveReactionClip? =
        LiveReactionBank.matchInstantReply(text, ::isClipCached, variantIndex)
}
