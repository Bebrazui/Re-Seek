package com.example.deepseekclient.data

import com.example.deepseekclient.data.connectors.ConnectorHttpSupportTestAccess
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ConnectorHttpSupportTest {

    private fun manifest(json: String) =
        com.example.deepseekclient.data.connectors.ConnectorManifestParser.parse(json, "test")!!

    private val sampleManifest = manifest(
        """
        {
          "api": 1,
          "id": "demo",
          "name": "Demo",
          "version": "1.0.0",
          "base_url": "https://api.example.com",
          "auth": {"type": "bearer_paste", "header": "Authorization", "prefix": "Bearer "},
          "hosts": ["api.example.com", "*.example.org"],
          "tools": [
            {
              "name": "get_item",
              "title": "Get",
              "risk": "read",
              "params": {
                "id": {"type": "string", "required": true},
                "limit": {"type": "integer", "required": false, "default": "5"}
              },
              "request": {
                "method": "GET",
                "path": "/items/{id}",
                "query": {"limit": "{limit}", "q": "{query}"}
              },
              "response": {
                "list_path": "items",
                "fields": {"name": "name", "body": "base64:content"},
                "max_items": 2,
                "max_chars": 500
              }
            },
            {
              "name": "make",
              "title": "Make",
              "risk": "write",
              "params": {"title": {"type": "string", "required": true}},
              "request": {
                "method": "POST",
                "path": "/make",
                "body": "{\"title\":\"{title}\"}"
              }
            }
          ]
        }
        """.trimIndent()
    )

    private val getTool = sampleManifest.tools.first { it.name == "get_item" }
    private val writeTool = sampleManifest.tools.first { it.name == "make" }

    @Test
    fun appliesDefaultsAndValidatesRequired() {
        val args = JSONObject()
        assertTrue(ConnectorHttpSupportTestAccess.validate(getTool, args) != null)
        val filled = ConnectorHttpSupportTestAccess.applyDefaults(getTool, JSONObject("{\"id\":\"42\"}"))
        assertEquals("5", filled.optString("limit"))
        assertEquals(null, ConnectorHttpSupportTestAccess.validate(getTool, filled))
    }

    @Test
    fun escalatesJsonBody() {
        val body = ConnectorHttpSupportTestAccess.body(
            writeTool,
            JSONObject("{\"title\":\"a \\\"quote\\\" and\\nnewline\"}")
        )!!
        assertTrue(body.contains("\\\"quote\\\""))
        assertTrue(body.contains("\\n"))
    }

    @Test
    fun buildsUrlWithSegmentsAndQuery() {
        val url = ConnectorHttpSupportTestAccess.buildUrl(
            sampleManifest,
            getTool,
            JSONObject("{\"id\":\"a/b\",\"limit\":\"3\"}"),
            null
        )
        assertEquals("https", url.scheme)
        assertEquals("api.example.com", url.host)
        assertEquals("/items/a/b", url.encodedPath)
        assertEquals("3", url.queryParameter("limit"))
    }

    @Test
    fun addsBearerHeaderOnlyWhenTokenPresent() {
        val withToken = ConnectorHttpSupportTestAccess.headers(
            sampleManifest,
            getTool,
            JSONObject("{\"id\":\"1\"}"),
            "secret"
        )
        assertEquals("Bearer secret", withToken["Authorization"])
        val without = ConnectorHttpSupportTestAccess.headers(
            sampleManifest,
            getTool,
            JSONObject("{\"id\":\"1\"}"),
            null
        )
        assertFalse(without.containsKey("Authorization"))
    }

    @Test
    fun hostPolicyBlocksUnexpectedHosts() {
        assertTrue(
            ConnectorHttpSupportTestAccess.isAllowed("https://api.example.com/x", sampleManifest.hosts)
        )
        assertTrue(
            ConnectorHttpSupportTestAccess.isAllowed("https://cdn.example.org/x", sampleManifest.hosts)
        )
        assertFalse(
            ConnectorHttpSupportTestAccess.isAllowed("https://evil.example.com/x", sampleManifest.hosts)
        )
        assertFalse(
            ConnectorHttpSupportTestAccess.isAllowed("http://api.example.com/x", sampleManifest.hosts)
        )
        assertFalse(
            ConnectorHttpSupportTestAccess.isAllowed("https://api.example.com:8443/x", sampleManifest.hosts)
        )
    }

    @Test
    fun shapesListWithFieldsAndLimit() {
        val raw = """
            {"items":[
              {"name":"one","content":"aGVsbG8="},
              {"name":"two","content":"d29ybGQ="},
              {"name":"three","content":"c2tpcA=="}
            ]}
        """.trimIndent()
        val shaped = ConnectorHttpSupportTestAccess.shape(raw, getTool.response)
        assertEquals(3, shaped.itemCount)
        assertTrue(shaped.text.contains("name=one"))
        assertTrue(shaped.text.contains("body=hello"))
        assertTrue(shaped.text.contains("ещё 1"))
        assertFalse(shaped.text.contains("three"))
    }

    @Test
    fun capsLongResponse() {
        val raw = "x".repeat(2000)
        val shaped = ConnectorHttpSupportTestAccess.shape(raw, getTool.response)
        assertTrue(shaped.truncated)
        assertTrue(shaped.text.length < 2000)
    }

    @Test
    fun supportsPerToolBaseUrlAndBlocksDisallowedOverrideHost() {
        val multiHost = manifest(
            """
            {
              "api": 1,
              "id": "open_meteo",
              "name": "Погода",
              "version": "1.2.0",
              "base_url": "https://api.open-meteo.com",
              "auth": {"type": "none"},
              "hosts": ["api.open-meteo.com", "geocoding-api.open-meteo.com"],
              "tools": [
                {
                  "name": "geocode",
                  "title": "Координаты",
                  "risk": "read",
                  "params": {"city": {"type": "string", "required": true}},
                  "request": {
                    "method": "GET",
                    "base_url": "https://geocoding-api.open-meteo.com",
                    "path": "/v1/search",
                    "query": {"name": "{city}", "format": "json"}
                  }
                }
              ]
            }
            """.trimIndent()
        )
        val geocode = multiHost.tools.single()
        val url = ConnectorHttpSupportTestAccess.buildUrl(
            multiHost,
            geocode,
            JSONObject("{\"city\":\"Нижневартовск\"}"),
            null
        )
        assertEquals("geocoding-api.open-meteo.com", url.host)
        assertEquals("/v1/search", url.encodedPath)
        assertEquals("Нижневартовск", url.queryParameter("name"))
        assertTrue(ConnectorHttpSupportTestAccess.isAllowed(url.toString(), multiHost.hosts))
        assertFalse(ConnectorHttpSupportTestAccess.isAllowed("https://evil.example.com/v1/search", multiHost.hosts))
    }
}
