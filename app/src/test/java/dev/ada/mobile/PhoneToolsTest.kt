package dev.ada.mobile

import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

class PhoneToolsTest {
    @Test
    fun validatesTimerBeforeDispatchAndPreservesPlatformOutcome() = runTest {
        val dispatched = mutableListOf<Int>()
        val tools = PhoneTools({ error("Unexpected flashlight call") }, { seconds ->
            dispatched += seconds
            when (seconds) {
                1 -> PhoneToolResult("unavailable", "Enable Clock.")
                86_400 -> PhoneToolResult("denied", "Set the timer in Clock.")
                else -> PhoneToolResult("handed_off", "Check Clock.")
            }
        })
        fun duration(value: Any) = JSONObject().put("duration_seconds", value)

        val invalid = listOf(
            null, JSONObject(), duration(JSONObject.NULL), duration("60"), duration(true),
            duration(1.5), duration(0), duration(86_401), duration(60).put("extra", true),
        )
        for (args in invalid) {
            assertEquals("invalid_arguments", tools.execute("set_timer", args).status)
        }
        assertEquals(emptyList<Int>(), dispatched)
        assertEquals("unavailable", tools.execute("set_timer", duration(1)).status)
        assertEquals("handed_off", tools.execute("set_timer", duration(60)).status)
        assertEquals("denied", tools.execute("set_timer", duration(86_400)).status)
        assertEquals(listOf(1, 60, 86_400), dispatched)
    }
}
