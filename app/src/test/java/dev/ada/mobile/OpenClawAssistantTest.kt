package dev.ada.mobile

import java.security.KeyFactory
import java.security.MessageDigest
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import java.util.UUID
import java.util.concurrent.LinkedBlockingQueue
import kotlinx.coroutines.runBlocking
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenClawAssistantTest {
    @Test
    fun authenticatesWithAStableIdentityAndShowsPairingAndTokenErrors() = withFixture {
        socket { ws, req ->
            assertEquals("connect", req.getString("method"))
            verifySignature(req)
            reject(ws, req, "NOT_PAIRED", "PAIRING_REQUIRED", "fixture-request")
            ws.close(1008, "fixture")
        }
        socket { ws, req ->
            assertEquals("connect", req.getString("method"))
            verifySignature(req)
            reject(ws, req, "INVALID_REQUEST", "AUTH_TOKEN_MISMATCH")
        }
        socket { ws, req -> hello(ws, req) }
        val client = assistant()
        val pairing = assertThrows(OpenClawPairingException::class.java) { runBlocking { client.checkConnection() } }
        assertTrue(pairing.message.orEmpty().contains("fixture-request"))
        assertThrows(OpenClawAuthenticationException::class.java) { runBlocking { client.checkConnection() } }
        runBlocking { client.checkConnection() }
        assertTrue(client.hasOpenConnection)
        assertEquals(1, deviceIds.toSet().size)
        assertEquals(3, deviceIds.size)
        repeat(3) { assertNull(server.takeRequest().getHeader("Authorization")) }
    }

    @Test
    fun streamsSnapshotsAppendsAndReplacementsAndReportsOnlyItsOwnToolLifecycle() = withFixture {
        socket { ws, req ->
            when (req.getString("method")) {
                "connect" -> hello(ws, req)
                "sessions.create" -> createSession(ws, req)
                "chat.send" -> {
                    val params = req.getJSONObject("params")
                    val key = params.getString("sessionKey")
                    val run = params.getString("idempotencyKey")
                    assertEquals("New turn\n\nAda’s instructions for this reply: Be concise.", params.getString("message"))
                    assertFalse(params.getBoolean("deliver"))
                    chat(ws, "other-run", key, "final", textMessage("Unrelated"))
                    chat(ws, run, key, "delta", textMessage("He"), "He")
                    answer(ws, req, JSONObject().put("runId", run).put("status", "started"))
                    chat(ws, run, key, "delta", delta = "llo")
                    chat(ws, run, "$key-other", "delta", delta = "Unrelated")
                    chat(ws, run, key, "delta", delta = "", replace = true)
                    tool(ws, run, key, "start")
                    tool(ws, "other-run", key, "result")
                    tool(ws, run, key, "update")
                    tool(ws, run, key, "result", error = true)
                    chat(ws, run, key, "delta", delta = "World")
                    chat(ws, run, key, "final", textMessage("World!"))
                }
                else -> error("Unexpected method")
            }
        }
        val updates = mutableListOf<String>()
        val tools = mutableListOf<OpenClawToolEvent>()
        val callbacks = mutableListOf<String>()
        val assistant = assistant()
        val reply = runBlocking {
            assistant.replyInSession(
                listOf(Message(Role.USER, "Old turn"), Message(Role.USER, "New turn")), localId,
                { null }, { callbacks.add(it) }, onText = updates::add, onTool = tools::add,
                onAccepted = { callbacks.add("accepted") },
            )
        }
        assertEquals("World!", reply)
        assertEquals(listOf(key, "accepted"), callbacks)
        assertEquals(listOf("He", "Hello", "", "World"), updates)
        assertEquals(listOf("Started", "Progress reported", "Reported an error"), tools.map { it.status })
        assertEquals(setOf("lookup"), tools.map { it.name }.toSet())
    }

    @Test
    fun listsSelectableModelsAndConfirmsThePerSessionOverride() = withFixture {
        var model = "small"
        socket { ws, req ->
            val params = req.getJSONObject("params")
            when (req.getString("method")) {
                "connect" -> hello(ws, req)
                "models.list" -> {
                    assertEquals(key, params.getString("sessionKey"))
                    assertEquals("configured", params.getString("view"))
                    assertTrue(params.getBoolean("refresh"))
                    answer(ws, req, JSONObject().put("models", JSONArray("""
                        [
                            {"provider":"fixture","id":"small","name":"Small"},
                            {"provider":"fixture","id":"large","name":"Large","manualSelectionAllowed":true},
                            {"provider":"fixture","id":"locked","name":"Locked","manualSelectionAllowed":false}
                        ]
                    """.trimIndent())))
                }
                "sessions.describe" -> {
                    assertEquals(key, params.getString("key"))
                    answer(ws, req, JSONObject().put("session", resolvedModel(model)))
                }
                "sessions.patch" -> {
                    assertEquals(key, params.getString("key"))
                    assertEquals("fixture/large", params.getString("model"))
                    model = "large"
                    answer(ws, req, JSONObject().put("ok", true).put("key", key).put("resolved", resolvedModel(model)))
                }
                else -> error("Unexpected method")
            }
        }
        runBlocking {
            val assistant = assistant()
            val catalog = assistant.listModels(key, refresh = true)
            assertEquals(listOf("small", "large"), catalog.models.map { it.id.model })
            assertEquals(HermesModelId("fixture", "small"), catalog.currentModel)
            assertTrue(assistant.setChatModel(key, HermesModelId("fixture", "large")))
            assertEquals(HermesModelId("fixture", "large"), assistant.listModels(key, refresh = true).currentModel)
        }
    }

    @Test
    fun pagesServerSessionsAndTranscriptsWithinThePersona() = withFixture {
        socket { ws, req ->
            val params = req.getJSONObject("params")
            when (req.getString("method")) {
                "connect" -> hello(ws, req)
                "sessions.list" -> {
                    assertEquals(namespace, params.getString("search"))
                    val rows = JSONArray()
                    if (!params.has("offset")) {
                        rows.put(JSONObject().put("key", key).put("displayName", "My chat"))
                        rows.put(JSONObject().put("key", "agent:main:ada-other-$localId"))
                    } else assertEquals(20, params.getInt("offset"))
                    val result = JSONObject().put("sessions", rows)
                    if (!params.has("offset")) result.put("nextOffset", 20)
                    answer(ws, req, result)
                }
                "chat.history" -> {
                    assertEquals(key, params.getString("sessionKey"))
                    val result = if (!params.has("offset")) JSONObject("""
                        {"messages":[
                          {"role":"user","content":"Question\n\nAda’s instructions for this reply: Be concise."},
                          {"role":"assistant","content":[{"type":"text","text":"Answer"}]},
                          {"role":"assistant","display":false,"content":"Hidden"},
                          {"role":"toolResult","content":"Tool output"}
                        ],"nextOffset":50}
                    """.trimIndent()) else {
                        assertEquals(50, params.getInt("offset"))
                        JSONObject("""{"messages":[{"role":"user","text":"Earlier"}]}""")
                    }
                    answer(ws, req, result)
                }
                else -> error("Unexpected method")
            }
        }
        val assistant = assistant()
        runBlocking {
            val page = assistant.listStoredChats(null)
            assertEquals(listOf(key), page.chats.map { it.id })
            assertEquals("20", page.nextCursor)
            assertTrue(assistant.listStoredChats(page.nextCursor).chats.isEmpty())
            val transcript = assistant.readStoredTranscript(key, null)
            assertEquals(listOf(Message(Role.USER, "Question"), Message(Role.ASSISTANT, "Answer")), transcript.messages)
            assertEquals(listOf(Message(Role.USER, "Earlier")), assistant.readStoredTranscript(key, transcript.nextCursor).messages)
        }
        assertThrows(OpenClawException::class.java) {
            runBlocking { assistant.readStoredTranscript("agent:main:ada-other-$localId", null) }
        }
    }

    @Test
    fun disconnectDoesNotReplayAnAcceptedTurnAndNextSendResumesTheSameSession() = withFixture {
        val runs = LinkedBlockingQueue<String>()
        socket { ws, req ->
            when (req.getString("method")) {
                "connect" -> hello(ws, req)
                "sessions.create" -> createSession(ws, req)
                "chat.send" -> {
                    val run = req.getJSONObject("params").getString("idempotencyKey")
                    runs.add(run)
                    answer(ws, req, JSONObject().put("runId", run).put("status", "started"))
                    ws.close(1012, "fixture")
                }
                else -> error("Unexpected method")
            }
        }
        socket { ws, req ->
            when (req.getString("method")) {
                "connect" -> hello(ws, req)
                "chat.send" -> {
                    val params = req.getJSONObject("params")
                    assertEquals(key, params.getString("sessionKey"))
                    val run = params.getString("idempotencyKey")
                    runs.add(run)
                    answer(ws, req, JSONObject().put("runId", run).put("status", "started"))
                    chat(ws, run, key, "final", textMessage("Second reply"))
                }
                else -> error("Unexpected method")
            }
        }
        var saved: String? = null
        var accepted = false
        val assistant = assistant()
        val failure = assertThrows(OpenClawException::class.java) {
            runBlocking {
                assistant.replyInSession(listOf(Message(Role.USER, "First")), localId, { saved }, { saved = it },
                    onAccepted = { accepted = true })
            }
        }
        assertTrue(accepted)
        assertEquals(key, saved)
        assertTrue(failure.message.orEmpty().contains("couldn’t confirm"))
        assertEquals(1, runs.size)
        assertFalse(assistant.hasOpenConnection)
        val next = runBlocking {
            assistant.replyInSession(listOf(Message(Role.USER, "Second")), localId, { saved }, { error("Created again") },
                onAccepted = {})
        }
        assertEquals("Second reply", next)
        assertEquals(2, runs.toSet().size)
    }

    @Test
    fun recoversOnlyTheCommittedReplyForTheMatchingRunWhenFinalOmitsText() = withFixture {
        var run = ""
        socket { ws, req ->
            val params = req.getJSONObject("params")
            when (req.getString("method")) {
                "connect" -> hello(ws, req, listOf(
                    "chat.send", "chat.history", "sessions.messages.subscribe", "sessions.messages.unsubscribe",
                ))
                "sessions.messages.subscribe" -> {
                    assertEquals(key, params.getString("key"))
                    answer(ws, req, JSONObject().put("key", key))
                }
                "chat.send" -> {
                    run = params.getString("idempotencyKey")
                    answer(ws, req, JSONObject().put("runId", run).put("status", "started"))
                    tool(ws, run, key, "result", eventName = "session.tool")
                    chat(ws, run, key, "delta", delta = "Provisional")
                    chat(ws, run, key, "delta", delta = "", replace = true)
                    chat(ws, run, key, "final")
                }
                "chat.history" -> {
                    assertEquals(key, params.getString("sessionKey"))
                    val rows = JSONArray()
                        .put(textMessage("Gateway committed this reply").put("__openclaw", JSONObject().put("runId", run)))
                        .put(textMessage("Different turn").put("__openclaw", JSONObject().put("runId", "another-run")))
                    answer(ws, req, JSONObject().put("messages", rows))
                }
                else -> error("Unexpected method")
            }
        }
        val tools = mutableListOf<OpenClawToolEvent>()
        val reply = runBlocking {
            assistant().replyInSession(listOf(Message(Role.USER, "Test")), localId, { key }, { error("Created again") },
                onTool = tools::add, onAccepted = {})
        }
        assertEquals("Gateway committed this reply", reply)
        assertEquals(listOf("Returned a result"), tools.map { it.status })
    }

    @Test
    fun aTextlessFinalIsDistinctFromAnErrorAndUnsupportedHistoryIsReported() = withFixture {
        var result = "final"
        socket { ws, req ->
            when (req.getString("method")) {
                "connect" -> hello(ws, req, listOf("chat.send"))
                "chat.send" -> {
                    val run = req.getJSONObject("params").getString("idempotencyKey")
                    answer(ws, req, JSONObject().put("runId", run).put("status", "started"))
                    chat(ws, run, key, result)
                }
                else -> error("Unexpected method")
            }
        }
        val assistant = assistant()
        fun reply() = runBlocking {
            assistant.replyInSession(listOf(Message(Role.USER, "Test")), localId, { key }, { error("Created again") },
                onAccepted = {})
        }
        assertNull(reply())
        result = "error"
        assertThrows(OpenClawException::class.java) { reply() }
        assertTrue(assistant.hasOpenConnection)
        assertThrows(HermesHistoryUnsupported::class.java) { runBlocking { assistant.listStoredChats(null) } }
    }

    @Test
    fun validatesWebSocketSchemesAndRejectsUnexpectedUrls() {
        for (url in listOf("wss://gateway.example", "wss://gateway.example/path", "ws://127.0.0.1:18789")) {
            assertEquals(url, OpenClawAssistant.validateEndpoint(url))
        }
        for (url in listOf(
            "https://gateway.example", "http://127.0.0.1:18789", "ws://gateway.example", "ws://localhost",
            "ws://127.0.0.2", "ws://[::1]", "wss://name@gateway.example", "wss://gateway.example?a=b",
            "wss://gateway.example/#fragment", "wss://gateway.example:65536", "wss:///missing-host",
        )) {
            assertThrows(url, IllegalArgumentException::class.java) { OpenClawAssistant.validateEndpoint(url) }
        }
    }

    private fun withFixture(block: Fixture.() -> Unit) = Fixture().use(block)

    private class Fixture : AutoCloseable {
        val namespace = "ada-fixture"
        val localId = UUID.randomUUID().toString()
        val key = "agent:main:$namespace-$localId"
        val server = MockWebServer()
        val deviceIds = LinkedBlockingQueue<String>()
        private val errors = LinkedBlockingQueue<Throwable>()
        private val clients = mutableListOf<OpenClawAssistant>()
        private val token = UUID.randomUUID().toString()
        private val identity = OpenClawIdentity.generate()
        private val nonce = UUID.randomUUID().toString()
        private val timestamp = System.currentTimeMillis()

        fun assistant() = OpenClawAssistant(
            "ws://127.0.0.1:${server.port}", token, { identity }, namespace, systemInstruction = "Be concise.",
        ).also(clients::add)

        fun socket(handle: (WebSocket, JSONObject) -> Unit) {
            server.enqueue(MockResponse().withWebSocketUpgrade(object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    event(webSocket, "connect.challenge", JSONObject().put("nonce", nonce).put("ts", timestamp))
                }

                override fun onMessage(webSocket: WebSocket, text: String) {
                    try {
                        handle(webSocket, JSONObject(text))
                    } catch (failure: Throwable) {
                        errors.add(failure)
                        webSocket.cancel()
                    }
                }
            }))
        }

        fun verifySignature(req: JSONObject) {
            val params = req.getJSONObject("params")
            val client = params.getJSONObject("client")
            val device = params.getJSONObject("device")
            val decoder = Base64.getUrlDecoder()
            val raw = decoder.decode(device.getString("publicKey"))
            val deviceId = MessageDigest.getInstance("SHA-256").digest(raw).joinToString("") { "%02x".format(it) }
            assertTrue(token == params.getJSONObject("auth").getString("token"))
            assertEquals("openclaw-android", client.getString("id"))
            assertEquals("ui", client.getString("mode"))
            assertEquals("operator", params.getString("role"))
            assertEquals(4, params.getInt("minProtocol"))
            assertEquals(4, params.getInt("maxProtocol"))
            assertEquals(deviceId, device.getString("id"))
            assertEquals(timestamp, device.getLong("signedAt"))
            assertEquals(nonce, device.getString("nonce"))
            assertTrue(params.getJSONArray("caps").toString().contains("tool-events"))
            val spkiPrefix = byteArrayOf(0x30, 0x2a, 0x30, 0x05, 0x06, 0x03, 0x2b, 0x65, 0x70, 0x03, 0x21, 0x00)
            val key = KeyFactory.getInstance("Ed25519").generatePublic(X509EncodedKeySpec(spkiPrefix + raw))
            val verifier = Signature.getInstance("Ed25519").apply { initVerify(key) }
            verifier.update("v3|$deviceId|openclaw-android|ui|operator|operator.read,operator.write|$timestamp|$token|$nonce|android|android"
                .toByteArray(Charsets.UTF_8))
            assertTrue(verifier.verify(decoder.decode(device.getString("signature"))))
            deviceIds.add(deviceId)
        }

        fun hello(ws: WebSocket, req: JSONObject, methods: List<String> = listOf(
            "chat.send", "sessions.create", "sessions.describe", "sessions.list", "sessions.patch", "chat.history", "models.list",
        )) {
            verifySignature(req)
            answer(ws, req, JSONObject().put("type", "hello-ok").put("protocol", 4)
                .put("auth", JSONObject().put("role", "operator").put("scopes", JSONArray(OpenClawIdentity.scopes)))
                .put("features", JSONObject().put("methods", JSONArray(methods))))
        }

        fun createSession(ws: WebSocket, req: JSONObject) {
            val params = req.getJSONObject("params")
            assertEquals("$namespace-$localId", params.getString("key"))
            assertEquals(params.getString("key"), params.getString("idempotencyKey"))
            answer(ws, req, JSONObject().put("ok", true).put("key", key).put("runStarted", false))
        }

        fun resolvedModel(id: String) = JSONObject().put("modelProvider", "fixture").put("model", id)

        fun textMessage(text: String) = JSONObject().put("role", "assistant")
            .put("content", JSONArray().put(JSONObject().put("type", "text").put("text", text)))

        fun answer(ws: WebSocket, req: JSONObject, payload: JSONObject) {
            ws.send(response(req).put("ok", true).put("payload", payload).toString())
        }

        fun reject(ws: WebSocket, req: JSONObject, code: String, detail: String, requestId: String? = null) {
            ws.send(response(req).put("ok", false).put("error", JSONObject().put("code", code)
                .put("details", JSONObject().put("code", detail).put("requestId", requestId))).toString())
        }

        private fun response(req: JSONObject) = JSONObject().put("type", "res").put("id", req.getString("id"))

        fun chat(ws: WebSocket, run: String, key: String, state: String, message: JSONObject? = null,
                 delta: String? = null, replace: Boolean = false) {
            event(ws, "chat", JSONObject().put("runId", run).put("sessionKey", key).put("state", state)
                .put("message", message).put("deltaText", delta).put("replace", replace))
        }

        fun tool(ws: WebSocket, run: String, key: String, phase: String, error: Boolean = false,
                 eventName: String = "agent") {
            event(ws, eventName, JSONObject().put("runId", run).put("sessionKey", key).put("stream", "tool")
                .put("data", JSONObject().put("toolCallId", "fixture-tool").put("name", "lookup").put("phase", phase)
                    .put("isError", error).put("args", JSONObject().put("fixture", "Private fixture data"))))
        }

        private fun event(ws: WebSocket, event: String, payload: JSONObject) {
            ws.send(JSONObject().put("type", "event").put("event", event).put("payload", payload).toString())
        }

        override fun close() {
            clients.forEach(OpenClawAssistant::close)
            server.close()
            errors.poll()?.let { throw AssertionError("Gateway fixture failed", it) }
        }
    }
}
