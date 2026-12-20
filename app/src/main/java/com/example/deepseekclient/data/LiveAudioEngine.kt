package com.example.deepseekclient.data

import android.annotation.SuppressLint
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.AutomaticGainControl
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * Потоковый проигрыватель 24 kHz 16-bit mono PCM из WebSocket DeepSeek TTS.
 */
class StreamingPcmAudioPlayer(
    private val sampleRate: Int = DeepSeekVoiceProtocol.TTS_PCM_SAMPLE_RATE,
    private val volume: Float = 1.0f,
    private val onLevel: (Float) -> Unit = {}
) {
    private val channel = Channel<ByteArray>(Channel.UNLIMITED)
    private val stopped = AtomicBoolean(false)
    private val playedSeq = AtomicLong(0L)
    private val finishedDeferred = CompletableDeferred<Unit>()
    private var writerJob: Job? = null

    @Volatile
    private var track: AudioTrack? = null

    fun playedChunks(): Long = playedSeq.get()

    fun start(scope: CoroutineScope) {
        if (writerJob != null) return
        writerJob = scope.launch(Dispatchers.IO) {
            var localTrack: AudioTrack? = null
            var checkedWavHeader = false
            var startedPlayback = false
            var carryByte: Byte? = null
            try {
                val minBuf = AudioTrack.getMinBufferSize(
                    sampleRate,
                    AudioFormat.CHANNEL_OUT_MONO,
                    AudioFormat.ENCODING_PCM_16BIT
                ).coerceAtLeast(sampleRate / 2)
                val trackBufSize = maxOf(minBuf * 2, (sampleRate / 5) * 2) // ~200мс буфера для быстрого barge-in

                localTrack = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(sampleRate)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setBufferSizeInBytes(trackBufSize)
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build()

                if (localTrack.state != AudioTrack.STATE_INITIALIZED) {
                    localTrack.release()
                    finishedDeferred.complete(Unit)
                    return@launch
                }
                if (volume != 1.0f) {
                    runCatching { localTrack.setVolume(volume.coerceIn(0f, 1f)) }
                }
                track = localTrack

                var totalFramesWritten = 0L

                fun writeEvenPcm(raw: ByteArray) {
                    if (raw.isEmpty() || stopped.get()) return
                    val input = if (carryByte != null) {
                        val b = ByteArray(raw.size + 1)
                        b[0] = carryByte!!
                        System.arraycopy(raw, 0, b, 1, raw.size)
                        carryByte = null
                        b
                    } else {
                        raw
                    }
                    val evenLen = input.size and 1.inv()
                    if (input.size != evenLen) {
                        carryByte = input[input.lastIndex]
                    }
                    if (evenLen <= 0) return

                    onLevel(LiveVadDetector.computePcm16RmsNorm(input))
                    var offset = 0
                    while (offset < evenLen && !stopped.get()) {
                        val written = localTrack.write(
                            input,
                            offset,
                            evenLen - offset,
                            AudioTrack.WRITE_BLOCKING
                        )
                        if (written <= 0) break
                        offset += written
                        totalFramesWritten += (written / 2)
                    }
                }

                for (rawChunk in channel) {
                    if (stopped.get()) break
                    val chunk = if (!checkedWavHeader) {
                        checkedWavHeader = true
                        stripWavHeaderIfPresent(rawChunk)
                    } else {
                        rawChunk
                    }
                    if (chunk.isEmpty()) continue

                    if (!startedPlayback) {
                        startedPlayback = true
                        localTrack.play()
                    }
                    writeEvenPcm(chunk)
                    playedSeq.incrementAndGet()
                }

                // Даём доиграть остаток из аппаратного буфера AudioTrack.
                if (!stopped.get() && startedPlayback && totalFramesWritten > 0L) {
                    val deadline = System.currentTimeMillis() + 3_500L
                    while (!stopped.get() && System.currentTimeMillis() < deadline) {
                        val head = localTrack.playbackHeadPosition.toLong() and 0xFFFFFFFFL
                        if (head >= totalFramesWritten) break
                        delay(15L)
                    }
                }
            } catch (_: CancellationException) {
                // Штатное прерывание воспроизведения.
            } finally {
                onLevel(0f)
                track = null
                runCatching {
                    localTrack?.pause()
                    localTrack?.flush()
                    localTrack?.stop()
                    localTrack?.release()
                }
                finishedDeferred.complete(Unit)
            }
        }
    }

    fun enqueue(pcmBytes: ByteArray) {
        if (!stopped.get() && pcmBytes.isNotEmpty()) {
            channel.trySend(pcmBytes)
        }
    }

    suspend fun finishAndAwaitPlayback() {
        channel.close()
        finishedDeferred.await()
    }

    fun stopImmediately() {
        if (stopped.compareAndSet(false, true)) {
            channel.close()
            runCatching {
                track?.pause()
                track?.flush()
            }
            writerJob?.cancel()
            onLevel(0f)
        }
    }

    private fun stripWavHeaderIfPresent(bytes: ByteArray): ByteArray {
        if (bytes.size >= 44 &&
            bytes[0] == 'R'.code.toByte() &&
            bytes[1] == 'I'.code.toByte() &&
            bytes[2] == 'F'.code.toByte() &&
            bytes[3] == 'F'.code.toByte() &&
            bytes[8] == 'W'.code.toByte() &&
            bytes[9] == 'A'.code.toByte() &&
            bytes[10] == 'V'.code.toByte() &&
            bytes[11] == 'E'.code.toByte()
        ) {
            return bytes.copyOfRange(44, bytes.size)
        }
        return bytes
    }
}

/**
 * Захват 16 kHz mono PCM с микрофона с системным AEC и подавлением шума.
 */
class LiveMicrophoneCapture {
    @SuppressLint("MissingPermission")
    suspend fun streamFrames(
        onFrame: suspend (pcm16Le: ByteArray, rmsNorm: Float) -> Unit
    ) = withContext(Dispatchers.IO) {
        val sampleRate = DeepSeekVoiceProtocol.ASR_SAMPLE_RATE
        val minBuf = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(sampleRate / 2)

        val (record, chosenSource) = createAudioRecord(sampleRate, minBuf * 2)
            ?: error("Не удалось открыть микрофон")

        val aec = runCatching {
            if (AcousticEchoCanceler.isAvailable()) {
                AcousticEchoCanceler.create(record.audioSessionId)?.apply { enabled = true }
            } else null
        }.getOrNull()

        val agc = runCatching {
            if (AutomaticGainControl.isAvailable()) {
                AutomaticGainControl.create(record.audioSessionId)?.apply { enabled = true }
            } else null
        }.getOrNull()

        runCatching {
            Log.i(
                "LiveAudio",
                "mic source=$chosenSource aec=${aec?.enabled == true} agc=${agc?.enabled == true} rate=$sampleRate"
            )
        }

        val frameBytes = (sampleRate / 25) * 2 // 40ms * 16000Hz * 2B = 1280 bytes
        val buffer = ByteArray(frameBytes)
        try {
            record.startRecording()
            if (record.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
                error("Микрофон не начал запись")
            }
            while (isActive) {
                var offset = 0
                while (offset < frameBytes && isActive) {
                    val read = record.read(buffer, offset, frameBytes - offset)
                    if (read <= 0) break
                    offset += read
                }
                if (offset <= 0) break
                val slice = if (offset == frameBytes) buffer.copyOf() else buffer.copyOf(offset)
                val rms = LiveVadDetector.analyzePcm16Frame(slice).hpRmsNorm
                onFrame(slice, rms)
            }
        } finally {
            runCatching { agc?.release() }
            runCatching { aec?.release() }
            runCatching {
                record.stop()
                record.release()
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun createAudioRecord(sampleRate: Int, bufferSize: Int): Pair<AudioRecord, Int>? {
        // VOICE_RECOGNITION turns off hardware AGC/AEC on many Android OEMs (e.g. Vivo), making normal speech too quiet.
        for (source in listOf(
            MediaRecorder.AudioSource.VOICE_COMMUNICATION,
            MediaRecorder.AudioSource.MIC,
            MediaRecorder.AudioSource.VOICE_RECOGNITION
        )) {
            val candidate = runCatching {
                AudioRecord(
                    source,
                    sampleRate,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    bufferSize
                )
            }.getOrNull()
            if (candidate != null && candidate.state == AudioRecord.STATE_INITIALIZED) {
                return candidate to source
            }
            candidate?.release()
        }
        return null
    }
}
