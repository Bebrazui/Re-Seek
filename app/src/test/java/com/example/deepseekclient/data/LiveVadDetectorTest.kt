package com.example.deepseekclient.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

class LiveVadDetectorTest {

    private fun pcm40ms(generator: (sampleIndex: Int) -> Double): ByteArray {
        val samples = 640 // 40ms @ 16kHz
        val out = ByteArray(samples * 2)
        for (i in 0 until samples) {
            val s = (generator(i).coerceIn(-0.99, 0.99) * 32767.0).toInt()
            out[i * 2] = (s and 0xFF).toByte()
            out[i * 2 + 1] = ((s ushr 8) and 0xFF).toByte()
        }
        return out
    }

    private fun feedFrame(vad: LiveVadDetector, pcm: ByteArray, assistantSpeaking: Boolean = false): LiveVadDetector.Event {
        val hp = LiveVadDetector.analyzePcm16Frame(pcm).hpRmsNorm
        return vad.feed(pcm, hp, assistantSpeaking)
    }

    @Test
    fun ignoresAmbientNoiseAndLowFrequencyFingerRumble() {
        val vad = LiveVadDetector()
        val rng = Random(42)

        repeat(20) {
            val quietNoise = pcm40ms { (rng.nextDouble() - 0.5) * 0.015 }
            assertEquals(LiveVadDetector.Event.NONE, feedFrame(vad, quietNoise))
        }

        // Имитация касания/проведения пальцем у микрофона: мощный 55 Гц гул
        repeat(10) { chunk ->
            val rumble = pcm40ms { i ->
                val t = (chunk * 640 + i) / 16000.0
                0.22 * sin(2.0 * PI * 55.0 * t)
            }
            val event = feedFrame(vad, rumble)
            assertFalse("Низкочастотный шум не должен запускать речь", event == LiveVadDetector.Event.SPEECH_STARTED)
        }
    }

    @Test
    fun ignoresHighFrequencyRustleAndShortImpulses() {
        val vad = LiveVadDetector()

        // Сухой шорох / скрежет (~6.2 кГц -> ZCR > 0.7)
        repeat(8) { chunk ->
            val scratch = pcm40ms { i ->
                val t = (chunk * 640 + i) / 16000.0
                0.15 * sin(2.0 * PI * 6200.0 * t)
            }
            assertEquals(LiveVadDetector.Event.NONE, feedFrame(vad, scratch))
        }

        // Короткий щелчок (2 чанка по 40мс)
        val rng = Random(7)
        val silence = pcm40ms { (rng.nextDouble() - 0.5) * 0.005 }
        repeat(2) {
            val impulse = pcm40ms { i -> if (i % 200 == 10) 0.65 else 0.0 }
            assertEquals(LiveVadDetector.Event.NONE, feedFrame(vad, impulse))
        }
        repeat(10) {
            assertEquals(LiveVadDetector.Event.NONE, feedFrame(vad, silence))
        }
    }

    @Test
    fun detectsSpeechAndClosesCleanlyOnSilence() {
        val vad = LiveVadDetector()
        val rng = Random(11)
        val events = mutableListOf<LiveVadDetector.Event>()

        repeat(10) { chunk ->
            val speech = pcm40ms { i ->
                val t = (chunk * 640 + i) / 16000.0
                0.12 * sin(2.0 * PI * 280.0 * t) + 0.07 * sin(2.0 * PI * 690.0 * t)
            }
            events += feedFrame(vad, speech)
        }
        assertTrue(events.contains(LiveVadDetector.Event.SPEECH_STARTED))

        var ended = false
        repeat(30) {
            val quiet = pcm40ms { (rng.nextDouble() - 0.5) * 0.006 }
            if (feedFrame(vad, quiet) == LiveVadDetector.Event.SPEECH_END) ended = true
        }
        assertTrue(ended)
    }

    @Test
    fun detectsQuietNormalVoiceAndShortWords() {
        val vad = LiveVadDetector()
        val events = mutableListOf<LiveVadDetector.Event>()

        // Спокойная/тихая речь на расстоянии (~0.025 амплитуда, раньше отбрасывалась)
        repeat(6) { chunk ->
            val quietVoice = pcm40ms { i ->
                val t = (chunk * 640 + i) / 16000.0
                0.022 * sin(2.0 * PI * 210.0 * t) + 0.012 * sin(2.0 * PI * 520.0 * t)
            }
            events += feedFrame(vad, quietVoice)
        }
        assertTrue("Тихая речь должна запускать ASR", events.contains(LiveVadDetector.Event.SPEECH_STARTED))

        var ended = false
        repeat(30) {
            val silence = pcm40ms { 0.0 }
            if (feedFrame(vad, silence) == LiveVadDetector.Event.SPEECH_END) ended = true
        }
        assertTrue("Короткая фраза должна завершаться SPEECH_END, а не SPEECH_ABORTED", ended)
    }

    @Test
    fun detectsSoftSpeechEvenWithoutShouting() {
        val vad = LiveVadDetector()
        val events = mutableListOf<LiveVadDetector.Event>()

        // Тихая речь с телефона на вытянутой руке (~0.011 амплитуда)
        repeat(6) { chunk ->
            val softVoice = pcm40ms { i ->
                val t = (chunk * 640 + i) / 16000.0
                0.010 * sin(2.0 * PI * 220.0 * t) + 0.006 * sin(2.0 * PI * 540.0 * t)
            }
            events += feedFrame(vad, softVoice)
        }
        assertTrue("Тихий голос должен срабатывать без крика", events.contains(LiveVadDetector.Event.SPEECH_STARTED))
    }

    @Test
    fun bargeInRequiresStrongVoiceAndContinuesUntilSpeechEnd() {
        val vad = LiveVadDetector()

        // Гул во время речи ассистента не должен перебивать
        repeat(10) { chunk ->
            val rumble = pcm40ms { i ->
                val t = (chunk * 640 + i) / 16000.0
                0.28 * sin(2.0 * PI * 50.0 * t)
            }
            assertEquals(LiveVadDetector.Event.NONE, feedFrame(vad, rumble, assistantSpeaking = true))
        }

        // Уверенный голос перебивает ассистента и затем корректно завершается по тишине
        var bargedIn = false
        repeat(8) { chunk ->
            val voice = pcm40ms { i ->
                val t = (chunk * 640 + i) / 16000.0
                0.22 * sin(2.0 * PI * 310.0 * t) + 0.12 * sin(2.0 * PI * 740.0 * t)
            }
            if (feedFrame(vad, voice, assistantSpeaking = true) == LiveVadDetector.Event.BARGE_IN) {
                bargedIn = true
            }
        }
        assertTrue(bargedIn)
        assertTrue("Barge-in должен сохранять pre-roll первых ~200 мс речи", vad.takePreRoll().isNotEmpty())

        var ended = false
        repeat(30) {
            val silence = pcm40ms { 0.0 }
            val ev = feedFrame(vad, silence, assistantSpeaking = false)
            assertFalse(ev == LiveVadDetector.Event.SPEECH_STARTED)
            if (ev == LiveVadDetector.Event.SPEECH_END) ended = true
        }
        assertTrue(ended)
    }

    @Test
    fun adaptiveEndSilenceWaitsLongerForIncompleteThoughts() {
        assertEquals(10, LiveVadDetector.adaptiveEndSilenceChunks("Привет"))
        assertEquals(10, LiveVadDetector.adaptiveEndSilenceChunks("Как дела?"))
        assertEquals(24, LiveVadDetector.adaptiveEndSilenceChunks("вот уже две недели"))
        assertEquals(40, LiveVadDetector.adaptiveEndSilenceChunks("вот уже две недели я"))
        assertEquals(40, LiveVadDetector.adaptiveEndSilenceChunks("я делаю тебя,"))
        assertEquals(40, LiveVadDetector.adaptiveEndSilenceChunks("хочу чтобы ты..."))
    }
}
