package com.example.deepseekclient.data.connectors

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class GithubConnectorTest {
    private val fileText = (1..10).joinToString("\n") { "line $it" } + "\n"

    @Test
    fun slicesRequestedRangeWithLineNumbers() {
        val out = ConnectorLineSlicer.slice(fileText, JSONObject("""{"start_line":3,"end_line":5}"""), 12000)
        assertEquals("Строки 3-5 из 10\n3| line 3\n4| line 4\n5| line 5\n…дальше есть строки, продолжай с start_line=6", out.text)
        assertEquals(3, out.itemCount)
    }

    @Test
    fun defaultWindowAndPastEndAreHandled() {
        val whole = ConnectorLineSlicer.slice(fileText, JSONObject("""{"start_line":"1"}"""), 12000)
        assertTrue(whole.text.startsWith("Строки 1-10 из 10\n 1| line 1"))
        assertFalse(whole.text.contains("продолжай"))
        val past = ConnectorLineSlicer.slice(fileText, JSONObject("""{"start_line":99}"""), 12000)
        assertTrue(past.text.contains("за пределами"))
    }

    @Test
    fun keepsJsonFilesAsPlainLinesAndFlagsTruncatedRead() {
        val json = "{\n  \"a\": 1\n}\n"
        val out = ConnectorLineSlicer.slice(json, JSONObject(), 12000)
        assertEquals("Строки 1-3 из 3\n1| {\n2|   \"a\": 1\n3| }", out.text)
        val cut = ConnectorLineSlicer.slice(json + "\n" + ConnectorLineSlicer.RAW_TRUNCATED_MARK, JSONObject(), 12000)
        assertTrue(cut.text.contains("файл обрезан"))
    }

    @Test
    fun stopsAtCharBudgetAndTellsWhereToContinue() {
        val big = (1..300).joinToString("\n") { "x".repeat(100) }
        val out = ConnectorLineSlicer.slice(big, JSONObject("""{"start_line":1,"end_line":300}"""), 1000)
        assertTrue(out.text.length < 1400)
        assertTrue(out.text.contains("продолжай с start_line="))
        assertTrue(out.truncated)
    }

    @Test
    fun bundledManifestExposesTreeAndRawLineTools() {
        val raw = File("src/main/assets/connectors/github/manifest.json").readText()
        val manifest = ConnectorManifestParser.parse(raw, "github")
        assertNotNull(manifest)
        manifest!!
        assertTrue("raw.githubusercontent.com" in manifest.hosts)
        val names = manifest.tools.map { it.name }
        listOf("repo_tree", "list_dir", "read_lines", "repo_info").forEach { assertTrue(it, it in names) }
        assertTrue(manifest.tools.single { it.name == "read_lines" }.response.lineMode)

        val readLines = manifest.tools.single { it.name == "read_lines" }
        val args = ConnectorHttpSupportTestAccess.applyDefaults(
            readLines,
            JSONObject("""{"owner":"o","repo":"r","path":"src/a/B.kt"}""")
        )
        assertEquals(null, ConnectorHttpSupportTestAccess.validate(readLines, args))
        val url = ConnectorHttpSupportTestAccess.buildUrl(manifest, readLines, args, "tok")
        assertEquals("https://raw.githubusercontent.com/o/r/HEAD/src/a/B.kt", url.toString())
        assertTrue(ConnectorHttpSupportTestAccess.isAllowed(url.toString(), manifest.hosts))

        val tree = manifest.tools.single { it.name == "repo_tree" }
        val treeUrl = ConnectorHttpSupportTestAccess.buildUrl(
            manifest, tree, ConnectorHttpSupportTestAccess.applyDefaults(tree, JSONObject("""{"owner":"o","repo":"r"}""")), null
        )
        assertEquals("https://api.github.com/repos/o/r/git/trees/HEAD?recursive=1", treeUrl.toString())

        val dir = manifest.tools.single { it.name == "list_dir" }
        val rootUrl = ConnectorHttpSupportTestAccess.buildUrl(
            manifest, dir, ConnectorHttpSupportTestAccess.applyDefaults(dir, JSONObject("""{"owner":"o","repo":"r"}""")), null
        )
        assertEquals("https://api.github.com/repos/o/r/contents?ref=HEAD", rootUrl.toString())
    }
}
