package com.example.deepseekclient.data.connectors

import org.json.JSONArray
import org.json.JSONObject

/**
 * Описание параметра инструмента коннектора.
 * Модель видит его в README и в директиве.
 */
data class ConnectorParam(
    val name: String,
    val type: String,
    val required: Boolean,
    val description: String,
    val default: String?
)

/**
 * Авторизация коннектора. Секреты в манифесте не хранятся:
 * только способ подстановки токена в запрос.
 */
data class ConnectorAuth(
    val type: String,
    val header: String,
    val prefix: String,
    val location: String,
    val queryParam: String,
    val pathPrefix: String,
    val scopes: List<String>
) {
    val requiresToken: Boolean
        get() = type.isNotBlank() && !type.equals("none", true)
}

/**
 * Декларативное описание HTTP-запроса.
 * Плейсхолдеры вида `{name}` подставляются из аргументов инструмента.
 */
data class ConnectorRequest(
    val method: String,
    val path: String,
    val query: Map<String, String>,
    val headers: Map<String, String>,
    val body: String?,
    val bodyArgs: Boolean,
    val baseUrl: String? = null
)

/**
 * Как сжать ответ, чтобы не переполнять контекст модели.
 * `list_path` — путь до массива (`$` — сам корень).
 * `fields` — имя поля -> путь в JSON; префикс `base64:` декодирует значение.
 * `line_mode` — ответ это сырой текст файла: runtime отдаёт срез строк `start_line..end_line` с номерами.
 */
data class ConnectorResponse(
    val listPath: String?,
    val fields: Map<String, String>,
    val maxItems: Int,
    val maxChars: Int,
    val lineMode: Boolean = false
)

/**
 * Описание инструмента коннектора. Хранится в manifest.json пака.
 */
data class ConnectorTool(
    val name: String,
    val title: String,
    val description: String,
    val risk: String,
    val params: List<ConnectorParam>,
    val request: ConnectorRequest?,
    val response: ConnectorResponse
) {
    val isWrite: Boolean
        get() {
            if (risk.equals("write", true)) return true
            val method = request?.method?.trim()?.uppercase() ?: return false
            return method !in setOf("GET", "HEAD")
        }
    val executable: Boolean get() = request != null
}

/**
 * Коннектор — это пак в файловой системе приложения.
 * Всё, кроме аватарки (она генерируется из имени), описано в manifest.json.
 */
data class ConnectorManifest(
    val api: Int,
    val id: String,
    val name: String,
    val version: String,
    val description: String,
    val category: String,
    val recommended: Boolean,
    val baseUrl: String,
    val auth: ConnectorAuth,
    val hosts: List<String>,
    val tools: List<ConnectorTool>,
    val directory: String,
    val iconFile: String = "icon.svg",
    val iconSvg: String? = null
) {
    val authType: String get() = auth.type
    val executableTools: List<ConnectorTool> get() = tools.filter { it.executable }
}

object ConnectorManifestParser {
    const val SUPPORTED_API = 1

    fun parse(raw: String, directory: String): ConnectorManifest? = runCatching {
        val root = JSONObject(raw)
        val api = root.optInt("api", 1)
        if (api > SUPPORTED_API) return null

        val id = root.optString("id").trim().lowercase()
        if (id.isBlank()) return null

        val toolsArray = root.optJSONArray("tools") ?: JSONArray()
        val tools = buildList {
            for (i in 0 until toolsArray.length()) {
                val item = toolsArray.optJSONObject(i) ?: continue
                val name = item.optString("name").trim()
                if (name.isBlank()) continue
                add(
                    ConnectorTool(
                        name = name,
                        title = item.optString("title").ifBlank { name },
                        description = item.optString("description"),
                        risk = item.optString("risk", "read").ifBlank { "read" },
                        params = parseParams(item.optJSONObject("params")),
                        request = parseRequest(item.optJSONObject("request")),
                        response = parseResponse(item.optJSONObject("response"))
                    )
                )
            }
        }

        val hostsArray = root.optJSONArray("hosts") ?: JSONArray()
        val hosts = buildList {
            for (i in 0 until hostsArray.length()) {
                hostsArray.optString(i).takeIf { it.isNotBlank() }?.let(::add)
            }
        }

        val authObj = root.optJSONObject("auth")
        val scopesArray = authObj?.optJSONArray("scopes") ?: JSONArray()
        val scopes = buildList {
            for (i in 0 until scopesArray.length()) {
                scopesArray.optString(i).takeIf { it.isNotBlank() }?.let(::add)
            }
        }

        ConnectorManifest(
            api = api,
            id = id,
            name = root.optString("name").ifBlank { id },
            version = root.optString("version").ifBlank { "1.0.0" },
            description = root.optString("description"),
            category = root.optString("category").ifBlank { "Другое" },
            recommended = root.optBoolean("recommended", false),
            baseUrl = root.optString("base_url").trim(),
            auth = ConnectorAuth(
                type = authObj?.optString("type").orEmpty(),
                header = authObj?.optString("header").orEmpty().ifBlank { "Authorization" },
                prefix = if (authObj?.has("prefix") == true) authObj.optString("prefix") else "Bearer ",
                location = authObj?.optString("in").orEmpty().ifBlank { "header" },
                queryParam = authObj?.optString("name").orEmpty().ifBlank { "key" },
                pathPrefix = authObj?.optString("path_prefix").orEmpty(),
                scopes = scopes
            ),
            hosts = hosts,
            tools = tools,
            directory = directory,
            iconFile = root.optString("icon").trim().ifBlank { "icon.svg" }
        )
    }.getOrNull()

    private fun parseParams(obj: JSONObject?): List<ConnectorParam> {
        if (obj == null) return emptyList()
        val out = mutableListOf<ConnectorParam>()
        obj.keys().forEach { key ->
            val item = obj.optJSONObject(key) ?: return@forEach
            out += ConnectorParam(
                name = key,
                type = item.optString("type").ifBlank { "string" },
                required = item.optBoolean("required", false),
                description = item.optString("description"),
                default = item.opt("default")?.takeIf { it != JSONObject.NULL }?.toString()
            )
        }
        return out
    }

    private fun parseRequest(obj: JSONObject?): ConnectorRequest? {
        if (obj == null) return null
        val method = obj.optString("method").uppercase().ifBlank { "GET" }
        return ConnectorRequest(
            method = method,
            path = obj.optString("path"),
            query = obj.stringMap("query"),
            headers = obj.stringMap("headers"),
            body = obj.optString("body").takeIf { it.isNotBlank() },
            bodyArgs = obj.optBoolean("body_args", false),
            baseUrl = obj.optString("base_url").trim().takeIf { it.isNotBlank() }
        )
    }

    private fun parseResponse(obj: JSONObject?): ConnectorResponse = ConnectorResponse(
        listPath = obj?.optString("list_path")?.takeIf { it.isNotBlank() },
        fields = obj?.stringMap("fields").orEmpty(),
        maxItems = obj?.optInt("max_items", 20)?.coerceIn(1, 100) ?: 20,
        maxChars = obj?.optInt("max_chars", 6000)?.coerceIn(400, 20_000) ?: 6000,
        lineMode = obj?.optBoolean("line_mode", false) ?: false
    )

    private fun JSONObject.stringMap(name: String): Map<String, String> {
        val obj = optJSONObject(name) ?: return emptyMap()
        val out = LinkedHashMap<String, String>()
        obj.keys().forEach { key ->
            val value = obj.opt(key)
            if (value != null && value != JSONObject.NULL) out[key] = value.toString()
        }
        return out
    }

    /** README, который кладётся рядом с манифестом: по нему модель ориентируется в папке. */
    fun readme(manifest: ConnectorManifest): String = buildString {
        appendLine("# ${manifest.name} v${manifest.version}")
        appendLine()
        if (manifest.description.isNotBlank()) {
            appendLine(manifest.description)
            appendLine()
        }
        appendLine("- id: `${manifest.id}`")
        appendLine("- category: ${manifest.category}")
        appendLine("- api: ${manifest.api}")
        if (manifest.auth.type.isNotBlank()) {
            appendLine("- auth: ${manifest.auth.type}${if (manifest.auth.requiresToken) " (нужен токен)" else ""}")
        }
        if (manifest.baseUrl.isNotBlank()) appendLine("- base_url: ${manifest.baseUrl}")
        if (manifest.hosts.isNotEmpty()) appendLine("- hosts: ${manifest.hosts.joinToString(", ")}")
        appendLine()
        appendLine("## Инструменты")
        appendLine()
        if (manifest.tools.isEmpty()) {
            appendLine("Инструменты не описаны.")
        } else {
            manifest.tools.forEach { tool ->
                appendLine("### `${manifest.id}.${tool.name}` — ${tool.title}")
                appendLine()
                if (tool.description.isNotBlank()) appendLine(tool.description)
                appendLine()
                appendLine("risk: `${tool.risk}`")
                if (!tool.executable) {
                    appendLine("статус: только описание, исполнение не настроено")
                }
                if (tool.params.isNotEmpty()) {
                    appendLine()
                    appendLine("Параметры:")
                    tool.params.forEach { param ->
                        appendLine(
                            "- `${param.name}` (${param.type}${if (param.required) ", обяз." else ""})" +
                                (param.default?.let { ", по умолчанию `$it`" } ?: "") +
                                (if (param.description.isNotBlank()) " — ${param.description}" else "")
                        )
                    }
                }
                tool.request?.let { request ->
                    appendLine()
                    val query = if (request.query.isEmpty()) "" else
                        "?" + request.query.entries.joinToString("&") { "${it.key}=${it.value}" }
                    val base = (request.baseUrl ?: manifest.baseUrl).trimEnd('/')
                    appendLine("Запрос: `${request.method} $base${request.path}$query`")
                    if (request.body != null) {
                        appendLine()
                        appendLine("Тело JSON:")
                        appendLine("```json")
                        appendLine(request.body)
                        appendLine("```")
                    }
                    appendLine()
                    appendLine(
                        "Вызов: {\"tool\":\"${manifest.id}.${tool.name}\"" +
                            tool.params.joinToString("") { ", \"${it.name}\":\"…\"" } + "}"
                    )
                }
                appendLine()
            }
        }
        appendLine("## Запуск")
        appendLine()
        appendLine("Манифест и README лежат в `/app_files/connectors/${manifest.directory}/`.")
        appendLine("Схемы аргументов и ограничения читай в `manifest.json`.")
        appendLine("Если коннектор не авторизован — попроси пользователя подключить его на экране «Коннекторы».")
    }
}
