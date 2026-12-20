package com.example.deepseekclient.data.skills

import com.example.deepseekclient.data.AgentToolExecutor
import com.example.deepseekclient.data.DeepSeekToolParser
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class SkillRepositoryTest {

    @Test
    fun parsesFrontmatterAndKeepsDiscoveryIndexCompact() {
        val parent = Files.createTempDirectory("skills_test").toFile()
        val dir = File(parent, "skills")
        val hidden = File(parent, "disabled_skills")
        var enabled = emptySet<String>()
        try {
            val repo = SkillRepository(
                rootDir = dir,
                disabledDir = hidden,
                enabledProvider = { enabled },
                enabledSaver = { enabled = it }
            )
            repo.installCustomSkill(
                rawId = "pdf-helper",
                name = "PDF Helper",
                description = "Extract tables and text from PDFs.",
                body = "SECRET_LONG_BODY_ONLY_ON_LOAD\nStep 1: run pdftotext."
            )
            val index = repo.describeIndexForModel()
            assertTrue(index.contains("pdf-helper: Extract tables and text from PDFs."))
            assertFalse(index.contains("SECRET_LONG_BODY_ONLY_ON_LOAD"))

            val loaded = repo.loadSkillForModel("pdf-helper")
            assertNotNull(loaded)
            assertTrue(loaded!!.body.contains("SECRET_LONG_BODY_ONLY_ON_LOAD"))
        } finally {
            parent.deleteRecursively()
        }
    }

    @Test
    fun movesDisabledSkillsOutOfMountedRootAndBlocksSkillLoad() {
        val parent = Files.createTempDirectory("skills_isolate").toFile()
        val dir = File(parent, "skills")
        val hidden = File(parent, "disabled_skills")
        var enabled = emptySet<String>()
        try {
            val repo = SkillRepository(
                rootDir = dir,
                disabledDir = hidden,
                enabledProvider = { enabled },
                enabledSaver = { enabled = it }
            )
            repo.loadAll()
            // Bundled skills start disabled and outside Alpine's mounted filesDir/skills.
            assertFalse(File(dir, "charts").exists())
            assertTrue(File(hidden, "charts").exists())
            assertNull(repo.loadSkillForModel("charts"))

            // Enabling moves it into mounted rootDir.
            repo.setEnabled("charts", true)
            assertTrue(File(dir, "charts").exists())
            assertFalse(File(hidden, "charts").exists())
            assertNotNull(repo.loadSkillForModel("charts"))

            // Disabling moves it back into disabledDir.
            repo.setEnabled("charts", false)
            assertFalse(File(dir, "charts").exists())
            assertTrue(File(hidden, "charts").exists())
            assertNull(repo.loadSkillForModel("charts"))
        } finally {
            parent.deleteRecursively()
        }
    }

    @Test
    fun blocksPathTraversalAndListsExtraResources() {
        val parent = Files.createTempDirectory("skills_sec").toFile()
        val dir = File(parent, "skills")
        val hidden = File(parent, "disabled_skills")
        var enabled = setOf("demo")
        try {
            val repo = SkillRepository(
                rootDir = dir,
                disabledDir = hidden,
                enabledProvider = { enabled },
                enabledSaver = { enabled = it }
            )
            val skillDir = File(dir, "demo").apply { mkdirs() }
            File(skillDir, "SKILL.md").writeText("---\nname: Demo\ndescription: Test skill\n---\n\nBody text.")
            File(File(skillDir, "references").apply { mkdirs() }, "notes.md").writeText("ref")

            assertNull(repo.loadSkillForModel("../escape"))
            val demo = repo.loadSkillForModel("demo")
            assertNotNull(demo)
            assertEquals(listOf("references/notes.md"), demo!!.extraFiles)
        } finally {
            parent.deleteRecursively()
        }
    }

    @Test
    fun detectsSkillMentionsForInstallHint() {
        assertTrue(SkillRepository.installHintIfMentioned("поставь этот скилл с github").isNotBlank())
        assertTrue(SkillRepository.installHintIfMentioned("Install skill from https://example.com/repo").isNotBlank())
        assertTrue(SkillRepository.installHintIfMentioned("добавь SKILL.md").isNotBlank())
        assertEquals("", SkillRepository.installHintIfMentioned("какая погода завтра"))
    }

    @Test
    fun protectsBundledSkillsFromRemoval() {
        val parent = Files.createTempDirectory("skills_bundled").toFile()
        val dir = File(parent, "skills")
        val hidden = File(parent, "disabled_skills")
        var enabled = emptySet<String>()
        try {
            val repo = SkillRepository(
                rootDir = dir,
                disabledDir = hidden,
                enabledProvider = { enabled },
                enabledSaver = { enabled = it }
            )
            val all = repo.loadAll()
            assertTrue(all.any { it.id == "charts" && it.isBundled })
            assertFalse(repo.removeCustomSkill("charts"))

            repo.installCustomSkill("my-skill", "My Skill", "desc", "instructions")
            assertTrue(repo.removeCustomSkill("my-skill"))
        } finally {
            parent.deleteRecursively()
        }
    }

    @Test
    fun parsesAndExecutesReadOnlySkillLoadTool() {
        val parent = Files.createTempDirectory("skills_tool").toFile()
        val dir = File(parent, "skills")
        val hidden = File(parent, "disabled_skills")
        var enabled = emptySet<String>()
        try {
            val repo = SkillRepository(
                rootDir = dir,
                disabledDir = hidden,
                enabledProvider = { enabled },
                enabledSaver = { enabled = it }
            )
            repo.installCustomSkill("helper", "Helper", "short desc", "Do X then Y.")

            val raw = "```json:tool\n{\"tool\":\"skill.load\",\"id\":\"helper\"}\n```"
            val calls = DeepSeekToolParser.extractToolCalls(raw, DeepSeekToolParser.SKILL_TOOLS)
            assertEquals(1, calls.size)
            assertEquals("skill.load", calls[0].tool)

            val executor = AgentToolExecutor(skillRepo = repo)
            assertFalse(executor.isMutatingTool("skill.load", JSONObject().put("id", "helper")))
            assertFalse(executor.isMutatingTool("connector.load", JSONObject().put("id", "weather")))
        } finally {
            parent.deleteRecursively()
        }
    }
}
