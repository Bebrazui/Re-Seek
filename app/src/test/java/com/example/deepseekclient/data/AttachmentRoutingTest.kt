package com.example.deepseekclient.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AttachmentRoutingTest {
    @Test
    fun routesArchivesAndLargeFilesToContainer() {
        assertEquals(
            AttachmentTarget.CONTAINER,
            AttachmentRouting.chooseTarget("project.zip", "application/zip", 120_000L)
        )
        assertEquals(
            AttachmentTarget.CONTAINER,
            AttachmentRouting.chooseTarget("backup.tar.gz", "application/gzip", 10_000L)
        )
        assertEquals(
            AttachmentTarget.CONTAINER,
            AttachmentRouting.chooseTarget("app.apk", "application/vnd.android.package-archive", 500_000L)
        )
        assertEquals(
            AttachmentTarget.CONTAINER,
            AttachmentRouting.chooseTarget("dump.sql", "text/plain", 6L * 1024L * 1024L)
        )
    }

    @Test
    fun routesSmallDocsAndImagesToChat() {
        assertEquals(
            AttachmentTarget.CHAT,
            AttachmentRouting.chooseTarget("notes.md", "text/markdown", 12_000L)
        )
        assertEquals(
            AttachmentTarget.CHAT,
            AttachmentRouting.chooseTarget("report.pdf", "application/pdf", 2L * 1024L * 1024L)
        )
        assertEquals(
            AttachmentTarget.CHAT,
            AttachmentRouting.chooseTarget("photo.png", "image/png", 8L * 1024L * 1024L)
        )
    }

    @Test
    fun detectsArchivesAndFormatsSizes() {
        assertTrue(AttachmentRouting.isArchiveName("src.tar.xz"))
        assertTrue(AttachmentRouting.isArchiveName("MOD.ZIP"))
        assertFalse(AttachmentRouting.isArchiveName("main.kt"))
        assertFalse(AttachmentRouting.isArchiveName("data.sqlite"))
        assertTrue(AttachmentRouting.isContainerPreferredName("data.sqlite"))
        assertEquals("", AttachmentRouting.formatBytes(0))
        assertEquals("512 B", AttachmentRouting.formatBytes(512))
        assertEquals("2.0 KB", AttachmentRouting.formatBytes(2048))
        assertEquals("6.0 MB", AttachmentRouting.formatBytes(6L * 1024L * 1024L))
    }
}
