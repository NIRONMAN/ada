package dev.ada.mobile

import java.io.IOException
import java.util.UUID
import java.util.concurrent.TimeUnit.SECONDS
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

internal class HermesRpcRejected(val code: Int?) : IOException("Hermes rejected the request")

internal class HermesTurnException(
    message: String,
    val gatewayResponded: Boolean = true,
    val modelFailure: HermesModelFailure? = null,
    val model: HermesModelId? = null,
) : IOException(message)

private class HermesTransportException(message: String) : IOException(message)

/** A conversation on an authenticated standalone Hermes TUI gateway. */
internal class HermesGatewayAssistant(
    endpoint: String,
    token: String,
    private val httpClient: OkHttpClient = defaultClient,
    private val onNotificationRequest: (String) -> Unit = {},
    private val onConnectionLost: (HermesGatewayAssistant) -> Unit = {},
    private val systemInstruction: String = ADA_IDENTITY,
    private val phoneTools: PhoneTools? = null,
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
        turn(history, { storedSessionId }, { storedSessionId = it }, onAccepted, {}, {})

    suspend fun replyInSession(
        history: List<Message>,
        savedId: String?,
        onSession: (String) -> Unit,
        onModelStatus: (String) -> Unit = {},
        onPhoneResult: (PhoneToolResult) -> Unit = {},
        onAccepted: () -> Unit,
    ): String = turn(history, { savedId }, onSession, onAccepted, onModelStatus, onPhoneResult)

    private suspend fun turn(
        history: List<Message>,
        savedId: () -> String?,
        onSession: (String) -> Unit,
        onAccepted: () -> Unit,
        onModelStatus: (String) -> Unit,
        onPhoneResult: (PhoneToolResult) -> Unit,
    ): String = conversation.withLock {
        var stored = savedId()
        try {
            withConnection { active, _ ->
                val id = active.sessionId?.takeIf { stored != null && active.storedId == stored }
                    ?: attach(active, stored) {
                        onSession(it)
                        stored = it
                    }
                try {
                    val phoneTurn = phoneTools?.let { tools ->
                        val nonce = UUID.randomUUID().toString()
                        try {
                            active.rpc("$phonePlugin.arm", JSONObject()
                                .put("session_id", id).put("turn", nonce)
                                .put("tools", tools.definitions()), timeout = 8_000)
                                .takeIf { it.optBoolean("ready") }?.let { nonce }
                        } catch (_: HermesRpcRejected) {
                            null
                        }
                    }
                    val instruction = if (phoneTurn == null) systemInstruction else {
                        "$systemInstruction\n${phoneToolInstructions(phoneTurn)}"
                    }
                    active.prompt(id, "${history.last().text}\n\n$instruction", onAccepted,
                        onFallback = onModelStatus, phoneTurn = phoneTurn, onPhoneResult = onPhoneResult)
                } catch (failure: HermesTurnException) {
                    val reason = failure.modelFailure ?: throw failure
                    val failed = failure.model ?: active.attachedModel ?: throw failure
                    val saved = stored ?: throw failure
                    recoverModel(saved, failed, reason, onModelStatus)
                }
            }
        } catch (_: HermesTransportException) {
            throw HermesTurnException("Ada couldn’t reach the server. Your message wasn’t sent.", gatewayResponded = false)
        }
    }

    // Only a transport failure before prompt.submit was queued can reach the retry.
    private suspend fun <T> withConnection(block: suspend (Connection, Long) -> T): T {
        val existing = connection?.takeUnless { it.isClosed }
        if (existing != null) {
            if (!existing.hasRpcResponse) return useConnection(existing, coldRpcTimeout, block)
            try {
                return useConnection(existing, 8_000, block)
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

    suspend fun listModels(session: String?, refresh: Boolean): HermesModels = withControl {
        val catalog = modelOptions(refresh)
        val current = session?.let {
            try {
                rpc("session.info", sessionParams(it), timeout = coldRpcTimeout).modelId()
            } catch (_: HermesRpcRejected) {
                null
            }
        }
        val models = if (current != null && catalog.models.none { it.id == current }) {
            catalog.models + HermesModel(current, current.provider, HermesModelAvailability.UNKNOWN)
        } else catalog.models
        catalog.copy(models = models, currentModel = current)
    }

    suspend fun testModel(model: HermesModelId): HermesModelTest = withControl { probe(model) }

    suspend fun setDefaultModel(model: HermesModelId, confirmCost: Boolean): Boolean = withContext(Dispatchers.IO) {
        val url = request.url.newBuilder().encodedPath("/api/model/set").build()
        val body = model.toJson().put("scope", "main").put("confirm_expensive_model", confirmCost)
        val update = request.newBuilder().url(url)
            .post(body.toString().toRequestBody("application/json".toMediaType())).build()
        // The REST endpoint uses the same HTTPS origin and bearer as the configured socket.
        val client = httpClient.newBuilder().followRedirects(false).followSslRedirects(false)
            .retryOnConnectionFailure(false).callTimeout(30, SECONDS).build()
        client.newCall(update).execute().use { response ->
            if (response.code in setOf(401, 403)) throw HermesAuthenticationException()
            if (!response.isSuccessful) throw IOException("Hermes could not save the default model")
            val result = JSONObject(response.body?.string().orEmpty())
            if (result.optBoolean("confirm_required")) return@withContext false
            if (!result.optBoolean("ok") || result.modelId() != model) {
                throw IOException("Hermes did not confirm the selected default")
            }
            true
        }
    }

    suspend fun setChatModel(session: String, model: HermesModelId, confirmation: String?): HermesModelSwitch =
        conversation.withLock {
            withControl {
                val snapshot = resumeForMutation(session)
                switchModel(snapshot, model, confirmation).also {
                    if (it == HermesModelSwitch.Applied) updateAttachedModel(session, model)
                }
            }
        }

    private suspend fun recoverModel(
        session: String,
        failed: HermesModelId,
        reason: HermesModelFailure,
        onStatus: (String) -> Unit,
    ): Nothing {
        val incident = "${failed.display} ${reason.reason}."
        onStatus("$incident Ada is testing alternatives.")
        val outcome = try {
            withControl {
                val snapshot = resumeForMutation(session)
                val current = snapshot.optJSONObject("info")?.modelId()
                if (current != null && current != failed && current.provider != "auto") {
                    return@withControl "The server now reports ${current.display} for this chat."
                }
                val eligible = modelOptions().models.filter {
                    it.id != failed && it.availability == HermesModelAvailability.LISTED
                }
                val candidates = (eligible.distinctBy { it.id.provider } + eligible)
                    .distinctBy { it.id }.take(maxFallbackProbes)
                val target = candidates.firstOrNull {
                    try {
                        probe(it.id).verified
                    } catch (_: HermesRpcRejected) {
                        false
                    }
                }?.id
                when {
                    target == null -> "Ada couldn’t verify a working alternative from the available model list."
                    switchModel(snapshot, target) == HermesModelSwitch.Applied -> {
                        updateAttachedModel(session, target)
                        "Ada switched this chat from ${failed.display} to ${target.display}."
                    }
                    else -> "${target.display} responded to the test. Select it in Settings if you want to switch."
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            "Ada couldn’t confirm a model switch."
        }
        // A terminal provider error can occur after tool execution. Never replay a real message.
        val notice = "$incident $outcome"
        onStatus(notice)
        throw HermesTurnException(
            "Your message didn’t receive a completed reply. Check whether any requested action happened before sending again.",
        )
    }

    private fun updateAttachedModel(session: String, model: HermesModelId) {
        connection?.takeIf { it.storedId == session }?.attachedModel = model
    }

    private fun sessionParams(id: String) = JSONObject().put("session_id", id)

    private suspend fun Connection.modelOptions(refresh: Boolean = false): HermesModels =
        parseHermesModels(rpc("model.options", JSONObject().put("refresh", refresh)
            .put("include_unconfigured", true), timeout = coldRpcTimeout))

    private suspend fun Connection.resumeForMutation(session: String): JSONObject =
        rpc("session.resume", sessionParams(session).put("omit_messages", true), timeout = coldRpcTimeout)

    private suspend fun Connection.mutate(snapshot: JSONObject, operation: String, payload: JSONObject): JSONObject {
        val params = sessionParams(snapshot.getString("session_id"))
            .put("operation", operation)
            .put("payload", payload)
            .put("request_id", UUID.randomUUID().toString())
            .put("expected_revision", snapshot.getLong("revision"))
            .put("expected_generation", snapshot.getLong("execution_generation"))
        return rpc("session.mutate", params, timeout = coldRpcTimeout)
    }

    private suspend fun Connection.switchModel(
        snapshot: JSONObject,
        model: HermesModelId,
        confirmation: String? = null,
    ): HermesModelSwitch {
        val payload = model.toJson()
        if (confirmation != null) payload.put("confirm", confirmation)
        val result = mutate(snapshot, "model", payload)
        if (result.optString("status") == "confirmation_required" || result.optBoolean("confirm_required")) {
            val token = result.nonEmptyString("confirm") ?: return HermesModelSwitch.Unconfirmed
            return HermesModelSwitch.Confirmation(token)
        }
        return if (result.optString("status") != "deferred" && result.modelId() == model) {
            HermesModelSwitch.Applied
        } else HermesModelSwitch.Unconfirmed
    }

    private suspend fun Connection.probe(model: HermesModelId): HermesModelTest {
        val snapshot = rpc(
            "session.create",
            model.toJson().put("source", "oneshot").put("hidden", true)
                .put("toolsets", JSONArray()).put("safe_mode", true)
                .put("max_turns", 1).put("run_budget", 12),
            timeout = probeTimeout,
        )
        val id = snapshot.getString("session_id")
        try {
            // Safe mode omits Hermes profile prefill, memory, and hooks from the probe.
            val info = snapshot.optJSONObject("info")
            if (info?.optInt("tool_count", -1) != 0 ||
                info.optJSONObject("launch_request")?.optBoolean("safe_mode") != true
            ) {
                return HermesModelTest("Ada couldn’t confirm an isolated model test.")
            }
            var usedFallback = false
            prompt(id, "Reply with OK for this model connection test.", timeout = probeTimeout, isProbe = true) {
                usedFallback = true
            }
            val actual = rpc("session.info", sessionParams(id), timeout = probeTimeout).modelId()
            return if (actual == model && !usedFallback) {
                HermesModelTest("${model.display} responded to the test.", verified = true)
            } else HermesModelTest("Ada couldn’t verify that ${model.display} answered.")
        } catch (failure: HermesTurnException) {
            return HermesModelTest("${model.display} ${failure.modelFailure?.reason ?: "didn’t complete the test"}.")
        } finally {
            withContext(NonCancellable) {
                try {
                    withTimeoutOrNull(5_000L) {
                        mutate(resumeForMutation(id), "delete", JSONObject())
                    }
                } catch (_: IOException) {
                    // A disconnected or still-running probe remains hidden on Hermes.
                } catch (_: JSONException) {
                    // No valid fence was available for removal.
                }
            }
        }
    }

    suspend fun updateNotificationRegistration(params: JSONObject): String =
        notificationRpc("registration", params).getString("status")

    suspend fun updateGoals(params: JSONObject): String =
        notificationRpc("goals", params).getString("status")

    private suspend fun notificationRpc(method: String, params: JSONObject): JSONObject =
        withTimeoutOrNull(coldRpcTimeout) {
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

    private suspend fun attach(active: Connection, stored: String?, onSession: (String) -> Unit): String {
        val result = try {
            if (stored == null) {
                active.rpc("session.create", timeout = sessionRpcTimeout)
            } else {
                active.rpc("session.resume", JSONObject().put("session_id", stored).put("omit_messages", true), sessionRpcTimeout)
            }
        } catch (_: HermesRpcRejected) {
            if (stored == null) throw HermesTurnException("Ada couldn’t start this chat. Your message wasn’t sent.")
            throw HermesTurnException("Ada couldn’t reopen this chat. Its history is still available in Ada.")
        }
        val saved = result.nonEmptyString("stored_session_id")
            ?: result.nonEmptyString("session_key")
            ?: stored
            ?: throw HermesTurnException("Ada couldn’t save this chat because the server didn’t return a session ID.")
        val liveId = result.nonEmptyString("session_id")
            ?: throw HermesTurnException("Ada couldn’t open a live chat session. Your message wasn’t sent.")
        if (saved != stored) onSession(saved)
        active.attachedModel = result.optJSONObject("info")?.modelId()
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
        var attachedModel: HermesModelId? = null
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
                event?.optString("session_id") == waiting.session &&
                (event.optString("type") in turnEvents || event.fallbackText() != null)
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
            withTimeoutOrNull(gatewayUpgradeTimeout) { opened.await() }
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

        suspend fun prompt(
            session: String,
            text: String,
            onAccepted: () -> Unit = {},
            timeout: Long = 90_000L,
            isProbe: Boolean = false,
            onFallback: (String) -> Unit = {},
            phoneTurn: String? = null,
            onPhoneResult: (PhoneToolResult) -> Unit = {},
        ): String {
            try {
                val params = JSONObject().put("session_id", session).put("text", text)
                val id = submit("prompt.submit", params, session)
                var accepted = false
                try {
                    return withTimeoutOrNull(timeout) {
                        awaitReply(id, session, isProbe, onFallback, phoneTurn, onPhoneResult) {
                            accepted = true
                            onAccepted()
                        }
                    } ?: throw HermesTransportException("Hermes reply timed out")
                } catch (_: HermesRpcRejected) {
                    throw HermesTurnException("The server declined this message.")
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
            val status = if (accepted) "Your message was received, but Ada didn’t get a completed reply."
                else "Ada couldn’t confirm whether the server received your message."
            return HermesTurnException(
                "$status Check whether any requested action happened before sending again.",
                gatewayResponded = false,
            )
        }

        private suspend fun awaitReply(
            id: Int,
            session: String,
            isProbe: Boolean,
            onFallback: (String) -> Unit,
            phoneTurn: String?,
            onPhoneResult: (PhoneToolResult) -> Unit,
            onAccepted: () -> Unit,
        ): String {
            var receipt: JSONObject? = null
            var completion: JSONObject? = null
            var fallback: JSONObject? = null
            var phoneCall: Pair<String, PhoneToolResult>? = null
            while (true) {
                val frame = frames.receive()
                if (frame.opt("id") == id) {
                    receipt = result(frame)
                    onAccepted()
                }
                val event = frame.optJSONObject("params")
                if (!isProbe && frame.optString("method") == "event" &&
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
                if (phoneTurn != null && event?.optString("type") == "$phonePlugin.call" &&
                    event.optString("session_id") == session
                ) {
                    val payload = event.optJSONObject("payload")
                    val callId = payload?.nonEmptyString("call_id")
                    if (payload?.optString("turn") == phoneTurn && callId != null) {
                        val prior = phoneCall
                        if (prior == null || prior.first == callId) {
                            val outcome = prior?.second ?: checkNotNull(phoneTools).execute(
                                payload.optString("name"), payload.optJSONObject("arguments") ?: JSONObject(),
                            ).also {
                                phoneCall = callId to it
                                onPhoneResult(it)
                            }
                            val params = JSONObject().put("session_id", session).put("turn", phoneTurn)
                                .put("call_id", callId).put("result", outcome.toJson())
                            val result = JSONObject().put("jsonrpc", "2.0").put("id", ++nextId)
                                .put("method", "$phonePlugin.result").put("params", params)
                            if (!socket.send(result.toString())) throw HermesTransportException("Tool result was not sent")
                        }
                    }
                }
                if (event?.fallbackText() != null) fallback = event
                val admissionId = receipt?.nonEmptyString("admission_id")
                if (admissionId != null && fallback?.nonEmptyString("admission_id") == admissionId) {
                    fallback?.fallbackText()?.let(onFallback)
                    fallback = null
                }
                val completed = completion
                if (receipt != null && completed != null) {
                    val admission = receipt.nonEmptyString("admission_id")
                    if (admission != null && completed.nonEmptyString("admission_id") != admission) {
                        completion = null
                        continue
                    }
                    val payload = completed.getJSONObject("payload")
                    if (payload.optString("status") == "interrupted" ||
                        payload.optString("outcome") in setOf("interrupted", "cancelled")
                    ) throw HermesTurnException("The reply was interrupted before it finished.")
                    HermesModelFailure.from(payload)?.let { reason ->
                        throw HermesTurnException(
                            reason.chatMessage, modelFailure = reason,
                            model = payload.optJSONObject("error_surface")?.modelId(),
                        )
                    }
                    if (payload.optBoolean("partial") || payload.optString("status") == "error" ||
                        payload.optString("outcome") in setOf("failed", "interrupted", "cancelled")
                    ) throw HermesTurnException("Your message was received, but no reply could be completed.")
                    return payload.nonEmptyString("text")
                        ?: throw HermesTurnException("Ada didn’t receive a reply.")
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
        private const val gatewayUpgradeTimeout = 30_000L
        private const val coldRpcTimeout = 30_000L
        private const val sessionRpcTimeout = 30_000L
        private const val probeTimeout = 12_000L
        private const val maxFallbackProbes = 3
        private const val phonePlugin = "plugin.ada-phone"
        private val turnEvents = setOf("message.complete", "plugin.ada-notifications.enable_requested", "$phonePlugin.call")

        val defaultClient: OkHttpClient = OkHttpClient.Builder()
            .followRedirects(false)
            .followSslRedirects(false)
            .readTimeout(15, SECONDS)
            .pingInterval(15, SECONDS)
            .build()
    }
}

private fun JSONObject.fallbackText(): String? =
    if (optString("type") == "status.update" && optJSONObject("payload")?.optString("kind") == "fallback") {
        optJSONObject("payload")?.nonEmptyString("text")
    } else null

internal fun JSONObject.nonEmptyString(key: String): String? =
    (opt(key) as? String)?.takeIf { it.isNotBlank() }
