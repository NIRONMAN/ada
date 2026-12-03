package dev.ada.mobile

import java.io.IOException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject

internal class HermesRpcRejected : IOException("Hermes rejected the request")

internal class HermesTurnException(message: String, val gatewayResponded: Boolean = true) : IOException(message)

/** A conversation on an authenticated standalone Hermes TUI gateway. */
internal class HermesGatewayAssistant(
    endpoint: String,
    token: String,
    private val httpClient: OkHttpClient = client,
    private val onNotificationRequest: (String) -> Unit = {},
) : Assistant, AutoCloseable {
    private val request = Request.Builder()
        .url(endpoint)
        .header("Authorization", "Bearer $token")
        .build()
    private var connection: Connection? = null
    private var sessionId: String? = null
    private var storedSessionId: String? = null

    init {
        require(request.url.isHttps && request.url.username.isEmpty() &&
            request.url.password.isEmpty() && request.url.query == null && request.url.fragment == null)
        require(token.isNotBlank() && token.none { it.isWhitespace() })
    }

    override suspend fun checkConnection() {
        val probe = Connection()
        try {
            withTimeoutOrNull(8_000) { probe.rpc("runtime.describe") }
                ?: throw IOException("Hermes connection check timed out")
        } finally {
            probe.close()
        }
    }

    override suspend fun reply(history: List<Message>, onAccepted: () -> Unit): String {
        if (connection?.isClosed == true) close()
        val active = connection ?: Connection().also { connection = it }
        try {
            return withTimeoutOrNull(90_000) {
                val id = sessionId ?: attach(active)
                active.prompt(id, history.last().text, onAccepted)
            } ?: throw HermesTurnException("Hermes did not finish the reply in time.", gatewayResponded = false)
        } catch (error: Exception) {
            close()
            throw error
        }
    }

    suspend fun updateNotificationRegistration(params: JSONObject): String {
        val control = Connection()
        try {
            return withTimeoutOrNull(20_000) {
                control.rpc("plugin.ada-notifications.registration", params).getString("status")
            } ?: throw IOException("Hermes registration timed out")
        } finally {
            control.close()
        }
    }

    private suspend fun attach(active: Connection): String {
        val stored = storedSessionId
        val result = if (stored == null) {
            active.rpc("session.create")
        } else {
            active.rpc("session.resume", JSONObject().put("session_id", stored).put("omit_messages", true))
        }
        storedSessionId = result.nonEmptyString("stored_session_id")
            ?: result.nonEmptyString("session_key")
            ?: stored
        return result.getString("session_id").also { sessionId = it }
    }

    override fun close() {
        connection?.close()
        connection = null
        sessionId = null
    }

    private inner class Connection : WebSocketListener() {
        private val frames = Channel<String>(capacity = 256)
        @Volatile
        var isClosed = false
            private set
        private var nextId = 0
        private val socket = httpClient.newWebSocket(request, this)

        override fun onMessage(webSocket: WebSocket, text: String) {
            if (frames.trySend(text).isFailure) webSocket.cancel()
        }

        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
            isClosed = true
            frames.close(IOException("Hermes closed the connection"))
            webSocket.close(code, null)
        }

        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
            isClosed = true
            val error = if (response?.code in setOf(401, 403)) HermesAuthenticationException()
                else IOException("Hermes WebSocket connection failed")
            frames.close(error)
        }

        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
            isClosed = true
            frames.close()
        }

        suspend fun rpc(method: String, params: JSONObject = JSONObject()): JSONObject {
            val id = submit(method, params)
            while (true) {
                val frame = receive()
                if (frame.opt("id") == id) return result(frame)
            }
        }

        suspend fun prompt(session: String, text: String, onAccepted: () -> Unit): String {
            val id = submit("prompt.submit", JSONObject().put("session_id", session).put("text", text))
            var receipt: JSONObject? = null
            var completion: JSONObject? = null
            while (true) {
                val frame = receive()
                if (frame.opt("id") == id) {
                    receipt = result(frame)
                    onAccepted()
                }
                val event = frame.optJSONObject("params")
                if (frame.optString("method") == "event" &&
                    event?.optString("type") == "plugin.ada-notifications.enable_requested" &&
                    event.optString("session_id") == session
                ) {
                    event.optJSONObject("payload")?.nonEmptyString("request_id")?.let(onNotificationRequest)
                }
                if (frame.optString("method") == "event" &&
                    event?.optString("type") == "message.complete" &&
                    event.optString("session_id") == session
                ) {
                    completion = event
                }
                val completed = completion
                if (receipt != null && completed != null) {
                    val admission = receipt.nonEmptyString("admission_id")
                    if (admission != null && completed.nonEmptyString("admission_id") != admission) {
                        completion = null
                        continue
                    }
                    val payload = completed.getJSONObject("payload")
                    if (payload.optString("failure_reason") == "billing") {
                        throw HermesTurnException("Hermes could not reply because its model provider reported a billing issue.")
                    }
                    if (payload.optBoolean("partial") || payload.optString("status") == "error" ||
                        payload.optString("outcome") in setOf("failed", "interrupted", "cancelled")
                    ) throw HermesTurnException("Hermes accepted the message, but the turn failed.")
                    return payload.nonEmptyString("text")
                        ?: throw IOException("Empty assistant reply")
                }
            }
        }

        private fun submit(method: String, params: JSONObject): Int {
            val id = ++nextId
            send(JSONObject().put("id", id).put("method", method).put("params", params))
            return id
        }

        private suspend fun receive(): JSONObject {
            while (true) {
                val frame = JSONObject(frames.receive())
                if (!frame.has("method") || !frame.has("id")) return frame
                send(JSONObject().put("id", frame.get("id")).put(
                    "error", JSONObject().put("code", -32601).put("message", "Unsupported by Ada"),
                ))
            }
        }

        private fun result(frame: JSONObject): JSONObject {
            if (frame.has("error")) throw HermesRpcRejected()
            return frame.getJSONObject("result")
        }

        private fun send(frame: JSONObject) {
            if (!socket.send(frame.put("jsonrpc", "2.0").toString())) {
                throw IOException("Hermes WebSocket is closed")
            }
        }

        fun close() {
            socket.cancel()
            frames.cancel()
        }
    }

    private companion object {
        val client = OkHttpClient.Builder()
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
    }
}

private fun JSONObject.nonEmptyString(key: String): String? =
    (opt(key) as? String)?.takeIf { it.isNotBlank() }
