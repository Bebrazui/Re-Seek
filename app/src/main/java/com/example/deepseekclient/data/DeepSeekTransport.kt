package com.example.deepseekclient.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import okhttp3.Call
import okhttp3.ConnectionPool
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.io.IOException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/** Cookie matching follows OkHttp domain/path rules and keeps distinct paths for the same cookie name. */
class MemoryCookieJar : ClearableCookieJar {
    private val lock = Any()
    private val cookies = mutableListOf<Cookie>()

    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) = synchronized(lock) {
        val now = System.currentTimeMillis()
        this.cookies.removeAll { it.expiresAt < now }
        cookies.forEach { incoming ->
            this.cookies.removeAll {
                it.name == incoming.name && it.domain == incoming.domain && it.path == incoming.path
            }
            if (incoming.expiresAt >= now) this.cookies += incoming
        }
    }

    override fun loadForRequest(url: HttpUrl): List<Cookie> = synchronized(lock) {
        val now = System.currentTimeMillis()
        cookies.removeAll { it.expiresAt < now }
        cookies.filter { it.matches(url) }
    }

    override fun clear() = synchronized(lock) { cookies.clear() }
}

class DeepSeekTransport(
    private val baseUrl: String = "https://chat.deepseek.com",
    val cookieJar: CookieJar = MemoryCookieJar(),
    private val authTokenProvider: (() -> String?)? = null
) {
    private val client = OkHttpClient.Builder()
        .cookieJar(cookieJar)
        .connectionPool(ConnectionPool(6, 5, TimeUnit.MINUTES))
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .callTimeout(0, TimeUnit.MILLISECONDS)
        .followRedirects(true)
        .followSslRedirects(false)
        .build()

    private val baseHost: String = endpoint("/").host
    private val unaryClient = client.newBuilder()
        .readTimeout(35, TimeUnit.SECONDS)
        .writeTimeout(35, TimeUnit.SECONDS)
        .callTimeout(50, TimeUnit.SECONDS)
        .build()
    private val wsClient = client.newBuilder()
        .pingInterval(15, TimeUnit.SECONDS)
        .build()

    /** Official Ktor bearer auth uses ServerUserInfo.token from the account session. */
    fun newCall(request: Request): Call = client.newCall(authenticatedRequest(request))

    fun newWebSocket(request: Request, listener: WebSocketListener): WebSocket =
        wsClient.newWebSocket(authenticatedRequest(request), listener)

    @Volatile
    var pendingChallengeResponse: String? = null

    internal fun authenticatedRequest(request: Request): Request {
        if (!request.url.host.equals(baseHost, ignoreCase = true)) return request
        if (request.header("Authorization") != null) return request
        val path = request.url.encodedPath
        if (path == "/api/v0/users/login" || path == "/api/v0/users/login_by_mobile_sms" ||
            path == "/api/v0/users/register" || path.startsWith("/api/v0/users/register/")) return request
        val token = authTokenProvider?.invoke()?.takeIf { it.isNotBlank() } ?: return request
        val builder = request.newBuilder().header("Authorization", "Bearer $token")
        val challenge = pendingChallengeResponse
        if (!challenge.isNullOrBlank() && path in CHALLENGE_PATHS) {
            builder.header("X-DS-Challenge-Response", challenge)
            pendingChallengeResponse = null
        }
        return builder.build()
    }

    fun endpoint(path: String): HttpUrl = (baseUrl.trimEnd('/') + "/" + path.trimStart('/'))
        .toHttpUrlOrNull() ?: throw IllegalArgumentException("Invalid API URL")

    suspend fun execute(request: Request): Response = withContext(Dispatchers.IO) {
        unaryClient.newCall(authenticatedRequest(request)).execute()
    }

    private companion object {
        val CHALLENGE_PATHS = setOf(
            "/api/v0/chat/completion",
            "/api/v0/chat/edit_message",
            "/api/v0/chat/regenerate",
            "/api/v0/chat/continue"
        )
    }
}

/** DeepSeek's collector dispatches each data line immediately with the preceding event name. */
data class SseEvent(
    val event: String?,
    val data: String
)

class SseDecoder {
    private var eventName: String? = null

    fun acceptLine(line: String): SseEvent? = when {
        line.startsWith("event:") -> {
            eventName = line.removePrefix("event:").trimStart(' ')
            null
        }
        line.startsWith("data:") -> {
            val event = SseEvent(eventName, line.removePrefix("data:").trimStart(' '))
            eventName = null
            event
        }
        else -> null
    }

    fun finish(): SseEvent? {
        eventName = null
        return null
    }
}

class SseStreamClient(private val transport: DeepSeekTransport) {
    suspend fun collect(request: Request, onEvent: (SseEvent) -> Unit) {
        val call = transport.newCall(request)
        val channel = Channel<SseEvent>(Channel.UNLIMITED)
        val pendingEvents = AtomicInteger(0)
        coroutineScope {
            val readerJob = launch(Dispatchers.IO) {
                try {
                    call.execute().use { response ->
                        if (!response.isSuccessful) throw response.toHttpStatusException()
                        val body = response.body ?: throw IOException("Empty response body")
                        val contentType = response.header("Content-Type").orEmpty()
                        android.util.Log.i(
                            "DeepSeekSse",
                            "${request.url.encodedPath} http=${response.code} contentType=$contentType"
                        )
                        if (!contentType.substringBefore(';').trim().equals("text/event-stream", ignoreCase = true)) {
                            val rawBody = runCatching { body.string().trim().take(1024) }.getOrNull().orEmpty()
                            val extracted = ServerLimitErrorParser.extractBizError(rawBody)
                            if (extracted != null) {
                                throw DeepSeekBizException(
                                    bizCode = extracted.bizCode,
                                    bizMessage = extracted.message,
                                    path = request.url.encodedPath,
                                    rawBody = rawBody
                                )
                            }
                            throw IOException("Expected text/event-stream, received ${contentType.ifBlank { "no Content-Type" }}")
                        }
                        val heartbeatSeconds = response.header("x-ds-sse-heartbeat-timeout-secs")
                            ?.toLongOrNull()?.takeIf { it > 0 } ?: 10L
                        val readTimeoutSeconds = maxOf(heartbeatSeconds * 3L, 45L)
                        val source = body.source()
                        source.timeout().timeout(readTimeoutSeconds, TimeUnit.SECONDS)
                        val decoder = SseDecoder()
                        var frames = 0
                        while (isActive) {
                            val line = source.readUtf8Line() ?: break
                            decoder.acceptLine(line)?.let { event ->
                                frames++
                                if (frames <= SSE_LOG_FRAME_LIMIT) {
                                    android.util.Log.i(
                                        "DeepSeekSse",
                                        "frame#$frames event=${event.event ?: "-"} data=${event.data.take(240)}"
                                    )
                                }
                                if (channel.trySend(event).isSuccess) {
                                    pendingEvents.incrementAndGet()
                                }
                            }
                        }
                        decoder.finish()
                        android.util.Log.i("DeepSeekSse", "${request.url.encodedPath} stream ended frames=$frames")
                    }
                    channel.close()
                } catch (t: Throwable) {
                    channel.close(t)
                }
            }
            try {
                withContext(Dispatchers.Main.immediate) {
                    var lastFrameYieldNs = System.nanoTime()
                    for (event in channel) {
                        pendingEvents.decrementAndGet()
                        onEvent(event)
                        if (pendingEvents.get() > 0) {
                            val nowNs = System.nanoTime()
                            if (nowNs - lastFrameYieldNs >= 16_000_000L) {
                                lastFrameYieldNs = nowNs
                                yield()
                            }
                        }
                    }
                }
            } finally {
                call.cancel()
                readerJob.cancel()
            }
        }
    }

    private companion object {
        const val SSE_LOG_FRAME_LIMIT = 40
    }
}

class HttpStatusException(
    val statusCode: Int,
    val path: String? = null,
    val detail: String? = null
) : IOException(
    buildString {
        append("HTTP ").append(statusCode)
        if (!path.isNullOrBlank()) append(" (").append(path).append(')')
        if (!detail.isNullOrBlank()) append(": ").append(detail)
    }
)

internal fun Response.toHttpStatusException(): HttpStatusException {
    val path = request.url.encodedPath
    val snippet = runCatching { body?.string()?.trim()?.take(240) }.getOrNull().orEmpty()
    runCatching { android.util.Log.w("DeepSeekHttp", "HTTP $code on $path: $snippet") }
    return HttpStatusException(code, path, snippet.ifBlank { null })
}

private fun String.toHttpUrlOrNull(): HttpUrl? = try {
    this.toHttpUrl()
} catch (_: IllegalArgumentException) {
    null
}




