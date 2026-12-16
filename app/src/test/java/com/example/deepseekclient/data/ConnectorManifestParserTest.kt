package com.example.deepseekclient.data

import com.example.deepseekclient.data.connectors.ConnectorManifestParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ConnectorManifestParserTest {

    private val sample = """
        {
          "api": 1,
          "id": "gmail",
          "name": "Gmail",
          "version": "1.2.0",
          "description": "Почта",
          "category": "Почта",
          "recommended": true,
          "auth": {"type": "oauth2_pkce"},
          "hosts": ["www.googleapis.com"],
          "tools": [
            {"name": "search", "title": "Поиск", "description": "Ищет", "risk": "read"},
            {"name": "send", "risk": "write", "title": "Отправка"}
          ]
        }
    """.trimIndent()

    @Test
    fun parsesManifest() {
        val manifest = ConnectorManifestParser.parse(sample, "gmail")!!
        assertEquals("gmail", manifest.id)
        assertEquals("1.2.0", manifest.version)
        assertEquals("oauth2_pkce", manifest.authType)
        assertEquals(listOf("www.googleapis.com"), manifest.hosts)
        assertTrue(manifest.recommended)
        assertEquals(2, manifest.tools.size)
        assertEquals("search", manifest.tools[0].name)
        assertTrue(manifest.tools[1].isWrite)
        assertEquals("gmail", manifest.directory)
    }

    @Test
    fun rejectsMissingId() {
        assertNull(ConnectorManifestParser.parse("""{"name":"Без id"}""", "broken"))
    }

    @Test
    fun rejectsNewerApi() {
        assertNull(ConnectorManifestParser.parse("""{"api": 99, "id": "future"}""", "future"))
    }

    @Test
    fun readmeListsTools() {
        val manifest = ConnectorManifestParser.parse(sample, "gmail")!!
        val readme = ConnectorManifestParser.readme(manifest)
        assertTrue(readme.contains("gmail.search"))
        assertTrue(readme.contains("/app_files/connectors/gmail/"))
    }
}
