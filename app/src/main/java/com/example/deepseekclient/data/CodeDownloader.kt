package com.example.deepseekclient.data

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class SavedCodeFile(
    val name: String,
    val location: String
)

/** Saves a code snippet to the device Downloads folder. */
object CodeDownloader {

    suspend fun save(
        context: Context,
        code: String,
        lang: String,
        fallbackName: String = ""
    ): Result<SavedCodeFile> = withContext(Dispatchers.IO) {
        runCatching {
            val extension = extensionFor(lang, fallbackName)
            val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val base = fallbackName.trim()
                .substringAfterLast('/')
                .substringAfterLast('\\')
                .substringBeforeLast('.')
                .ifBlank { "snippet" }
                .replace(Regex("[\\\\/:*?\"<>|\\u0000-\\u001F]"), "_")
                .take(60)
            val name = "${base}_$timestamp.$extension"
            val mime = mimeFor(extension)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                saveToMediaStore(context, code, name, mime)
            } else {
                saveToLegacyDownloads(context, code, name)
            }
        }
    }

    private fun extensionFor(lang: String, fallbackName: String): String {
        val normalized = lang.trim().lowercase()
            .substringBefore(' ')
            .substringBefore('{')
            .removePrefix("language-")
            .trim()
        return when (normalized) {
            "kotlin", "kt", "kts" -> "kt"
            "java" -> "java"
            "python", "py", "pyw" -> "py"
            "javascript", "js" -> "js"
            "jsx" -> "jsx"
            "typescript", "ts" -> "ts"
            "tsx" -> "tsx"
            "html", "htm", "xhtml" -> "html"
            "svg" -> "svg"
            "xml" -> "xml"
            "css" -> "css"
            "scss" -> "scss"
            "less" -> "less"
            "json", "jsonc", "json5" -> "json"
            "bash", "sh", "zsh", "shell", "console" -> "sh"
            "powershell", "ps1" -> "ps1"
            "sql", "mysql", "postgres", "postgresql", "sqlite" -> "sql"
            "yaml", "yml" -> "yaml"
            "markdown", "md" -> "md"
            "c" -> "c"
            "h" -> "h"
            "cpp", "c++", "cc" -> "cpp"
            "hpp" -> "hpp"
            "csharp", "cs" -> "cs"
            "go", "golang" -> "go"
            "rust", "rs" -> "rs"
            "swift" -> "swift"
            "dart" -> "dart"
            "php" -> "php"
            "scala" -> "scala"
            "lua" -> "lua"
            "r" -> "r"
            else -> {
                val fromName = fallbackName.substringAfterLast('.', "").lowercase()
                    .takeIf { it.matches(Regex("[a-z0-9]{1,8}")) }
                fromName ?: "txt"
            }
        }
    }

    private fun mimeFor(extension: String): String = when (extension) {
        "html", "htm", "xhtml" -> "text/html"
        "svg" -> "image/svg+xml"
        "xml" -> "text/xml"
        "css", "scss", "less" -> "text/css"
        "json" -> "application/json"
        "js", "jsx" -> "text/javascript"
        "md" -> "text/markdown"
        "csv" -> "text/csv"
        else -> "text/plain"
    }

    @androidx.annotation.RequiresApi(Build.VERSION_CODES.Q)
    private fun saveToMediaStore(
        context: Context,
        code: String,
        name: String,
        mime: String
    ): SavedCodeFile {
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
            output.bufferedWriter(Charsets.UTF_8).use { writer -> writer.write(code) }
            val done = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
            resolver.update(uri, done, null, null)
            return SavedCodeFile(name, "${Environment.DIRECTORY_DOWNLOADS}/$name")
        } catch (e: Exception) {
            runCatching { resolver.delete(uri, null, null) }
            throw e
        }
    }

    private fun saveToLegacyDownloads(
        context: Context,
        code: String,
        name: String
    ): SavedCodeFile {
        val publicDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        val target = runCatching {
            if (!publicDir.exists()) publicDir.mkdirs()
            uniqueTarget(publicDir, name).also { file -> file.writeText(code, Charsets.UTF_8) }
        }.getOrElse {
            val fallbackDir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
                ?: File(context.filesDir, "downloads")
            fallbackDir.mkdirs()
            uniqueTarget(fallbackDir, name).also { file -> file.writeText(code, Charsets.UTF_8) }
        }
        return SavedCodeFile(target.name, target.absolutePath)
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
}
