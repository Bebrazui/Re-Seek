package com.example.deepseekclient.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.tensorflow.lite.Interpreter
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.TimeUnit

object YamnetAudioClassifier {
    private const val MODEL_URL =
        "https://storage.googleapis.com/download.tensorflow.org/models/tflite/task_library/audio_classification/android/lite-model_yamnet_classification_tflite_1.tflite"
    private const val LABELS_URL =
        "https://raw.githubusercontent.com/tensorflow/models/master/research/audioset/yamnet/yamnet_class_map.csv"
    private const val WINDOW_SAMPLES = 15_600
    private const val SAMPLE_RATE = 16_000
    private const val SCORE_THRESHOLD = 0.25f
    private const val MAX_TIMELINE_LINES = 24

    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    private fun modelDir(context: Context): File = File(context.filesDir, "yamnet").apply { mkdirs() }

    private fun ensureFiles(context: Context): Pair<File, File>? {
        val dir = modelDir(context)
        val model = File(dir, "yamnet.tflite")
        val labels = File(dir, "yamnet_class_map.csv")
        if (!model.isFile || model.length() < 100_000L) {
            download(MODEL_URL, model) ?: return null
        }
        if (!labels.isFile || labels.length() < 1_000L) {
            download(LABELS_URL, labels) ?: return null
        }
        return model to labels
    }

    private fun download(url: String, dest: File): File? = runCatching {
        val tmp = File(dest.parentFile, "${dest.name}.tmp")
        http.newCall(Request.Builder().url(url).build()).execute().use { res ->
            if (!res.isSuccessful) return null
            val body = res.body ?: return null
            tmp.outputStream().use { out -> body.byteStream().copyTo(out) }
        }
        if (tmp.renameTo(dest)) dest else null
    }.getOrNull()

    private fun loadLabels(file: File): List<String> = runCatching {
        file.readLines(Charsets.UTF_8)
            .drop(1)
            .mapNotNull { line ->
                val idx = line.indexOf(',', startIndex = line.indexOf(',') + 1)
                if (idx <= 0) null else line.substring(idx + 1).trim().trim('"')
            }
    }.getOrDefault(emptyList())

    suspend fun classifyTimeline(
        context: Context,
        pcm16k: ShortArray,
        onStage: ((String) -> Unit)? = null
    ): String = withContext(Dispatchers.IO) {
        if (pcm16k.size < WINDOW_SAMPLES / 2) return@withContext ""
        onStage?.invoke("Классификация звуков (YAMNet)...")
        val (modelFile, labelsFile) = ensureFiles(context) ?: return@withContext ""
        val labels = loadLabels(labelsFile)
        if (labels.isEmpty()) return@withContext ""

        val modelBytes = modelFile.readBytes()
        val modelBuf = ByteBuffer.allocateDirect(modelBytes.size).order(ByteOrder.nativeOrder()).apply {
            put(modelBytes)
            rewind()
        }
        val interpreter = runCatching { Interpreter(modelBuf) }.getOrNull() ?: return@withContext ""
        try {
            val input = FloatArray(WINDOW_SAMPLES)
            val output = Array(1) { FloatArray(labels.size) }
            val step = SAMPLE_RATE * 2 // 2s stride to keep output compact
            val lines = mutableListOf<String>()
            var pos = 0
            while (pos < pcm16k.size && lines.size < MAX_TIMELINE_LINES) {
                for (i in 0 until WINDOW_SAMPLES) {
                    val idx = pos + i
                    input[i] = if (idx < pcm16k.size) pcm16k[idx] / 32768.0f else 0f
                }
                output[0].fill(0f)
                interpreter.run(input, output)
                val top = output[0].indices
                    .filter { output[0][it] >= SCORE_THRESHOLD }
                    .sortedByDescending { output[0][it] }
                    .take(3)
                    .map { "${labels[it]} (${(output[0][it] * 100).toInt()}%)" }
                if (top.isNotEmpty()) {
                    val sec = pos / SAMPLE_RATE
                    val mm = sec / 60
                    val ss = sec % 60
                    lines += String.format(java.util.Locale.US, "%02d:%02d — %s", mm, ss, top.joinToString(", "))
                }
                pos += step
            }
            lines.joinToString("\n")
        } finally {
            runCatching { interpreter.close() }
        }
    }
}
