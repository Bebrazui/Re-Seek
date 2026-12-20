package com.example.deepseekclient.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DeepSeekToolParserTest {
    @Test
    fun extractsJsonToolFenceAndStripsFromDisplay() {
        val raw = """
            Проверяю файлы в системе.
            ```json:tool
            {"tool":"shell","command":"ls -la /sdcard","timeout_s":15}
            ```
        """.trimIndent()

        val calls = DeepSeekToolParser.extractToolCalls(raw)
        assertEquals(1, calls.size)
        assertEquals("shell", calls[0].tool)
        assertEquals("ls -la /sdcard", calls[0].args.getString("command"))
        assertEquals(15, calls[0].args.getInt("timeout_s"))
        assertEquals("Проверяю файлы в системе.", DeepSeekToolParser.stripMarkup(raw, isStreaming = false))
    }

    @Test
    fun extractsFullwidthDsmlInvokeAndStripsIncompleteTail() {
        val raw = """
            Сейчас посмотрю.
            <｜｜DSML｜｜ calls>
            <｜｜DSML｜｜ invoke name="bash">
            <｜｜DSML｜｜ parameter name="command" string="true">cat /etc/os-release</｜｜DSML｜｜ parameter>
            </｜｜DSML｜｜ invoke>
            </｜｜DSML｜｜ calls>
        """.trimIndent()

        val calls = DeepSeekToolParser.extractToolCalls(raw)
        assertEquals(1, calls.size)
        assertEquals("shell", calls[0].tool)
        assertEquals("cat /etc/os-release", calls[0].args.getString("command"))
        assertEquals("Сейчас посмотрю.", DeepSeekToolParser.stripMarkup(raw, isStreaming = false))

        val partial = "Думаю\n<｜DSML｜"
        assertTrue(DeepSeekToolParser.stripMarkup(partial, isStreaming = true) == "Думаю")
    }

    @Test
    fun extractsInlineJsonToolFenceWithoutLeadingNewline() {
        val raw = "Секунду.\n\n```json:tool {\"tool\":\"shizuku_adb.screen\",\"max_items\":30}\n```"
        val calls = DeepSeekToolParser.extractToolCalls(
            raw = raw,
            allowedTools = setOf("shizuku_adb.screen")
        )
        assertEquals(1, calls.size)
        assertEquals("shizuku_adb.screen", calls[0].tool)
        assertEquals(30, calls[0].args.getInt("max_items"))
        assertEquals("", DeepSeekToolParser.stripMarkup("```json", isStreaming = true))
        assertEquals("Привет", DeepSeekToolParser.stripMarkup("Привет\n```json:", isStreaming = true))
    }

    @Test
    fun parsesBgAndAnalysToolsAndChecksMutatingRules() {
        val raw = """
            ```json:tool
            {"tool":"background","action":"start","command":"python3 -m http.server 8000 --bind 0.0.0.0"}
            ```
            ```json:tool
            {"tool":"analyze_image","path":"/root/out/shot.png"}
            ```
            ```json:tool
            {"tool":"bg","action":"status","id":"t1"}
            ```
        """.trimIndent()
        val calls = DeepSeekToolParser.extractToolCalls(raw)
        assertEquals(3, calls.size)
        assertEquals("bg", calls[0].tool)
        assertEquals("analys", calls[1].tool)
        assertEquals("/root/out/shot.png", calls[1].args.getString("path"))
        assertEquals("bg", calls[2].tool)

        val executor = AgentToolExecutor()
        assertTrue(executor.isMutatingTool(calls[0].tool, calls[0].args))
        assertTrue(executor.isMutatingTool(calls[1].tool, calls[1].args))
        assertTrue(!executor.isMutatingTool(calls[2].tool, calls[2].args))
    }

    @Test
    fun extractsPlainInvokeOutsideCodeFencesAndIgnoresInsideFences() {
        val raw = """
            Проверяю коннекторы.
            <invoke name="shell">
            <parameter name="command">ls -la /app_files/connectors/; echo '---FILES---'</parameter>
            </invoke>
        """.trimIndent()
        val calls = DeepSeekToolParser.extractToolCalls(raw)
        assertEquals(1, calls.size)
        assertEquals("shell", calls[0].tool)
        assertEquals("ls -la /app_files/connectors/; echo '---FILES---'", calls[0].args.getString("command"))
        assertEquals("Проверяю коннекторы.", DeepSeekToolParser.stripMarkup(raw, isStreaming = false))

        val streamingPartial = "Смотрю\n<invoke name=\"shell\">\n<parameter name=\"command\">ls"
        assertEquals("Смотрю", DeepSeekToolParser.stripMarkup(streamingPartial, isStreaming = true))

        val fencedExample = """
            Пример:
            ```xml
            <invoke name="shell">
            <parameter name="command">rm -rf /</parameter>
            </invoke>
            ```
        """.trimIndent()
        assertTrue(DeepSeekToolParser.extractToolCalls(fencedExample).isEmpty())
        assertEquals(fencedExample, DeepSeekToolParser.stripMarkup(fencedExample, isStreaming = false))
    }
}
