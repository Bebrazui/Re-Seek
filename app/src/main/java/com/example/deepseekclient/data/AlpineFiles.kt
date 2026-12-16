package com.example.deepseekclient.data

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.annotation.RequiresApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Разрешение путей Alpine (/app_files, /sdcard, /root) в реальные файлы Android.
 * Повторяет правила AlpineShellRuntime, но без запуска proot — нужно UI для карточек файлов.
 */
object AlpineFileResolver {
    data class FileInfo(
        val name: String,
        val sizeBytes: Long,
        val mime: String,
        val isImage: Boolean
    )

    fun resolve(context: Context, rawPath: String): File? {
        val cleaned = rawPath.trim()
            .removePrefix("alpine://")
            .let { if (it.startsWith("file://")) Uri.decode(it.removePrefix("file://")) else it }
            .trim()
        if (cleaned.isEmpty()) return null

        val appFiles = context.filesDir.canonicalFile
        val rootfs = File(appFiles, "alpine_rootfs").canonicalFile
        val sdcard = Environment.getExternalStorageDirectory().canonicalFile

        return runCatching {
            val target = when {
                cleaned == "/app_files" || cleaned.startsWith("/app_files/") ->
                    safeChild(appFiles, cleaned.removePrefix("/app_files"))
                cleaned == "/sdcard" || cleaned.startsWith("/sdcard/") ->
                    safeChild(sdcard, cleaned.removePrefix("/sdcard"))
                cleaned.startsWith("/storage/emulated/0") ->
                    safeChild(sdcard, cleaned.removePrefix("/storage/emulated/0"))
                cleaned.startsWith("/") ->
                    safeChild(rootfs, cleaned)
                else ->
                    safeChild(File(rootfs, "root"), "/$cleaned")
            }
            target?.takeIf { it.exists() }
        }.getOrNull()
    }

    fun info(context: Context, rawPath: String): FileInfo? {
        val file = resolve(context, rawPath) ?: return null
        if (!file.isFile) return null
        val name = file.name
        val mime = guessMime(name)
        return FileInfo(
            name = name,
            sizeBytes = file.length(),
            mime = mime,
            isImage = mime.startsWith("image/")
        )
    }

    fun guessMime(name: String): String = when (name.substringAfterLast('.', "").lowercase()) {
        "png" -> "image/png"
        "jpg", "jpeg" -> "image/jpeg"
        "webp" -> "image/webp"
        "gif" -> "image/gif"
        "bmp" -> "image/bmp"
        "svg" -> "image/svg+xml"
        "pdf" -> "application/pdf"
        "txt", "log" -> "text/plain"
        "md", "markdown" -> "text/markdown"
        "json" -> "application/json"
        "csv" -> "text/csv"
        "html", "htm" -> "text/html"
        "css" -> "text/css"
        "js", "mjs" -> "text/javascript"
        "ts", "tsx", "jsx", "kt", "kts", "java", "py", "sh", "c", "cpp", "rs", "go" -> "text/plain"
        "xml" -> "application/xml"
        "zip" -> "application/zip"
        "gz", "tgz" -> "application/gzip"
        "tar" -> "application/x-tar"
        "apk" -> "application/vnd.android.package-archive"
        "mp3" -> "audio/mpeg"
        "wav" -> "audio/wav"
        "mp4" -> "video/mp4"
        "webm" -> "video/webm"
        else -> "application/octet-stream"
    }

    fun formatSize(bytes: Long): String {
        if (bytes < 0) return "?"
        if (bytes < 1024) return "$bytes Б"
        val units = listOf("КБ", "МБ", "ГБ", "ТБ")
        var value = bytes / 1024.0
        var index = 0
        while (value >= 1024 && index < units.lastIndex) {
            value /= 1024
            index++
        }
        return if (value >= 10) {
            "${value.toLong()} ${units[index]}"
        } else {
            String.format(java.util.Locale.US, "%.1f %s", value, units[index])
        }
    }

    private fun safeChild(base: File, rel: String): File? {
        val cleanRel = rel.trimStart('/')
        val target = if (cleanRel.isEmpty()) base else File(base, cleanRel).canonicalFile
        return if (target == base || target.path.startsWith(base.path + File.separator)) target else null
    }
}

data class SavedAlpineFile(
    val name: String,
    val location: String,
    val uri: Uri? = null
)

/** Сохранение файла в Downloads — по кнопке «Скачать» на карточке. */
object AlpineFileDownloader {
    suspend fun save(
        context: Context,
        rawPath: String,
        displayName: String
    ): Result<SavedAlpineFile> = withContext(Dispatchers.IO) {
        runCatching {
            val source = AlpineFileResolver.resolve(context, rawPath)
                ?: error("Файл не найден в Alpine: $rawPath")
            if (!source.isFile) error("Это не файл: $rawPath")

            val name = safeName(displayName, source.name)
            val mime = AlpineFileResolver.guessMime(name)

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                saveToMediaStore(context, source, name, mime)
            } else {
                saveToLegacyDownloads(context, source, name)
            }
        }
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun saveToMediaStore(
        context: Context,
        source: File,
        name: String,
        mime: String
    ): SavedAlpineFile {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
            put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: error("Не удалось создать файл в Downloads")
        try {
            val output = resolver.openOutputStream(uri) ?: error("Не удалось открыть поток записи")
            output.use { out ->
                source.inputStream().use { input -> input.copyTo(out, 64 * 1024) }
            }
            val done = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
            resolver.update(uri, done, null, null)
            return SavedAlpineFile(name, "${Environment.DIRECTORY_DOWNLOADS}/$name", uri)
        } catch (e: Exception) {
            runCatching { resolver.delete(uri, null, null) }
            throw e
        }
    }

    private fun saveToLegacyDownloads(
        context: Context,
        source: File,
        name: String
    ): SavedAlpineFile {
        val publicDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        val target = runCatching {
            if (!publicDir.exists()) publicDir.mkdirs()
            uniqueTarget(publicDir, name).also { file ->
                source.inputStream().use { input ->
                    file.outputStream().use { output -> input.copyTo(output, 64 * 1024) }
                }
            }
        }.getOrElse {
            val fallbackDir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
                ?: File(context.filesDir, "downloads")
            fallbackDir.mkdirs()
            uniqueTarget(fallbackDir, name).also { file ->
                source.inputStream().use { input ->
                    file.outputStream().use { output -> input.copyTo(output, 64 * 1024) }
                }
            }
        }
        return SavedAlpineFile(target.name, target.absolutePath)
    }

    private fun uniqueTarget(dir: File, name: String): File {
        var candidate = File(dir, name)
        if (!candidate.exists()) return candidate
        val base = name.substringBeforeLast('.', name)
        val ext = name.substringAfterLast('.', "")
        var index = 1
        while (candidate.exists()) {
            val next = if (ext.isBlank()) "$base ($index)" else "$base ($index).$ext"
            candidate = File(dir, next)
            index++
        }
        return candidate
    }

    private fun safeName(raw: String, fallback: String): String {
        val base = raw.substringAfterLast('/').substringAfterLast('\\').trim()
        val cleaned = base
            .replace(Regex("[\\\\/:*?\"<>|\\u0000-\\u001F]"), "_")
            .trim()
            .take(120)
        return cleaned.ifBlank { fallback }
    }
}
