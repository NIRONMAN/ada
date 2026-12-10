package dev.ada.mobile

import java.io.IOException
import java.util.concurrent.TimeUnit.SECONDS
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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
    private val conversation = Mutex()
    private var connection: Connection? = null
    private var storedSessionId: String? = null

    init {
        require(request.url.isHttps && request.url.username.isEmpty() &&
            request.url.password.isEmpty() && request.url.query == null && request.url.fragment == null)
        require(token.isNotBlank() && token.none { it.isWhitespace() })
    }

    override suspend fun checkConnection(): Unit = conversation.withLock {
        val active = activeConnection()
        try {
            withTimeoutOrNull(25_000) { active.rpc("runtime.describe") }
                ?: throw IOException("Hermes connection check timed out")
        } catch (error: Exception) {
            close()
            throw error
        }
    }

    override suspend fun reply(history: List<Message>, onAccepted: () -> Unit): String =
        turn(history, { storedSessionId }, { storedSessionId = it }, onAccepted)

    suspend fun replyInSession(
        history: List<Message>,
        savedId: String?,
        onSession: (String) -> Unit,
        onAccepted: () -> Unit,
    ): String = turn(history, { savedId }, onSession, onAccepted)

    private suspend fun turn(
        history: List<Message>,
        savedId: () -> String?,
        onSession: (String) -> Unit,
        onAccepted: () -> Unit,
    ): String = conversation.withLock {
        val active = activeConnection()
        try {
            withTimeoutOrNull(90_000) {
                val stored = savedId()
                val id = active.sessionId?.takeIf { stored != null && active.storedId == stored }
                    ?: attach(active, stored, onSession)
                active.prompt(id, history.last().text, onAccepted)
            } ?: throw HermesTurnException("The reply timed out.", gatewayResponded = false)
        } catch (error: Exception) {
            if (error !is HermesTurnException || !error.gatewayResponded) close()
            throw error
        }
    }

    private fun activeConnection(): Connection {
        if (connection?.isClosed == true) close()
        return connection ?: Connection().also { connection = it }
    }

    suspend fun updateNotificationRegistration(params: JSONObject): String =
        notificationRpc("registration", params).getString("status")

    suspend fun updateGoals(params: JSONObject): String =
        notificationRpc("goals", params).getString("status")

    private suspend fun notificationRpc(method: String, params: JSONObject): JSONObject {
        val control = Connection()
        try {
            return withTimeoutOrNull(20_000) {
                control.rpc("plugin.ada-notifications.$method", params)
            } ?: throw IOException("Hermes notification request timed out")
        } finally {
            control.close()
        }
    }

    private suspend fun attach(active: Connection, stored: String?, onSession: (String) -> Unit): String {
        val result = try {
            if (stored == null) {
                active.rpc("session.create")
            } else {
                active.rpc("session.resume", JSONObject().put("session_id", stored).put("omit_messages", true))
            }
        } catch (error: HermesRpcRejected) {
            if (stored == null) throw error
            throw HermesTurnException("Hermes could not reopen this chat. Its history is still available in Ada.")
        }
        val saved = result.nonEmptyString("stored_session_id")
            ?: result.nonEmptyString("session_key")
            ?: stored
            ?: throw HermesTurnException("Hermes did not return a session ID for saving this chat.")
        if (saved != stored) onSession(saved)
        active.storedId = saved
        return result.getString("session_id").also { active.sessionId = it }
    }

    override fun close() {
        connection?.close()
        connection = null
    }

    private inner class Connection : WebSocketListener() {
        private val frames = Channel<String>(capacity = 256)
        @Volatile
        var isClosed = false
            private set
        var sessionId: String? = null
        var storedId: String? = null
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
            // TUI RPC takes prompt text. Scope the identity to this Ada turn, including in resumed chats.
            val params = JSONObject().put("session_id", session).put("text", "$text\n\n$ADA_IDENTITY")
            val id = submit("prompt.submit", params)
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
                        throw HermesTurnException("The model provider reported a billing issue. Your message did not receive a reply.")
                    }
                    if (payload.optBoolean("partial") || payload.optString("status") == "error" ||
                        payload.optString("outcome") in setOf("failed", "interrupted", "cancelled")
                    ) throw HermesTurnException("Your message was received, but no reply could be completed.")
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
            .pingInterval(15, SECONDS)
            .build()
    }
}

private fun JSONObject.nonEmptyString(key: String): String? =
    (opt(key) as? String)?.takeIf { it.isNotBlank() }
