package dev.ada.mobile

import java.io.IOException
import java.net.URL
import java.net.HttpURLConnection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

enum class Role(val wireName: String) {
    USER("user"), ASSISTANT("assistant")
}

data class Message(val role: Role, val text: String)

interface Assistant {
    suspend fun checkConnection()
    suspend fun reply(history: List<Message>, onAccepted: () -> Unit = {}): String
}

internal class HermesAuthenticationException : IOException("Hermes rejected the API token")

internal const val ADA_IDENTITY = "You are Ada, the assistant in the Ada Android app. " +
    "Identify yourself to the user as Ada, even if earlier messages or backend context use a different name. " +
    "Answer directly without introducing yourself in routine replies or naming the backend as the assistant."

class HermesAssistant(endpoint: URL, token: String, systemInstruction: String = ADA_IDENTITY) : Assistant by ChatCompletionsAssistant(endpoint, token, "hermes-agent", systemInstruction)

internal class OpenClawAssistant(endpoint: URL, token: String, systemInstruction: String = ADA_IDENTITY) : Assistant by
    ChatCompletionsAssistant(endpoint, token, "openclaw/default", systemInstruction, allowLoopback = true)

private class ChatCompletionsAssistant(
    private val endpoint: URL,
    private val token: String,
    private val model: String,
    private val systemInstruction: String,
    allowLoopback: Boolean = false,
) : Assistant {
    init {
        val local = allowLoopback && endpoint.protocol == "http" && endpoint.host == "127.0.0.1"
        require((endpoint.protocol == "https" || local) && endpoint.host.isNotBlank() &&
            endpoint.userInfo == null && endpoint.query == null && endpoint.ref == null)
        require(token.isNotBlank() && token.none { it.isWhitespace() || it.isISOControl() })
    }

    override suspend fun checkConnection() = withContext(Dispatchers.IO) {
        val models = URL(endpoint, "../models")
        val connection = open(models, timeout = 5_000)
        try {
            val data = JSONObject(readResponse(connection)).getJSONArray("data")
            if (data.length() == 0) throw IOException("No models returned")
        } finally {
            connection.disconnect()
        }
    }

    override suspend fun reply(history: List<Message>, onAccepted: () -> Unit): String = withContext(Dispatchers.IO) {
        val messages = JSONArray().apply {
            put(JSONObject().put("role", "system").put("content", systemInstruction))
            history.forEach { message ->
                put(JSONObject().put("role", message.role.wireName).put("content", message.text))
            }
        }
        val payload = JSONObject().put("model", model).put("messages", messages)
        val connection = open(endpoint, timeout = 90_000)
        try {
            connection.requestMethod = "POST"
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            connection.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
            val response = readResponse(connection)
            val content = JSONObject(response).getJSONArray("choices").getJSONObject(0)
                .getJSONObject("message").opt("content") as? String
            content?.takeIf { it.isNotBlank() } ?: throw IOException("Empty assistant reply")
        } finally {
            connection.disconnect()
        }
    }

    private fun open(url: URL, timeout: Int) = (url.openConnection() as HttpURLConnection).apply {
        instanceFollowRedirects = false
        connectTimeout = minOf(10_000, timeout)
        readTimeout = timeout
        setRequestProperty("Authorization", "Bearer $token")
    }

    private fun readResponse(connection: HttpURLConnection): String {
        val status = connection.responseCode
        if (status == 401 || status == 403) throw HermesAuthenticationException()
        if (status !in 200..299) throw IOException("HTTP $status")
        return connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
    }
}
