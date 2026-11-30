package dev.ada.mobile

import java.io.IOException
import java.net.URL
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

enum class Role(val wireName: String) {
    USER("user"), ASSISTANT("assistant")
}

data class Message(val role: Role, val text: String)

interface Assistant {
    suspend fun reply(history: List<Message>): String
}

object DemoAssistant : Assistant {
    override suspend fun reply(history: List<Message>): String =
        "I received your message. Connect Hermes for live replies. Phone actions are still in development."
}

class HermesAssistant(private val endpoint: URL, private val token: String) : Assistant {
    init {
        require(endpoint.protocol == "https" && endpoint.host.isNotBlank() &&
            endpoint.userInfo == null && endpoint.query == null && endpoint.ref == null)
        require(token.isNotBlank() && token.none { it.isWhitespace() })
    }

    override suspend fun reply(history: List<Message>): String = withContext(Dispatchers.IO) {
        val messages = JSONArray().apply {
            history.forEach { message ->
                put(JSONObject().put("role", message.role.wireName).put("content", message.text))
            }
        }
        val payload = JSONObject().put("model", "hermes-agent").put("messages", messages)
        val connection = endpoint.openConnection() as HttpsURLConnection
        try {
            connection.requestMethod = "POST"
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 10_000
            connection.readTimeout = 90_000
            connection.doOutput = true
            connection.setRequestProperty("Authorization", "Bearer $token")
            connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            connection.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
            val status = connection.responseCode
            if (status !in 200..299) throw IOException("HTTP $status")
            val response = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val content = JSONObject(response).getJSONArray("choices").getJSONObject(0)
                .getJSONObject("message").opt("content") as? String
            content?.takeIf { it.isNotBlank() } ?: throw IOException("Empty assistant reply")
        } finally {
            connection.disconnect()
        }
    }
}
