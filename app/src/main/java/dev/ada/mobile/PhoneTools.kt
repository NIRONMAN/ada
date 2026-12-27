package dev.ada.mobile

import org.json.JSONArray
import org.json.JSONObject

internal data class PhoneToolResult(val status: String, val message: String, val enabled: Boolean? = null) {
    fun toJson() = JSONObject().put("status", status).put("message", message).put("enabled", enabled)
}

internal class PhoneTools(private val flashlight: suspend (Boolean?) -> PhoneToolResult) {
    fun definitions() = JSONArray().put(JSONObject()
        .put("name", "set_flashlight")
        .put("description", "Toggle the Android flashlight, or explicitly turn it on or off, when the user requests it.")
        .put("parameters", JSONObject().put("type", "object")
            .put("properties", JSONObject().put("enabled", JSONObject().put("type", "boolean").put("description", "True for on, false for off. Omit to toggle.")))
            .put("additionalProperties", false)))

    suspend fun execute(name: String, arguments: JSONObject): PhoneToolResult {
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
        "Use the device result to report the actual state. Do not mention ada_turn."
