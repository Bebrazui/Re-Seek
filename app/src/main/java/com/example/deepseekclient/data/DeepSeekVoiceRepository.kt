package com.example.deepseekclient.data

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class AsrFinalResult(
    val transcript: String,
    val audioId: String?,
    val errorCode: Int,
    val errorMessage: String?
)

class AsrStreamSession internal constructor(
    transport: DeepSeekTransport,
    headerContext: ClientHeaderContext,
    preferredLanguage: String?,
    private val onPartialText: (String) -> Unit,
    private val onAudioId: (String) -> Unit,
    private val onFailure: (Throwable) -> Unit
) {
    private val closed = AtomicBoolean(false)
    private val endedDeferred = CompletableDeferred<AsrFinalResult>()
    @Volatile
    private var latestTranscript: String = ""
    @Volatile
    private var latestAudioId: String? = null
    private val readyDeferred = CompletableDeferred<Unit>()

    private val ws: WebSocket

    init {
        val request = DeepSeekVoiceProtocol.buildAsrWebSocketRequest(
            transport = transport,
            headerContext = headerContext,
            preferredLanguage = preferredLanguage,
            format = "pcm"
        )
        ws = transport.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                readyDeferred.complete(Unit)
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                when (val event = DeepSeekVoiceProtocol.parseAsrEvent(text)) {
                    is AsrBackendEvent.Started -> {
                        latestAudioId = event.audioId
                        onAudioId(event.audioId)
                    }
                    is AsrBackendEvent.Result -> {
                        latestTranscript = event.text
                        onPartialText(event.text)
                    }
                    is AsrBackendEvent.Ended -> {
                        val msg = event.toast?.takeIf { it.isNotBlank() } ?: event.message.takeIf { it.isNotBlank() }
                        endedDeferred.complete(
                            AsrFinalResult(
                                transcript = latestTranscript.trim(),
                                audioId = latestAudioId,
                                errorCode = event.code,
                                errorMessage = msg
                            )
                        )
                    }
                    is AsrBackendEvent.Unknown -> Unit
                }
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                completeFromClose()
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                completeFromClose()
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                readyDeferred.completeExceptionally(t)
                if (!endedDeferred.isCompleted) {
                    if (latestTranscript.isNotBlank()) {
                        endedDeferred.complete(
                            AsrFinalResult(
                                transcript = latestTranscript.trim(),
                                audioId = latestAudioId,
                                errorCode = 0,
                                errorMessage = null
                            )
                        )
                    } else {
                        endedDeferred.completeExceptionally(t)
                    }
                }
                if (!closed.get()) onFailure(t)
            }
        })
    }

    private fun completeFromClose() {
        readyDeferred.complete(Unit)
        if (!endedDeferred.isCompleted) {
            endedDeferred.complete(
                AsrFinalResult(
                    transcript = latestTranscript.trim(),
                    audioId = latestAudioId,
                    errorCode = 0,
                    errorMessage = null
                )
            )
        }
    }

    suspend fun awaitOpen(timeoutMs: Long = 3_500L): Boolean =
        withTimeoutOrNull(timeoutMs) { runCatching { readyDeferred.await() }.isSuccess } == true

    fun sendPcmChunk(pcmBytes: ByteArray): Boolean {
        if (closed.get() || pcmBytes.isEmpty()) return false
        return ws.send(ByteString.of(*pcmBytes))
    }

    suspend fun finishAndAwait(timeoutMs: Long = 3_500L): AsrFinalResult {
        if (!closed.compareAndSet(false, true)) {
            return AsrFinalResult(latestTranscript.trim(), latestAudioId, 0, null)
        }
        runCatching { ws.send(DeepSeekVoiceProtocol.asrDoneJson()) }
        val res = withTimeoutOrNull(timeoutMs) { endedDeferred.await() }
            ?: AsrFinalResult(latestTranscript.trim(), latestAudioId, 0, null)
        runCatching { ws.close(1000, "done") }
        return res
    }

    fun cancel() {
        if (closed.compareAndSet(false, true)) {
            runCatching { ws.send(DeepSeekVoiceProtocol.asrCancelJson()) }
            runCatching { ws.close(1000, "cancel") }
            if (!endedDeferred.isCompleted) {
                endedDeferred.complete(AsrFinalResult(latestTranscript.trim(), latestAudioId, 0, null))
            }
        }
    }
}

data class TtsStreamOutcome(
    val receivedBytes: Long,
    val receivedChunks: Long,
    val backendCode: Int,
    val firstChunkSizes: List<Int> = emptyList(),
    val firstChunkHex: String = ""
)

class DeepSeekVoiceRepository(
    private val transport: DeepSeekTransport,
    private val headerContextProvider: () -> ClientHeaderContext
) {
    suspend fun fetchVoices(): Result<TtsVoiceCatalog> = withContext(Dispatchers.IO) {
        runCatching {
            val request = DeepSeekVoiceProtocol.buildTtsVoicesRequest(transport, headerContextProvider())
            transport.execute(request).use { response ->
                if (!response.isSuccessful) throw response.toHttpStatusException()
                val body = response.body?.string().orEmpty()
                DeepSeekVoiceProtocol.parseTtsVoices(body)
            }
        }
    }

    fun startAsrSession(
        preferredLanguage: String?,
        onPartialText: (String) -> Unit,
        onAudioId: (String) -> Unit = {},
        onFailure: (Throwable) -> Unit = {}
    ): AsrStreamSession = AsrStreamSession(
        transport = transport,
        headerContext = headerContextProvider(),
        preferredLanguage = preferredLanguage,
        onPartialText = onPartialText,
        onAudioId = onAudioId,
        onFailure = onFailure
    )

    suspend fun streamTts(
        chatSessionId: String,
        messageId: Int,
        mode: String = "auto",
        scope: CoroutineScope,
        playedChunkSeqProvider: () -> Long,
        onReady: (String?) -> Unit = {},
        onAudioChunk: (ByteArray) -> Unit
    ): TtsStreamOutcome = suspendCancellableCoroutine { cont ->
        val request = DeepSeekVoiceProtocol.buildTtsWebSocketRequest(
            transport = transport,
            headerContext = headerContextProvider(),
            chatSessionId = chatSessionId,
            messageId = messageId,
            mode = mode,
            format = "pcm"
        )
        val receivedSeq = AtomicLong(0L)
        val lastPacketSeq = AtomicLong(-1L)
        val expectedSeq = java.util.concurrent.atomic.AtomicInteger(0)
        val receivedBytes = AtomicLong(0L)
        val finishCode = AtomicLong(0L)
        val done = AtomicBoolean(false)
        val firstSizes = mutableListOf<Int>()
        var firstHex = ""
        var ackJob: Job? = null

        val socket = transport.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                ackJob = scope.launch(Dispatchers.IO) {
                    while (isActive && !done.get()) {
                        delay(1_000L)
                        if (done.get()) break
                        val recSeq = lastPacketSeq.get()
                        if (recSeq >= 0L) {
                            val played = (playedChunkSeqProvider() - 1L).coerceIn(0L, recSeq)
                            webSocket.send(
                                DeepSeekVoiceProtocol.ttsAckJson(
                                    receivedSeq = recSeq,
                                    playedSeq = played
                                )
                            )
                        }
                    }
                }
            }

            override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                if (done.get()) return
                val frame = DeepSeekVoiceProtocol.parseTtsAudioFrame(bytes.toByteArray()) ?: return
                while (true) {
                    val exp = expectedSeq.get()
                    if (frame.seq < exp) return
                    if (expectedSeq.compareAndSet(exp, frame.seq + 1)) break
                }
                lastPacketSeq.set(frame.seq.toLong())
                val pcm = frame.payload
                val chunkIndex = receivedSeq.incrementAndGet()
                receivedBytes.addAndGet(pcm.size.toLong())
                if (chunkIndex <= 4L) {
                    synchronized(firstSizes) {
                        firstSizes += pcm.size
                        if (chunkIndex == 1L) {
                            firstHex = pcm.take(12).joinToString("") { "%02x".format(it) }
                        }
                    }
                }
                onAudioChunk(pcm)
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                when (val event = DeepSeekVoiceProtocol.parseTtsEvent(text)) {
                    is TtsBackendEvent.Ready -> onReady(event.audioId)
                    is TtsBackendEvent.Finished -> {
                        finishCode.set(event.code.toLong())
                        if (done.compareAndSet(false, true)) {
                            ackJob?.cancel()
                            runCatching { webSocket.send(DeepSeekVoiceProtocol.ttsFinishJson()) }
                            runCatching { webSocket.close(1000, "done") }
                            if (cont.isActive) {
                                cont.resume(
                                    TtsStreamOutcome(
                                        receivedBytes = receivedBytes.get(),
                                        receivedChunks = receivedSeq.get(),
                                        backendCode = event.code,
                                        firstChunkSizes = synchronized(firstSizes) { firstSizes.toList() },
                                        firstChunkHex = firstHex
                                    )
                                )
                            }
                        }
                    }
                    is TtsBackendEvent.Unknown -> Unit
                }
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                completeGracefully(webSocket)
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                completeGracefully(webSocket)
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                if (done.compareAndSet(false, true)) {
                    ackJob?.cancel()
                    if (cont.isActive) {
                        val bytes = receivedBytes.get()
                        if (bytes > 0L) {
                            val (sizes, hex) = synchronized(firstSizes) { firstSizes.toList() to firstHex }
                            cont.resume(
                                TtsStreamOutcome(
                                    receivedBytes = bytes,
                                    receivedChunks = receivedSeq.get(),
                                    backendCode = finishCode.get().toInt(),
                                    firstChunkSizes = sizes,
                                    firstChunkHex = hex
                                )
                            )
                        } else {
                            cont.resumeWithException(t)
                        }
                    }
                }
            }

            private fun completeGracefully(webSocket: WebSocket) {
                if (done.compareAndSet(false, true)) {
                    ackJob?.cancel()
                    runCatching { webSocket.close(1000, "closed") }
                    if (cont.isActive) {
                        val (sizes, hex) = synchronized(firstSizes) { firstSizes.toList() to firstHex }
                        cont.resume(
                            TtsStreamOutcome(
                                receivedBytes = receivedBytes.get(),
                                receivedChunks = receivedSeq.get(),
                                backendCode = finishCode.get().toInt(),
                                firstChunkSizes = sizes,
                                firstChunkHex = hex
                            )
                        )
                    }
                }
            }
        })

        cont.invokeOnCancellation {
            if (done.compareAndSet(false, true)) {
                ackJob?.cancel()
                runCatching { socket.send(DeepSeekVoiceProtocol.ttsAbortJson()) }
                runCatching { socket.close(1000, "abort") }
            }
        }
    }
}
