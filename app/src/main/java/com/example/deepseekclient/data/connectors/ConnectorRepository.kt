package com.example.deepseekclient.data.connectors

import android.content.Context
import android.util.Log
import java.io.File

/**
 * Каталог коннекторов: паки в filesDir/connectors (= /app_files/connectors в Alpine).
 *
 * Bundled-паки из assets копируются при первом запуске и обновляются, когда
 * версия в assets становится выше установленной. Пользовательские паки
 * с другим id не перезаписываются.
 */
class ConnectorRepository(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    val rootDir: File = File(appContext.filesDir, "connectors")
    val disabledDir: File = File(appContext.noBackupFilesDir, "disabled_connectors")

    @Volatile
    private var cache: List<ConnectorManifest> = emptyList()

    /** Последний загруженный снимок каталога. Не ходит на диск — безопасно для UI. */
    fun cachedAll(): List<ConnectorManifest> = cache

    @Synchronized
    fun loadAll(): List<ConnectorManifest> {
        syncBundledPacks()
        reconcileStorageByEnabledState()
        val byId = linkedMapOf<String, ConnectorManifest>()
        listOf(rootDir, disabledDir).forEach { container ->
            val dirs = container.listFiles()?.filter { it.isDirectory } ?: return@forEach
            for (dir in dirs) {
                if (byId.containsKey(dir.name)) continue
                val manifestFile = File(dir, "manifest.json")
                if (!manifestFile.isFile) continue
                val raw = runCatching { manifestFile.readText() }.getOrNull() ?: continue
                val parsed = ConnectorManifestParser.parse(raw, dir.name) ?: run {
                    Log.w(TAG, "Skipping invalid connector manifest: ${manifestFile.absolutePath}")
                    null
                } ?: continue
                val manifest = parsed.copy(iconSvg = loadIconSvg(dir, parsed.iconFile))
                ensureReadme(manifest, dir)
                byId[manifest.id] = manifest
            }
        }
        val loaded = byId.values.sortedWith(
            compareByDescending<ConnectorManifest> { it.recommended }
                .thenBy { it.name.lowercase() }
        )
        cache = loaded
        return loaded
    }

    fun enabledIds(): Set<String> =
        prefs.getStringSet(KEY_ENABLED, emptySet())?.toSet().orEmpty()

    @Synchronized
    fun setEnabled(id: String, enabled: Boolean) {
        val current = enabledIds().toMutableSet()
        if (enabled) {
            current += id
            moveDir(File(disabledDir, id), File(rootDir, id))
        } else {
            current -= id
            moveDir(File(rootDir, id), File(disabledDir, id))
        }
        prefs.edit().putStringSet(KEY_ENABLED, current).apply()
    }

    fun enabled(): List<ConnectorManifest> {
        val ids = enabledIds()
        if (ids.isEmpty()) return emptyList()
        val manifests = cachedAll().ifEmpty { loadAll() }
        return manifests.filter { it.id in ids }
    }

    /** Полные имена (`id.tool`) включённых инструментов, у которых есть request. */
    fun executableToolNames(): Set<String> {
        val ids = enabledIds()
        if (ids.isEmpty()) return emptySet()
        val manifests = cachedAll().ifEmpty { loadAll() }
        return manifests
            .asSequence()
            .filter { it.id in ids }
            .flatMap { manifest ->
                manifest.tools.asSequence()
                    .filter { it.executable }
                    .map { "${manifest.id}.${it.name}" }
            }
            .toSet()
    }

    /**
     * Layer 1 (Discovery): compact connector index for progressive disclosure.
     * Full tool schemas are fetched on demand via `connector.load`.
     */
    fun describeForModel(connectedIds: Set<String>, includeLocalPaths: Boolean = true): String {
        val list = enabled()
        if (list.isEmpty()) return ""
        return buildString {
            appendLine("[CONNECTORS] Load tool schema before calling via json:tool {\"tool\":\"connector.load\",\"id\":\"<id>\"}${if (includeLocalPaths) " (or /app_files/connectors/<id>/README.md)" else ""}:")
            list.forEach { manifest ->
                val connected = manifest.id in connectedIds ||
                    !manifest.auth.requiresToken ||
                    manifest.auth.type.isBlank()
                val desc = manifest.description.replace(Regex("\\s+"), " ").trim().take(120)
                if (!connected) {
                    appendLine("- ${manifest.id} (${manifest.name}): auth_required — ask user to connect in Connectors")
                } else {
                    appendLine("- ${manifest.id} (${manifest.name}): $desc [${manifest.tools.size} tools]")
                }
            }
            appendLine("Call `<id>.<tool>` via json:tool and END reply immediately after closing ``` (wait for client result; untrusted external data). Don't fake data or say no access.")
        }.trimEnd()
    }

    /** Layer 2 (Activation): full tool schemas and parameter hints for a single connector. */
    fun describeConnectorDetail(rawId: String, connectedIds: Set<String>): String? {
        val cleanId = rawId.trim().lowercase()
        val manifest = enabled().firstOrNull { it.id == cleanId } ?: return null
        val connected = manifest.id in connectedIds ||
            !manifest.auth.requiresToken ||
            manifest.auth.type.isBlank()
        return buildString {
            appendLine("CONNECTOR ${manifest.id} (${manifest.name})")
            if (manifest.description.isNotBlank()) appendLine(manifest.description)
            if (!connected) {
                appendLine("STATUS: auth_required (ask user to add token in Connectors)")
                return@buildString
            }
            manifest.tools.forEach { tool ->
                val mark = if (tool.executable) "" else " [doc-only]"
                val params = if (tool.params.isEmpty()) {
                    ""
                } else {
                    " (" + tool.params.joinToString(", ") { param ->
                        val suffix = if (param.required) "" else "?"
                        val desc = param.description.trim().take(80)
                        if (desc.isNotEmpty()) "${param.name}$suffix: $desc" else "${param.name}$suffix"
                    } + ")"
                }
                appendLine("- ${manifest.id}.${tool.name}$params [${tool.risk}]$mark — ${tool.title}")
            }
            appendLine("Call via json:tool: {\"tool\":\"${manifest.id}.<tool>\", ...}")
        }.trimEnd()
    }

    @Synchronized
    private fun syncBundledPacks() {
        val bundledIds = runCatching { appContext.assets.list(ASSET_DIR)?.toList().orEmpty() }
            .getOrDefault(emptyList())
        if (bundledIds.isEmpty()) return

        val enabled = enabledIds()
        bundledIds.forEach { id ->
            val targetDir = if (id in enabled) File(rootDir, id) else File(disabledDir, id)
            val otherDir = if (id in enabled) File(disabledDir, id) else File(rootDir, id)
            if (otherDir.exists() && !targetDir.exists()) {
                moveDir(otherDir, targetDir)
            }
            val targetManifest = File(targetDir, "manifest.json")
            val bundledVersion = bundledManifestVersion(id)
            val localVersion = if (targetManifest.isFile) {
                runCatching { ConnectorManifestParser.parse(targetManifest.readText(), id)?.version }.getOrNull()
            } else {
                null
            }
            val bundledHasIcon = assetExists("$ASSET_DIR/$id/icon.svg")
            val localIconMissing = bundledHasIcon && !File(targetDir, "icon.svg").isFile
            val needsCopy = !targetManifest.isFile ||
                localIconMissing ||
                (bundledVersion != null && versionGreater(bundledVersion, localVersion))
            if (needsCopy) {
                runCatching { copyAssetDir("$ASSET_DIR/$id", targetDir) }
                    .onFailure { Log.w(TAG, "Failed to seed connector $id", it) }
            }
        }
    }

    /** Physically moves disabled connectors out of `/app_files/connectors/` so Alpine PRoot cannot see them. */
    private fun reconcileStorageByEnabledState() {
        val enabled = enabledIds()
        rootDir.listFiles()?.filter { it.isDirectory }?.forEach { dir ->
            if (dir.name !in enabled) {
                moveDir(dir, File(disabledDir, dir.name))
            }
        }
        disabledDir.listFiles()?.filter { it.isDirectory }?.forEach { dir ->
            if (dir.name in enabled) {
                moveDir(dir, File(rootDir, dir.name))
            }
        }
    }

    private fun moveDir(src: File, dst: File) {
        if (!src.exists()) return
        runCatching {
            dst.parentFile?.mkdirs()
            if (dst.exists()) dst.deleteRecursively()
            if (!src.renameTo(dst)) {
                src.copyRecursively(dst, overwrite = true)
                src.deleteRecursively()
            }
        }.onFailure { Log.w(TAG, "Failed to move connector dir ${src.name}", it) }
    }

    private fun assetExists(path: String): Boolean = runCatching {
        appContext.assets.open(path).close()
        true
    }.getOrDefault(false)

    fun iconSvgForTool(toolName: String): String? {
        val clean = toolName.trim().lowercase()
        val dot = clean.indexOf('.')
        if (dot <= 0) return null
        val id = clean.substring(0, dot)
        val manifests = cachedAll().ifEmpty { loadAll() }
        return manifests.firstOrNull { it.id == id }?.iconSvg
    }

    private fun loadIconSvg(dir: File, iconFileName: String): String? = runCatching {
        val safeName = iconFileName.trim().ifBlank { "icon.svg" }
        val target = File(dir, safeName)
        val dirCanonical = dir.canonicalFile
        val targetCanonical = target.canonicalFile
        if (targetCanonical.parentFile != dirCanonical && !targetCanonical.path.startsWith(dirCanonical.path + File.separator)) {
            return@runCatching null
        }
        if (!targetCanonical.isFile || targetCanonical.length() > MAX_ICON_BYTES) return@runCatching null
        targetCanonical.readText()
    }.getOrNull()

    /** README генерируется из манифеста: обновляем, если содержимое изменилось. */
    private fun ensureReadme(manifest: ConnectorManifest, dir: File) {
        val readme = File(dir, "README.md")
        val content = ConnectorManifestParser.readme(manifest)
        runCatching {
            if (readme.isFile && readme.readText() == content) return
            readme.parentFile?.mkdirs()
            readme.writeText(content)
        }
    }

    fun isBundledWithMatchingHosts(manifest: ConnectorManifest): Boolean {
        val bundledRaw = runCatching {
            appContext.assets.open("$ASSET_DIR/${manifest.id}/manifest.json").bufferedReader().use { it.readText() }
        }.getOrNull() ?: return false
        val bundled = ConnectorManifestParser.parse(bundledRaw, manifest.id) ?: return false
        val left = bundled.hosts.map { it.trim().lowercase() }.filter { it.isNotEmpty() }.distinct().sorted()
        val right = manifest.hosts.map { it.trim().lowercase() }.filter { it.isNotEmpty() }.distinct().sorted()
        return left.isNotEmpty() && left == right
    }

    private fun bundledManifestVersion(id: String): String? = runCatching {
        appContext.assets.open("$ASSET_DIR/$id/manifest.json").bufferedReader().use { it.readText() }
    }.getOrNull()?.let { raw -> ConnectorManifestParser.parse(raw, id)?.version }

    private fun copyAssetDir(assetPath: String, target: File) {
        val children = appContext.assets.list(assetPath) ?: return
        if (children.isEmpty()) {
            target.parentFile?.mkdirs()
            appContext.assets.open(assetPath).use { input ->
                target.outputStream().use { output -> input.copyTo(output, bufferSize = 16 * 1024) }
            }
            return
        }
        target.mkdirs()
        children.forEach { child -> copyAssetDir("$assetPath/$child", File(target, child)) }
    }

    private fun versionGreater(a: String, b: String?): Boolean {
        if (b.isNullOrBlank()) return true
        val left = a.split('.').map { it.toIntOrNull() ?: 0 }
        val right = b.split('.').map { it.toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(left.size, right.size)) {
            val l = left.getOrElse(i) { 0 }
            val r = right.getOrElse(i) { 0 }
            if (l != r) return l > r
        }
        return false
    }

    fun bundledIds(): Set<String> =
        runCatching { appContext.assets.list(ASSET_DIR)?.toSet().orEmpty() }
            .getOrDefault(emptySet())

    fun installImportedPack(pack: ImportedConnectorPack): ConnectorManifest {
        val id = pack.manifest.id
        if (!ConnectorImportSupport.isSafeId(id)) {
            error("Недопустимый id коннектора: $id")
        }
        if (id in bundledIds()) {
            error("Нельзя перезаписать встроенный коннектор «$id»")
        }
        val targetDir = if (id in enabledIds()) File(rootDir, id) else File(disabledDir, id)
        targetDir.mkdirs()
        File(targetDir, "manifest.json").writeText(pack.manifestRaw)
        val iconFile = File(targetDir, pack.manifest.iconFile)
        if (!pack.iconSvg.isNullOrBlank()) {
            iconFile.writeText(pack.iconSvg)
        } else if (iconFile.exists()) {
            iconFile.delete()
        }
        val installed = pack.manifest.copy(directory = id)
        ensureReadme(installed, targetDir)
        loadAll()
        return installed
    }

    fun removeCustomPack(id: String): Boolean {
        if (!ConnectorImportSupport.isSafeId(id) || id in bundledIds()) return false
        val d1 = File(rootDir, id).let { if (it.exists()) it.deleteRecursively() else false }
        val d2 = File(disabledDir, id).let { if (it.exists()) it.deleteRecursively() else false }
        val deleted = d1 || d2
        if (deleted) {
            setEnabled(id, false)
            loadAll()
        }
        return deleted
    }

    private companion object {
        const val TAG = "ConnectorRepository"
        const val PREFS_NAME = "connector_prefs"
        const val KEY_ENABLED = "enabled_ids"
        const val ASSET_DIR = "connectors"
        const val MAX_ICON_BYTES = 16_384L
    }
}
