package com.example.deepseekclient.data

import android.content.Context
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.atomic.AtomicLong

enum class LiveReactionKind {
    BACKCHANNEL,
    INSTANT_REPLY
}

data class LiveReactionClip(
    val key: String,
    val kind: LiveReactionKind,
    val text: String
)

data class LiveReactionPrepareResult(
    val readyCount: Int,
    val totalCount: Int,
    val lastError: String?
)

/**
 * Local 24 kHz 16-bit mono PCM phrase bank synthesized once through DeepSeek TTS
 * (temporary chat deleted in finally) for instant small-talk replies and backchannels.
 */
class LiveReactionBank(
    private val dir: File,
    private val mirrorDir: File? = null
) {
    constructor(context: Context) : this(
        dir = File(context.filesDir, DIR_NAME),
        mirrorDir = context.getExternalFilesDir(DIR_NAME)
    )

    @Volatile
    private var lastBackchannelKey: String? = null

    fun isClipCached(key: String): Boolean {
        val file = clipFile(key)
        return file.isFile && file.length() >= MIN_PCM_BYTES
    }

    fun readyCount(): Int = CLIPS.count { isClipCached(it.key) }

    fun totalCount(): Int = CLIPS.size

    fun isReady(): Boolean = readyCount() == CLIPS.size

    fun loadPcm(key: String): ByteArray? {
        val file = clipFile(key)
        if (!file.isFile || file.length() < MIN_PCM_BYTES) return null
        return runCatching { file.readBytes() }.getOrNull()
    }

    fun savePcm(key: String, rawBytes: ByteArray): Boolean {
        val pcm = stripWavHeader(rawBytes)
        if (pcm.size < MIN_PCM_BYTES) return false
        if (!dir.exists() && !dir.mkdirs()) return false
        val target = clipFile(key)
        val tmp = File(dir, "$key.pcm.tmp")
        return runCatching {
            tmp.writeBytes(pcm)
            if (target.exists()) target.delete()
            if (!tmp.renameTo(target)) {
                tmp.copyTo(target, overwrite = true)
                tmp.delete()
            }
            mirrorClipFile(key, target)
            true
        }.getOrElse {
            runCatching { tmp.delete() }
            false
        }
    }

    fun mirrorExistingToMirror(): Int {
        removeObsoleteClips()
        val mDir = mirrorDir ?: return 0
        if (!dir.exists()) return 0
        if (!mDir.exists() && !mDir.mkdirs()) return 0
        var copied = 0
        for (clip in CLIPS) {
            val src = clipFile(clip.key)
            if (src.isFile && src.length() >= MIN_PCM_BYTES) {
                val dst = File(mDir, "${clip.key}.pcm")
                if (runCatching { src.copyTo(dst, overwrite = true) }.isSuccess) {
                    copied++
                }
            }
        }
        runCatching {
            Log.i("LiveReactionBank", "mirrored=$copied/${CLIPS.size} dir=${mDir.absolutePath}")
        }
        return copied
    }

    private fun mirrorClipFile(key: String, src: File) {
        val mDir = mirrorDir ?: return
        runCatching {
            if (!mDir.exists()) mDir.mkdirs()
            src.copyTo(File(mDir, "$key.pcm"), overwrite = true)
        }
    }

    private fun removeObsoleteClips() {
        val activeKeys = CLIPS.map { "${it.key}.pcm" }.toSet()
        listOfNotNull(dir, mirrorDir).forEach { folder ->
            if (!folder.exists()) return@forEach
            folder.listFiles()?.forEach { file ->
                if (file.name.endsWith(".pcm") && file.name !in activeKeys) {
                    runCatching { file.delete() }
                }
            }
        }
    }

    fun pickBackchannel(): Pair<LiveReactionClip, ByteArray>? {
        val available = CLIPS.filter { it.kind == LiveReactionKind.BACKCHANNEL && isClipCached(it.key) }
        if (available.isEmpty()) return null
        val candidates = if (available.size > 1) {
            available.filterNot { it.key == lastBackchannelKey }.ifEmpty { available }
        } else {
            available
        }
        val chosen = candidates.random()
        val pcm = loadPcm(chosen.key) ?: return null
        lastBackchannelKey = chosen.key
        return chosen to pcm
    }

    fun clearAll() {
        lastBackchannelKey = null
        listOfNotNull(dir, mirrorDir).forEach { folder ->
            if (!folder.exists()) return@forEach
            folder.listFiles()?.forEach { file ->
                if (file.name.endsWith(".pcm") || file.name.endsWith(".pcm.tmp")) {
                    runCatching { file.delete() }
                }
            }
        }
    }

    suspend fun prepareAll(
        chatRepo: ChatRepository,
        voiceRepo: DeepSeekVoiceRepository,
        scope: CoroutineScope,
        force: Boolean = false,
        onProgress: (done: Int, total: Int, label: String) -> Unit
    ): LiveReactionPrepareResult = withContext(Dispatchers.IO) {
        val targets = if (force) CLIPS else CLIPS.filterNot { isClipCached(it.key) }
        val total = CLIPS.size
        var done = CLIPS.size - targets.size
        if (targets.isEmpty()) {
            onProgress(done, total, "")
            return@withContext LiveReactionPrepareResult(readyCount(), total, null)
        }

        val tmpSession = try {
            chatRepo.createSession()
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            return@withContext LiveReactionPrepareResult(
                readyCount = readyCount(),
                totalCount = total,
                lastError = e.message ?: "Не удалось создать временный чат"
            )
        }

        var parentMessageId: Int? = tmpSession.currentMessageId
        var lastError: String? = null
        try {
            for (clip in targets) {
                onProgress(done, total, clip.text)
                try {
                    var responseMsgId: Int? = null
                    var responseText = ""
                    val prompt = "Ответь буквально одной короткой фразой, без кавычек, без смайлов и без пояснений: ${clip.text}"
                    chatRepo.sendReduced(
                        session = tmpSession.copy(currentMessageId = parentMessageId),
                        prompt = prompt,
                        thinkingEnabled = false,
                        searchEnabled = false
                    ) { event, snapshot ->
                        if (event is DeepSeekChatEvent.Ready && event.responseMessageId != null) {
                            responseMsgId = event.responseMessageId
                            parentMessageId = event.responseMessageId
                        }
                        if (event is DeepSeekChatEvent.Delta || event is DeepSeekChatEvent.Finished) {
                            responseText = snapshot.responseText
                        }
                    }
                    val msgId = responseMsgId ?: error("Сервер не вернул message_id для «${clip.text}»")
                    if (responseText.isBlank()) error("Пустой ответ модели для «${clip.text}»")

                    val pcmOut = ByteArrayOutputStream(32 * 1024)
                    val ackSeq = AtomicLong(0L)
                    voiceRepo.streamTts(
                        chatSessionId = tmpSession.id,
                        messageId = msgId,
                        mode = "manual",
                        scope = scope,
                        playedChunkSeqProvider = ackSeq::get,
                        onAudioChunk = { chunk ->
                            ackSeq.incrementAndGet()
                            pcmOut.write(chunk)
                        }
                    )
                    val bytes = pcmOut.toByteArray()
                    if (!savePcm(clip.key, bytes)) {
                        error("Пустое аудио TTS для «${clip.text}»")
                    }
                    done++
                    onProgress(done, total, clip.text)
                } catch (ce: CancellationException) {
                    throw ce
                } catch (e: Exception) {
                    lastError = e.message ?: "Ошибка подготовки «${clip.text}»"
                    Log.w("LiveReactionBank", "clip=${clip.key} failed: $lastError")
                }
            }
        } finally {
            withContext(NonCancellable) {
                runCatching { chatRepo.deleteSession(tmpSession.id) }
            }
        }

        LiveReactionPrepareResult(
            readyCount = readyCount(),
            totalCount = total,
            lastError = lastError
        )
    }

    private fun clipFile(key: String): File = File(dir, "$key.pcm")

    companion object {
        const val DIR_NAME = "live_reactions"
        private const val MIN_PCM_BYTES = 400

        val CLIPS: List<LiveReactionClip> = listOf(
            LiveReactionClip("bc_ugu", LiveReactionKind.BACKCHANNEL, "Угу."),
            LiveReactionClip("bc_aga", LiveReactionKind.BACKCHANNEL, "Ага."),
            LiveReactionClip("bc_mgm", LiveReactionKind.BACKCHANNEL, "Мгм."),
            LiveReactionClip("bc_tak", LiveReactionKind.BACKCHANNEL, "Так-так."),
            LiveReactionClip("bc_da_da", LiveReactionKind.BACKCHANNEL, "Да-да."),
            LiveReactionClip("greet", LiveReactionKind.INSTANT_REPLY, "Привет! Слушаю тебя, чем помочь?"),
            LiveReactionClip("greet_alt", LiveReactionKind.INSTANT_REPLY, "Здравствуй! Рассказывай, что нужно."),
            LiveReactionClip("how_are_you", LiveReactionKind.INSTANT_REPLY, "Всё отлично, спасибо! Готов помочь. А у тебя как?"),
            LiveReactionClip("what_doing", LiveReactionKind.INSTANT_REPLY, "Жду твой вопрос, готов разбираться вместе с тобой."),
            LiveReactionClip("thanks", LiveReactionKind.INSTANT_REPLY, "Пожалуйста! Если что ещё нужно — говори.")
        )

        private val GREETING_TRIGGERS = setOf(
            "привет", "приветик", "здравствуй", "здравствуйте", "хай", "хелло", "ку", "даров",
            "добрый день", "добрый вечер", "доброе утро", "hi", "hello", "hey"
        )
        private val HOW_ARE_YOU_PHRASES = listOf(
            "как дела", "как ты", "как сам", "как жизнь", "как настроение",
            "че как", "чё как", "как поживаешь", "how are you"
        )
        private val WHAT_DOING_PHRASES = listOf(
            "что делаешь", "чем занят", "че делаешь", "чё делаешь",
            "что ты делаешь", "what are you doing"
        )
        private val THANKS_TRIGGERS = setOf(
            "спасибо", "благодарю", "спасибо большое", "большое спасибо", "спс", "thanks", "thank you"
        )
        private val TASK_VERBS = setOf(
            "объясни", "напиши", "помоги", "почему", "зачем", "сколько",
            "сделай", "создай", "найди", "покажи", "скажи", "расскажи",
            "explain", "write", "help", "why", "make", "create", "find", "tell"
        )

        fun normalizeTranscript(text: String): String =
            text.lowercase()
                .replace(Regex("[^\\p{L}\\p{N}\\s]"), " ")
                .replace(Regex("\\s+"), " ")
                .trim()

        fun matchInstantReply(
            transcript: String,
            isCached: (String) -> Boolean = { true },
            variantIndex: Int = 0
        ): LiveReactionClip? {
            val normalized = normalizeTranscript(transcript)
            if (normalized.isEmpty()) return null
            val words = normalized.split(' ')
            if (words.size > 5) return null
            if (words.any { it in TASK_VERBS }) return null

            fun pick(vararg keys: String): LiveReactionClip? {
                val cached = keys.mapNotNull { key ->
                    CLIPS.firstOrNull { it.key == key && isCached(it.key) }
                }
                if (cached.isEmpty()) return null
                return cached[Math.floorMod(variantIndex, cached.size)]
            }

            if (HOW_ARE_YOU_PHRASES.any { phrase -> normalized.contains(phrase) }) {
                return pick("how_are_you")
            }
            if (WHAT_DOING_PHRASES.any { phrase -> normalized.contains(phrase) }) {
                return pick("what_doing")
            }
            if (words.size <= 3 && (normalized in THANKS_TRIGGERS || words.first() in THANKS_TRIGGERS)) {
                return pick("thanks")
            }
            if (words.size <= 3 && (normalized in GREETING_TRIGGERS || words.first() in GREETING_TRIGGERS)) {
                return pick("greet", "greet_alt")
            }
            return null
        }

        fun stripWavHeader(bytes: ByteArray): ByteArray {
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

        fun estimatePcmDurationMs(byteCount: Int, sampleRate: Int = DeepSeekVoiceProtocol.TTS_PCM_SAMPLE_RATE): Long {
            val bytesPerMs = (sampleRate * 2L) / 1000L
            if (bytesPerMs <= 0L) return 0L
            return (byteCount / bytesPerMs).coerceAtLeast(0L)
        }
    }
}
