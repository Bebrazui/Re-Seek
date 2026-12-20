package com.example.deepseekclient.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class LocalChatCacheStoreTest {
    @Test
    fun savesLoadsOfflineHistoryMirrorsMarkdownAndBuildsIndex() {
        val dir = Files.createTempDirectory("reseek_chats_test").toFile()
        try {
            val store = LocalChatCacheStore(dir)
            val sess = ChatSession(
                id = "sess-42",
                title = "Тест\tофлайн",
                currentMessageId = 2,
                modelType = "default",
                ttlSeconds = null,
                pinned = true,
                updatedAt = 1700000100.0
            )
            val raw = """
                {
                  "code": 0,
                  "data": {
                    "biz_data": {
                      "chat_session": {
                        "id": "sess-42",
                        "title": "Тест\tофлайн",
                        "current_message_id": 2,
                        "model_type": "default",
                        "pinned": true,
                        "updated_at": 1700000100.0
                      },
                      "chat_messages": [
                        {"message_id": 1, "parent_id": null, "role": "USER", "content": "Привет", "status": "FINISHED"},
                        {"message_id": 2, "parent_id": 1, "role": "ASSISTANT", "content": "Работает офлайн", "status": "FINISHED"}
                      ]
                    }
                  }
                }
            """.trimIndent()
            val turns = listOf(
                IndexedMessageSnippet(fromUser = true, text = "Привет"),
                IndexedMessageSnippet(fromUser = false, text = "Работает офлайн")
            )

            store.saveRawHistory(sess, raw, turns)

            val loadedSessions = store.loadSessions()
            assertEquals(1, loadedSessions.size)
            assertEquals("sess-42", loadedSessions[0].id)

            val loadedHistory = store.loadHistory("sess-42")
            assertNotNull(loadedHistory)
            assertEquals(2, loadedHistory!!.messages.size)
            assertEquals("Работает офлайн", loadedHistory.messages[1].content)

            val md = File(dir, "sess-42.md")
            assertTrue(md.isFile)
            val mdText = md.readText(Charsets.UTF_8)
            assertTrue(mdText.contains("## User\nПривет"))
            assertTrue(mdText.contains("## Assistant\nРаботает офлайн"))

            val indexText = File(dir, "index.tsv").readText(Charsets.UTF_8)
            assertTrue(indexText.contains("sess-42\t1700000100\t1\tТест офлайн\tsess-42.md"))

            assertTrue(store.hasFreshRaw(sess))
            assertFalse(store.hasFreshRaw(sess.copy(currentMessageId = 3)))

            store.removeSession("sess-42")
            assertNull(store.loadHistory("sess-42"))
            assertTrue(store.loadSessions().isEmpty())
            assertFalse(md.exists())
        } finally {
            dir.deleteRecursively()
        }
    }
}
