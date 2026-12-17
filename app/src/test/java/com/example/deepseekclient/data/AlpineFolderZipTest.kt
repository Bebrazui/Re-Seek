package com.example.deepseekclient.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.zip.ZipFile

class AlpineFolderZipTest {
    @get:Rule
    val temp = TemporaryFolder()

    @Test
    fun zipsNestedDirectoryIncludingEmptySubfolders() {
        val root = temp.newFolder("my_site")
        File(root, "index.html").writeText("<h1>Hi</h1>")
        val assets = File(root, "assets").apply { mkdirs() }
        File(assets, "app.js").writeText("console.log(1)")
        File(root, "empty_dir").mkdirs()

        val outZip = File(temp.root, "my_site.zip")
        AlpineFileDownloader.zipDirectory(root, outZip)

        assertTrue(outZip.isFile && outZip.length() > 0L)
        ZipFile(outZip).use { zf ->
            val names = zf.entries().asSequence().map { it.name }.toSet()
            assertEquals(
                setOf("my_site/index.html", "my_site/assets/app.js", "my_site/empty_dir/"),
                names
            )
            val jsText = zf.getInputStream(zf.getEntry("my_site/assets/app.js"))
                .bufferedReader().use { it.readText() }
            assertEquals("console.log(1)", jsText)
        }
    }
}
