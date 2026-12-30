package com.example.deepseekclient.data

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteOrder
import kotlin.math.roundToInt

data class VideoSummaryResult(
    val durationMs: Long,
    val frameFiles: List<File>
)

object LocalMediaProcessor {
    private const val TARGET_SAMPLE_RATE = 16_000

    fun isAudio(mime: String?, name: String): Boolean {
        val m = mime.orEmpty().lowercase()
        val n = name.lowercase()
        return m.startsWith("audio/") ||
            n.endsWith(".mp3") || n.endsWith(".wav") || n.endsWith(".m4a") ||
            n.endsWith(".ogg") || n.endsWith(".opus") || n.endsWith(".aac") || n.endsWith(".flac")
    }

    fun isVideo(mime: String?, name: String): Boolean {
        val m = mime.orEmpty().lowercase()
        val n = name.lowercase()
        return m.startsWith("video/") ||
            n.endsWith(".mp4") || n.endsWith(".mov") || n.endsWith(".webm") || n.endsWith(".3gp")
    }

    /** Extracts evenly-spaced JPEG keyframes from a video using Android's built-in MediaMetadataRetriever (0 MB extra). */
    suspend fun extractVideoFrames(
        context: Context,
        uri: Uri,
        maxFrames: Int = 5,
        maxWidth: Int = 720
    ): VideoSummaryResult = withContext(Dispatchers.IO) {
        val outDir = File(context.cacheDir, "media_frames_${System.currentTimeMillis()}").apply { mkdirs() }
        val retriever = MediaMetadataRetriever()
        val frames = mutableListOf<File>()
        var durationMs = 0L
        try {
            retriever.setDataSource(context, uri)
            durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L
            val count = maxFrames.coerceIn(1, 8)
            val stepUs = if (durationMs > 0L) (durationMs * 1000L) / (count + 1) else 0L
            for (i in 1..count) {
                val timeUs = if (stepUs > 0L) stepUs * i else 0L
                val raw = retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC) ?: continue
                val scaled = scaleBitmap(raw, maxWidth)
                if (scaled !== raw) raw.recycle()
                val file = File(outDir, "frame_${i}.jpg")
                FileOutputStream(file).use { out ->
                    scaled.compress(Bitmap.CompressFormat.JPEG, 82, out)
                }
                scaled.recycle()
                frames += file
            }
        } finally {
            runCatching { retriever.release() }
        }
        VideoSummaryResult(durationMs = durationMs, frameFiles = frames)
    }

    /** Decodes an audio track (audio or video URI) into 16 kHz mono PCM using Android's built-in MediaExtractor + MediaCodec. */
    suspend fun decodeAudioToPcm16k(
        context: Context,
        uri: Uri,
        maxDurationSec: Int = 90
    ): ShortArray = withContext(Dispatchers.IO) {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(context, uri, null)
            val trackIdx = (0 until extractor.trackCount).firstOrNull { i ->
                extractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            } ?: return@withContext ShortArray(0)
            extractor.selectTrack(trackIdx)
            val format = extractor.getTrackFormat(trackIdx)
            val mime = format.getString(MediaFormat.KEY_MIME) ?: return@withContext ShortArray(0)
            val srcRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE).coerceAtLeast(8_000)
            val channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
            val maxSrcSamples = srcRate.toLong() * maxDurationSec.toLong()

            codec = MediaCodec.createDecoderByType(mime).apply {
                configure(format, null, null, 0)
                start()
            }
            val mono = ArrayList<Short>(minOf(maxSrcSamples.toInt(), srcRate * 15))
            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            while (!outputDone && mono.size < maxSrcSamples) {
                if (!inputDone) {
                    val inIdx = codec.dequeueInputBuffer(10_000L)
                    if (inIdx >= 0) {
                        val buf = codec.getInputBuffer(inIdx) ?: continue
                        val sampleSize = extractor.readSampleData(buf, 0)
                        if (sampleSize < 0) {
                            codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            codec.queueInputBuffer(inIdx, 0, sampleSize, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }
                val outIdx = codec.dequeueOutputBuffer(info, 10_000L)
                if (outIdx >= 0) {
                    if (info.size > 0) {
                        val outBuf = codec.getOutputBuffer(outIdx)
                        if (outBuf != null) {
                            outBuf.order(ByteOrder.LITTLE_ENDIAN)
                            val shortCount = info.size / 2
                            val frameCount = shortCount / channels
                            for (f in 0 until frameCount) {
                                var sum = 0
                                for (c in 0 until channels) {
                                    sum += outBuf.short.toInt()
                                }
                                mono.add((sum / channels).toShort())
                                if (mono.size >= maxSrcSamples) break
                            }
                        }
                    }
                    codec.releaseOutputBuffer(outIdx, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outputDone = true
                }
            }
            resampleTo16k(mono, srcRate)
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { extractor.release() }
        }
    }

    private fun resampleTo16k(src: List<Short>, srcRate: Int): ShortArray {
        if (src.isEmpty()) return ShortArray(0)
        if (srcRate == TARGET_SAMPLE_RATE) return src.toShortArray()
        val ratio = srcRate.toDouble() / TARGET_SAMPLE_RATE.toDouble()
        val outLen = (src.size / ratio).toInt().coerceAtLeast(1)
        return ShortArray(outLen) { i ->
            val pos = i * ratio
            val idx = pos.toInt().coerceIn(0, src.lastIndex)
            src[idx]
        }
    }

    private fun scaleBitmap(src: Bitmap, maxWidth: Int): Bitmap {
        if (src.width <= maxWidth) return src
        val ratio = maxWidth.toFloat() / src.width.toFloat()
        val newH = (src.height * ratio).roundToInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(src, maxWidth, newH, true)
    }
}
