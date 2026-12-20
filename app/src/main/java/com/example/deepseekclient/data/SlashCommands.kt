package com.example.deepseekclient.data

import com.example.deepseekclient.data.skills.SkillEntry

data class SlashCommandItem(
    val command: String,
    val title: String,
    val subtitle: String,
    val isSkill: Boolean = false
)

data class ParsedSlashCommands(
    val hasAutomation: Boolean,
    val skillIds: List<String>
)

object SlashCommands {
    const val AUTOMATION_COMMAND = "automation"

    /** Returns the partial command after a trailing `/` token, or null if none is active. */
    fun detectActiveQuery(text: String): String? {
        if (text.isEmpty()) return null
        val slashIdx = text.lastIndexOf('/')
        if (slashIdx < 0) return null
        if (slashIdx > 0 && !text[slashIdx - 1].isWhitespace()) return null
        val tail = text.substring(slashIdx + 1)
        if (tail.any { it.isWhitespace() }) return null
        return tail.lowercase()
    }

    fun filterSuggestions(
        query: String,
        enabledSkills: List<SkillEntry>
    ): List<SlashCommandItem> {
        val q = query.trim().lowercase()
        val all = buildList {
            add(
                SlashCommandItem(
                    command = AUTOMATION_COMMAND,
                    title = "/$AUTOMATION_COMMAND",
                    subtitle = "Создать автоматизацию через чат",
                    isSkill = false
                )
            )
            enabledSkills.forEach { skill ->
                val shortDesc = skill.description
                    .replace(Regex("\\s+"), " ")
                    .trim()
                    .take(64)
                    .ifBlank { skill.name }
                add(
                    SlashCommandItem(
                        command = skill.id,
                        title = "/${skill.id}",
                        subtitle = shortDesc,
                        isSkill = true
                    )
                )
            }
        }
        if (q.isEmpty()) return all
        return all.filter { item ->
            item.command.lowercase().contains(q) ||
                item.subtitle.lowercase().contains(q)
        }
    }

    fun applySuggestion(text: String, command: String): String {
        val slashIdx = text.lastIndexOf('/')
        if (slashIdx < 0) return "/$command "
        return text.substring(0, slashIdx) + "/$command "
    }

    private val SLASH_TOKEN_RE = Regex("(?<=^|\\s)/([a-zA-Z0-9_-]{1,48})(?=$|\\s|[.,!?:;])")

    fun parseUsedCommands(
        text: String,
        enabledSkillIds: Set<String>
    ): ParsedSlashCommands {
        var hasAutomation = false
        val skillIds = LinkedHashSet<String>()
        SLASH_TOKEN_RE.findAll(text).forEach { match ->
            val token = match.groupValues[1].lowercase()
            if (token == AUTOMATION_COMMAND) {
                hasAutomation = true
            } else if (token in enabledSkillIds) {
                skillIds += token
            }
        }
        return ParsedSlashCommands(
            hasAutomation = hasAutomation,
            skillIds = skillIds.toList()
        )
    }

    fun automationPromptDirective(): String = """
        [AUTOMATION] Create, inspect, or delete a scheduled rule in Re:seek (WorkManager/AlarmManager, no persistent background service).
        Always use exact fence ```json:tool (NOT plain ```json) and stop immediately after closing ```:
        ```json:tool
        {"tool":"automation.create","title":"...","prompt":"...","schedule_type":"daily","hour":9,"minute":0,"search":true,"thinking":false,"agent":false}
        ```
        Mode flags (REQUIRED to pick consciously): search=true for news/prices/weather/fresh web facts; thinking=true for deep analysis/math/planning; agent=true only when local Alpine shell/files/scripts are needed.
        Tools: automation.create(title,prompt,schedule_type:"daily"|"periodic",hour?,minute?,interval_minutes?,search?,thinking?,agent?,check_url?,check_keyword?)|automation.list()|automation.delete(id).
        If schedule, task, or required modes (search/thinking/agent) are unclear, ask briefly using ```ui choices/input instead of guessing.
    """.trimIndent()
}
