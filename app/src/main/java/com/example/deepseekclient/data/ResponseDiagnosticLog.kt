package com.example.deepseekclient.data

import android.content.Context
import android.util.Log
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Append-only ring log for empty or failed assistant responses. */
object ResponseDiagnosticLog {
    private const val FILE_NAME = "response_diagnostics.log"
    private const val MAX_BYTES = 128 * 1024L
    private val lock = Any()
    private val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)

    fun record(context: Context, event: String, detail: String) {
        val ts = synchronized(fmt) { fmt.format(Date()) }
        val line = "[$ts] $event | ${detail.replace('\n', ' ').take(400)}\n"
        Log.w("ResponseDiag", line.trimEnd())
        synchronized(lock) {
            runCatching {
                val file = File(context.filesDir, FILE_NAME)
                if (file.isFile && file.length() > MAX_BYTES) {
                    val keep = file.readText().takeLast((MAX_BYTES / 2).toInt())
                    file.writeText(keep)
                }
                file.appendText(line)
            }
        }
    }
}
