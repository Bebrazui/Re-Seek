package com.example.deepseekclient.data

import android.system.Os
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.util.zip.GZIPInputStream

/** Minimal ustar/GNU-tar/PAX extractor preserving Unix symlinks, hardlinks and executable bits. */
object TarGzExtractor {
    fun extract(input: InputStream, destDir: File) {
        destDir.mkdirs()
        val destCanonical = destDir.canonicalFile
        GZIPInputStream(BufferedInputStream(input, 32 * 1024)).use { gz ->
            val header = ByteArray(512)
            var nextLongName: String? = null
            var nextLongLink: String? = null
            var nextPaxPath: String? = null
            var nextPaxLink: String? = null

            while (readFully(gz, header) == 512) {
                if (header.all { it == 0.toByte() }) break
                val type = header[156].toInt().toChar()
                val rawName = readAscii(header, 0, 100)
                val prefix = readAscii(header, 345, 155)
                val ustarName = if (prefix.isNotEmpty()) "$prefix/$rawName" else rawName
                val size = readOctal(header, 124, 12)
                val mode = readOctal(header, 100, 8).toInt()
                val rawLink = readAscii(header, 157, 100)

                val entryName = nextPaxPath ?: nextLongName ?: ustarName
                val linkTarget = nextPaxLink ?: nextLongLink ?: rawLink

                if (type == 'L' || type == 'K') {
                    val data = readExactBytes(gz, size.toInt())
                    skipPadding(gz, size)
                    val text = String(data, Charsets.UTF_8).trimEnd('\u0000', '\n', '\r')
                    if (type == 'L') nextLongName = text else nextLongLink = text
                    continue
                }
                if (type == 'x') {
                    val data = readExactBytes(gz, size.toInt())
                    skipPadding(gz, size)
                    val pax = parsePaxHeaders(String(data, Charsets.UTF_8))
                    pax["path"]?.let { nextPaxPath = it }
                    pax["linkpath"]?.let { nextPaxLink = it }
                    continue
                }

                nextLongName = null
                nextLongLink = null
                nextPaxPath = null
                nextPaxLink = null

                if (type == 'g') {
                    skipExact(gz, size)
                    skipPadding(gz, size)
                    continue
                }

                val cleanRel = entryName.trimStart('.', '/').trim('/')
                if (cleanRel.isEmpty()) {
                    skipExact(gz, size)
                    skipPadding(gz, size)
                    continue
                }

                val targetFile = File(destCanonical, cleanRel)
                val targetCanonical = targetFile.canonicalFile
                if (!targetCanonical.path.startsWith(destCanonical.path + File.separator) &&
                    targetCanonical != destCanonical
                ) {
                    throw SecurityException("Blocked unsafe tar entry path: $entryName")
                }

                targetFile.parentFile?.mkdirs()

                when (type) {
                    '5' -> targetFile.mkdirs()
                    '2' -> {
                        if (targetFile.exists()) targetFile.delete()
                        Os.symlink(linkTarget, targetFile.path)
                        skipExact(gz, size)
                        skipPadding(gz, size)
                    }
                    '1' -> {
                        val linkedRel = linkTarget.trimStart('.', '/').trim('/')
                        val linkedSource = File(destCanonical, linkedRel)
                        if (targetFile.exists()) targetFile.delete()
                        if (linkedSource.exists()) {
                            Os.link(linkedSource.path, targetFile.path)
                        }
                        skipExact(gz, size)
                        skipPadding(gz, size)
                    }
                    '0', '\u0000' -> {
                        if (targetFile.exists()) targetFile.delete()
                        FileOutputStream(targetFile).use { out ->
                            copyExact(gz, out, size)
                        }
                        skipPadding(gz, size)
                        val exec = (mode and 0b001_000_000) != 0 || (mode and 0b000_001_000) != 0 || (mode and 0b000_000_001) != 0
                        if (exec) targetFile.setExecutable(true, false)
                    }
                    else -> {
                        skipExact(gz, size)
                        skipPadding(gz, size)
                    }
                }
            }
        }
    }

    private fun parsePaxHeaders(raw: String): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        var idx = 0
        while (idx < raw.length) {
            val sp = raw.indexOf(' ', idx)
            if (sp <= idx) break
            val recLen = raw.substring(idx, sp).toIntOrNull() ?: break
            val end = (idx + recLen).coerceAtMost(raw.length)
            val record = raw.substring(sp + 1, end).trimEnd('\n')
            val eq = record.indexOf('=')
            if (eq > 0) {
                out[record.substring(0, eq)] = record.substring(eq + 1)
            }
            if (end <= idx) break
            idx = end
        }
        return out
    }

    private fun readAscii(buf: ByteArray, offset: Int, len: Int): String {
        var end = offset
        val limit = offset + len
        while (end < limit && buf[end] != 0.toByte()) end++
        return String(buf, offset, end - offset, Charsets.UTF_8)
    }

    private fun readOctal(buf: ByteArray, offset: Int, len: Int): Long {
        val raw = readAscii(buf, offset, len).trim()
        if (raw.isEmpty()) return 0L
        return raw.toLongOrNull(8) ?: 0L
    }

    private fun readFully(input: InputStream, buf: ByteArray): Int {
        var total = 0
        while (total < buf.size) {
            val n = input.read(buf, total, buf.size - total)
            if (n <= 0) break
            total += n
        }
        return total
    }

    private fun readExactBytes(input: InputStream, count: Int): ByteArray {
        if (count <= 0) return ByteArray(0)
        val out = ByteArray(count)
        readFully(input, out)
        return out
    }

    private fun copyExact(input: InputStream, out: FileOutputStream, count: Long) {
        val buf = ByteArray(16 * 1024)
        var left = count
        while (left > 0) {
            val read = input.read(buf, 0, minOf(buf.size.toLong(), left).toInt())
            if (read <= 0) break
            out.write(buf, 0, read)
            left -= read
        }
    }

    private fun skipExact(input: InputStream, count: Long) {
        var left = count
        val buf = ByteArray(4096)
        while (left > 0) {
            val skipped = input.read(buf, 0, minOf(buf.size.toLong(), left).toInt())
            if (skipped <= 0) break
            left -= skipped
        }
    }

    private fun skipPadding(input: InputStream, size: Long) {
        val rem = (512L - (size % 512L)) % 512L
        if (rem > 0) skipExact(input, rem)
    }
}
