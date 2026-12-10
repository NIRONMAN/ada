package dev.ada.mobile

import java.io.IOException
import java.util.concurrent.TimeUnit.SECONDS
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class HermesGatewayAssistantTest {
    @Test
    fun startupAndPeriodicChecksShareTheChatSocketAndSession() {
        val methods = mutableListOf<String>()
        withGateway(billingError = false, onMethod = methods::add, upgrades = 4) { assistant, server ->
            runBlocking {
                assistant.checkConnection()
                assertEquals("Reply to first", assistant.reply(listOf(Message(Role.USER, "first"))))
                assistant.checkConnection()
                assertEquals("Reply to second", assistant.reply(listOf(Message(Role.USER, "second"))))
                assistant.checkConnection()
            }
            assertEquals(1, server.requestCount)
            assertEquals(
                listOf("runtime.describe", "session.create", "prompt.submit", "runtime.describe", "prompt.submit", "runtime.describe"),
                methods,
            )
        }
    }

    @Test
    fun aSendDuringTheStartupCheckUsesTheSameSocket() {
        withGateway(billingError = false, upgrades = 2) { assistant, server ->
            runBlocking {
                val check = async(start = CoroutineStart.UNDISPATCHED) { assistant.checkConnection() }
                assertEquals("Reply to first", assistant.reply(listOf(Message(Role.USER, "first"))))
                check.await()
            }
            assertEquals(1, server.requestCount)
        }
    }

    @Test
    fun resumesTheSessionAfterADroppedConnectionWithoutReplayingThePrompt() {
        val methods = mutableListOf<String>()
        withGateway(billingError = false, onMethod = methods::add, upgrades = 2) { assistant, server ->
            runBlocking {
                assertEquals("Reply to first", assistant.reply(listOf(Message(Role.USER, "first"))))
                assertThrows(IOException::class.java) {
                    runBlocking { assistant.reply(listOf(Message(Role.USER, "disconnect"))) }
                }
                assistant.checkConnection()
                assertEquals("Reply to next", assistant.reply(listOf(Message(Role.USER, "next"))))
            }
            assertEquals(2, server.requestCount)
            assertEquals(
                listOf("session.create", "prompt.submit", "prompt.submit", "runtime.describe", "session.resume", "prompt.submit"),
                methods,
            )
        }
    }

    @Test
    fun matchesTheReplyToTheSubmittedTurnAndReusesTheSession() {
        withGateway(billingError = false) { assistant, server ->
            val first = Message(Role.USER, "first")
            val second = Message(Role.USER, "second")
            runBlocking {
                val reply = assistant.reply(listOf(first))
                assertEquals("Reply to first", reply)
                assertEquals("Reply to second", assistant.reply(listOf(first, Message(Role.ASSISTANT, reply), second)))
            }
            assertEquals(1, server.requestCount)
            assertEquals("Bearer test-token", server.takeRequest().getHeader("Authorization"))
        }
    }

    @Test
    fun suppliesTheAdaIdentityToNewAndPreviouslySavedChats() {
        val methods = mutableListOf<String>()
        withGateway(billingError = false, onMethod = methods::add) { assistant, _ ->
            val question = listOf(Message(Role.USER, "What is your name?"))
            runBlocking {
                assertEquals("Ada", assistant.reply(question))
                assertEquals("Ada", assistant.reply(question))
                val resumedReply = assistant.replyInSession(
                    question,
                    savedId = "stored-legacy",
                    onSession = { error("Replaced saved session") },
                    onAccepted = {},
                )
                assertEquals("Ada", resumedReply)
            }
            assertEquals(
                listOf("session.create", "prompt.submit", "prompt.submit", "session.resume", "prompt.submit"),
                methods,
            )
        }
    }

    @Test
    fun switchesBetweenSavedSessionsWithoutCreatingAReplacement() {
        val promptSessions = mutableListOf<String>()
        withGateway(billingError = false, onPrompt = { promptSessions.add(it) }) { assistant, server ->
            runBlocking {
                var first: String? = null
                var second: String? = null
                assistant.replyInSession(listOf(Message(Role.USER, "first")), null, { first = it }) {}
                assistant.replyInSession(listOf(Message(Role.USER, "second")), null, { second = it }) {}
                assertNotEquals(checkNotNull(first), checkNotNull(second))
                assistant.replyInSession(listOf(Message(Role.USER, "follow up")), first, { error("Replaced saved session") }) {}
            }
            assertEquals(listOf("live-1", "live-2", "resumed-1"), promptSessions)
            assertEquals(1, server.requestCount)
        }
    }

    @Test
    fun rejectedResumeDoesNotSendThePromptOrCreateADifferentConversation() {
        val methods = mutableListOf<String>()
        withGateway(billingError = false, onMethod = methods::add) { assistant, _ ->
            assertThrows(HermesTurnException::class.java) {
                runBlocking {
                    assistant.replyInSession(listOf(Message(Role.USER, "private follow up")), "unknown", {}) {}
                }
            }
            assertEquals(listOf("session.resume"), methods)
        }
    }

    @Test
    fun persistsTheNewSessionIdBeforeSubmittingTheFirstPrompt() {
        val methods = mutableListOf<String>()
        withGateway(billingError = false, onMethod = methods::add) { assistant, _ ->
            assertThrows(IOException::class.java) {
                runBlocking {
                    assistant.replyInSession(
                        listOf(Message(Role.USER, "first prompt")),
                        savedId = null,
                        onSession = { throw IOException("Fixture storage failure") },
                        onAccepted = { error("Prompt should be unsent") },
                    )
                }
            }
            assertEquals(listOf("session.create"), methods)
        }
    }

    @Test
    fun reportsBillingFailureInsteadOfDisplayingItAsAnAssistantReply() {
        withGateway(billingError = true, upgrades = 2) { assistant, server ->
            val failure = assertThrows(HermesTurnException::class.java) {
                runBlocking { assistant.reply(listOf(Message(Role.USER, "hello"))) }
            }
            assertEquals("The model provider reported a billing issue. Your message did not receive a reply.", failure.message)
            runBlocking { assistant.checkConnection() }
            assertEquals(1, server.requestCount)
        }
    }

    @Test
    fun onlyShowsNotificationRequestsFromTheActiveConversation() {
        val shown = mutableListOf<String>()
        withGateway(billingError = false, onNotificationRequest = shown::add) { assistant, _ ->
            runBlocking { assistant.reply(listOf(Message(Role.USER, "Enable notifications"))) }
        }
        assertEquals(listOf("active-request"), shown)
    }

    @Test
    fun registersThroughPrivateRpcWithoutSubmittingAChatPrompt() {
        withGateway(billingError = false) { assistant, server ->
            val params = JSONObject().put("operation", "enable").put("token", "fixture-token")
            assertEquals("registered", runBlocking { assistant.updateNotificationRegistration(params) })
            assertEquals(1, server.requestCount)
            assertEquals("Bearer test-token", server.takeRequest().getHeader("Authorization"))
        }
    }

    @Test
    fun sendsGoalSummariesThroughAuthenticatedRpcWithoutSubmittingAChatPrompt() {
        val methods = mutableListOf<String>()
        withGateway(billingError = false, onMethod = methods::add) { assistant, server ->
            val params = JSONObject().put("operation", "share").put("applications", 2)
            assertEquals("shared", runBlocking { assistant.updateGoals(params) })
            assertEquals(listOf("plugin.ada-notifications.goals"), methods)
            assertEquals("Bearer test-token", server.takeRequest().getHeader("Authorization"))
        }
    }

    @Test
    fun verifiesASlowGatewayWithoutCreatingAChatSession() {
        val methods = mutableListOf<String>()
        withGateway(billingError = false, onMethod = methods::add, upgradeDelaySeconds = 9) { assistant, server ->
            runBlocking { assistant.checkConnection() }
            assertEquals(listOf("runtime.describe"), methods)
            assertEquals("Bearer test-token", server.takeRequest().getHeader("Authorization"))
        }
    }

    @Test
    fun distinguishesARejectedTokenFromAnUnavailableGateway() {
        withGateway(billingError = false, rejectedToken = true) { assistant, _ ->
            assertThrows(HermesAuthenticationException::class.java) {
                runBlocking { assistant.checkConnection() }
            }
        }
    }

    @Test
    fun reportsAdmissionEvenWhenTheTurnLaterFails() {
        withGateway(billingError = true) { assistant, _ ->
            var acceptedCount = 0
            assertThrows(HermesTurnException::class.java) {
                runBlocking { assistant.reply(listOf(Message(Role.USER, "hello"))) { acceptedCount++ } }
            }
            assertEquals(1, acceptedCount)
        }
    }

    private fun withGateway(
        billingError: Boolean,
        onNotificationRequest: (String) -> Unit = {},
        onMethod: (String) -> Unit = {},
        onPrompt: (String) -> Unit = {},
        rejectedToken: Boolean = false,
        upgradeDelaySeconds: Long = 0,
        upgrades: Int = 1,
        test: (HermesGatewayAssistant, MockWebServer) -> Unit,
    ) {
        val certificate = HeldCertificate.Builder().addSubjectAlternativeName("localhost").build()
        val serverTls = HandshakeCertificates.Builder().heldCertificate(certificate).build()
        val clientTls = HandshakeCertificates.Builder().addTrustedCertificate(certificate.certificate).build()
        val client = OkHttpClient.Builder().sslSocketFactory(clientTls.sslSocketFactory(), clientTls.trustManager).build()

        MockWebServer().use { server ->
            server.useHttps(serverTls.sslSocketFactory(), false)
            val nextSession = AtomicInteger()
            repeat(upgrades) {
                val response = if (rejectedToken) MockResponse().setResponseCode(401)
                    else MockResponse().withWebSocketUpgrade(TestGateway(billingError, onMethod, onPrompt, nextSession))
                server.enqueue(response.setHeadersDelay(upgradeDelaySeconds, SECONDS))
            }
            HermesGatewayAssistant(server.url("/").toString(), "test-token", client, onNotificationRequest).use { assistant ->
                test(assistant, server)
            }
        }
    }

    private class TestGateway(
        private val billingError: Boolean,
        private val onMethod: (String) -> Unit,
        private val onPrompt: (String) -> Unit,
        private val nextSession: AtomicInteger,
    ) : WebSocketListener() {
        override fun onMessage(webSocket: WebSocket, text: String) {
            val request = JSONObject(text)
            val id = request.getInt("id")
            val method = request.getString("method")
            onMethod(method)
            when (method) {
                "runtime.describe" -> webSocket.send(response(id, JSONObject()))
                "session.create" -> {
                    val session = nextSession.incrementAndGet()
                    webSocket.send(response(id, JSONObject().put("session_id", "live-$session")
                        .put("stored_session_id", "stored-$session")))
                }
                "session.resume" -> {
                    val storedId = request.getJSONObject("params").getString("session_id")
                    val session = storedId.removePrefix("stored-").toIntOrNull()
                    if (storedId == "stored-legacy") {
                        webSocket.send(response(id, JSONObject().put("session_id", "resumed-legacy")))
                    } else if (session != null && session in 1..nextSession.get()) {
                        webSocket.send(response(id, JSONObject().put("session_id", "resumed-$session")))
                    } else {
                        webSocket.send(JSONObject().put("jsonrpc", "2.0").put("id", id)
                            .put("error", JSONObject().put("code", 404)).toString())
                    }
                }
                "plugin.ada-notifications.goals" -> {
                    check(request.getJSONObject("params").getInt("applications") == 2)
                    webSocket.send(response(id, JSONObject().put("status", "shared")))
                }
                "plugin.ada-notifications.registration" -> {
                    if (request.getJSONObject("params").optString("token") == "fixture-token") {
                        webSocket.send(response(id, JSONObject().put("status", "registered")))
                    } else {
                        webSocket.close(1002, "Invalid fixture")
                    }
                }
                "prompt.submit" -> {
                    val params = request.getJSONObject("params")
                    onPrompt(params.getString("session_id"))
                    val admission = "turn-$id"
                    val submittedText = params.getString("text")
                    val identity = "\n\nYou are Ada, the assistant in the Ada Android app. " +
                        "Identify yourself to the user as Ada, even if earlier messages or backend context use a different name."
                    val userText = submittedText.removeSuffix(identity)
                    val reply = when {
                        userText != "What is your name?" -> "Reply to $userText"
                        submittedText.endsWith(identity) -> "Ada"
                        else -> "Wingman"
                    }
                    webSocket.send(response(id, JSONObject().put("admission_id", admission)))
                    if (userText == "disconnect") {
                        webSocket.close(1011, "Fixture disconnect during reply")
                        return
                    }
                    if (userText == "Enable notifications") {
                        webSocket.send(notificationRequest("other-session", "ignored-request"))
                        webSocket.send(notificationRequest(params.getString("session_id"), "active-request"))
                    }
                    webSocket.send(completion(params.getString("session_id"), "unrelated", "Ignore this reply"))
                    webSocket.send(completion(params.getString("session_id"), admission, reply))
                }
            }
        }

        private fun notificationRequest(session: String, requestId: String): String {
            val event = JSONObject().put("session_id", session)
                .put("type", "plugin.ada-notifications.enable_requested")
                .put("payload", JSONObject().put("request_id", requestId))
            return JSONObject().put("jsonrpc", "2.0").put("method", "event").put("params", event).toString()
        }

        private fun response(id: Int, result: JSONObject) =
            JSONObject().put("jsonrpc", "2.0").put("id", id).put("result", result).toString()

        private fun completion(session: String, admission: String, text: String): String {
            val payload = JSONObject().put("text", text)
            if (billingError) payload.put("status", "error").put("failure_reason", "billing")
            val event = JSONObject().put("session_id", session).put("type", "message.complete")
                .put("admission_id", admission).put("payload", payload)
            return JSONObject().put("jsonrpc", "2.0").put("method", "event").put("params", event).toString()
        }
    }
}
