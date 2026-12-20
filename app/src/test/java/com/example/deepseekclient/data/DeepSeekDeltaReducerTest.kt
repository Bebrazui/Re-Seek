package com.example.deepseekclient.data

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeepSeekDeltaReducerTest {
    @Test fun appendsResponseAndThinkingTextIntoSeparateStreams() {
        val reducer = DeepSeekDeltaReducer()
        assertTrue(reducer.apply(delta("response/fragments", "APPEND", """[{"type":"RESPONSE","id":1,"content":"Hel"},{"type":"THINK","id":2,"content":"plan"}]""")))
        assertTrue(reducer.apply(delta("response/fragments/0/content", "APPEND", "\"lo\"")))
        assertTrue(reducer.apply(delta("response/fragments/1/content", "APPEND", "\"ning\"")))
        val snapshot = reducer.snapshot()
        assertEquals("Hello", snapshot.responseText)
        assertEquals("planning", snapshot.thinkingText)
        assertEquals(2, snapshot.fragmentCount)
    }

    @Test fun setReplacesExistingValuesAndSupportsNestedPaths() {
        val reducer = DeepSeekDeltaReducer()
        assertTrue(reducer.apply(delta("response/fragments", "APPEND", """[{"type":"RESPONSE","id":4,"content":"old"}]""")))
        assertTrue(reducer.apply(delta("response/fragments/0/content", "SET", "\"replacement\"")))
        assertEquals("replacement", reducer.snapshot().responseText)
    }

    @Test fun batchInheritsPathAndOperationLikeRecoveredDispatcher() {
        val reducer = DeepSeekDeltaReducer()
        assertTrue(reducer.apply(delta("response/fragments", "APPEND", """[{"type":"RESPONSE","id":1,"content":""}]""")))
        val commands = JSONArray().put(JSONObject("""{"p":"0/content","o":"APPEND","v":"A"}""")).put(JSONObject("""{"v":"B"}"""))
        assertTrue(reducer.apply(DeepSeekChatEvent.Delta("response/fragments", "BATCH", commands)))
        assertEquals("AB", reducer.snapshot().responseText)
    }

    @Test fun rejectsUnknownOperationsAndInvalidPathsWithoutCrashing() {
        val reducer = DeepSeekDeltaReducer()
        assertFalse(reducer.apply(delta("response/fragments/0/content", "APPEND", "\"x\"")))
        assertFalse(reducer.apply(delta("response/fragments", "MERGE", """[]""")))
        assertEquals("", reducer.snapshot().responseText)
    }

    @Test fun appendsThroughNegativeIndexLikeServerDeltaPaths() {
        val reducer = DeepSeekDeltaReducer()
        assertTrue(reducer.apply(delta("response/fragments", "APPEND", """[{"type":"RESPONSE","id":1,"content":""}]""")))
        assertTrue(reducer.apply(delta("response/fragments/-1/content", "APPEND", "\"При\"")))
        assertTrue(reducer.apply(delta("response/fragments/-1/content", "APPEND", "\"вет\"")))
        assertEquals("Привет", reducer.snapshot().responseText)
        assertTrue(reducer.apply(delta("response/fragments/-1/content", "SET", "\"Готово\"")))
        assertEquals("Готово", reducer.snapshot().responseText)
    }

    @Test fun replaysRealDeltaSequenceFromServer() {
        val reducer = DeepSeekDeltaReducer()
        val frames = listOf(
            DeepSeekChatEvent.Delta("response", "BATCH", JSONArray().put(JSONObject("""{"p":"fragments","o":"APPEND","v":[{"id":1,"type":"RESPONSE","content":""}]}"""))),
            DeepSeekChatEvent.Delta("response/fragments/-1/content", "APPEND", "hello"),
            DeepSeekChatEvent.Delta("response/fragments/-1/content", "APPEND", " world"),
            DeepSeekChatEvent.Delta("response/fragments", "APPEND", JSONArray().put(JSONObject("""{"id":2,"type":"RESPONSE","content":"!"}""")))
        )
        frames.forEach { assertTrue(reducer.apply(it)) }
        assertEquals("hello world!", reducer.snapshot().responseText)
    }

    @Test fun extractsSearchQueriesAndResults() {
        val reducer = DeepSeekDeltaReducer()
        val searchFragment = """[{"type":"SEARCH","id":1,"queries":[{"query":"deepseek pow"}],"results":[{"title":"Spec","url":"https://example.com"}]}]"""
        assertTrue(reducer.apply(delta("response/fragments", "APPEND", searchFragment)))
        val snap = reducer.snapshot()
        assertTrue(snap.searchSummary.contains("deepseek pow"))
        assertTrue(snap.searchSummary.contains("https://example.com"))
    }

    @Test fun appliesRootSnapshotAndTopLevelPathInheritanceFromLiveStream() {
        val reducer = DeepSeekDeltaReducer()
        val frames = listOf(
            DeepSeekChatEvent.Delta(
                path = null,
                operation = null,
                value = JSONObject("""{"response":{"message_id":2,"parent_id":1,"status":"WIP","fragments":[{"id":1,"type":"RESPONSE","content":"При"}]}}""")
            ),
            DeepSeekChatEvent.Delta("response/fragments/-1/content", "APPEND", "вет"),
            DeepSeekChatEvent.Delta(null, null, "!"),
            DeepSeekChatEvent.Delta(null, null, " Ч"),
            DeepSeekChatEvent.Delta(null, null, "ем"),
            DeepSeekChatEvent.Delta(null, null, " могу"),
            DeepSeekChatEvent.Delta(null, null, " помочь"),
            DeepSeekChatEvent.Delta(null, null, "?"),
            DeepSeekChatEvent.Delta("response/status", "SET", "FINISHED")
        )
        frames.forEach { assertTrue(reducer.apply(it)) }
        assertEquals("Привет! Чем могу помочь?", reducer.snapshot().responseText)
    }

    @Test fun extractsTokenUsageAndBreakdownEvenAfterAppendInheritance() {
        val reducer = DeepSeekDeltaReducer()
        val usageBreakdownJson = """
            {
              "sections": [
                {
                  "items": [
                    {"title": "Input", "quantity": "2,304 tokens"},
                    {"title": "Output", "quantity": "44 tokens"}
                  ]
                }
              ],
              "footer": {
                "progress": 0.3412
              }
            }
        """.trimIndent()
        val frames = listOf(
            DeepSeekChatEvent.Delta(
                path = null,
                operation = null,
                value = JSONObject("""{"response":{"message_id":2,"parent_id":1,"status":"WIP","fragments":[{"id":1,"type":"RESPONSE","content":"Hi"}]}}""")
            ),
            DeepSeekChatEvent.Delta("response/fragments/-1/content", "APPEND", " there"),
            DeepSeekChatEvent.Delta("accumulated_token_usage", null, 3466),
            DeepSeekChatEvent.Delta("usage_breakdown", null, JSONObject(usageBreakdownJson)),
            DeepSeekChatEvent.Delta("response/status", null, "FINISHED")
        )
        frames.forEach { assertTrue(reducer.apply(it)) }
        val snap = reducer.snapshot()
        assertEquals("Hi there", snap.responseText)
        assertEquals("FINISHED", snap.responseStatus)
        assertEquals(3466L, snap.tokenStats.accumulatedTokens)
        assertEquals(2304L, snap.tokenStats.inputTokens)
        assertEquals(44L, snap.tokenStats.outputTokens)
        assertEquals(0.3412f, snap.tokenStats.contextProgress ?: -1f, 0.0001f)
    }

    @Test fun preservesAlternatingThinkSearchAndResponseBlocksInOrder() {
        val reducer = DeepSeekDeltaReducer()
        val frames = listOf(
            delta("response/fragments", "APPEND", """[{"type":"THINK","id":1,"content":"Думаю 1"}]"""),
            delta("response/fragments", "APPEND", """[{"type":"SEARCH","id":2,"queries":[{"query":"Нижневартовск погода"}]}]"""),
            delta("response/fragments", "APPEND", """[{"type":"THINK","id":3,"content":"Анализирую поиск"}]"""),
            delta("response/fragments", "APPEND", """[{"type":"TOOL_SEARCH","id":4,"queries":[{"query":"уточнение"}]}]"""),
            delta("response/fragments", "APPEND", """[{"type":"RESPONSE","id":5,"content":"Сейчас -5."}]""")
        )
        frames.forEach { assertTrue(reducer.apply(it)) }
        val snap = reducer.snapshot()
        assertEquals(5, snap.blocks.size)
        assertEquals(ChatBlockType.THINK, snap.blocks[0].type)
        assertEquals("Думаю 1", snap.blocks[0].text)
        assertEquals(ChatBlockType.SEARCH, snap.blocks[1].type)
        assertTrue(snap.blocks[1].text.contains("Нижневартовск погода"))
        assertEquals(ChatBlockType.THINK, snap.blocks[2].type)
        assertEquals("Анализирую поиск", snap.blocks[2].text)
        assertEquals(ChatBlockType.SEARCH, snap.blocks[3].type)
        assertTrue(snap.blocks[3].text.contains("уточнение"))
        assertEquals(ChatBlockType.RESPONSE, snap.blocks[4].type)
        assertEquals("Сейчас -5.", snap.blocks[4].text)

        val historyJson = """
            {
              "data": {
                "biz_data": {
                  "chat_session": {"id": "s1", "title": "Погода"},
                  "chat_messages": [
                    {
                      "message_id": 10,
                      "parent_id": 9,
                      "role": "ASSISTANT",
                      "status": "FINISHED",
                      "fragments": [
                        {"type": "THINK", "content": "Шаг A"},
                        {"type": "THINK", "content": " + B"},
                        {"type": "SEARCH", "queries": [{"query": "forecast"}]},
                        {"type": "THINK", "content": "Шаг C"},
                        {"type": "RESPONSE", "content": "Ответ"}
                      ]
                    }
                  ]
                }
              }
            }
        """.trimIndent()
        val parsed = ChatHistoryParser.parse(historyJson)
        val msgBlocks = parsed.messages.single().blocks
        assertEquals(4, msgBlocks.size)
        assertEquals(ChatBlockType.THINK, msgBlocks[0].type)
        assertEquals("Шаг A + B", msgBlocks[0].text)
        assertEquals(ChatBlockType.SEARCH, msgBlocks[1].type)
        assertEquals(ChatBlockType.THINK, msgBlocks[2].type)
        assertEquals("Шаг C", msgBlocks[2].text)
        assertEquals(ChatBlockType.RESPONSE, msgBlocks[3].type)
        assertEquals("Ответ", msgBlocks[3].text)
    }

    @Test fun preservesStreamedDraftWhenServerReplacesWithScopeRefusal() {
        val reducer = DeepSeekDeltaReducer()
        val draft = "Этот вопрос относится к сложной исторической и политической теме, которую обсуждают по-разному."
        assertTrue(reducer.apply(delta("response/fragments", "APPEND", """[{"type":"RESPONSE","id":1,"content":"$draft"}]""")))
        assertTrue(
            reducer.apply(
                delta(
                    "response/fragments/-1/content",
                    "SET",
                    "\"Sorry, that's beyond my current scope. Let's talk about something else.\""
                )
            )
        )
        val snap = reducer.snapshot()
        assertEquals(draft, snap.responseText)
        assertTrue(snap.replacedByFilter)
        assertEquals(
            "Sorry, that's beyond my current scope. Let's talk about something else.",
            snap.filterNotice
        )
    }

    @Test fun preservesStreamedDraftWhenServerWipesFragmentsBeforeRefusal() {
        val reducer = DeepSeekDeltaReducer()
        val draft = "Начало развернутого ответа, которое уже успело прилететь на клиент в реальном времени."
        assertTrue(reducer.apply(delta("response/fragments", "APPEND", """[{"type":"RESPONSE","id":1,"content":"$draft"}]""")))
        assertTrue(reducer.apply(delta("response/fragments", "SET", """[]""")))
        assertTrue(
            reducer.apply(
                delta(
                    "response/fragments",
                    "APPEND",
                    """[{"type":"RESPONSE","id":2,"content":"Sorry, that's beyond my current scope. Let's talk about something else."}]"""
                )
            )
        )
        val snap = reducer.snapshot()
        assertEquals(draft, snap.responseText)
        assertTrue(snap.replacedByFilter)
    }

    @Test fun keepsDirectInitialRefusalWhenNoPriorDraftExists() {
        val reducer = DeepSeekDeltaReducer()
        val refusal = "Sorry, that's beyond my current scope. Let's talk about something else."
        assertTrue(reducer.apply(delta("response/fragments", "APPEND", """[{"type":"RESPONSE","id":1,"content":"$refusal"}]""")))
        val snap = reducer.snapshot()
        assertEquals(refusal, snap.responseText)
        assertFalse(snap.replacedByFilter)
    }

    @Test fun inheritsAppendWhenContentPathRepeatsWithoutOperation() {
        val reducer = DeepSeekDeltaReducer()
        val frames = listOf(
            DeepSeekChatEvent.Delta("response/fragments", "APPEND", JSONArray().put(JSONObject("""{"type":"RESPONSE","id":1,"content":"Начало "}"""))),
            DeepSeekChatEvent.Delta("response/fragments/-1/content", "APPEND", "середина "),
            // Path repeated with omitted `o` must inherit APPEND, not reset to SET and wipe prior text.
            DeepSeekChatEvent.Delta("response/fragments/-1/content", null, "отношения"),
            DeepSeekChatEvent.Delta(null, null, " [citation:8]."),
            DeepSeekChatEvent.Delta("response/status", null, "FINISHED")
        )
        frames.forEach { assertTrue(reducer.apply(it)) }
        val snap = reducer.snapshot()
        assertEquals("Начало середина отношения [citation:8].", snap.responseText)
        assertEquals("FINISHED", snap.responseStatus)
    }

    @Test fun inheritsAppendInsideBatchWhenPathRepeatsWithoutOperation() {
        val reducer = DeepSeekDeltaReducer()
        assertTrue(reducer.apply(delta("response/fragments", "APPEND", """[{"type":"RESPONSE","id":1,"content":""}]""")))
        val commands = JSONArray()
            .put(JSONObject("""{"p":"0/content","o":"APPEND","v":"Первая "}"""))
            .put(JSONObject("""{"p":"0/content","v":"вторая"}"""))
        assertTrue(reducer.apply(DeepSeekChatEvent.Delta("response/fragments", "BATCH", commands)))
        assertEquals("Первая вторая", reducer.snapshot().responseText)
    }

    private fun delta(path: String, operation: String, jsonValue: String): DeepSeekChatEvent.Delta =
        DeepSeekChatEvent.Delta(path, operation, JSONObject("""{"value":$jsonValue}""").get("value"))
}

