package dev.ada.mobile

import android.content.SharedPreferences
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject

internal data class Persona(
    val id: String,
    val name: String,
    val icon: String,
    val backend: AssistantBackend,
    val prompt: String = "",
) {
    val systemInstruction: String get() = prompt.ifEmpty { ADA_IDENTITY }

    fun toJson() = JSONObject().put("name", name).put("icon", icon)
        .put("backend", backend.name).put("prompt", prompt)

    companion object {
        val defaults = listOf(
            Persona("hermes", "Hermes", "☿", AssistantBackend.HERMES),
            Persona("openclaw", "OpenClaw", "✦", AssistantBackend.OPENCLAW),
        )

        fun parse(json: JSONObject, id: String = UUID.randomUUID().toString()): Persona {
            val name = json.getString("name").trim()
            val icon = json.optString("icon").trim().ifEmpty { name.take(1) }
            val prompt = json.getString("prompt").trim()
            require(name.length in 1..48 && icon.length in 1..12 && prompt.length in 1..4000)
            require(name.none { it.isISOControl() } && icon.none { it.isISOControl() })
            return Persona(id, name, icon, AssistantBackend.valueOf(json.getString("backend")), prompt)
        }
    }
}

internal interface PersonaStore {
    fun load(): List<Persona>
    fun save(personas: List<Persona>)
}

internal class AndroidPersonaStore(private val preferences: SharedPreferences) : PersonaStore {
    override fun load(): List<Persona> = runCatching {
        val entries = JSONArray(preferences.getString("personas", "[]"))
        (0 until entries.length()).map { index ->
            val json = entries.getJSONObject(index)
            Persona.parse(json, UUID.fromString(json.getString("id")).toString())
        }.distinctBy { it.id }
    }.getOrDefault(emptyList())

    override fun save(personas: List<Persona>) {
        val entries = JSONArray()
        personas.forEach { entries.put(it.toJson().put("id", it.id)) }
        check(preferences.edit().putString("personas", entries.toString()).commit())
    }
}
