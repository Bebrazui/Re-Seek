package com.example.deepseekclient.data

import android.system.Os
import java.io.BufferedInputStream
import java.io.EOFException
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.util.zip.GZIPInputStream

/** Hardened ustar/GNU-tar/PAX extractor blocking symlink traversal, hardlink escape, OOM blocks, and silent truncation. */
object TarGzExtractor {
    private const val MAX_METADATA_BYTES = 1024 * 1024 // 1 MiB cap for L/K/x metadata blocks

    interface LinkOperations {
        fun symlink(target: String, linkPath: File)
        fun hardlink(existingFile: File, linkPath: File)
    }

    private object AndroidLinkOperations : LinkOperations {
        override fun symlink(target: String, linkPath: File) {
            Os.symlink(target, linkPath.path)
        }

        override fun hardlink(existingFile: File, linkPath: File) {
            Os.link(existingFile.path, linkPath.path)
        }
    }

    fun extract(input: InputStream, destDir: File, linkOps: LinkOperations = AndroidLinkOperations) {
        destDir.mkdirs()
        val destCanonical = destDir.canonicalFile
        val destPath = destCanonical.toPath().normalize()

        GZIPInputStream(BufferedInputStream(input, 32 * 1024)).use { gz ->
            val header = ByteArray(512)
            var nextLongName: String? = null
            var nextLongLink: String? = null
            var nextPaxPath: String? = null
            var nextPaxLink: String? = null
            var sawAnyHeader = false
            var sawZeroBlock = false

            while (true) {
                val n = readFully(gz, header)
                if (n == 0) break
                if (n < 512) {
                    throw EOFException("Truncated tar header ($n bytes)")
                }
                sawAnyHeader = true
                if (header.all { it == 0.toByte() }) {
                    sawZeroBlock = true
                    drainGzipStream(gz)
                    break
                }

                val type = header[156].toInt().toChar()
                val rawName = readAscii(header, 0, 100)
                val prefix = readAscii(header, 345, 155)
                val ustarName = if (prefix.isNotEmpty()) "$prefix/$rawName" else rawName
                val size = readOctal(header, 124, 12)
                if (size < 0L) {
                    throw IOException("Invalid negative tar entry size: $size")
                }
                val mode = readOctal(header, 100, 8).toInt()
                val rawLink = readAscii(header, 157, 100)

                val entryName = nextPaxPath ?: nextLongName ?: ustarName
                val linkTarget = nextPaxLink ?: nextLongLink ?: rawLink

                if (type == 'L' || type == 'K') {
                    if (size > MAX_METADATA_BYTES) {
                        throw IOException("Tar long name/link metadata block exceeds limit: $size")
                    }
                    val data = readExactBytes(gz, size.toInt())
                    skipPadding(gz, size)
                    val text = String(data, Charsets.UTF_8).trimEnd('\u0000', '\n', '\r')
                    if (type == 'L') nextLongName = text else nextLongLink = text
                    continue
                }
                if (type == 'x') {
                    if (size > MAX_METADATA_BYTES) {
                        throw IOException("Tar PAX metadata block exceeds limit: $size")
                    }
                    val data = readExactBytes(gz, size.toInt())
                    skipPadding(gz, size)
                    val pax = parsePaxHeaders(data)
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

                val targetFile = resolveSafeRelativeEntry(destCanonical, destPath, entryName)
                if (targetFile == null) {
                    skipExact(gz, size)
                    skipPadding(gz, size)
                    continue
                }

                ensureNoSymlinkParents(destPath, targetFile.parentFile ?: destCanonical)
                targetFile.parentFile?.mkdirs()

                when (type) {
                    '5' -> {
                        val targetPath = targetFile.toPath()
                        if (Files.isSymbolicLink(targetPath)) {
                            Files.deleteIfExists(targetPath)
                        }
                        targetFile.mkdirs()
                    }
                    '2' -> {
                        validateSymlinkTarget(destPath, targetFile.parentFile ?: destCanonical, linkTarget, entryName)
                        Files.deleteIfExists(targetFile.toPath())
                        linkOps.symlink(linkTarget, targetFile)
                        skipExact(gz, size)
                        skipPadding(gz, size)
                    }
                    '1' -> {
                        val linkedSource = resolveSafeRelativeEntry(destCanonical, destPath, linkTarget)
                            ?: throw SecurityException("Blocked invalid tar hardlink target: $linkTarget")
                        ensureNoSymlinkParents(destPath, linkedSource.parentFile ?: destCanonical)
                        val sourcePath = linkedSource.toPath()
                        if (Files.isSymbolicLink(sourcePath)) {
                            throw SecurityException("Blocked hardlink to symlink: $linkTarget")
                        }
                        Files.deleteIfExists(targetFile.toPath())
                        if (Files.exists(sourcePath, LinkOption.NOFOLLOW_LINKS)) {
                            linkOps.hardlink(linkedSource, targetFile)
                        }
                        skipExact(gz, size)
                        skipPadding(gz, size)
                    }
                    '0', '\u0000' -> {
                        Files.deleteIfExists(targetFile.toPath())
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

            if (!sawAnyHeader || !sawZeroBlock) {
                throw EOFException("Truncated tar stream (missing end-of-archive block)")
            }
        }
    }

    internal fun sanitizeRelativeSegments(rawPath: String): List<String> {
        if (rawPath.indexOf('\u0000') >= 0 || rawPath.indexOf('\\') >= 0) {
            throw SecurityException("Blocked invalid characters in tar path: $rawPath")
        }
        var trimmed = rawPath.trim()
        while (trimmed.startsWith("./") || trimmed.startsWith("/")) {
            trimmed = if (trimmed.startsWith("./")) trimmed.removePrefix("./") else trimmed.removePrefix("/")
        }
        trimmed = trimmed.trimEnd('/')
        if (trimmed.isEmpty() || trimmed == ".") return emptyList()

        val rawSegments = trimmed.split('/')
        val out = ArrayList<String>(rawSegments.size)
        for (seg in rawSegments) {
            when (seg) {
                "", "." -> continue
                ".." -> throw SecurityException("Blocked path traversal in tar entry: $rawPath")
                else -> out += seg
            }
        }
        return out
    }

    private fun resolveSafeRelativeEntry(destCanonical: File, destPath: Path, rawPath: String): File? {
        val segments = sanitizeRelativeSegments(rawPath)
        if (segments.isEmpty()) return null
        val relPath = segments.joinToString(File.separator)
        val candidate = File(destCanonical, relPath)
        val normalized = candidate.toPath().normalize()
        if (!normalized.startsWith(destPath) || normalized == destPath) {
            throw SecurityException("Blocked unsafe tar entry path: $rawPath")
        }
        return normalized.toFile()
    }

    private fun ensureNoSymlinkParents(destPath: Path, parentDir: File) {
        var cur: File? = parentDir
        while (cur != null) {
            val curPath = cur.toPath().normalize()
            if (curPath == destPath) return
            if (!curPath.startsWith(destPath)) {
                throw SecurityException("Parent directory escapes destination root: $parentDir")
            }
            if (Files.isSymbolicLink(curPath)) {
                throw SecurityException("Blocked write through symlink directory: $curPath")
            }
            cur = cur.parentFile
        }
    }

    private fun validateSymlinkTarget(destPath: Path, linkParent: File, linkTarget: String, entryName: String) {
        if (linkTarget.indexOf('\u0000') >= 0 || linkTarget.isBlank()) {
            throw SecurityException("Blocked invalid symlink target for $entryName")
        }
        val resolved: Path = if (linkTarget.startsWith("/")) {
            val segments = sanitizeRelativeSegments(linkTarget)
            if (segments.isEmpty()) destPath else destPath.resolve(segments.joinToString("/")).normalize()
        } else {
            linkParent.toPath().resolve(linkTarget).normalize()
        }
        if (!resolved.startsWith(destPath)) {
            throw SecurityException("Blocked symlink escaping rootfs: $entryName -> $linkTarget")
        }
    }

    internal fun parsePaxHeaders(data: ByteArray): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        var idx = 0
        while (idx < data.size) {
            var sp = idx
            while (sp < data.size && data[sp] != ' '.code.toByte()) sp++
            if (sp <= idx || sp >= data.size) break
            val recLen = String(data, idx, sp - idx, Charsets.US_ASCII).toIntOrNull() ?: break
            if (recLen <= 0 || idx + recLen > data.size) break
            val end = idx + recLen
            val recordStart = sp + 1
            if (recordStart < end) {
                val record = String(data, recordStart, end - recordStart, Charsets.UTF_8).trimEnd('\n')
                val eq = record.indexOf('=')
                if (eq > 0) {
                    out[record.substring(0, eq)] = record.substring(eq + 1)
                }
            }
            idx = end
        }
        return out
    }

    private fun drainGzipStream(gz: GZIPInputStream) {
        val sink = ByteArray(1024)
        while (gz.read(sink) >= 0) {
            // Drain remaining trailing tar zero blocks so GZIPInputStream validates CRC32 & ISIZE trailer.
        }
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
        return raw.toLongOrNull(8) ?: throw IOException("Invalid tar octal field: $raw")
    }

    private fun readFully(input: InputStream, buf: ByteArray): Int {
        var total = 0
        while (total < buf.size) {
            val n = input.read(buf, total, buf.size - total)
            if (n < 0) break
            total += n
        }
        return total
    }

    private fun readExactBytes(input: InputStream, count: Int): ByteArray {
        if (count <= 0) return ByteArray(0)
        val out = ByteArray(count)
        val got = readFully(input, out)
        if (got < count) {
            throw EOFException("Truncated tar metadata block ($got/$count bytes)")
        }
        return out
    }

    private fun copyExact(input: InputStream, out: FileOutputStream, count: Long) {
        val buf = ByteArray(16 * 1024)
        var left = count
        while (left > 0) {
            val read = input.read(buf, 0, minOf(buf.size.toLong(), left).toInt())
            if (read < 0) {
                throw EOFException("Truncated tar file entry ($left bytes missing)")
            }
            out.write(buf, 0, read)
            left -= read
        }
    }

    private fun skipExact(input: InputStream, count: Long) {
        var left = count
        val buf = ByteArray(4096)
        while (left > 0) {
            val skipped = input.read(buf, 0, minOf(buf.size.toLong(), left).toInt())
            if (skipped < 0) {
                throw EOFException("Truncated tar entry padding/data ($left bytes missing)")
            }
            left -= skipped
        }
    }

    private fun skipPadding(input: InputStream, size: Long) {
        val rem = (512L - (size % 512L)) % 512L
        if (rem > 0) skipExact(input, rem)
    }
}
