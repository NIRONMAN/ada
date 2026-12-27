package dev.ada.mobile

import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.util.UUID

internal data class PhoneToolResult(val status: String, val message: String, val enabled: Boolean? = null) {
    fun toJson() = JSONObject().put("status", status).put("message", message).put("enabled", enabled)
}

internal class PhoneTools(
    private val flashlight: suspend (Boolean?) -> PhoneToolResult,
    private val timer: suspend (Int) -> PhoneToolResult,
    private val alarm: suspend (Int, Int) -> PhoneToolResult,
    private val reminder: suspend (String, LocalDateTime) -> PhoneToolResult,
    private val camera: suspend () -> PhoneToolResult,
) {
    private val catalogId = UUID.randomUUID().toString()

    suspend fun arm(turn: String, request: suspend (JSONObject) -> JSONObject): String? {
        val params = JSONObject().put("turn", turn).put("dispatcher", "ada_phone_call")
            .put("catalogId", catalogId)
        var response = request(params)
        if (!response.optBoolean("ready")) {
            response = request(params.put("tools", definitions()))
        }
        if (!response.optBoolean("ready")) return null
        if (response.optString("dispatcher") != "ada_phone_call") return phoneToolInstructions(turn)

        val tools = definitions()
        val localTime = LocalDateTime.now().format(reminderDateTimeFormat)
        val toolContext = "The phone’s current local date and time is $localTime. " +
            "For reminders, ask for missing or ambiguous details and schedule only on an explicit request. " +
            PHONE_OUTCOME_INSTRUCTIONS
        if (!response.optBoolean("catalogLookup")) {
            return "For explicit phone actions, call ada_phone_call with ada_turn $turn and the exact tool name. " +
                "Use arguments_json to pass a JSON object string following this Ada catalog: $tools. " +
                "Report the device result and keep ada_turn private. $toolContext"
        }
        val names = (0 until tools.length()).joinToString { tools.getJSONObject(it).getString("name") }
        return "For explicit phone actions, use ada_phone_call with ada_turn $turn. Available Ada tools: $names. " +
            "Call with arguments_json set to an empty string to read the selected tool’s schema. " +
            "Then pass a JSON object string to execute it. Ask if details are ambiguous. " +
            "Report the device result and keep ada_turn private. $toolContext"
    }

    fun definitions() = JSONArray().put(JSONObject()
        .put("name", "set_flashlight")
        .put("description", "Toggle the Android flashlight, or explicitly turn it on or off, when the user requests it.")
        .put("parameters", JSONObject().put("type", "object")
            .put("properties", JSONObject().put("enabled", JSONObject().put("type", "boolean").put("description", "True for on, false for off. Omit to toggle.")))
            .put("additionalProperties", false)))

        .put(JSONObject()
            .put("name", "set_timer")
            .put("description", "Hand off an explicitly requested timer to Android Clock.")
            .put("parameters", JSONObject().put("type", "object")
                .put("properties", JSONObject().put("duration_seconds", JSONObject()
                    .put("type", "integer").put("minimum", 1).put("maximum", 86_400)))
                .put("required", JSONArray().put("duration_seconds"))
                .put("additionalProperties", false)))

        .put(JSONObject()
            .put("name", "set_alarm")
            .put("description", "Hand off an explicit one-time alarm for the next occurrence of a local time to Android Clock. Direct users to Clock for dates, repeating alarms, labels, and edits.")
            .put("parameters", JSONObject().put("type", "object")
                .put("properties", JSONObject()
                    .put("hour", JSONObject().put("type", "integer").put("minimum", 0).put("maximum", 23))
                    .put("minute", JSONObject().put("type", "integer").put("minimum", 0).put("maximum", 59)))
                .put("required", JSONArray().put("hour").put("minute"))
                .put("additionalProperties", false)))

        .put(JSONObject()
            .put("name", "set_reminder")
            .put("description", "Schedule one Ada notification when explicitly requested. Ask for missing or ambiguous text, date, or time. Delivery can be delayed by Android.")
            .put("parameters", JSONObject().put("type", "object")
                .put("properties", JSONObject()
                    .put("text", JSONObject().put("type", "string").put("minLength", 1).put("maxLength", 120))
                    .put("local_datetime", JSONObject().put("type", "string")
                        .put("description", "Future date and time on the phone in YYYY-MM-DDTHH:mm format, without a time zone.")))
                .put("required", JSONArray().put("text").put("local_datetime"))
                .put("additionalProperties", false)))

        .put(JSONObject()
            .put("name", "open_camera")
            .put("description", "Open Android Camera only when the user explicitly asks to open it. The user controls capture and sharing.")
            .put("parameters", JSONObject().put("type", "object")
                .put("properties", JSONObject())
                .put("additionalProperties", false)))

    suspend fun execute(name: String, arguments: JSONObject?): PhoneToolResult {
        if (arguments == null) return PhoneToolResult("invalid_arguments", "Pass a JSON object for tool arguments.")
        if (name == "open_camera") {
            if (arguments.length() != 0) {
                return PhoneToolResult("invalid_arguments", "Pass an empty JSON object to open Camera.")
            }
            return camera()
        }
        if (name == "set_reminder") {
            val text = (arguments.opt("text") as? String)?.trim()
            val localDateTime = parseReminderDateTime(arguments.opt("local_datetime") as? String)
            if (arguments.length() != 2 || text.isNullOrEmpty() || text.length > 120 ||
                text.any { it.isISOControl() } || localDateTime == null
            ) {
                return PhoneToolResult("invalid_arguments", "Pass reminder text (1 to 120 characters on one line) and local_datetime in YYYY-MM-DDTHH:mm format.")
            }
            return reminder(text, localDateTime)
        }
        if (name == "set_alarm") {
            val hour = (arguments.opt("hour") as? Number)?.toDouble()
            val minute = (arguments.opt("minute") as? Number)?.toDouble()
            if (arguments.length() != 2 || hour == null || minute == null ||
                hour !in 0.0..23.0 || minute !in 0.0..59.0 || hour % 1 != 0.0 || minute % 1 != 0.0
            ) {
                return PhoneToolResult("invalid_arguments", "Pass whole numbers for hour (0 to 23) and minute (0 to 59).")
            }
            return alarm(hour.toInt(), minute.toInt())
        }
        if (name == "set_timer") {
            val seconds = (arguments.opt("duration_seconds") as? Number)?.toDouble()
            if (arguments.length() != 1 || seconds == null ||
                seconds !in 1.0..86_400.0 || seconds % 1 != 0.0
            ) {
                return PhoneToolResult("invalid_arguments", "Pass duration_seconds as a whole number from 1 to 86400.")
            }
            return timer(seconds.toInt())
        }
        if (name != "set_flashlight") return PhoneToolResult("unsupported", "This phone tool is unavailable.")
        val enabled = arguments.opt("enabled")
        if (arguments.length() != 0 && (arguments.length() != 1 || enabled !is Boolean)) {
            return PhoneToolResult("invalid_arguments", "Pass a boolean enabled value, or omit it to toggle.")
        }
        return flashlight(enabled as? Boolean)
    }
}

internal fun phoneToolInstructions(turn: String): String =
    "For an explicit flashlight request, call set_flashlight with ada_turn $turn. " +
        "Pass enabled for explicit on/off, or omit enabled for a toggle. " +
        "For an explicit timer request with a duration, call set_timer with ada_turn $turn and duration_seconds as a whole number from 1 to 86400. " +
        "For a timer handoff, say the request was sent to Android Clock and ask the user to check Clock. " +
        "For an explicit one-time alarm at the next occurrence of a local time, call set_alarm with ada_turn $turn, a 24-hour hour and a minute. " +
        "Ask for clarification if the time is ambiguous. For an explicit date, repeat schedule, label, or alarm edit, direct the user to Clock. " +
        "After an alarm handoff, ask the user to check Clock. " +
        "Use the device result to report the outcome. Do not mention ada_turn. " +
        PHONE_OUTCOME_INSTRUCTIONS

internal const val PHONE_OUTCOME_INSTRUCTIONS =
    "For an Ada reminder, use set_reminder through the Ada phone dispatcher. Never use a server scheduler " +
        "for an Ada reminder. Say you couldn’t confirm scheduling on the phone if the Ada tool or device result is missing. " +
        "Use open_camera through the Ada phone dispatcher only if the user explicitly asks to open Camera. " +
        "If the user asks Ada to capture or share media, explain that they control those actions in Camera. " +
        "For Camera, report the device result as written. For handed_off, say the request was sent to Android Camera. " +
        "The handoff does not confirm Camera is visible or a photo was taken or shared. " +
        "If the tool or device result is missing, say you couldn’t confirm the handoff."

internal val reminderDateTimeFormat: DateTimeFormatter =
    DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm", java.util.Locale.ROOT)
        .withResolverStyle(java.time.format.ResolverStyle.STRICT)

private fun parseReminderDateTime(value: String?): LocalDateTime? {
    if (value == null || value.length != 16) return null
    return try {
        LocalDateTime.parse(value, reminderDateTimeFormat)
    } catch (_: DateTimeParseException) {
        null
    }
}
