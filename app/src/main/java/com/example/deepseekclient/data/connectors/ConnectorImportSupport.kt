package com.example.deepseekclient.data.connectors

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.net.InetAddress
import java.util.concurrent.TimeUnit
import java.util.zip.ZipInputStream

data class ImportedConnectorPack(
    val manifest: ConnectorManifest,
    val manifestRaw: String,
    val iconSvg: String?,
    val sourceLabel: String
)

data class PendingConnectorImport(
    val pack: ImportedConnectorPack,
    val willReplaceExisting: Boolean
)

/**
 * Безопасный разбор и загрузка пользовательских коннекторов из .zip-архива или HTTPS-ссылки.
 */
object ConnectorImportSupport {
    private const val MAX_ARCHIVE_BYTES = 2 * 1024 * 1024
    private const val MAX_ENTRIES = 64
    private const val MAX_MANIFEST_BYTES = 256 * 1024
    private const val MAX_ICON_BYTES = 16 * 1024
    private val SAFE_ID_RE = Regex("^[a-z0-9][a-z0-9_]{1,31}$")

    fun parseZipBytes(bytes: ByteArray, sourceLabel: String): ImportedConnectorPack {
        if (bytes.isEmpty()) error("Архив пуст")
        if (bytes.size > MAX_ARCHIVE_BYTES) error("Архив больше 2 МБ")

        val rawFiles = linkedMapOf<String, ByteArray>()
        var totalUncompressed = 0L
        var entryCount = 0

        ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
            while (true) {
                val entry = zis.nextEntry ?: break
                entryCount++
                if (entryCount > MAX_ENTRIES) error("В архиве слишком много файлов")
                if (entry.isDirectory) {
                    zis.closeEntry()
                    continue
                }
                val cleanName = normalizeEntryPath(entry.name)
                    ?: error("Небезопасный путь в архиве: ${entry.name}")

                val out = ByteArrayOutputStream()
                val buf = ByteArray(8192)
                while (true) {
                    val read = zis.read(buf)
                    if (read <= 0) break
                    totalUncompressed += read
                    if (totalUncompressed > MAX_ARCHIVE_BYTES) {
                        error("Распакованный архив превышает 2 МБ")
                    }
                    out.write(buf, 0, read)
                }
                rawFiles[cleanName] = out.toByteArray()
                zis.closeEntry()
            }
        }

        if (rawFiles.isEmpty()) error("В архиве нет файлов")

        val normalized = stripSingleTopFolder(rawFiles)
        val manifestBytes = normalized["manifest.json"]
            ?: normalized.entries
                .firstOrNull { (path, _) -> path.substringAfterLast('/') == "manifest.json" && path.count { it == '/' } <= 1 }
                ?.value
            ?: error("В архиве не найден manifest.json")

        if (manifestBytes.size > MAX_MANIFEST_BYTES) error("manifest.json больше 256 КБ")
        val manifestRaw = manifestBytes.toString(Charsets.UTF_8)

        val manifestBaseDir = normalized.keys
            .firstOrNull { it == "manifest.json" || it.endsWith("/manifest.json") }
            ?.substringBeforeLast('/', "")
            .orEmpty()

        val initial = parseAndValidateManifest(manifestRaw, sourceLabel)
        val iconName = safeIconFileName(initial.iconFile)
        val iconKey = if (manifestBaseDir.isBlank()) iconName else "$manifestBaseDir/$iconName"
        val iconBytes = normalized[iconKey] ?: normalized[iconName]
        val iconSvg = iconBytes
            ?.takeIf { it.size <= MAX_ICON_BYTES }
            ?.toString(Charsets.UTF_8)
            ?.takeIf { it.contains("<svg", ignoreCase = true) }

        return ImportedConnectorPack(
            manifest = initial.copy(iconFile = iconName, iconSvg = iconSvg),
            manifestRaw = manifestRaw,
            iconSvg = iconSvg,
            sourceLabel = sourceLabel
        )
    }

    fun parseManifestJson(
        raw: String,
        iconSvg: String? = null,
        sourceLabel: String
    ): ImportedConnectorPack {
        if (raw.toByteArray(Charsets.UTF_8).size > MAX_MANIFEST_BYTES) {
            error("manifest.json больше 256 КБ")
        }
        val parsed = parseAndValidateManifest(raw, sourceLabel)
        val iconName = safeIconFileName(parsed.iconFile)
        val safeSvg = iconSvg
            ?.takeIf { it.toByteArray(Charsets.UTF_8).size <= MAX_ICON_BYTES && it.contains("<svg", ignoreCase = true) }
        return ImportedConnectorPack(
            manifest = parsed.copy(iconFile = iconName, iconSvg = safeSvg),
            manifestRaw = raw,
            iconSvg = safeSvg,
            sourceLabel = sourceLabel
        )
    }

    fun fetchFromHttpsUrl(rawUrl: String, client: OkHttpClient = defaultClient()): ImportedConnectorPack {
        val startUrl = rawUrl.trim().toHttpUrlOrNull() ?: error("Некорректная ссылка")
        val (finalUrl, bodyBytes) = fetchHttpsBytes(startUrl, MAX_ARCHIVE_BYTES, client)

        val isZipMagic = bodyBytes.size >= 4 &&
            bodyBytes[0] == 0x50.toByte() &&
            bodyBytes[1] == 0x4B.toByte() &&
            (bodyBytes[2] == 0x03.toByte() || bodyBytes[2] == 0x05.toByte())
        if (isZipMagic || finalUrl.encodedPath.endsWith(".zip", ignoreCase = true)) {
            return parseZipBytes(bodyBytes, finalUrl.toString())
        }

        val rawText = bodyBytes.toString(Charsets.UTF_8)
        val parsed = parseAndValidateManifest(rawText, finalUrl.toString())
        val iconName = safeIconFileName(parsed.iconFile)
        val iconUrl = finalUrl.resolve(iconName)
        val fetchedSvg = if (iconUrl != null && iconUrl.scheme.equals("https", ignoreCase = true)) {
            runCatching {
                fetchHttpsBytes(iconUrl, MAX_ICON_BYTES, client).second.toString(Charsets.UTF_8)
            }.getOrNull()
        } else {
            null
        }
        return parseManifestJson(rawText, fetchedSvg, finalUrl.toString())
    }

    private fun fetchHttpsBytes(
        startUrl: okhttp3.HttpUrl,
        maxBytes: Int,
        client: OkHttpClient
    ): Pair<okhttp3.HttpUrl, ByteArray> {
        var current = startUrl
        repeat(4) {
            if (!current.scheme.equals("https", ignoreCase = true)) {
                error("Поддерживаются только HTTPS-ссылки")
            }
            validatePublicHost(current.host)
            val request = Request.Builder().url(current).get().build()
            client.newCall(request).execute().use { resp ->
                if (resp.code in 300..399) {
                    val loc = resp.header("Location")?.trim().orEmpty()
                    current = current.resolve(loc) ?: error("Некорректный редирект")
                    return@use
                }
                if (!resp.isSuccessful) error("HTTP ${resp.code} при загрузке коннектора")
                val contentLen = resp.body?.contentLength() ?: -1L
                if (contentLen > maxBytes) error("Файл превышает допустимый размер (${maxBytes / 1024} КБ)")
                val bytes = readCappedBytes(resp.body?.byteStream(), maxBytes)
                return current to bytes
            }
        }
        error("Слишком много редиректов при загрузке ссылки")
    }

    fun isSafeId(id: String): Boolean = SAFE_ID_RE.matches(id)

    private fun parseAndValidateManifest(raw: String, sourceLabel: String): ConnectorManifest {
        val json = runCatching { JSONObject(raw) }.getOrNull()
            ?: error("Файл не является корректным JSON ($sourceLabel)")
        val candidateId = json.optString("id").trim().lowercase()
        if (!SAFE_ID_RE.matches(candidateId)) {
            error("В manifest.json должен быть корректный id (латиница/цифры/_, 2..32 символа)")
        }
        val parsed = ConnectorManifestParser.parse(raw, candidateId)
            ?: error("Некорректный формат manifest.json (проверьте api и обязательные поля)")
        if (parsed.baseUrl.isBlank() && parsed.tools.all { it.request?.baseUrl.isNullOrBlank() }) {
            error("В manifest.json не указан base_url")
        }
        if (parsed.hosts.isEmpty()) {
            error("В manifest.json не указаны разрешённые hosts")
        }
        if (parsed.tools.isEmpty()) {
            error("В manifest.json не описано ни одного инструмента")
        }
        return parsed
    }

    private fun stripSingleTopFolder(files: Map<String, ByteArray>): Map<String, ByteArray> {
        if ("manifest.json" in files) return files
        val roots = files.keys.mapNotNull { path ->
            val slash = path.indexOf('/')
            if (slash > 0) path.substring(0, slash) else null
        }.toSet()
        if (roots.size != 1 || files.keys.any { '/' !in it }) return files
        val prefix = roots.first() + "/"
        return files.mapKeys { (path, _) -> path.removePrefix(prefix) }
    }

    private fun normalizeEntryPath(raw: String): String? {
        val slash = raw.replace('\\', '/').trimStart('/')
        if (slash.isBlank() || slash.contains('\u0000')) return null
        val parts = slash.split('/')
        if (parts.any { it.isEmpty() || it == "." || it == ".." }) return null
        return parts.joinToString("/")
    }

    private fun safeIconFileName(raw: String): String {
        val base = raw.replace('\\', '/').substringAfterLast('/').trim()
        return if (base.endsWith(".svg", ignoreCase = true) && !base.contains("..")) base else "icon.svg"
    }

    private fun validatePublicHost(host: String) {
        val lower = host.trim().lowercase()
        if (lower == "localhost" || lower.endsWith(".local")) {
            error("Локальные адреса не разрешены")
        }
        val addr = runCatching { InetAddress.getByName(host) }.getOrNull() ?: return
        if (addr.isLoopbackAddress || addr.isAnyLocalAddress || addr.isSiteLocalAddress || addr.isLinkLocalAddress) {
            error("Локальные и приватные адреса не разрешены")
        }
    }

    private fun readCappedBytes(stream: java.io.InputStream?, maxBytes: Int): ByteArray {
        if (stream == null) return ByteArray(0)
        stream.use { input ->
            val out = ByteArrayOutputStream()
            val buf = ByteArray(8192)
            var total = 0
            while (true) {
                val n = input.read(buf)
                if (n <= 0) break
                total += n
                if (total > maxBytes) error("Ответ превышает допустимый размер (${maxBytes / 1024} КБ)")
                out.write(buf, 0, n)
            }
            return out.toByteArray()
        }
    }

    private fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .followRedirects(false)
        .followSslRedirects(false)
        .build()
}
