package dev.ada.mobile

import java.io.IOException
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class HermesHistoryTest {
    @Test
    fun normalizesClientSourcesAndHandlesMissingOrUnknownSources() {
        val result = JSONObject()
            .put("scope", "stored")
            .put("next_cursor", "cursor-2")
            .put(
                "sessions",
                JSONArray()
                    .put(JSONObject().put("id", "s1").put("session_id", "s1").put("title", "Ada chat").put("source", "ada"))
                    .put(JSONObject().put("id", "s2").put("session_id", "s2").put("title", "CLI work").put("source", " cli "))
                    .put(JSONObject().put("id", "s3").put("session_id", "s3").put("title", "Desktop").put("source", "gui"))
                    .put(JSONObject().put("id", "s4").put("session_id", "s4").put("title", "Telegram").put("source", "TELEGRAM"))
                    .put(JSONObject().put("id", "s5").put("session_id", "s5").put("title", "").put("preview", "Fallback preview").put("source", JSONObject.NULL))
                    .put(JSONObject().put("id", "s6").put("session_id", "s6").put("source", "mystery_client"))
                    .put(
                        JSONObject()
                            .put("id", "root-7")
                            .put("session_id", "tip-7")
                            .put("resolved_id", "res-7")
                            .put("lineage_root_id", "lin-7")
                            .put("title", "Lineage chat")
                            .put("source", "api_server"),
                    ),
            )

        val page = parseHermesHistoryPage(result)
        assertEquals("cursor-2", page.nextCursor)
        assertEquals(
            listOf("Ada", "CLI", "Desktop", "Telegram", "Unknown source", "Unknown source", "API"),
            page.chats.map { it.source },
        )
        assertEquals("Fallback preview", page.chats[4].title)
        assertEquals("Untitled chat", page.chats[5].title)
        assertEquals(setOf("tip-7", "root-7", "res-7", "lin-7"), page.chats[6].gatewayIds)
    }

    @Test
    fun keepsOnlyUserAndAssistantMessagesInTranscriptPages() {
        val result = JSONObject()
            .put("next_cursor", JSONObject.NULL)
            .put("reset", true)
            .put(
                "rows",
                JSONArray()
                    .put(JSONObject().put("row_kind", "compaction").put("role", "system").put("text", "Summary"))
                    .put(JSONObject().put("row_kind", "message").put("role", "system").put("text", "System prompt"))
                    .put(JSONObject().put("row_kind", "message").put("role", "tool").put("text", "Tool output"))
                    .put(JSONObject().put("row_kind", "message").put("role", "user").put("text", "Hello from CLI"))
                    .put(JSONObject().put("row_kind", "message").put("role", "assistant").put("content", "Hi there")),
            )

        val page = parseHermesTranscriptPage(result)
        assertNull(page.nextCursor)
        assertEquals(true, page.reset)
        assertEquals(
            listOf(
                Message(Role.USER, "Hello from CLI"),
                Message(Role.ASSISTANT, "Hi there"),
            ),
            page.messages,
        )
    }

    @Test
    fun rejectsEmptyOrNonStringHistoryCursors() {
        assertThrows(IOException::class.java) {
            parseHermesHistoryPage(JSONObject().put("sessions", JSONArray()).put("next_cursor", "  "))
        }
        assertThrows(IOException::class.java) {
            parseHermesTranscriptPage(JSONObject().put("rows", JSONArray()).put("next_cursor", 42))
        }
    }
}
