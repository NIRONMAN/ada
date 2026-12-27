package dev.ada.mobile

import java.io.IOException
import java.net.Proxy
import java.net.URI
import java.util.UUID
import java.util.concurrent.TimeUnit.SECONDS
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

internal open class OpenClawException(message: String) : IOException(message)
internal class OpenClawAuthenticationException : OpenClawException("OpenClaw rejected the Gateway token.")
internal class OpenClawPairingException(requestId: String?) : OpenClawException(
    "Approve Ada in OpenClaw’s device pairing list" +
        (requestId?.let { " (request $it)" } ?: "") + ", then check the connection again.",
)

private class OpenClawTransportException(message: String) : OpenClawException(message)

private class OpenClawRpcException(error: JSONObject?) : OpenClawException(
    when (error?.optString("code")) {
        "FORBIDDEN" -> "OpenClaw denied this request. Check the device’s permissions."
        "UNAVAILABLE" -> "OpenClaw couldn’t handle this request right now. Try again later."
        "INVALID_REQUEST" -> "OpenClaw rejected this request."
        else -> "OpenClaw couldn’t complete this request."
    },
)

internal data class OpenClawToolEvent(val id: String, val name: String, val status: String)

internal class OpenClawAssistant(
    endpoint: String,
    private val token: String,
    private val identity: () -> OpenClawIdentity,
    private val sessionNamespace: String,
    httpClient: OkHttpClient = defaultClient,
    private val systemInstruction: String = ADA_IDENTITY,
    private val phoneTools: PhoneTools? = null,
    private val onConnectionLost: (OpenClawAssistant) -> Unit = {},
) : Assistant, AutoCloseable {
    private val request = Request.Builder().url(validateEndpoint(endpoint)).build()
    private val client = httpClient.newBuilder()
        .followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false)
        .pingInterval(20, SECONDS).apply {
            if (!request.url.isHttps) proxy(Proxy.NO_PROXY)
        }.build()
    private val operations = Mutex()
    @Volatile private var connection: Connection? = null
    private val directChatId = UUID.randomUUID().toString()
    private var directSession: String? = null

    val hasOpenConnection: Boolean get() = connection?.let { it.ready && !it.closed } == true

    init {
        require(token.isNotBlank() && token.none { it.isWhitespace() || it.isISOControl() })
    }

    override suspend fun checkConnection() = withConnection { gateway ->
        gateway.requireMethod("chat.send")
    }

    override suspend fun reply(history: List<Message>, onAccepted: () -> Unit): String =
        replyInSession(history, directChatId, { directSession }, { directSession = it }, onAccepted = onAccepted)
            ?: "OpenClaw finished without a text reply."

    suspend fun replyInSession(
        history: List<Message>,
        localId: String,
        savedSession: () -> String?,
        onSession: (String) -> Unit,
        onText: (String) -> Unit = {},
        onTool: (OpenClawToolEvent) -> Unit = {},
        onPhoneResult: (PhoneToolResult) -> Unit = {},
        onAccepted: () -> Unit,
    ): String? = withConnection { gateway ->
        gateway.requireMethod("chat.send")
        val key = savedSession()?.let(::ownedKey) ?: run {
            val localKey = "$sessionNamespace-$localId"
            val created = gateway.rpc("sessions.create", JSONObject().put("key", localKey)
                .put("idempotencyKey", localKey)
                .put("displayName", history.first().text.lineSequence().first().take(72).ifBlank { "Ada chat" }))
            val canonical = ownedKey(created.getString("key"))
            if (canonical.substringAfterLast(':') != localKey) {
                throw OpenClawException("OpenClaw returned a different session. Ada couldn’t send your message.")
            }
            onSession(canonical)
            canonical
        }
        val prompt = history.last().text + instructionSuffix
        gateway.turn(key, prompt, onText, onTool, onPhoneResult, onAccepted)
    }

    suspend fun listModels(session: String?, refresh: Boolean): HermesModels = withConnection { gateway ->
        val key = session?.let(::ownedKey)
        val params = JSONObject().put("view", "configured").put("refresh", refresh)
        if (key != null) params.put("sessionKey", key)
        val catalog = gateway.rpc("models.list", params)
        val models = catalog.getJSONArray("models").objects().filter { it.opt("manualSelectionAllowed") != false }
            .mapNotNull { row ->
                val provider = row.nonEmptyString("provider") ?: return@mapNotNull null
                val id = row.nonEmptyString("id") ?: return@mapNotNull null
                HermesModel(
                    HermesModelId(provider, id), provider,
                    if (row.opt("available") == false) HermesModelAvailability.UNAVAILABLE else HermesModelAvailability.LISTED,
                )
            }.distinctBy { it.id }.toList()
        val current = if (key != null && gateway.supports("sessions.describe")) {
            gateway.rpc("sessions.describe", JSONObject().put("key", key)).optJSONObject("session")?.openClawModelId()
        } else null
        val defaultRef = catalog.optJSONObject("modelSelectionPolicy")?.nonEmptyString("defaultModel")
        val defaultModel = models.firstOrNull { "${it.id.provider}/${it.id.model}" == defaultRef }?.id
        HermesModels(models, defaultModel, current)
    }

    suspend fun setChatModel(session: String, model: HermesModelId): Boolean = withConnection { gateway ->
        val key = ownedKey(session)
        val result = gateway.rpc("sessions.patch", JSONObject().put("key", key)
            .put("model", "${model.provider}/${model.model}"))
        result.optBoolean("ok") && result.optString("key") == key && result.optJSONObject("resolved")?.openClawModelId() == model
    }

    suspend fun listStoredChats(cursor: String?): HermesHistoryPage = withConnection { gateway ->
        if (!gateway.supports("sessions.list") || !gateway.supports("chat.history")) throw HermesHistoryUnsupported()
        val params = JSONObject().put("search", sessionNamespace).put("limit", CHAT_SESSION_PAGE_SIZE)
            .put("includeDerivedTitles", true).put("sortBy", "activity")
        if (cursor != null) params.put("offset", cursor.toInt())
        val result = gateway.rpc("sessions.list", params)
        val chats = result.getJSONArray("sessions").objects().mapNotNull { row ->
            val key = row.nonEmptyString("key")?.takeIf(::ownsKey) ?: return@mapNotNull null
            val title = row.nonEmptyString("displayName") ?: row.nonEmptyString("derivedTitle") ?: "Ada chat"
            HermesHistoryChat(key, title, "OpenClaw", setOf(key))
        }.toList()
        HermesHistoryPage(chats, result.nextOffset(cursor))
    }

    suspend fun readStoredTranscript(session: String, cursor: String?): HermesTranscriptPage = withConnection { gateway ->
        if (!gateway.supports("chat.history")) throw HermesHistoryUnsupported()
        val params = JSONObject().put("sessionKey", ownedKey(session)).put("limit", 50)
        if (cursor != null) params.put("offset", cursor.toInt())
        val result = gateway.rpc("chat.history", params)
        val messages = result.getJSONArray("messages").objects().mapNotNull { row ->
            if (row.opt("display") == false) return@mapNotNull null
            val role = when (row.optString("role")) {
                "user" -> Role.USER
                "assistant" -> Role.ASSISTANT
                else -> return@mapNotNull null
            }
            val text = row.chatText() ?: return@mapNotNull null
            val display = if (role == Role.USER) text.removeSuffix(instructionSuffix) else text
            display.takeIf { it.isNotBlank() }?.let { Message(role, it) }
        }.toList()
        HermesTranscriptPage(messages, result.nextOffset(cursor), reset = false)
    }

    private val instructionSuffix get() = "\n\nAda’s instructions for this reply: $systemInstruction"

    private fun ownsKey(key: String): Boolean = key.substringAfterLast(':').let {
        it.startsWith("$sessionNamespace-") && sessionIdPattern.matches(it.removePrefix("$sessionNamespace-"))
    }

    private fun ownedKey(key: String): String = key.takeIf(::ownsKey)
        ?: throw OpenClawException("This session is outside the current Ada persona.")

    private suspend fun <T> withConnection(block: suspend (Connection) -> T): T = operations.withLock {
        val active = connection?.takeUnless { it.closed } ?: Connection().also {
            connection = it
            it.socket = client.newWebSocket(request, it)
            if (it.closed) it.socket?.cancel()
        }
        try {
            if (!active.ready) active.connect()
            block(active)
        } catch (failure: CancellationException) {
            active.close()
            throw failure
        } catch (failure: OpenClawTransportException) {
            active.close()
            throw failure
        } catch (_: JSONException) {
            active.close()
            throw OpenClawException("OpenClaw returned an invalid Gateway response.")
        }
    }

    override fun close() {
        val active = connection
        connection = null
        active?.close()
    }

    private inner class Connection : WebSocketListener() {
        private val responses = Channel<JSONObject>(1)
        private val challenge = Channel<JSONObject>(1)
        @Volatile private var pendingId: String? = null
        @Volatile private var activeTurn: TurnEvents? = null
        @Volatile var socket: WebSocket? = null
        @Volatile var ready = false
            private set
        private var methods: Set<String> = emptySet()
        private var subscribedSession: String? = null
        val closed: Boolean get() = stopped.get()
        private val stopped = AtomicBoolean()

        override fun onMessage(webSocket: WebSocket, text: String) {
            val frame = try {
                JSONObject(text)
            } catch (_: JSONException) {
                close()
                return
            }
            when (frame.optString("type")) {
                "res" -> if (frame.optString("id") == pendingId) responses.trySend(frame)
                "event" -> {
                    val event = frame.optString("event")
                    val payload = frame.optJSONObject("payload") ?: return
                    if (!ready && event == "connect.challenge") {
                        challenge.trySend(payload)
                    } else {
                        val turn = activeTurn ?: return
                        if (payload.optString("runId") != turn.id) return
                        val key = payload.nonEmptyString("sessionKey")
                        when (event) {
                            "chat", "session.tool" -> if (key != turn.key) return
                            "agent" -> if (payload.optString("stream") != "tool" || key != null && key != turn.key) return
                            else -> return
                        }
                        if (turn.frames.trySend(frame).isFailure && activeTurn === turn) close()
                    }
                }
            }
        }

        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) = close()
        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) = close()

        fun close() {
            if (!stopped.compareAndSet(false, true)) return
            socket?.cancel()
            challenge.close()
            responses.close()
            activeTurn?.frames?.close()
            if (ready) onConnectionLost(this@OpenClawAssistant)
        }

        suspend fun connect() {
            try {
                val hello = withTimeoutOrNull(30_000L) {
                    val frame = challenge.receiveCatching().getOrNull() ?: throw disconnected()
                    val nonce = frame.nonEmptyString("nonce")
                    val timestamp = frame.opt("ts")
                    if (nonce == null || (timestamp !is Int && timestamp !is Long) || (timestamp as Number).toLong() < 0) {
                        throw OpenClawException("OpenClaw returned an invalid connection challenge.")
                    }
                    val params = withContext(Dispatchers.IO) {
                        identity().connectParams(token, nonce, timestamp.toLong())
                    }
                    rpc("connect", params)
                } ?: throw OpenClawTransportException("OpenClaw didn’t finish connecting in time.")
                if (hello.optString("type") != "hello-ok" || hello.optInt("protocol") != 4) {
                    throw OpenClawException("Ada requires OpenClaw Gateway protocol 4.")
                }
                val auth = hello.getJSONObject("auth")
                val granted = auth.getJSONArray("scopes").strings().toSet()
                if (auth.optString("role") != "operator" || !granted.containsAll(OpenClawIdentity.scopes)) {
                    throw OpenClawException("OpenClaw didn’t grant Ada operator read and write permissions.")
                }
                methods = hello.getJSONObject("features").getJSONArray("methods").strings().toSet()
                ready = true
            } finally {
                if (!ready) close()
            }
        }

        fun supports(method: String): Boolean = method in methods

        fun requireMethod(method: String) {
            if (!supports(method)) throw OpenClawException("This OpenClaw Gateway doesn’t offer this feature.")
        }

        suspend fun rpc(method: String, params: JSONObject): JSONObject {
            if (method != "connect") requireMethod(method)
            val id = UUID.randomUUID().toString()
            val frame = JSONObject().put("type", "req").put("id", id).put("method", method).put("params", params)
            pendingId = id
            return try {
                if (socket?.send(frame.toString()) != true) throw disconnected()
                val response = withTimeoutOrNull(25_000L) {
                    responses.receiveCatching().getOrNull() ?: throw disconnected()
                } ?: throw OpenClawTransportException("OpenClaw didn’t answer the request in time.")
                if (!response.optBoolean("ok")) {
                    val error = response.optJSONObject("error")
                    if (method == "connect") throw connectError(error)
                    throw OpenClawRpcException(error)
                }
                response.getJSONObject("payload")
            } finally {
                pendingId = null
            }
        }

        private suspend fun subscribeToTools(key: String) {
            if (subscribedSession == key || !supports("sessions.messages.subscribe") ||
                !supports("sessions.messages.unsubscribe")
            ) return
            try {
                subscribedSession?.let {
                    rpc("sessions.messages.unsubscribe", JSONObject().put("key", it))
                    subscribedSession = null
                }
                rpc("sessions.messages.subscribe", JSONObject().put("key", key))
                subscribedSession = key
            } catch (_: OpenClawRpcException) {
                // The originating socket can still receive direct agent tool events.
            }
        }

        private suspend fun recoverReply(key: String, runId: String): String? {
            if (!supports("chat.history")) return null
            val params = JSONObject().put("sessionKey", key).put("limit", 50)
            val history = try {
                rpc("chat.history", params).getJSONArray("messages")
            } catch (_: OpenClawTransportException) {
                close()
                return null
            } catch (_: OpenClawRpcException) {
                return null
            } catch (_: JSONException) {
                return null
            }
            return history.objects().filter { row ->
                row.optString("role") == "assistant" && row.opt("display") != false &&
                    row.optJSONObject("__openclaw")?.optString("runId") == runId &&
                    row.optJSONObject("openclawStreamFallback")?.optString("source") != "segment"
            }.mapNotNull { it.chatText()?.takeIf(String::isNotBlank) }.lastOrNull()
        }

        suspend fun turn(
            key: String,
            prompt: String,
            onText: (String) -> Unit,
            onTool: (OpenClawToolEvent) -> Unit,
            onPhoneResult: (PhoneToolResult) -> Unit,
            onAccepted: () -> Unit,
        ): String? {
            subscribeToTools(key)
            val turn = TurnEvents(UUID.randomUUID().toString(), key)
            val phoneInstructions = phoneTools?.takeIf { phoneMethods.all(::supports) }?.arm(turn.id) { params ->
                rpc("ada-phone.arm", params.put("sessionKey", key))
            }
            val phoneTurn = phoneInstructions?.let { JSONObject().put("sessionKey", key).put("turn", turn.id) }
            val reminderInstruction = phoneInstructions ?: REMINDER_OUTCOME_INSTRUCTION.takeIf { phoneTools != null }
            val message = listOfNotNull(prompt, reminderInstruction).joinToString("\n\n")

            activeTurn = turn
            try {
                val ack = rpc("chat.send", JSONObject().put("sessionKey", key).put("message", message)
                    .put("idempotencyKey", turn.id).put("deliver", false))
                if (ack.optString("runId") != turn.id) {
                    throw OpenClawTransportException("OpenClaw returned an unexpected chat run.")
                }
                onAccepted()
                var text = ""
                val completion = withTimeoutOrNull(180_000L) {
                    var finished = false
                    var finalText: String? = null
                    var delivered = false
                    while (!finished) {
                        val frame = if (phoneTurn != null && !delivered) {
                            withTimeoutOrNull(750) { turn.frames.receiveCatching().getOrNull() ?: throw disconnected() }
                        } else turn.frames.receiveCatching().getOrNull() ?: throw disconnected()
                        if (frame == null) {
                            val scope = checkNotNull(phoneTurn)
                            val call = rpc("ada-phone.poll", scope).optJSONObject("call") ?: continue
                            val callId = call.nonEmptyString("callId") ?: continue
                            val outcome = checkNotNull(phoneTools).execute(
                                call.optString("name"), call.optJSONObject("arguments"),
                            )
                            delivered = true
                            onPhoneResult(outcome)
                            rpc("ada-phone.result", JSONObject(scope.toString())
                                .put("callId", callId).put("result", outcome.toJson()))
                            continue
                        }
                        val payload = frame.getJSONObject("payload")
                        if (frame.optString("event") != "chat") {
                            payload.optJSONObject("data")?.toolEvent()?.let(onTool)
                            continue
                        }
                        when (payload.optString("state")) {
                            "delta" -> {
                                val snapshot = payload.optJSONObject("message")?.chatText()
                                val delta = payload.opt("deltaText") as? String
                                text = snapshot ?: if (payload.optBoolean("replace")) delta.orEmpty() else text + delta.orEmpty()
                                onText(text)
                            }
                            "final" -> {
                                finalText = payload.optJSONObject("message")?.chatText()?.takeIf { it.isNotBlank() }
                                finished = true
                            }
                            "aborted" -> throw OpenClawException("OpenClaw stopped the reply. Check the server transcript before sending again.")
                            "error" -> throw OpenClawException("OpenClaw reported a failed reply. Check the server transcript before sending again.")
                        }
                    }
                    CompletedTurn(finalText)
                } ?: throw OpenClawTransportException("OpenClaw didn’t finish the reply in time.")
                activeTurn = null
                return completion.text ?: recoverReply(key, turn.id)
            } catch (_: OpenClawTransportException) {
                throw OpenClawTransportException(
                    "Ada couldn’t confirm the outcome. Check the OpenClaw server transcript before sending again.",
                )
            } finally {
                activeTurn = null
                turn.frames.close()
            }
        }
    }

    private class TurnEvents(val id: String, val key: String) {
        val frames = Channel<JSONObject>(256)
    }

    private data class CompletedTurn(val text: String?)

    companion object {
        private val phoneMethods = listOf("ada-phone.arm", "ada-phone.poll", "ada-phone.result")
        private val defaultClient = OkHttpClient.Builder().connectTimeout(10, SECONDS).build()
        private val sessionIdPattern = Regex("[0-9a-f]{8}-(?:[0-9a-f]{4}-){3}[0-9a-f]{12}")

        fun validateEndpoint(endpoint: String): String {
            val uri = try {
                URI(endpoint)
            } catch (_: java.net.URISyntaxException) {
                throw IllegalArgumentException("Invalid OpenClaw WebSocket URL")
            }
            require(uri.host != null && uri.userInfo == null && uri.rawQuery == null && uri.rawFragment == null)
            require(uri.port == -1 || uri.port in 1..65535)
            require(uri.scheme == "wss" || uri.scheme == "ws" && uri.host == "127.0.0.1")
            return endpoint
        }
    }
}

private fun disconnected() = OpenClawTransportException("Ada couldn’t reach the OpenClaw Gateway.")

private fun connectError(error: JSONObject?): OpenClawException {
    val details = error?.optJSONObject("details")
    return when (details?.optString("code")) {
        "AUTH_TOKEN_MISSING", "AUTH_TOKEN_MISMATCH", "AUTH_TOKEN_NOT_CONFIGURED" -> OpenClawAuthenticationException()
        "PAIRING_REQUIRED", "PAIRING_REJECTED", "PAIRING_EXPIRED" -> OpenClawPairingException(
            details.nonEmptyString("requestId")?.takeIf { it.matches(Regex("[A-Za-z0-9][A-Za-z0-9._:-]{0,127}")) },
        )
        "PROTOCOL_MISMATCH" -> OpenClawException("Ada requires OpenClaw Gateway protocol 4.")
        "AUTH_RATE_LIMITED" -> OpenClawException("OpenClaw limited connection attempts. Wait before checking again.")
        else -> if (error?.optString("code") == "NOT_PAIRED") OpenClawPairingException(null) else OpenClawRpcException(error)
    }
}

private fun JSONArray.objects() = (0 until length()).asSequence().mapNotNull(::optJSONObject)
private fun JSONArray.strings() = (0 until length()).asSequence().mapNotNull { opt(it) as? String }

private fun JSONObject.nextOffset(previous: String?): String? =
    (opt("nextOffset") as? Number)?.toInt()?.takeIf { it > (previous?.toInt() ?: 0) }?.toString()

private fun JSONObject.openClawModelId(): HermesModelId? {
    val provider = nonEmptyString("modelProvider") ?: return null
    val model = nonEmptyString("model") ?: return null
    return HermesModelId(provider, model)
}

private fun JSONObject.chatText(): String? {
    (opt("text") as? String)?.let { return it }
    return when (val content = opt("content")) {
        is String -> content
        is JSONArray -> content.objects().filter { it.optString("type") == "text" }
            .mapNotNull { it.opt("text") as? String }.toList().takeIf { it.isNotEmpty() }?.joinToString("\n")
        else -> null
    }
}

private fun JSONObject.toolEvent(): OpenClawToolEvent? {
    val id = nonEmptyString("toolCallId") ?: return null
    val name = nonEmptyString("name")?.filterNot { it.isISOControl() }?.trim()?.take(80)
        ?.takeIf { it.isNotEmpty() } ?: return null
    val status = when (optString("phase")) {
        "start" -> "Started"
        "update" -> "Progress reported"
        "result" -> when {
            optString("status") == "cancelled" -> "Cancelled"
            opt("isError") == true -> "Reported an error"
            else -> "Returned a result"
        }
        else -> return null
    }
    return OpenClawToolEvent(id, name, status)
}
