package com.example.deepseekclient.data

import java.util.Locale

enum class AttachmentTarget {
    CHAT,
    CONTAINER
}

/** Routes large files and archives straight into Alpine instead of uploading them to DeepSeek chat. */
object AttachmentRouting {
    const val CONTAINER_SIZE_THRESHOLD_BYTES: Long = 5L * 1024L * 1024L

    private val COMPOUND_ARCHIVE_SUFFIXES = listOf(".tar.gz", ".tar.bz2", ".tar.xz", ".tar.zst")

    private val CONTAINER_EXTENSIONS = setOf(
        "zip", "tar", "gz", "tgz", "bz2", "xz", "zst", "7z", "rar",
        "apk", "aab", "jar", "war", "aar",
        "db", "sqlite", "sqlite3", "bin", "iso", "img", "so", "dex",
        "whl", "deb", "rpm", "dmg", "exe"
    )

    private val ARCHIVE_EXTENSIONS = setOf(
        "zip", "tar", "gz", "tgz", "bz2", "xz", "zst", "7z", "rar", "apk", "aab", "jar", "war", "aar", "whl"
    )

    fun isArchiveName(fileName: String): Boolean {
        val lower = fileName.trim().lowercase(Locale.ROOT)
        if (COMPOUND_ARCHIVE_SUFFIXES.any { lower.endsWith(it) }) return true
        val ext = lower.substringAfterLast('.', missingDelimiterValue = "")
        return ext in ARCHIVE_EXTENSIONS
    }

    fun isContainerPreferredName(fileName: String): Boolean {
        val lower = fileName.trim().lowercase(Locale.ROOT)
        if (COMPOUND_ARCHIVE_SUFFIXES.any { lower.endsWith(it) }) return true
        val ext = lower.substringAfterLast('.', missingDelimiterValue = "")
        return ext in CONTAINER_EXTENSIONS
    }

    fun chooseTarget(
        fileName: String,
        mimeType: String,
        sizeBytes: Long
    ): AttachmentTarget {
        if (LocalMediaProcessor.isAudio(mimeType, fileName) || LocalMediaProcessor.isVideo(mimeType, fileName)) {
            return AttachmentTarget.CHAT
        }
        val isImage = mimeType.lowercase(Locale.ROOT).startsWith("image/")
        if (isContainerPreferredName(fileName)) return AttachmentTarget.CONTAINER
        if (!isImage && sizeBytes > CONTAINER_SIZE_THRESHOLD_BYTES) return AttachmentTarget.CONTAINER
        return AttachmentTarget.CHAT
    }

    fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return ""
        return when {
            bytes < 1024L -> "$bytes B"
            bytes < 1024L * 1024L -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
            else -> String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
        }
    }
}
