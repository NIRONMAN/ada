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
        }, { _, _ -> error("Unexpected alarm call") }, { _, _ -> error("Unexpected reminder call") }, { error("Unexpected camera call") })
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

    @Test
    fun validatesAlarmTimeBeforeHandoff() = runTest {
        val calls = mutableListOf<Pair<Int, Int>>()
        val tools = PhoneTools({ error("Unexpected flashlight") }, { error("Unexpected timer") }, { hour, minute ->
            calls += hour to minute
            PhoneToolResult("handed_off", "Check Clock.")
        }, { _, _ -> error("Unexpected reminder call") }, { error("Unexpected camera call") })
        fun time(hour: Any, minute: Any) = JSONObject().put("hour", hour).put("minute", minute)
        for (args in listOf(time(24, 0), time(7, 60), time(7, -1), time("7", 0),
            time(7.5, 0), time(7, 0).put("repeat", true), JSONObject().put("hour", 7))) {
            assertEquals("invalid_arguments", tools.execute("set_alarm", args).status)
        }
        assertEquals("handed_off", tools.execute("set_alarm", time(0, 0)).status)
        assertEquals("handed_off", tools.execute("set_alarm", time(23, 59)).status)
        assertEquals(listOf(0 to 0, 23 to 59), calls)
    }

    @Test
    fun validatesReminderBeforeDispatchAndPreservesDeviceOutcome() = runTest {
        val calls = mutableListOf<Pair<String, java.time.LocalDateTime>>()
        val tools = PhoneTools(
            { error("Unexpected flashlight") },
            { error("Unexpected timer") },
            { _, _ -> error("Unexpected alarm") },
            { text, time ->
                calls += text to time
                PhoneToolResult("denied", "Enable Ada reminders.")
            },
            { error("Unexpected camera call") },
        )
        fun reminder(text: Any, time: Any) = JSONObject().put("text", text).put("local_datetime", time)
        val validTime = "2028-02-29T08:30"
        for (args in listOf(
            reminder(" ", validTime), reminder(42, validTime), reminder("x".repeat(121), validTime),
            reminder("line\nline", validTime), reminder("Test", "2027-02-29T08:30"),
            reminder("Test", "2028-02-29T24:00"), reminder("Test", "${validTime}Z"),
            reminder("Test", validTime).put("repeat", true), JSONObject().put("text", "Test"),
        )) {
            assertEquals("invalid_arguments", tools.execute("set_reminder", args).status)
        }
        assertEquals(emptyList<Pair<String, java.time.LocalDateTime>>(), calls)
        assertEquals("denied", tools.execute("set_reminder", reminder(" Test ", validTime)).status)
        assertEquals(listOf("Test" to java.time.LocalDateTime.parse(validTime)), calls)
    }

    @Test
    fun opensCameraOnlyWithEmptyArgumentsAndPreservesHandoff() = runTest {
        var calls = 0
        val handoff = PhoneToolResult("handed_off", "Sent the request to Android Camera.")
        val tools = PhoneTools(
            { error("Unexpected flashlight") },
            { error("Unexpected timer") },
            { _, _ -> error("Unexpected alarm") },
            { _, _ -> error("Unexpected reminder") },
            {
                calls++
                handoff
            },
        )
        assertEquals("invalid_arguments", tools.execute("open_camera", null).status)
        assertEquals("invalid_arguments", tools.execute("open_camera", JSONObject().put("capture", true)).status)
        assertEquals(0, calls)
        assertEquals(handoff, tools.execute("open_camera", JSONObject()))
        assertEquals(1, calls)
    }

    @Test
    fun sendsFullCatalogOnlyWhenGatewayCannotArmById() = runTest {
        val tools = PhoneTools(
            { error("Unexpected execution") },
            { error("Unexpected execution") },
            { _, _ -> error("Unexpected execution") },
            { _, _ -> error("Unexpected execution") },
            { error("Unexpected execution") },
        )
        val requests = mutableListOf<JSONObject>()
        val ready = JSONObject().put("ready", true).put("dispatcher", "ada_phone_call").put("catalogLookup", true)
        val first = tools.arm("first") { request ->
            requests += JSONObject(request.toString())
            if (request.has("tools")) ready else JSONObject().put("ready", false)
        }
        val second = tools.arm("second") { request ->
            requests += JSONObject(request.toString())
            ready
        }
        assertEquals(listOf(false, true, false), requests.map { it.has("tools") })
        assertEquals(1, requests.map { it.getString("catalogId") }.distinct().size)
        assertEquals(true, first.orEmpty().contains("set_alarm"))
        assertEquals(true, first.orEmpty().contains("open_camera"))
        assertEquals(false, second.orEmpty().contains("duration_seconds"))
    }
}
