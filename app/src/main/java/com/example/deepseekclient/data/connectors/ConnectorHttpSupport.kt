package com.example.deepseekclient.data.connectors

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.util.Base64

/**
 * Подстановка аргументов в шаблоны манифеста.
 * Значения в query и path кодируются средствами OkHttp, в JSON-теле — экранируются.
 */
object ConnectorTemplate {
    private val PLACEHOLDER = Regex("\\{([A-Za-z0-9_.-]+)}")

    fun applyDefaults(tool: ConnectorTool, args: JSONObject): JSONObject {
        val copy = runCatching { JSONObject(args.toString()) }.getOrElse { JSONObject() }
        tool.params.forEach { param ->
            if (!copy.has(param.name) || copy.isNull(param.name)) {
                param.default?.let { copy.put(param.name, it) }
            }
        }
        return copy
    }

    fun validate(tool: ConnectorTool, args: JSONObject): String? {
        val missing = tool.params.filter { param ->
            param.required && (
                !args.has(param.name) ||
                    args.isNull(param.name) ||
                    args.optString(param.name).isBlank()
                )
        }
        return if (missing.isEmpty()) {
            null
        } else {
            "Не хватает обязательных параметров: " + missing.joinToString { it.name }
        }
    }

    fun render(template: String, args: JSONObject, extra: Map<String, String> = emptyMap()): String =
        PLACEHOLDER.replace(template) { match ->
            val key = match.groupValues[1]
            extra[key] ?: rawValue(key, args)
        }

    fun renderJson(template: String, args: JSONObject, extra: Map<String, String> = emptyMap()): String =
        PLACEHOLDER.replace(template) { match ->
            val key = match.groupValues[1]
            jsonEscape(extra[key] ?: rawValue(key, args))
        }

    fun jsonEscape(value: String): String = buildString(value.length + 8) {
        value.forEach { ch ->
            when (ch) {
                '\\' -> append("\\\\")
                '"' -> append("\\\"")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> if (ch < ' ') {
                    append("\\u")
                    append(ch.code.toString(16).padStart(4, '0'))
                } else {
                    append(ch)
                }
            }
        }
    }

    fun valueToString(value: Any?): String = when (value) {
        null, JSONObject.NULL -> ""
        is String -> value
        is JSONArray, is JSONObject -> value.toString()
        else -> value.toString()
    }

    private fun rawValue(key: String, args: JSONObject): String = when {
        key == "args_json" -> args.toString()
        args.has(key) && !args.isNull(key) -> valueToString(args.get(key))
        else -> ""
    }
}

/**
 * Собирает URL из base_url, auth-префикса и request.path.
 * Плейсхолдер, занимающий целый сегмент, может содержать `/` —
 * так работают пути файлов (`src/main.kt`).
 */
object ConnectorUrlBuilder {
    private val WHOLE_PLACEHOLDER = Regex("^\\{([A-Za-z0-9_.-]+)}$")

    fun build(
        manifest: ConnectorManifest,
        tool: ConnectorTool,
        args: JSONObject,
        token: String?
    ): HttpUrl {
        val request = tool.request ?: error("У инструмента нет описания request")
        val base = manifest.baseUrl.toHttpUrlOrNull()
            ?: error("В манифесте не задан корректный base_url")
        val extra = tokenMap(token)
        val builder = base.newBuilder()
        appendPath(builder, manifest.auth.pathPrefix + request.path, args, extra)

        request.query.forEach { (name, template) ->
            builder.addQueryParameter(name, ConnectorTemplate.render(template, args, extra))
        }
        if (!token.isNullOrBlank() && manifest.auth.location.equals("query", true)) {
            builder.addQueryParameter(manifest.auth.queryParam, token)
        }
        return builder.build()
    }

    fun headers(
        manifest: ConnectorManifest,
        tool: ConnectorTool,
        args: JSONObject,
        token: String?
    ): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        val extra = tokenMap(token)
        tool.request?.headers?.forEach { (name, template) ->
            out[name] = ConnectorTemplate.render(template, args, extra)
        }
        if (!token.isNullOrBlank() && manifest.auth.location.equals("header", true)) {
            out[manifest.auth.header] = manifest.auth.prefix + token
        }
        return out
    }

    fun body(tool: ConnectorTool, args: JSONObject): String? {
        val request = tool.request ?: return null
        request.body?.let { return ConnectorTemplate.renderJson(it, args) }
        return if (request.bodyArgs) args.toString() else null
    }

    private fun appendPath(
        builder: HttpUrl.Builder,
        template: String,
        args: JSONObject,
        extra: Map<String, String>
    ) {
        val trimmed = template.trim().trim('/')
        if (trimmed.isEmpty()) return
        trimmed.split('/').forEach { segment ->
            if (segment.isEmpty()) return@forEach
            val whole = WHOLE_PLACEHOLDER.matchEntire(segment)
            if (whole != null) {
                val key = whole.groupValues[1]
                val raw = extra[key] ?: ConnectorTemplate.valueToString(args.opt(key))
                raw.split('/').filter { it.isNotEmpty() }.forEach { builder.addPathSegment(it) }
            } else {
                builder.addPathSegment(ConnectorTemplate.render(segment, args, extra))
            }
        }
    }

    private fun tokenMap(token: String?): Map<String, String> =
        if (token.isNullOrBlank()) emptyMap() else mapOf("token" to token)
}

/** Жёсткая проверка: только https, только разрешённые хосты, только стандартный порт. */
object ConnectorHostPolicy {
    fun isAllowed(url: HttpUrl, hosts: List<String>): Boolean {
        if (!url.scheme.equals("https", true)) return false
        if (url.port != 443) return false
        if (url.username.isNotEmpty() || url.password.isNotEmpty()) return false
        if (hosts.isEmpty()) return false

        val host = url.host.lowercase()
        return hosts.any { raw ->
            val allowed = raw.trim().lowercase()
            if (allowed.isEmpty()) {
                false
            } else if (allowed.startsWith("*.")) {
                val suffix = allowed.removePrefix("*")
                host == allowed.removePrefix("*.") || host.endsWith(suffix)
            } else {
                host == allowed
            }
        }
    }
}

data class ShapedResponse(
    val text: String,
    val truncated: Boolean,
    val itemCount: Int
)

/**
 * Превращает ответ API в компактный текст для модели.
 * Полный JSON остаётся в коннекторе; в контекст уходит только выборка.
 */
object ConnectorResponseShaper {
    fun shape(raw: String, spec: ConnectorResponse): ShapedResponse {
        val trimmed = raw.trim()
        val root: Any? = runCatching {
            if (trimmed.startsWith("[")) JSONArray(trimmed) else JSONObject(trimmed)
        }.getOrNull()

        if (root == null) {
            val capped = cap(trimmed, spec.maxChars)
            return ShapedResponse(capped.text, capped.truncated, 0)
        }

        val list = when {
            root is JSONArray && (spec.listPath == null || spec.listPath == "$") -> root
            root is JSONObject && spec.listPath != null -> valueAtPath(root, spec.listPath) as? JSONArray
            else -> null
        }

        val text = if (list != null) {
            shapeList(list, spec)
        } else {
            shapeObject(root, spec)
        }
        val capped = cap(text, spec.maxChars)
        return ShapedResponse(capped.text, capped.truncated, list?.length() ?: 0)
    }

    private fun shapeList(list: JSONArray, spec: ConnectorResponse): String {
        if (list.length() == 0) return "(пустой список)"
        val limit = minOf(list.length(), spec.maxItems)
        return buildString {
            appendLine("Элементов: ${list.length()}, показано: $limit")
            for (i in 0 until limit) {
                val item = list.opt(i)
                append(i + 1).append(". ")
                if (spec.fields.isEmpty()) {
                    append(valueString(item, decodeB64 = false, maxChars = 600))
                } else {
                    append(
                        spec.fields.entries.joinToString(" | ") { (name, path) ->
                            "$name=" + valueString(valueAtPath(item, path), path.startsWith("base64:"), 400)
                        }
                    )
                }
                append('\n')
            }
            if (list.length() > limit) {
                append("…ещё ${list.length() - limit} элемент(ов) не показано")
            }
        }.trimEnd()
    }

    private fun shapeObject(root: Any?, spec: ConnectorResponse): String {
        if (spec.fields.isEmpty()) {
            return when (root) {
                is JSONObject -> root.toString()
                is JSONArray -> root.toString()
                else -> root?.toString().orEmpty()
            }
        }
        return spec.fields.entries.joinToString("\n") { (name, path) ->
            "$name: " + valueString(valueAtPath(root, path), path.startsWith("base64:"), 2000)
        }
    }

    private fun valueAtPath(root: Any?, path: String): Any? {
        if (path == "$" || path.isBlank()) return root
        val clean = path.removePrefix("base64:")
        var current: Any? = root
        clean.split('.').forEach { part ->
            current = when (val node = current) {
                is JSONObject -> if (node.has(part)) node.opt(part) else null
                is JSONArray -> part.toIntOrNull()?.let { node.opt(it) }
                else -> null
            }
        }
        return current
    }

    private fun valueString(value: Any?, decodeB64: Boolean, maxChars: Int): String {
        if (value == null || value == JSONObject.NULL) return ""
        val raw = when (value) {
            is String -> if (decodeB64) decodeBase64Text(value) else value
            is JSONArray, is JSONObject -> value.toString()
            else -> value.toString()
        }
        val compact = raw.replace("\r\n", "\n").trim()
        return if (compact.length <= maxChars) {
            compact
        } else {
            compact.take(maxChars) + "…"
        }
    }

    private fun decodeBase64Text(value: String): String = runCatching {
        String(Base64.getMimeDecoder().decode(value), Charsets.UTF_8)
    }.getOrDefault(value)

    private fun cap(text: String, maxChars: Int): Capped {
        if (text.length <= maxChars) return Capped(text, false)
        return Capped(text.take(maxChars) + "\n...[ответ обрезан после $maxChars символов]", true)
    }

    private data class Capped(val text: String, val truncated: Boolean)
}
