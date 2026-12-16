package com.example.deepseekclient.data

import kotlin.math.sqrt

/**
 * Простой адаптивный детектор речевой активности (VAD) по 40мс PCM-чанкам.
 * Держит pre-roll буфер до старта фразы, определяет тишину конца фразы и защищённый barge-in.
 */
class LiveVadDetector(
    private val preRollChunks: Int = 6,
    private val startConfirmChunks: Int = 2,
    private val endSilenceChunks: Int = 7, // 7 * 40ms = 280ms
    private val bargeInConfirmChunks: Int = 6 // ~240ms уверенной речи для перебивания
) {
    enum class Event { NONE, SPEECH_STARTED, SPEECH_END, BARGE_IN }

    private val preRoll = ArrayDeque<ByteArray>()
    private var noiseFloor = 0.015f
    private var inSpeech = false
    private var speechFrames = 0
    private var totalSpeechFrames = 0
    private var silenceFrames = 0
    private var bargeInFrames = 0

    fun reset(keepNoiseFloor: Boolean = true) {
        preRoll.clear()
        inSpeech = false
        speechFrames = 0
        totalSpeechFrames = 0
        silenceFrames = 0
        bargeInFrames = 0
        if (!keepNoiseFloor) noiseFloor = 0.015f
    }

    fun takePreRoll(): List<ByteArray> {
        val list = preRoll.toList()
        preRoll.clear()
        return list
    }

    /**
     * Обновляет детектор очередным чанком при слушании пользователя (`assistantSpeaking == false`)
     * или во время ответа ассистента (`assistantSpeaking == true`).
     */
    fun feed(pcm16Le: ByteArray, rmsNorm: Float, assistantSpeaking: Boolean): Event {
        if (assistantSpeaking) {
            inSpeech = false
            speechFrames = 0
            silenceFrames = 0
            val bargeThreshold = (noiseFloor * 4.2f).coerceIn(0.11f, 0.34f)
            if (rmsNorm >= bargeThreshold) {
                bargeInFrames++
                if (bargeInFrames >= bargeInConfirmChunks) {
                    bargeInFrames = 0
                    return Event.BARGE_IN
                }
            } else {
                bargeInFrames = 0
            }
            return Event.NONE
        }

        bargeInFrames = 0
        val startThreshold = (noiseFloor * 2.5f).coerceIn(0.032f, 0.14f)
        val sustainThreshold = (noiseFloor * 1.85f).coerceIn(0.022f, 0.10f)

        if (!inSpeech) {
            preRoll.addLast(pcm16Le)
            while (preRoll.size > preRollChunks) preRoll.removeFirst()

            if (rmsNorm >= startThreshold) {
                speechFrames++
                if (speechFrames >= startConfirmChunks) {
                    inSpeech = true
                    totalSpeechFrames = speechFrames
                    silenceFrames = 0
                    speechFrames = 0
                    return Event.SPEECH_STARTED
                }
            } else {
                speechFrames = 0
                noiseFloor = (noiseFloor * 0.94f + rmsNorm * 0.06f).coerceIn(0.008f, 0.06f)
            }
            return Event.NONE
        }

        if (rmsNorm >= sustainThreshold) {
            totalSpeechFrames++
            silenceFrames = 0
        } else {
            silenceFrames++
            if (silenceFrames >= endSilenceChunks) {
                val valid = totalSpeechFrames >= 5 // >= ~200ms речи
                inSpeech = false
                speechFrames = 0
                totalSpeechFrames = 0
                silenceFrames = 0
                preRoll.clear()
                return if (valid) Event.SPEECH_END else Event.NONE
            }
        }
        return Event.NONE
    }

    companion object {
        fun computePcm16RmsNorm(pcm16Le: ByteArray): Float {
            val samples = pcm16Le.size / 2
            if (samples <= 0) return 0f
            var sumSq = 0.0
            var i = 0
            while (i + 1 < pcm16Le.size) {
                val lo = pcm16Le[i].toInt() and 0xFF
                val hi = pcm16Le[i + 1].toInt()
                val sample = (hi shl 8) or lo
                val norm = sample / 32768.0
                sumSq += norm * norm
                i += 2
            }
            val rms = sqrt(sumSq / samples).toFloat()
            return (rms * 3.2f).coerceIn(0f, 1f)
        }
    }
}
