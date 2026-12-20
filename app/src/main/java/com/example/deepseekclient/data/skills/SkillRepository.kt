package com.example.deepseekclient.data.skills

import android.content.Context
import java.io.File

data class SkillEntry(
    val id: String,
    val name: String,
    val description: String,
    val body: String,
    val extraFiles: List<String> = emptyList(),
    val isBundled: Boolean = false
)

/**
 * Agent Skills catalog with filesystem-level isolation:
 * - Enabled skills live in `filesDir/skills/<id>/` (mounted in Alpine as `/app_files/skills/<id>/`).
 * - Disabled skills live in `noBackupFilesDir/disabled_skills/<id>/` (outside Alpine PRoot mount,
 *   so disabled skills are completely invisible to the agent shell and `skill.load`).
 */
class SkillRepository(
    val rootDir: File,
    val disabledDir: File = File(rootDir.parentFile ?: rootDir, "disabled_skills"),
    private val enabledProvider: () -> Set<String> = { emptySet() },
    private val enabledSaver: (Set<String>) -> Unit = {},
    private val bundledIdsProvider: () -> Set<String> = { BUNDLED_SKILLS.keys }
) {
    constructor(context: Context) : this(
        rootDir = File(context.applicationContext.filesDir, DIR_NAME),
        disabledDir = File(context.applicationContext.noBackupFilesDir, DISABLED_DIR_NAME),
        enabledProvider = {
            context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getStringSet(KEY_ENABLED, emptySet())?.toSet().orEmpty()
        },
        enabledSaver = { ids ->
            context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit().putStringSet(KEY_ENABLED, ids).apply()
        },
        bundledIdsProvider = { BUNDLED_SKILLS.keys }
    )

    @Volatile
    private var cache: List<SkillEntry> = emptyList()

    fun cachedAll(): List<SkillEntry> = cache

    @Synchronized
    fun loadAll(): List<SkillEntry> {
        seedBundledIfMissing()
        val enabledIds = reconcileStorage()
        val bundled = bundledIdsProvider()
        val byId = linkedMapOf<String, SkillEntry>()

        // Scan enabled root first, then disabled vault so UI still displays toggled-off skills.
        listOf(rootDir, disabledDir).forEach { container ->
            if (!container.exists()) return@forEach
            val dirs = container.listFiles()?.filter { it.isDirectory && isSafeId(it.name) } ?: emptyList()
            for (dir in dirs) {
                if (byId.containsKey(dir.name)) continue
                val skillFile = findSkillFile(dir) ?: continue
                val raw = runCatching { skillFile.readText() }.getOrNull() ?: continue
                val parsed = parseSkillMarkdown(dir.name, raw)
                val extras = listExtraFiles(dir, skillFile)
                byId[dir.name] = parsed.copy(extraFiles = extras, isBundled = dir.name in bundled)
            }
        }
        val loaded = byId.values.sortedWith(
            compareByDescending<SkillEntry> { it.isBundled }.thenBy { it.name.lowercase() }
        )
        cache = loaded
        // Keep enabled set tidy if a skill folder was deleted manually from Alpine.
        val existingIds = loaded.map { it.id }.toSet()
        val pruned = enabledIds.intersect(existingIds)
        if (pruned != enabledIds) enabledSaver(pruned)
        return loaded
    }

    fun enabledIds(): Set<String> = enabledProvider()

    @Synchronized
    fun setEnabled(id: String, enabled: Boolean) {
        if (!isSafeId(id)) return
        val current = enabledProvider().toMutableSet()
        if (enabled) {
            current += id
            moveDir(File(disabledDir, id), File(rootDir, id))
        } else {
            current -= id
            moveDir(File(rootDir, id), File(disabledDir, id))
        }
        enabledSaver(current)
    }

    fun enabled(): List<SkillEntry> {
        val ids = enabledIds()
        if (ids.isEmpty()) return emptyList()
        return cachedAll().ifEmpty { loadAll() }.filter { it.id in ids }
    }

    /** Layer 1 (Discovery): compact catalog with only id and one-line description. */
    fun describeIndexForModel(): String {
        val list = enabled()
        if (list.isEmpty()) return ""
        return buildString {
            appendLine("[SKILLS] Load full instructions when needed via json:tool {\"tool\":\"skill.load\",\"id\":\"<id>\"} (or /app_files/skills/<id>/SKILL.md):")
            list.forEach { skill ->
                val shortDesc = skill.description.replace(Regex("\\s+"), " ").trim().take(MAX_DESC_CHARS)
                appendLine("- ${skill.id}: ${shortDesc.ifBlank { skill.name }}")
            }
        }.trimEnd()
    }

    /** Layer 2 (Activation): loads SKILL.md strictly from enabled directory (`rootDir`). */
    fun loadSkillForModel(rawId: String): SkillEntry? {
        val cleanId = rawId.trim().lowercase()
        if (!isSafeId(cleanId)) return null
        if (cleanId !in enabledIds()) return null
        val targetDir = File(rootDir, cleanId)
        val rootCanon = runCatching { rootDir.canonicalFile }.getOrNull() ?: return null
        val targetCanon = runCatching { targetDir.canonicalFile }.getOrNull() ?: return null
        if (!targetCanon.path.startsWith(rootCanon.path + File.separator)) return null
        val skillFile = findSkillFile(targetCanon) ?: return null
        val raw = runCatching { skillFile.readText() }.getOrNull() ?: return null
        val parsed = parseSkillMarkdown(cleanId, raw)
        return parsed.copy(
            body = parsed.body.take(MAX_BODY_CHARS),
            extraFiles = listExtraFiles(targetCanon, skillFile),
            isBundled = cleanId in bundledIdsProvider()
        )
    }

    @Synchronized
    fun installCustomSkill(
        rawId: String,
        name: String,
        description: String,
        body: String
    ): SkillEntry {
        val id = normalizeId(rawId.ifBlank { name })
        require(isSafeId(id)) { "Недопустимый id скилла: «$id» (только a-z, 0-9, - и _)" }
        val cleanName = name.trim().ifBlank { id }
        val cleanDesc = description.trim().replace(Regex("\\s+"), " ")
        val cleanBody = body.trim()
        require(cleanBody.isNotEmpty()) { "Тело SKILL.md не может быть пустым" }
        val disabledCopy = File(disabledDir, id)
        if (disabledCopy.exists()) runCatching { disabledCopy.deleteRecursively() }
        val dir = File(rootDir, id)
        dir.mkdirs()
        val md = buildString {
            appendLine("---")
            appendLine("name: $cleanName")
            if (cleanDesc.isNotEmpty()) appendLine("description: $cleanDesc")
            appendLine("---")
            appendLine()
            appendLine(cleanBody)
        }
        File(dir, "SKILL.md").writeText(md)
        setEnabled(id, true)
        loadAll()
        return loadSkillForModel(id) ?: SkillEntry(id, cleanName, cleanDesc, cleanBody)
    }

    @Synchronized
    fun removeCustomSkill(id: String): Boolean {
        if (!isSafeId(id) || id in bundledIdsProvider()) return false
        val activeDir = File(rootDir, id)
        val hiddenDir = File(disabledDir, id)
        val d1 = if (activeDir.exists()) activeDir.deleteRecursively() else false
        val d2 = if (hiddenDir.exists()) hiddenDir.deleteRecursively() else false
        val deleted = d1 || d2
        if (deleted) {
            val next = enabledProvider().toMutableSet().apply { remove(id) }
            enabledSaver(next)
            loadAll()
        }
        return deleted
    }

    /**
     * Keeps physical placement aligned with `enabledIds`:
     * - Pre-existing disabled bundled skills move out of `rootDir` into `disabledDir`.
     * - Newly added valid skills dropped by the agent into `/app_files/skills/<id>/`
     *   (not present in `disabledDir`) are kept enabled so they work immediately.
     */
    private fun reconcileStorage(): Set<String> {
        val current = enabledProvider().toMutableSet()
        val bundled = bundledIdsProvider()
        val activeDirs = rootDir.listFiles()?.filter { it.isDirectory && isSafeId(it.name) }.orEmpty()
        var changed = false
        for (dir in activeDirs) {
            if (findSkillFile(dir) == null) continue
            val id = dir.name
            if (id in current) continue
            if (id in bundled || File(disabledDir, id).exists()) {
                moveDir(dir, File(disabledDir, id))
            } else {
                current += id
                changed = true
            }
        }
        val hiddenDirs = disabledDir.listFiles()?.filter { it.isDirectory && isSafeId(it.name) }.orEmpty()
        for (dir in hiddenDirs) {
            if (dir.name in current) {
                moveDir(dir, File(rootDir, dir.name))
            }
        }
        if (changed) enabledSaver(current)
        return current
    }

    private fun seedBundledIfMissing() {
        val enabled = enabledProvider()
        BUNDLED_SKILLS.forEach { (id, content) ->
            val activeFile = File(File(rootDir, id), "SKILL.md")
            val hiddenFile = File(File(disabledDir, id), "SKILL.md")
            if (!activeFile.isFile && !hiddenFile.isFile) {
                val target = if (id in enabled) activeFile else hiddenFile
                runCatching {
                    target.parentFile?.mkdirs()
                    target.writeText(content)
                }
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
        }
    }

    private fun findSkillFile(dir: File): File? =
        File(dir, "SKILL.md").takeIf { it.isFile }
            ?: File(dir, "skill.md").takeIf { it.isFile }

    private fun listExtraFiles(dir: File, mainFile: File, limit: Int = 20): List<String> {
        val dirCanon = runCatching { dir.canonicalFile }.getOrNull() ?: return emptyList()
        val mainCanon = runCatching { mainFile.canonicalFile }.getOrNull() ?: mainFile
        val found = mutableListOf<String>()
        val stack = ArrayDeque<File>()
        stack += dirCanon
        while (stack.isNotEmpty() && found.size < limit) {
            val current = stack.removeLast()
            val children = current.listFiles()?.sortedBy { it.name } ?: continue
            for (child in children) {
                if (child.name.startsWith(".")) continue
                val canon = runCatching { child.canonicalFile }.getOrNull() ?: continue
                if (!canon.path.startsWith(dirCanon.path + File.separator)) continue
                if (canon.isDirectory) {
                    stack += canon
                } else if (canon.isFile && canon != mainCanon) {
                    found += canon.relativeTo(dirCanon).path.replace('\\', '/')
                    if (found.size >= limit) break
                }
            }
        }
        return found
    }

    companion object {
        const val DIR_NAME = "skills"
        const val DISABLED_DIR_NAME = "disabled_skills"
        private const val PREFS_NAME = "skill_prefs"
        private const val KEY_ENABLED = "enabled_ids"
        private const val MAX_DESC_CHARS = 180
        const val MAX_BODY_CHARS = 12_000
        private val SAFE_ID_RE = Regex("^[a-z0-9][a-z0-9_-]{0,47}$")
        private val SKILL_MENTION_RE = Regex(
            "(?iu)(?:^|[^\\p{L}\\p{N}_])(?:скил\\p{L}*|skill\\p{L}*|SKILL\\.md|навык\\p{L}*)(?:$|[^\\p{L}\\p{N}_])"
        )

        fun isSafeId(id: String): Boolean = SAFE_ID_RE.matches(id)

        fun normalizeId(raw: String): String =
            raw.trim().lowercase()
                .replace(Regex("[^a-z0-9_-]+"), "-")
                .trim('-', '_')
                .take(48)

        fun mentionsSkill(text: String): Boolean =
            text.isNotBlank() && SKILL_MENTION_RE.containsMatchIn(text)

        /** Compact one-turn hint injected only when the user actually mentions skills. */
        fun installHintIfMentioned(userText: String): String {
            if (!mentionsSkill(userText)) return ""
            return "[SKILL INSTALL] To install a skill (repo/URL or spec), place it in /app_files/skills/<id>/SKILL.md with YAML frontmatter (name, description). Use shell (git clone/curl/write); app detects it automatically."
        }

        fun parseSkillMarkdown(folderId: String, raw: String): SkillEntry {
            val normalized = raw.replace("\r\n", "\n")
            var name = folderId
            var description = ""
            var body = normalized.trim()
            if (normalized.startsWith("---\n")) {
                val endIdx = normalized.indexOf("\n---", startIndex = 4)
                if (endIdx > 4) {
                    val frontmatter = normalized.substring(4, endIdx)
                    body = normalized.substring(endIdx + 4).trimStart('\n').trim()
                    frontmatter.lineSequence().forEach { line ->
                        val colon = line.indexOf(':')
                        if (colon > 0) {
                            val key = line.substring(0, colon).trim().lowercase()
                            val value = line.substring(colon + 1).trim().trim('"', '\'')
                            when (key) {
                                "name" -> if (value.isNotBlank()) name = value
                                "description" -> if (value.isNotBlank()) description = value
                            }
                        }
                    }
                }
            }
            if (description.isBlank()) {
                description = body.lineSequence()
                    .map { it.trim().removePrefix("#").trim() }
                    .firstOrNull { it.isNotBlank() }
                    .orEmpty()
                    .take(MAX_DESC_CHARS)
            }
            return SkillEntry(id = folderId, name = name, description = description, body = body)
        }

        val BUNDLED_SKILLS: Map<String, String> = linkedMapOf(
            "charts" to """
                ---
                name: Charts
                description: Generate PNG charts/graphs via Python (matplotlib or Pillow) and display them inline in chat.
                ---

                # Charts
                1. Save the generated PNG under `/app_files/charts/<name>.png` (create directory if needed).
                2. Check `python3 -c "import matplotlib"` via `shell`; if missing, install via `pip install matplotlib` or render clean PNG with Pillow (`PIL`).
                3. Return the image using a markdown link `[Chart title](/app_files/charts/<name>.png)` — the app renders local `.png`/`.jpg` inline full-size in chat.
                4. Briefly state data sources, units, and caveats (e.g. estimates vs audited figures).
            """.trimIndent(),
            "alpine-server" to """
                ---
                name: Alpine Server
                description: Run local web servers or long builds in the background via bg and expose them on Android localhost.
                ---

                # Alpine Server
                1. Start servers with `bg` (`action: "start"`) or `shell` with `"background": true`.
                2. Always bind to `0.0.0.0` and a port `>= 1024` so Android can open `http://127.0.0.1:<port>`.
                3. Use `bg` `status` / `logs` to verify the server is listening before giving the user the URL.
            """.trimIndent()
        )
    }
}
