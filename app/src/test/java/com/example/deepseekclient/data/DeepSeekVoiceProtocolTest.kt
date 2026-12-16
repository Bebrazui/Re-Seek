package com.example.deepseekclient.data

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sin

class DeepSeekVoiceProtocolTest {
    @Test
    fun parsesAsrEventsAccordingToApkSerializers() {
        val start = DeepSeekVoiceProtocol.parseAsrEvent("""{"type":"start","audio_id":"aud_123"}""")
        assertEquals(AsrBackendEvent.Started("aud_123"), start)

        val partial = DeepSeekVoiceProtocol.parseAsrEvent("""{"type":"result","result":"Привет"}""")
        assertEquals(AsrBackendEvent.Result("Привет"), partial)

        val end = DeepSeekVoiceProtocol.parseAsrEvent("""{"type":"end","code":0,"msg":"","toast":null}""")
        assertEquals(AsrBackendEvent.Ended(0, "", null), end)
    }

    @Test
    fun parsesTtsBackendEventsAndBuildsClientPayloads() {
        val ready = DeepSeekVoiceProtocol.parseTtsEvent("""{"event":"ready","audio_id":"tts_9"}""")
        assertEquals(TtsBackendEvent.Ready("tts_9"), ready)

        val finish = DeepSeekVoiceProtocol.parseTtsEvent("""{"event":"finish","code":0}""")
        assertEquals(TtsBackendEvent.Finished(0), finish)

        assertTrue(DeepSeekVoiceProtocol.asrDoneJson().contains("\"finish_reason\":\"done\""))
        assertTrue(DeepSeekVoiceProtocol.ttsAckJson(5, 4).contains("\"received_seq\":5"))
        assertTrue(DeepSeekVoiceProtocol.ttsAbortJson().contains("\"abort\""))
    }

    @Test
    fun parsesTtsBinaryAudioFrameHeaderAndPayload() {
        val raw = byteArrayOf(0x00, 0x00, 0x00, 0x05, 0x11, 0x22, 0x33, 0x44)
        val parsed = DeepSeekVoiceProtocol.parseTtsAudioFrame(raw)
        assertEquals(5, parsed?.seq)
        assertArrayEquals(byteArrayOf(0x11, 0x22, 0x33, 0x44), parsed?.payload)
        assertNull(DeepSeekVoiceProtocol.parseTtsAudioFrame(byteArrayOf(0x00, 0x00, 0x00, 0x01)))
    }

    @Test
    fun buildsExpectedWebSocketUrlsAndMapsLanguages() {
        val transport = DeepSeekTransport(baseUrl = "https://chat.deepseek.com")
        val ctx = ClientHeaderContext(deviceId = "dev-1")

        val asrReq = DeepSeekVoiceProtocol.buildAsrWebSocketRequest(transport, ctx, preferredLanguage = "ru")
        assertEquals("/api/v0/asr/ws", asrReq.url.encodedPath)
        assertEquals("pcm", asrReq.url.queryParameter("format"))
        assertEquals("ru", asrReq.url.queryParameter("preferred_language"))

        val ttsReq = DeepSeekVoiceProtocol.buildTtsWebSocketRequest(transport, ctx, "sess_1", 42, mode = "auto")
        assertEquals("/api/v0/chat/tts/", ttsReq.url.encodedPath)
        assertEquals("sess_1", ttsReq.url.queryParameter("chat_session_id"))
        assertEquals("42", ttsReq.url.queryParameter("message_id"))
        assertEquals("auto", ttsReq.url.queryParameter("mode"))
        assertEquals("pcm", ttsReq.url.queryParameter("format"))

        assertEquals("ru", DeepSeekVoiceProtocol.mapPreferredAsrLanguage("Русский"))
        assertEquals("en", DeepSeekVoiceProtocol.mapPreferredAsrLanguage("English"))
    }

    @Test
    fun parsesTtsVoiceCatalog() {
        val raw = """
            {
              "code": 0,
              "data": {
                "biz_data": {
                  "default_voice_id": "v1",
                  "current_voice_id": "v1",
                  "voices": [
                    {
                      "voice_id": "v1",
                      "name_i18n": {"ru": "Классический", "en": "Classic"},
                      "languages": ["zh", "en", "ru"],
                      "is_default": true
                    }
                  ]
                }
              }
            }
        """.trimIndent()
        val catalog = DeepSeekVoiceProtocol.parseTtsVoices(raw)
        assertEquals("v1", catalog.defaultVoiceId)
        assertEquals(1, catalog.voices.size)
        assertEquals("Классический", catalog.voices.first().label)
    }

    @Test
    fun vadDetectsSpeechPreRollSilenceEndAndBargeIn() {
        val vad = LiveVadDetector(preRollChunks = 3, startConfirmChunks = 2, endSilenceChunks = 4, bargeInConfirmChunks = 3)
        val quiet = pcmTone(amplitude = 80)
        val loud = pcmTone(amplitude = 8500)

        repeat(4) {
            assertEquals(LiveVadDetector.Event.NONE, vad.feed(quiet, LiveVadDetector.computePcm16RmsNorm(quiet), false))
        }
        assertEquals(LiveVadDetector.Event.NONE, vad.feed(loud, LiveVadDetector.computePcm16RmsNorm(loud), false))
        assertEquals(LiveVadDetector.Event.SPEECH_STARTED, vad.feed(loud, LiveVadDetector.computePcm16RmsNorm(loud), false))
        assertEquals(3, vad.takePreRoll().size)

        repeat(4) {
            assertEquals(LiveVadDetector.Event.NONE, vad.feed(loud, LiveVadDetector.computePcm16RmsNorm(loud), false))
        }
        repeat(3) {
            assertEquals(LiveVadDetector.Event.NONE, vad.feed(quiet, LiveVadDetector.computePcm16RmsNorm(quiet), false))
        }
        assertEquals(LiveVadDetector.Event.SPEECH_END, vad.feed(quiet, LiveVadDetector.computePcm16RmsNorm(quiet), false))

        assertEquals(LiveVadDetector.Event.NONE, vad.feed(loud, LiveVadDetector.computePcm16RmsNorm(loud), true))
        assertEquals(LiveVadDetector.Event.NONE, vad.feed(loud, LiveVadDetector.computePcm16RmsNorm(loud), true))
        assertEquals(LiveVadDetector.Event.BARGE_IN, vad.feed(loud, LiveVadDetector.computePcm16RmsNorm(loud), true))
    }

    private fun pcmTone(amplitude: Int): ByteArray {
        val samples = 640
        val out = ByteArray(samples * 2)
        for (i in 0 until samples) {
            val s = (sin(i * 0.2) * amplitude).toInt().coerceIn(-32768, 32767)
            out[i * 2] = (s and 0xFF).toByte()
            out[i * 2 + 1] = ((s shr 8) and 0xFF).toByte()
        }
        return out
    }
}
