package com.example.deepseekclient.data

import android.content.Context
import android.os.Environment
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.RandomAccessFile
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket
import java.security.DigestInputStream
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

data class ShellExecResult(
    val exitCode: Int,
    val stdout: String,
    val stderr: String,
    val timedOut: Boolean
)

data class AlpineBgTaskSnapshot(
    val id: String,
    val command: String,
    val cwd: String,
    val running: Boolean,
    val exitCode: Int?,
    val startedAtMs: Long,
    val finishedAtMs: Long?,
    val logTail: String,
    val ports: List<Int>,
    val urls: List<String>
)

private class AlpineBgTaskEntry(
    val id: String,
    val command: String,
    val cwd: String,
    val process: Process,
    val logFile: File,
    val startedAtMs: Long,
    @Volatile var finishedAtMs: Long? = null,
    @Volatile var exitCode: Int? = null
)

/** Minimal Alpine Linux rootfs runtime executed via Termux proot in nativeLibraryDir. */
class AlpineShellRuntime(context: Context) {
    private val appContext = context.applicationContext
    private val initMutex = Mutex()
    private val bgTasks = ConcurrentHashMap<String, AlpineBgTaskEntry>()
    private val bgSeq = AtomicInteger(0)

    val rootDir = File(appContext.filesDir, "alpine_rootfs")
    private val bgLogDir = File(appContext.filesDir, "bg_tasks")
    private val readyMarker = File(rootDir, ".alpine_ready_3_25")
    private val prootTmpDir = File(appContext.cacheDir, "proot_tmp")
    private val nativeLibDir = File(appContext.applicationInfo.nativeLibraryDir)

    val prootBinary: File get() = File(nativeLibDir, "libproot.so")
    val prootLoader: File get() = File(nativeLibDir, "libproot_loader.so")
    val prootLoader32: File get() = File(nativeLibDir, "libproot_loader32.so")

    fun isReady(): Boolean = readyMarker.isFile && File(rootDir, "bin/busybox").exists()

    suspend fun ensureReady(): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            initMutex.withLock {
                if (!prootBinary.exists() || !prootLoader.exists()) {
                    throw IllegalStateException(
                        "PRoot бинарники не найдены в ${nativeLibDir.absolutePath}"
                    )
                }
                if (isReady()) return@withLock
                if (rootDir.exists()) rootDir.deleteRecursively()
                rootDir.mkdirs()
                appContext.assets.open(ALPINE_ASSET).use { rawStream ->
                    val digest = MessageDigest.getInstance("SHA-256")
                    DigestInputStream(rawStream, digest).use { verifiedStream ->
                        val nonClosing = object : java.io.FilterInputStream(verifiedStream) {
                            override fun close() {
                                // Let outer use-blocks close rawStream after draining trailing bytes.
                            }
                        }
                        TarGzExtractor.extract(nonClosing, rootDir)
                        val drain = ByteArray(4096)
                        while (verifiedStream.read(drain) >= 0) {
                            // Ensure trailing compressed bytes are hashed if gzip ended early.
                        }
                    }
                    val actualSha256 = digest.digest().joinToString("") { "%02x".format(it) }
                    if (!actualSha256.equals(ALPINE_ASSET_SHA256, ignoreCase = true)) {
                        rootDir.deleteRecursively()
                        throw SecurityException("Контрольная сумма Alpine rootfs не совпала ($actualSha256)")
                    }
                }
                File(rootDir, "root").mkdirs()
                File(rootDir, "tmp").mkdirs()
                File(rootDir, "sdcard").mkdirs()
                File(rootDir, "app_files").mkdirs()
                val etcDir = File(rootDir, "etc").apply { mkdirs() }
                File(etcDir, "resolv.conf").writeText("nameserver 8.8.8.8\nnameserver 1.1.1.1\n")
                File(etcDir, "hosts").apply {
                    if (!exists()) writeText("127.0.0.1 localhost\n::1 localhost\n")
                }
                readyMarker.writeText("ok\n")
                Log.i(TAG, "Alpine rootfs extracted to ${rootDir.absolutePath}")
            }
        }.onFailure { e ->
            Log.e(TAG, "Alpine ensureReady failed", e)
        }
    }

    private fun buildProotProcessBuilder(command: String, cwd: String?): Pair<String, ProcessBuilder> {
        prootTmpDir.mkdirs()
        val effectiveCwd = cwd?.trim()?.takeIf { it.isNotEmpty() } ?: "/root"
        val sdcardHost = Environment.getExternalStorageDirectory().absolutePath
        val args = listOf(
            prootBinary.absolutePath,
            "--link2symlink",
            "-0",
            "-r", "alpine_rootfs",
            "-b", "/dev",
            "-b", "/proc",
            "-b", "/sys",
            "-b", "$sdcardHost:/sdcard",
            "-b", ".:/app_files",
            "-w", effectiveCwd,
            "/usr/bin/env",
            "-i",
            "HOME=/root",
            "USER=root",
            "PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin",
            "TERM=xterm-256color",
            "LANG=C.UTF-8",
            "/bin/sh",
            "-lc",
            command
        )
        val pb = ProcessBuilder(args)
        pb.directory(appContext.filesDir)
        pb.environment().apply {
            clear()
            put("LD_LIBRARY_PATH", nativeLibDir.absolutePath)
            put("PROOT_LOADER", prootLoader.absolutePath)
            if (prootLoader32.exists()) put("PROOT_LOADER_32", prootLoader32.absolutePath)
            put("PROOT_TMP_DIR", prootTmpDir.absolutePath)
            put("PROOT_NO_SECCOMP", "1")
            put("HOME", "/root")
            put("PATH", "/system/bin:/system/xbin")
        }
        return effectiveCwd to pb
    }

    suspend fun execute(
        command: String,
        cwd: String? = null,
        timeoutSec: Int = 30
    ): ShellExecResult = withContext(Dispatchers.IO) {
        ensureReady().getOrThrow()
        val clampedTimeout = timeoutSec.coerceIn(5, 600)
        val (_, pb) = buildProotProcessBuilder(command, cwd)

        val proc = pb.start()
        val outBuf = StringBuilder()
        val errBuf = StringBuilder()
        // destroyForcibly() closes the pipes mid-read; that IOException must not escape the thread.
        val outThread = Thread {
            runCatching {
                proc.inputStream.bufferedReader().use { reader ->
                    readCapped(reader, outBuf, MAX_STREAM_CHARS)
                }
            }
        }
        val errThread = Thread {
            runCatching {
                proc.errorStream.bufferedReader().use { reader ->
                    readCapped(reader, errBuf, MAX_STREAM_CHARS)
                }
            }
        }
        outThread.start()
        errThread.start()

        val deadlineNanos = System.nanoTime() + TimeUnit.SECONDS.toNanos(clampedTimeout.toLong())
        var finished = false
        try {
            while (!finished) {
                coroutineContext.ensureActive()
                val remainingMs = TimeUnit.NANOSECONDS.toMillis(deadlineNanos - System.nanoTime())
                if (remainingMs <= 0L) break
                finished = proc.waitFor(remainingMs.coerceAtMost(100L), TimeUnit.MILLISECONDS)
            }
            if (!finished) {
                proc.destroyForcibly()
            }
            outThread.join(1500)
            errThread.join(1500)
        } finally {
            if (proc.isAlive) {
                proc.destroyForcibly()
            }
        }
        val code = if (finished) proc.exitValue() else 124
        Log.i(TAG, "proot exit=$code timedOut=$finished outLen=${outBuf.length} errLen=${errBuf.length}")
        ShellExecResult(
            exitCode = code,
            stdout = outBuf.toString().trimEnd(),
            stderr = errBuf.toString().trimEnd(),
            timedOut = !finished
        )
    }

    suspend fun startBackground(
        command: String,
        cwd: String? = null,
        startupWaitMs: Long = 1200L
    ): AlpineBgTaskSnapshot = withContext(Dispatchers.IO) {
        ensureReady().getOrThrow()
        pruneBackgroundTasks()
        bgLogDir.mkdirs()
        val id = "t${bgSeq.incrementAndGet()}"
        val logFile = File(bgLogDir, "$id.log")
        val (effectiveCwd, pb) = buildProotProcessBuilder(command, cwd)
        // Redirect directly to a file so long-running servers/builds never stall on closed or full pipes.
        pb.redirectErrorStream(true)
        pb.redirectOutput(ProcessBuilder.Redirect.to(logFile))
        val proc = pb.start()
        val entry = AlpineBgTaskEntry(
            id = id,
            command = command,
            cwd = effectiveCwd,
            process = proc,
            logFile = logFile,
            startedAtMs = System.currentTimeMillis()
        )
        bgTasks[id] = entry
        Thread {
            val code = runCatching { proc.waitFor() }.getOrDefault(-1)
            entry.exitCode = code
            entry.finishedAtMs = System.currentTimeMillis()
        }.apply {
            isDaemon = true
            name = "alpine-bg-$id"
            start()
        }
        if (startupWaitMs > 0) {
            runCatching { proc.waitFor(startupWaitMs.coerceAtMost(5_000L), TimeUnit.MILLISECONDS) }
        }
        snapshotOf(entry, tailLines = 40)
    }

    fun listBackgroundTasks(): List<AlpineBgTaskSnapshot> =
        bgTasks.values.sortedByDescending { it.startedAtMs }.map { snapshotOf(it, tailLines = 8) }

    fun getBackgroundTask(id: String, tailLines: Int = 80): AlpineBgTaskSnapshot? {
        val entry = bgTasks[id.trim()] ?: return null
        return snapshotOf(entry, tailLines = tailLines.coerceIn(1, 300))
    }

    suspend fun stopBackgroundTask(id: String): AlpineBgTaskSnapshot? = withContext(Dispatchers.IO) {
        val entry = bgTasks[id.trim()] ?: return@withContext null
        if (entry.process.isAlive) {
            entry.process.destroy()
            val exited = runCatching { entry.process.waitFor(600, TimeUnit.MILLISECONDS) }.getOrDefault(false)
            if (!exited && entry.process.isAlive) {
                entry.process.destroyForcibly()
                runCatching { entry.process.waitFor(600, TimeUnit.MILLISECONDS) }
            }
        }
        if (!entry.process.isAlive && entry.exitCode == null) {
            entry.exitCode = runCatching { entry.process.exitValue() }.getOrNull()
            entry.finishedAtMs = System.currentTimeMillis()
        }
        snapshotOf(entry, tailLines = 30)
    }

    private fun snapshotOf(entry: AlpineBgTaskEntry, tailLines: Int): AlpineBgTaskSnapshot {
        val alive = entry.process.isAlive
        val code = if (alive) null else (entry.exitCode ?: runCatching { entry.process.exitValue() }.getOrNull())
        val tail = readTail(entry.logFile, tailLines, MAX_BG_TAIL_CHARS)
        val ports = if (alive) detectReachablePorts(entry.command + "\n" + tail) else emptyList()
        val urls = buildExposedUrls(ports)
        return AlpineBgTaskSnapshot(
            id = entry.id,
            command = entry.command,
            cwd = entry.cwd,
            running = alive,
            exitCode = code,
            startedAtMs = entry.startedAtMs,
            finishedAtMs = entry.finishedAtMs,
            logTail = tail,
            ports = ports,
            urls = urls
        )
    }

    private fun pruneBackgroundTasks() {
        val finished = bgTasks.values.filter { !it.process.isAlive }.sortedBy { it.startedAtMs }
        val excess = bgTasks.size - MAX_BG_TASKS + 1
        if (excess > 0) {
            finished.take(excess).forEach { entry ->
                bgTasks.remove(entry.id)
                runCatching { entry.logFile.delete() }
            }
        }
    }

    private fun readTail(file: File, maxLines: Int, maxChars: Int): String {
        if (!file.isFile) return ""
        return runCatching {
            RandomAccessFile(file, "r").use { raf ->
                val len = raf.length()
                if (len <= 0L) return@use ""
                val readLen = minOf(len, maxChars.toLong() * 2L).toInt()
                raf.seek(len - readLen)
                val buf = ByteArray(readLen)
                raf.readFully(buf)
                val text = String(buf, Charsets.UTF_8)
                val lines = text.lines()
                lines.takeLast(maxLines).joinToString("\n").takeLast(maxChars).trimEnd()
            }
        }.getOrDefault("")
    }

    private fun detectReachablePorts(hintText: String): List<Int> {
        val candidates = LinkedHashSet<Int>()
        // Parse listening ports from /proc/net/tcp{,6} when readable in this kernel context.
        listOf("/proc/net/tcp", "/proc/net/tcp6").forEach { path ->
            runCatching {
                File(path).useLines { lines ->
                    lines.drop(1).forEach { line ->
                        val cols = line.trim().split(Regex("\\s+"))
                        if (cols.size >= 4 && cols[3] == "0A") {
                            val portHex = cols[1].substringAfter(':', "")
                            val port = portHex.toIntOrNull(16)
                            if (port != null && port in 1024..65535) candidates += port
                        }
                    }
                }
            }
        }
        // Also extract explicit port hints from command/output and verify with a fast TCP probe.
        BG_PORT_HINT_RE.findAll(hintText).forEach { m ->
            val port = m.groupValues.drop(1).firstOrNull { it.isNotEmpty() }?.toIntOrNull()
            if (port != null && port in 1024..65535) candidates += port
        }
        return candidates.filter { isLoopbackPortOpen(it) }.sorted()
    }

    private fun isLoopbackPortOpen(port: Int): Boolean = runCatching {
        Socket().use { socket ->
            socket.connect(InetSocketAddress("127.0.0.1", port), 120)
            true
        }
    }.getOrDefault(false)

    private fun buildExposedUrls(ports: List<Int>): List<String> {
        if (ports.isEmpty()) return emptyList()
        val lanIp = findLanIpv4()
        return buildList {
            ports.forEach { port ->
                add("http://127.0.0.1:$port")
                if (lanIp != null) add("http://$lanIp:$port")
            }
        }
    }

    private fun findLanIpv4(): String? = runCatching {
        NetworkInterface.getNetworkInterfaces()?.toList()?.firstNotNullOfOrNull { ni ->
            if (!ni.isUp || ni.isLoopback) return@firstNotNullOfOrNull null
            ni.inetAddresses.toList().firstOrNull { addr ->
                addr is Inet4Address && !addr.isLoopbackAddress && addr.isSiteLocalAddress
            }?.hostAddress
        }
    }.getOrNull()

    /** Resolves an agent file path (/sdcard/... maps directly to shared storage, other paths inside Alpine rootfs). */
    fun resolveHostFile(rawPath: String): File {
        val cleaned = rawPath.trim().ifEmpty { "/root" }
        val sdcardRoot = Environment.getExternalStorageDirectory().canonicalFile
        return when {
            cleaned == "/sdcard" || cleaned.startsWith("/sdcard/") -> {
                val rel = cleaned.removePrefix("/sdcard").trimStart('/')
                safeChild(sdcardRoot, rel)
            }
            cleaned.startsWith("/storage/emulated/0") -> {
                val rel = cleaned.removePrefix("/storage/emulated/0").trimStart('/')
                safeChild(sdcardRoot, rel)
            }
            cleaned == "/app_files" || cleaned.startsWith("/app_files/") -> {
                val rel = cleaned.removePrefix("/app_files").trimStart('/')
                safeChild(appContext.filesDir.canonicalFile, rel)
            }
            cleaned.startsWith("/") -> {
                safeChild(rootDir.canonicalFile, cleaned.trimStart('/'))
            }
            else -> {
                safeChild(File(rootDir, "root").canonicalFile, cleaned)
            }
        }
    }

    private fun safeChild(base: File, rel: String): File {
        val target = if (rel.isEmpty()) base else File(base, rel).canonicalFile
        if (target != base && !target.path.startsWith(base.path + File.separator)) {
            throw SecurityException("Недопустимый путь вне рабочей зоны: $rel")
        }
        return target
    }

    private fun readCapped(reader: java.io.BufferedReader, out: StringBuilder, limit: Int) {
        val buf = CharArray(2048)
        while (true) {
            val n = reader.read(buf)
            if (n <= 0) break
            if (out.length < limit) {
                val take = minOf(n, limit - out.length)
                out.append(buf, 0, take)
                if (take < n) {
                    out.append("\n...[вывод обрезан после $limit символов]")
                }
            }
        }
    }

    companion object {
        private const val TAG = "AlpineShell"
        private const val ALPINE_ASSET = "alpine-minirootfs-aarch64.tgz.bin"
        private const val ALPINE_ASSET_SHA256 = "d5b86450b26f7c28fd3a9384615e5b7054d1fb16addcabd8444478598dfb7672"
        private const val MAX_STREAM_CHARS = 24_000
        private const val MAX_BG_TASKS = 20
        private const val MAX_BG_TAIL_CHARS = 12_000
        private val BG_PORT_HINT_RE = Regex(
            """(?:https?://(?:127\.0\.0\.1|localhost|0\.0\.0\.0|\[::\]):(\d{2,5})|http\.server\s+(\d{2,5})|listening\s+on\s+(?:\S*:)?(\d{2,5})|port\s*[:=]\s*(\d{2,5}))""",
            RegexOption.IGNORE_CASE
        )
    }
}
