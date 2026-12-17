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
}
