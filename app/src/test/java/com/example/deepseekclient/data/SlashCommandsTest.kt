package com.example.deepseekclient.data

import com.example.deepseekclient.data.skills.SkillEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SlashCommandsTest {
    private val sampleSkills = listOf(
        SkillEntry(id = "charts", name = "Charts", description = "Build PNG plots with matplotlib", body = "..."),
        SkillEntry(id = "alpine-server", name = "Alpine Server", description = "Run background web server", body = "...")
    )

    @Test fun detectsActiveSlashQueryOnlyAtTokenBoundary() {
        assertEquals("", SlashCommands.detectActiveQuery("/"))
        assertEquals("aut", SlashCommands.detectActiveQuery("/aut"))
        assertEquals("ch", SlashCommands.detectActiveQuery("сделай /ch"))
        assertNull(SlashCommands.detectActiveQuery("https://example.com/path"))
        assertNull(SlashCommands.detectActiveQuery("/charts сделано"))
        assertNull(SlashCommands.detectActiveQuery("обычный текст"))
    }

    @Test fun filtersAutomationAndEnabledSkills() {
        val all = SlashCommands.filterSuggestions("", sampleSkills)
        assertEquals(listOf("automation", "charts", "alpine-server"), all.map { it.command })

        val onlyCharts = SlashCommands.filterSuggestions("plot", sampleSkills)
        assertEquals(listOf("charts"), onlyCharts.map { it.command })

        val onlyAuto = SlashCommands.filterSuggestions("auto", sampleSkills)
        assertEquals(listOf("automation"), onlyAuto.map { it.command })
    }

    @Test fun appliesSuggestionReplacingPartialToken() {
        assertEquals("/automation ", SlashCommands.applySuggestion("/au", "automation"))
        assertEquals("сделай /charts ", SlashCommands.applySuggestion("сделай /ch", "charts"))
    }

    @Test fun parsesUsedCommandsIgnoringUrlsAndDisabledSkills() {
        val parsed = SlashCommands.parseUsedCommands(
            "смотри https://example.com/charts и /automation + /charts + /disabled_skill",
            enabledSkillIds = setOf("charts")
        )
        assertTrue(parsed.hasAutomation)
        assertEquals(listOf("charts"), parsed.skillIds)

        val plain = SlashCommands.parseUsedCommands("просто текст", setOf("charts"))
        assertFalse(plain.hasAutomation)
        assertTrue(plain.skillIds.isEmpty())
    }
}
