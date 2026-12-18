package com.example.deepseekclient.shizuku

import androidx.annotation.Keep
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.concurrent.TimeUnit
import kotlin.system.exitProcess

/**
 * Runs inside Shizuku's privileged shell process (UID 2000) via Shizuku.bindUserService().
 */
@Keep
class ShizukuShellService : IShizukuShellService.Stub() {
    override fun exec(command: String, timeoutSec: Int): String {
        val safeTimeout = timeoutSec.coerceIn(2, 60).toLong()
        return try {
            val process = ProcessBuilder("sh", "-c", command)
                .redirectErrorStream(true)
                .start()
            val out = StringBuilder()
            val reader = BufferedReader(InputStreamReader(process.inputStream))
            val readThread = Thread {
                try {
                    val buf = CharArray(4096)
                    var n = reader.read(buf)
                    while (n != -1) {
                        if (out.length < MAX_RAW_OUTPUT_CHARS) {
                            val remain = MAX_RAW_OUTPUT_CHARS - out.length
                            out.append(buf, 0, minOf(n, remain))
                        }
                        n = reader.read(buf)
                    }
                } catch (_: Throwable) {
                }
            }
            readThread.start()
            val finished = process.waitFor(safeTimeout, TimeUnit.SECONDS)
            if (!finished) {
                process.destroyForcibly()
                readThread.join(500)
                return "ERR:TIMEOUT\n$out"
            }
            readThread.join(1000)
            val code = process.exitValue()
            "EXIT:$code\n$out"
        } catch (t: Throwable) {
            "ERR:${t.message ?: t.javaClass.simpleName}"
        }
    }

    override fun destroy() {
        exitProcess(0)
    }

    private companion object {
        const val MAX_RAW_OUTPUT_CHARS = 180_000
    }
}
