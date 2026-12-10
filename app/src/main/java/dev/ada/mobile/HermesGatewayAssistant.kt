package dev.ada.mobile

import java.io.IOException
import java.util.concurrent.TimeUnit.SECONDS
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONException
import org.json.JSONObject

internal class HermesRpcRejected(val code: Int?) : IOException("Hermes rejected the request")

internal class HermesTurnException(message: String, val gatewayResponded: Boolean = true) : IOException(message)

private class HermesTransportException(message: String) : IOException(message)

/** A conversation on an authenticated standalone Hermes TUI gateway. */
internal class HermesGatewayAssistant(
    endpoint: String,
    token: String,
    private val httpClient: OkHttpClient = defaultClient,
    private val onNotificationRequest: (String) -> Unit = {},
    private val onConnectionLost: (HermesGatewayAssistant) -> Unit = {},
) : Assistant, AutoCloseable {
    private val request = Request.Builder()
        .url(endpoint)
        .header("Authorization", "Bearer $token")
        .build()
    private val conversation = Mutex()
    @Volatile private var connection: Connection? = null
    private var storedSessionId: String? = null
    val hasOpenConnection: Boolean get() = connection?.isOpen == true

    init {
        require(request.url.isHttps && request.url.username.isEmpty() &&
            request.url.password.isEmpty() && request.url.query == null && request.url.fragment == null)
        require(token.isNotBlank() && token.none { it.isWhitespace() })
    }

    override suspend fun checkConnection(): Unit = conversation.withLock {
        withConnection { active, rpcTimeout ->
            active.rpc("runtime.describe", timeout = rpcTimeout)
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
        var stored = savedId()
        try {
            withConnection { active, rpcTimeout ->
                val id = active.sessionId?.takeIf { stored != null && active.storedId == stored }
                    ?: attach(active, stored, maxOf(rpcTimeout, attachRpcTimeout)) {
                        onSession(it)
                        stored = it
                    }
                active.prompt(id, history.last().text, onAccepted)
            }
        } catch (_: HermesTransportException) {
            throw HermesTurnException("Ada couldn’t connect to Hermes. Your message wasn’t sent.", gatewayResponded = false)
        }
    }

    // Only a transport failure before prompt.submit was queued can reach the retry.
    private suspend fun <T> withConnection(block: suspend (Connection, Long) -> T): T {
        val existing = connection?.takeUnless { it.isClosed }
        if (existing != null) {
            if (!existing.hasRpcResponse) return useConnection(existing, coldRpcTimeout, block)
            try {
                return useConnection(existing, warmRpcTimeout, block)
            } catch (_: HermesTransportException) {
                // The previously usable socket may have died without a close frame.
            }
        }
        close()
        val fresh = Connection().also { connection = it }
        return useConnection(fresh, coldRpcTimeout, block)
    }

    private suspend fun <T> useConnection(active: Connection, rpcTimeout: Long, block: suspend (Connection, Long) -> T): T {
        return try {
            active.awaitOpen()
            block(active, rpcTimeout)
        } catch (failure: IOException) {
            if (failure !is HermesTurnException || !failure.gatewayResponded) close()
            throw failure
        }
    }

    suspend fun updateNotificationRegistration(params: JSONObject): String =
        notificationRpc("registration", params).getString("status")

    suspend fun updateGoals(params: JSONObject): String =
        notificationRpc("goals", params).getString("status")

    private suspend fun notificationRpc(method: String, params: JSONObject): JSONObject =
        withTimeoutOrNull(upgradeTimeout + coldRpcTimeout) {
            withControl { rpc("plugin.ada-notifications.$method", params, timeout = coldRpcTimeout) }
        } ?: throw IOException("Hermes notification request timed out")

    suspend fun listStoredChats(cursor: String?): HermesHistoryPage = withControl {
        if (cursor == null) {
            val capabilities = rpc("runtime.describe", timeout = coldRpcTimeout).optJSONArray("capabilities")
            if (capabilities == null || (0 until capabilities.length()).none {
                    capabilities.optString(it) == "session-list-cursor-v1"
                }) throw HermesHistoryUnsupported()
        }
        val params = JSONObject().put("scope", "stored").put("picker", true).put("limit", CHAT_SESSION_PAGE_SIZE)
        if (cursor != null) params.put("cursor", cursor)
        parseHermesHistoryPage(rpc("session.list", params, timeout = coldRpcTimeout))
    }

    suspend fun readStoredTranscript(id: String, cursor: String?): HermesTranscriptPage = withControl {
        val params = JSONObject().put("session_id", id).put("order", "latest").put("limit", 50)
        if (cursor != null) params.put("cursor", cursor)
        parseHermesTranscriptPage(rpc("session.transcript", params, timeout = coldRpcTimeout))
    }

    private suspend fun <T> withControl(block: suspend Connection.() -> T): T {
        val control = Connection()
        try {
            control.awaitOpen()
            return control.block()
        } finally {
            control.close()
        }
    }

    private suspend fun attach(active: Connection, stored: String?, timeout: Long, onSession: (String) -> Unit): String {
        val result = try {
            if (stored == null) {
                active.rpc("session.create", timeout = timeout)
            } else {
                active.rpc("session.resume", JSONObject().put("session_id", stored).put("omit_messages", true), timeout)
            }
        } catch (_: HermesRpcRejected) {
            if (stored == null) throw HermesTurnException("Hermes couldn’t start this chat. Your message wasn’t sent.")
            throw HermesTurnException("Hermes could not reopen this chat. Its history is still available in Ada.")
        }
        val saved = result.nonEmptyString("stored_session_id")
            ?: result.nonEmptyString("session_key")
            ?: stored
            ?: throw HermesTurnException("Hermes did not return a session ID for saving this chat.")
        val liveId = result.nonEmptyString("session_id")
            ?: throw HermesTurnException("Hermes didn’t return a live chat session. Your message wasn’t sent.")
        if (saved != stored) onSession(saved)
        active.storedId = saved
        active.sessionId = liveId
        return liveId
    }

    override fun close() {
        val previous = connection
        connection = null
        previous?.close()
    }

    private data class Exchange(val id: Int, val session: String?)

    private inner class Connection : WebSocketListener() {
        private val opened = CompletableDeferred<Unit>()
        private val frames = Channel<JSONObject>(capacity = 256)
        @Volatile private var exchange: Exchange? = null
        @Volatile
        var isClosed = false
            private set
        val isOpen: Boolean get() = opened.isCompleted && !isClosed
        var hasRpcResponse = false
            private set
        var sessionId: String? = null
        var storedId: String? = null
        private var nextId = 0
        private val socket = httpClient.newWebSocket(request, this)

        override fun onOpen(webSocket: WebSocket, response: Response) {
            opened.complete(Unit)
        }

        override fun onMessage(webSocket: WebSocket, text: String) {
            val frame = try {
                JSONObject(text)
            } catch (_: JSONException) {
                return
            }
            val method = frame.optString("method")
            if (method.isNotEmpty() && frame.has("id")) {
                webSocket.send(JSONObject().put("jsonrpc", "2.0").put("id", frame.get("id")).put(
                    "error", JSONObject().put("code", -32601).put("message", "Unsupported by Ada"),
                ).toString())
                return
            }
            val waiting = exchange ?: return
            val event = frame.optJSONObject("params")
            val isTurnEvent = method == "event" && waiting.session != null &&
                event?.optString("session_id") == waiting.session && event.optString("type") in turnEvents
            val relevant = frame.opt("id") == waiting.id || isTurnEvent
            if (relevant && frames.trySend(frame).isFailure && !isClosed) {
                disconnect(HermesTransportException("Too many pending Hermes replies"))
                webSocket.cancel()
            }
        }

        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
            disconnect(HermesTransportException("Hermes closed the connection"))
            webSocket.close(code, null)
        }

        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
            val error = if (response?.code in setOf(401, 403)) HermesAuthenticationException()
                else HermesTransportException("Hermes WebSocket connection failed")
            disconnect(error)
        }

        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
            disconnect(HermesTransportException("Hermes closed the connection"))
        }

        private fun disconnect(error: IOException) {
            isClosed = true
            opened.completeExceptionally(error)
            val firstClose = frames.close(error)
            if (firstClose && connection === this) {
                onConnectionLost(this@HermesGatewayAssistant)
            }
        }

        suspend fun awaitOpen() {
            withTimeoutOrNull(upgradeTimeout) { opened.await() }
                ?: throw HermesTransportException("Hermes WebSocket upgrade timed out")
        }

        suspend fun rpc(method: String, params: JSONObject = JSONObject(), timeout: Long): JSONObject {
            try {
                val id = submit(method, params)
                return withTimeoutOrNull(timeout) {
                    var frame = frames.receive()
                    while (frame.opt("id") != id) frame = frames.receive()
                    result(frame)
                } ?: throw HermesTransportException("Hermes RPC timed out")
            } finally {
                exchange = null
            }
        }

        suspend fun prompt(session: String, text: String, onAccepted: () -> Unit): String {
            try {
                // TUI RPC takes prompt text, so apply Ada’s identity on every turn, including resumed chats.
                val params = JSONObject().put("session_id", session).put("text", "$text\n\n$ADA_IDENTITY")
                val id = submit("prompt.submit", params, session)
                var accepted = false
                try {
                    return withTimeoutOrNull(90_000) {
                        awaitReply(id, session) {
                            accepted = true
                            onAccepted()
                        }
                    } ?: throw HermesTransportException("Hermes reply timed out")
                } catch (_: HermesRpcRejected) {
                    throw HermesTurnException("Hermes declined this message.")
                } catch (_: HermesTransportException) {
                    throw unconfirmedReply(accepted)
                } catch (_: JSONException) {
                    throw unconfirmedReply(accepted)
                }
            } finally {
                exchange = null
            }
        }

        private fun unconfirmedReply(accepted: Boolean): HermesTurnException {
            val status = if (accepted) "Hermes received your message, but Ada didn’t get a completed reply."
                else "Ada couldn’t confirm whether Hermes received your message."
            return HermesTurnException(
                "$status Check whether any requested action happened before sending again.",
                gatewayResponded = false,
            )
        }

        private suspend fun awaitReply(id: Int, session: String, onAccepted: () -> Unit): String {
            var receipt: JSONObject? = null
            var completion: JSONObject? = null
            while (true) {
                val frame = frames.receive()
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
                    if (payload.optString("failure_reason") == "rate_limit") {
                        throw HermesTurnException("The model provider hit its rate or usage limit. Try again later.")
                    }
                    if (payload.optBoolean("partial") || payload.optString("status") == "error" ||
                        payload.optString("outcome") in setOf("failed", "interrupted", "cancelled")
                    ) throw HermesTurnException("Your message was received, but no reply could be completed.")
                    return payload.nonEmptyString("text")
                        ?: throw HermesTurnException("Hermes completed this turn without a reply.")
                }
            }
        }

        private fun submit(method: String, params: JSONObject, session: String? = null): Int {
            val id = ++nextId
            val frame = JSONObject().put("jsonrpc", "2.0").put("id", id).put("method", method).put("params", params)
            exchange = Exchange(id, session)
            if (isClosed || !socket.send(frame.toString())) throw HermesTransportException("Hermes WebSocket is closed")
            return id
        }

        private fun result(frame: JSONObject): JSONObject {
            hasRpcResponse = true
            if (frame.has("error")) throw HermesRpcRejected(
                (frame.optJSONObject("error")?.opt("code") as? Number)?.toInt(),
            )
            return frame.getJSONObject("result")
        }

        fun close() {
            disconnect(HermesTransportException("Ada closed the Hermes connection"))
            socket.cancel()
        }
    }

    companion object {
        private const val upgradeTimeout = 15_000L
        private const val coldRpcTimeout = 30_000L
        private const val warmRpcTimeout = 8_000L
        private const val attachRpcTimeout = 30_000L
        private val turnEvents = setOf("message.complete", "plugin.ada-notifications.enable_requested")

        val defaultClient: OkHttpClient = OkHttpClient.Builder()
            .followRedirects(false)
            .followSslRedirects(false)
            .readTimeout(15, SECONDS)
            .pingInterval(15, SECONDS)
            .build()
    }
}

internal fun JSONObject.nonEmptyString(key: String): String? =
    (opt(key) as? String)?.takeIf { it.isNotBlank() }
