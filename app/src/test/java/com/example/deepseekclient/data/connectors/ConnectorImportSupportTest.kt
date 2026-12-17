package com.example.deepseekclient.data.connectors

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ConnectorImportSupportTest {
    private val validManifest = """
        {
          "api": 1,
          "id": "custom_weather",
          "name": "Custom Weather",
          "version": "1.2.0",
          "description": "Погода из ZIP",
          "base_url": "https://api.example.com",
          "hosts": ["api.example.com"],
          "tools": [
            {
              "name": "forecast",
              "title": "Прогноз",
              "risk": "read",
              "request": { "method": "GET", "path": "/forecast" }
            }
          ]
        }
    """.trimIndent()

    @Test
    fun parsesNestedGitHubStyleZipWithIconSvg() {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            zos.putNextEntry(ZipEntry("custom-weather-main/manifest.json"))
            zos.write(validManifest.toByteArray(Charsets.UTF_8))
            zos.closeEntry()

            zos.putNextEntry(ZipEntry("custom-weather-main/icon.svg"))
            zos.write("""<svg viewBox="0 0 16 16"><path d="M2 8h12"/></svg>""".toByteArray(Charsets.UTF_8))
            zos.closeEntry()
        }

        val pack = ConnectorImportSupport.parseZipBytes(baos.toByteArray(), "test.zip")
        assertEquals("custom_weather", pack.manifest.id)
        assertEquals("Custom Weather", pack.manifest.name)
        assertEquals(1, pack.manifest.tools.size)
        assertNotNull(pack.iconSvg)
        assertTrue(pack.iconSvg!!.contains("<svg"))
    }

    @Test
    fun rejectsTraversalEntriesAndMissingHosts() {
        val badPathZip = ByteArrayOutputStream().also { baos ->
            ZipOutputStream(baos).use { zos ->
                zos.putNextEntry(ZipEntry("../evil.json"))
                zos.write(validManifest.toByteArray(Charsets.UTF_8))
                zos.closeEntry()
            }
        }.toByteArray()

        var failedTraversal = false
        try {
            ConnectorImportSupport.parseZipBytes(badPathZip, "bad.zip")
        } catch (_: IllegalStateException) {
            failedTraversal = true
        }
        assertTrue(failedTraversal)

        val noHostsManifest = """
            {
              "api": 1,
              "id": "no_hosts",
              "name": "Bad",
              "base_url": "https://api.example.com",
              "hosts": [],
              "tools": [{ "name": "ping", "request": { "method": "GET", "path": "/ping" } }]
            }
        """.trimIndent()
        var failedNoHosts = false
        try {
            ConnectorImportSupport.parseManifestJson(noHostsManifest, null, "bad.json")
        } catch (_: IllegalStateException) {
            failedNoHosts = true
        }
        assertTrue(failedNoHosts)
    }
}
