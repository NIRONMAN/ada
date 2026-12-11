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
    fun keepsStoredAliasesForMatchingAndUsesAnUnknownTagForUnrecognizedSources() {
        val result = JSONObject().put(
            "sessions", JSONArray().put(
                JSONObject().put("session_id", "live")
                    .put("id", "row")
                    .put("stored_session_id", "persisted")
                    .put("resolved_id", "resolved")
                    .put("lineage_root_id", "root")
                    .put("title", JSONObject.NULL)
                    .put("source", "unrecognized"),
            ),
        ).put("next_cursor", JSONObject.NULL)

        val page = parseHermesHistoryPage(result)
        assertNull(page.nextCursor)
        assertEquals(
            HermesHistoryChat("live", "Untitled chat", "Unknown source", setOf("live", "row", "persisted", "resolved", "root")),
            page.chats.single(),
        )
    }

    @Test
    fun rejectsMalformedCursorInsteadOfTreatingItAsTheLastPage() {
        assertThrows(IOException::class.java) {
            parseHermesHistoryPage(JSONObject().put("sessions", JSONArray()).put("next_cursor", 7))
        }
    }
}
