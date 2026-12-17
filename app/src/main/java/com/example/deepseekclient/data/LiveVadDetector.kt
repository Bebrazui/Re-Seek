package com.example.deepseekclient.data

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Адаптивный детектор речевой активности (VAD) по 40мс PCM-чанкам.
 * Отсекает низкочастотный шум касания/корпуса (HPF ~180 Гц), импульсные щелчки (crest factor)
 * и не-речевое шуршание (ZCR), защищая ASR от ложных срабатываний.
 */
class LiveVadDetector(
    private val preRollChunks: Int = 10, // 400ms пре-ролла, чтобы не терять первые согласные
    private val startConfirmChunks: Int = 2, // 2 * 40ms = 80ms устойчивой речи
    private val minValidSpeechChunks: Int = 4, // >= 160ms речи для отправки в LLM
    private val endSilenceChunks: Int = 15, // 15 * 40ms = 600ms тишины конца фразы
    private val bargeInConfirmChunks: Int = 5 // ~200ms уверенной речи для перебивания
) {
    enum class Event { NONE, SPEECH_STARTED, SPEECH_END, SPEECH_ABORTED, BARGE_IN }

    data class FrameFeatures(
        val hpRmsNorm: Float,
        val rawRmsNorm: Float,
        val zcr: Float,
        val crestFactor: Float,
        val spectralVoiceLike: Boolean
    )

    private val preRoll = ArrayDeque<ByteArray>()
    private var noiseFloor = INITIAL_NOISE_FLOOR
    private var inSpeech = false
    private var speechFrames = 0
    private var totalSpeechFrames = 0
    private var silenceFrames = 0
    private var bargeInFrames = 0
    private var wasAssistantSpeaking = false

    fun currentNoiseFloor(): Float = noiseFloor

    fun reset(keepNoiseFloor: Boolean = true) {
        preRoll.clear()
        inSpeech = false
        speechFrames = 0
        totalSpeechFrames = 0
        silenceFrames = 0
        bargeInFrames = 0
        wasAssistantSpeaking = false
        if (!keepNoiseFloor) noiseFloor = INITIAL_NOISE_FLOOR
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
        val features = analyzePcm16Frame(pcm16Le)
        val speechEnergy = minOf(features.hpRmsNorm, rmsNorm.coerceAtLeast(features.hpRmsNorm))

        if (assistantSpeaking) {
            if (!wasAssistantSpeaking) {
                inSpeech = false
                speechFrames = 0
                totalSpeechFrames = 0
                silenceFrames = 0
                bargeInFrames = 0
            }
            wasAssistantSpeaking = true
            if (inSpeech) {
                if (speechEnergy >= MIN_SUSTAIN_THRESHOLD) totalSpeechFrames++
                return Event.NONE
            }
            val bargeThreshold = max(0.085f, noiseFloor * 3.5f).coerceAtMost(0.26f)
            if (speechEnergy >= bargeThreshold && features.spectralVoiceLike) {
                bargeInFrames++
                if (bargeInFrames >= bargeInConfirmChunks) {
                    inSpeech = true
                    totalSpeechFrames = bargeInFrames
                    bargeInFrames = 0
                    return Event.BARGE_IN
                }
            } else {
                bargeInFrames = 0
            }
            return Event.NONE
        }
        wasAssistantSpeaking = false

        bargeInFrames = 0
        val startThreshold = max(MIN_START_THRESHOLD, noiseFloor * 2.4f).coerceAtMost(0.15f)
        val sustainThreshold = max(MIN_SUSTAIN_THRESHOLD, noiseFloor * 1.6f).coerceAtMost(0.10f)

        if (!inSpeech) {
            preRoll.addLast(pcm16Le)
            while (preRoll.size > preRollChunks) preRoll.removeFirst()

            val lowFreqRumbleOnly = features.rawRmsNorm > startThreshold &&
                features.hpRmsNorm < features.rawRmsNorm * 0.36f

            if (speechEnergy >= startThreshold && features.spectralVoiceLike && !lowFreqRumbleOnly) {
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
                // Адаптируем шумовую полку только по спокойному фону, чтобы хлопки не сбивали порог.
                if (features.hpRmsNorm < noiseFloor * 1.8f && !lowFreqRumbleOnly) {
                    val alpha = if (features.hpRmsNorm < noiseFloor) 0.12f else 0.04f
                    noiseFloor = (noiseFloor * (1f - alpha) + features.hpRmsNorm * alpha)
                        .coerceIn(MIN_NOISE_FLOOR, MAX_NOISE_FLOOR)
                }
            }
            return Event.NONE
        }

        val voiceSustainOk = speechEnergy >= sustainThreshold &&
            features.zcr in 0.008f..0.72f &&
            features.crestFactor <= 11.0f
        if (voiceSustainOk) {
            totalSpeechFrames++
            silenceFrames = 0
        } else {
            silenceFrames++
            if (silenceFrames >= endSilenceChunks) {
                val valid = totalSpeechFrames >= minValidSpeechChunks
                inSpeech = false
                speechFrames = 0
                totalSpeechFrames = 0
                silenceFrames = 0
                preRoll.clear()
                return if (valid) Event.SPEECH_END else Event.SPEECH_ABORTED
            }
        }
        return Event.NONE
    }

    companion object {
        private const val INITIAL_NOISE_FLOOR = 0.012f
        private const val MIN_NOISE_FLOOR = 0.004f
        private const val MAX_NOISE_FLOOR = 0.055f
        private const val MIN_START_THRESHOLD = 0.028f
        private const val MIN_SUSTAIN_THRESHOLD = 0.018f
        private const val HPF_ALPHA = 0.938f // ~165 Hz @ 16 kHz

        fun analyzePcm16Frame(pcm16Le: ByteArray): FrameFeatures {
            val samples = pcm16Le.size / 2
            if (samples <= 1) {
                return FrameFeatures(0f, 0f, 0f, 0f, spectralVoiceLike = false)
            }

            var rawSumSq = 0.0
            var hpSumSq = 0.0
            var hpPeak = 0f
            var zeroCrossings = 0

            val firstLo = pcm16Le[0].toInt() and 0xFF
            val firstHi = pcm16Le[1].toInt()
            var prevX = ((firstHi shl 8) or firstLo) / 32768f
            var prevHp = 0f

            var i = 2
            while (i + 1 < pcm16Le.size) {
                val lo = pcm16Le[i].toInt() and 0xFF
                val hi = pcm16Le[i + 1].toInt()
                val x = ((hi shl 8) or lo) / 32768f
                val hp = HPF_ALPHA * (prevHp + x - prevX)

                rawSumSq += x * x
                hpSumSq += hp * hp
                val absHp = abs(hp)
                if (absHp > hpPeak) hpPeak = absHp
                if ((hp >= 0f && prevHp < 0f) || (hp < 0f && prevHp >= 0f)) {
                    zeroCrossings++
                }

                prevX = x
                prevHp = hp
                i += 2
            }

            val count = (samples - 1).coerceAtLeast(1)
            val rawRms = sqrt(rawSumSq / count).toFloat()
            val hpRms = sqrt(hpSumSq / count).toFloat()
            val rawRmsNorm = (rawRms * 2.4f).coerceIn(0f, 1f)
            val hpRmsNorm = (hpRms * 2.4f).coerceIn(0f, 1f)
            val zcr = zeroCrossings.toFloat() / count
            val crestFactor = if (hpRms > 1e-5f) hpPeak / hpRms else 0f

            val bandRatioOk = hpRms >= rawRms * 0.36f
            val zcrOk = zcr in 0.010f..0.52f
            val crestOk = crestFactor <= 9.5f
            val spectralVoiceLike = bandRatioOk && zcrOk && crestOk

            return FrameFeatures(
                hpRmsNorm = hpRmsNorm,
                rawRmsNorm = rawRmsNorm,
                zcr = zcr,
                crestFactor = crestFactor,
                spectralVoiceLike = spectralVoiceLike
            )
        }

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
            return (rms * 2.4f).coerceIn(0f, 1f)
        }
    }
}
