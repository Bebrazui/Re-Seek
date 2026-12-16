package com.example.deepseekclient.data.connectors

import okhttp3.HttpUrl.Companion.toHttpUrl
import org.json.JSONObject

/**
 * Тестовая обёртка над internal-деталями коннекторов:
 * превращает строки в HttpUrl и скрывает лишние типы.
 */
object ConnectorHttpSupportTestAccess {

    fun applyDefaults(tool: ConnectorTool, args: JSONObject): JSONObject =
        ConnectorTemplate.applyDefaults(tool, args)

    fun validate(tool: ConnectorTool, args: JSONObject): String? =
        ConnectorTemplate.validate(tool, args)

    fun body(tool: ConnectorTool, args: JSONObject): String? =
        ConnectorUrlBuilder.body(tool, args)

    fun buildUrl(
        manifest: ConnectorManifest,
        tool: ConnectorTool,
        args: JSONObject,
        token: String?
    ) = ConnectorUrlBuilder.build(manifest, tool, args, token)

    fun headers(
        manifest: ConnectorManifest,
        tool: ConnectorTool,
        args: JSONObject,
        token: String?
    ): Map<String, String> = ConnectorUrlBuilder.headers(manifest, tool, args, token)

    fun isAllowed(url: String, hosts: List<String>): Boolean =
        ConnectorHostPolicy.isAllowed(url.toHttpUrl(), hosts)

    fun shape(raw: String, spec: ConnectorResponse): ShapedResponse =
        ConnectorResponseShaper.shape(raw, spec)
}
