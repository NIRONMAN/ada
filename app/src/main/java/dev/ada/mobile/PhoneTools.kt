package dev.ada.mobile

import org.json.JSONArray
import org.json.JSONObject

internal data class PhoneToolResult(val status: String, val message: String, val enabled: Boolean? = null) {
    fun toJson() = JSONObject().put("status", status).put("message", message).put("enabled", enabled)
}

internal class PhoneTools(
    private val flashlight: suspend (Boolean?) -> PhoneToolResult,
    private val timer: suspend (Int) -> PhoneToolResult,
) {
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

    suspend fun execute(name: String, arguments: JSONObject?): PhoneToolResult {
        if (arguments == null) return PhoneToolResult("invalid_arguments", "Pass a JSON object for tool arguments.")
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
        "Use the device result to report the outcome. Do not mention ada_turn."
