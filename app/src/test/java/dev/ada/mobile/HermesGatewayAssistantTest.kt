package dev.ada.mobile

import androidx.lifecycle.ViewModelStore
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit.SECONDS
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class HermesGatewayAssistantTest {
    @Test
    fun foregroundSocketLossTriggersAHealthCheckWithoutASend() {
        val initial = CompletableDeferred<WebSocket>()
        val second = CompletableDeferred<Unit>()
        withGatewayClient(upgrades = 2, gateway = { sessions ->
            TestGateway(
                billingError = false,
                nextSession = sessions,
                onDescribe = { socket, response ->
                    socket.send(response)
                    if (!initial.complete(socket)) second.complete(Unit)
                },
            )
        }) { client, server ->
            withChatModel(client, server) { chat ->
                chat.onChatForeground()
                chat.state.first { it.connection == HermesConnectionStatus.CONNECTED }
                assertTrue(initial.await().close(1011, "Fixture idle drop"))
                second.await()
                chat.state.first { it.connection == HermesConnectionStatus.CONNECTED }
                assertEquals(2, server.requestCount)
                assertTrue(chat.state.value.messages.isEmpty())
            }
        }
    }

    @Test
    fun foregroundChecksAndBackgroundTurnsResumeTheSavedChat() {
        val methods = mutableListOf<String>()
        val started = CompletableDeferred<Pair<WebSocket, String>>()
        val healthStarted = CompletableDeferred<Unit>()
        withGatewayClient(upgrades = 2, gateway = { sessions ->
            TestGateway(
                billingError = false,
                onMethod = methods::add,
                nextSession = sessions,
                onDescribe = { socket, response ->
                    // Leave the initial check pending while the user sends.
                    if (!healthStarted.complete(Unit)) socket.send(response)
                },
                beforeCompletion = { socket, frame -> started.complete(socket to frame) },
            )
        }) { client, server ->
            withChatModel(client, server) { chat ->
                chat.onChatForeground()
                healthStarted.await()
                assertEquals(HermesConnectionStatus.CHECKING, chat.state.value.connection)
                chat.editDraft("first")
                val sendTime = System.nanoTime()
                chat.send { error("Unexpected local call") }
                val (socket, completion) = started.await()
                chat.state.first { it.replyAccepted }
                val admittedTime = System.nanoTime()

                chat.onChatBackground()
                assertTrue(chat.state.value.sending)
                assertTrue(socket.send(completion))
                val background = chat.state.first { !it.sending }
                assertEquals(HermesConnectionStatus.UNVERIFIED, background.connection)
                assertTrue(background.messages.last().text.startsWith("Reply to first"))

                val returnTime = System.nanoTime()
                chat.onChatForeground()
                chat.state.first { it.connection == HermesConnectionStatus.CONNECTED }
                val verifiedTime = System.nanoTime()
                chat.editDraft("second")
                chat.send { error("Unexpected local call") }
                val final = chat.state.first { !it.sending }
                assertEquals(background.sessionId, final.sessionId)
                assertTrue(final.messages.last().text.startsWith("Reply to second"))
                assertEquals(
                    listOf("runtime.describe", "session.create", "prompt.submit", "runtime.describe", "session.resume", "prompt.submit"),
                    methods,
                )
                assertEquals(2, server.requestCount)
                println("sendToAdmissionDuringStalledCheckMs=${(admittedTime - sendTime) / 1_000_000.0}")
                println("foregroundReturnToVerifiedMs=${(verifiedTime - returnTime) / 1_000_000.0}")
            }
        }
    }

    @Test
    fun measuresLocalUpgradeHealthAttachmentAdmissionAndCompletionPhases() {
        val upgrade = CompletableDeferred<Long>()
        val attached = CompletableDeferred<Long>()
        val prompt = CompletableDeferred<Long>()
        val completion = CompletableDeferred<Pair<WebSocket, String>>()
        withGatewayClient(upgrades = 1, gateway = { sessions ->
            TestGateway(
                billingError = false,
                nextSession = sessions,
                onUpgrade = { upgrade.complete(System.nanoTime()) },
                onMethod = { method ->
                    when (method) {
                        "session.create" -> attached.complete(System.nanoTime())
                        "prompt.submit" -> prompt.complete(System.nanoTime())
                    }
                },
                beforeCompletion = { socket, frame -> completion.complete(socket to frame) },
            )
        }) { client, server ->
            withChatModel(client, server) { chat ->
                val start = System.nanoTime()
                chat.onChatForeground()
                chat.state.first { it.connection == HermesConnectionStatus.CONNECTED }
                val connected = System.nanoTime()
                chat.editDraft("measure fixture")
                val send = System.nanoTime()
                chat.send { error("Unexpected local call") }
                chat.state.first { it.replyAccepted }
                val accepted = System.nanoTime()
                val (socket, frame) = completion.await()
                delay(120)
                assertTrue(socket.send(frame))
                val result = chat.state.first { !it.sending }
                val replied = System.nanoTime()
                assertEquals(null, result.error)
                assertEquals(1, server.requestCount)
                val boundaries = listOf(start, upgrade.await(), connected, send, attached.await(), prompt.await(), accepted, replied)
                val labels = listOf("upgrade", "health", "between", "sendToSessionCreate", "sessionCreateToPrompt",
                    "promptToAdmission", "admissionToCompletion")
                println(labels.zip(boundaries.zipWithNext { before, after -> (after - before) / 1_000_000.0 }))
            }
        }
    }

    @Test
    fun idleEventsDoNotFillTheRpcQueueOrHideServerRequests() {
        val answered = CountDownLatch(1)
        withGateway(billingError = false, onDescribe = { socket, reply ->
            socket.send(reply)
            repeat(300) { socket.send("""{"method":"event","params":{"type":"message.delta"}}""") }
            socket.send("""{"jsonrpc":"2.0","method":"fixture.unsupported","id":"idle-probe"}""")
        }, onServerResponse = { answered.countDown() }) { assistant, server ->
            runBlocking { assistant.checkConnection() }
            assertTrue("Ada must service the socket while idle", answered.await(2, SECONDS))
            runBlocking {
                assertEquals("Reply to first", assistant.reply(listOf(Message(Role.USER, "first"))))
            }
            assertEquals(1, server.requestCount)
        }
    }

    @Test
    fun recoversWhenTheWarmSocketDiesDuringAHealthCheck() {
        val describes = AtomicInteger()
        withGateway(billingError = false, upgrades = 2, onDescribe = { socket, reply ->
            if (describes.incrementAndGet() == 2) socket.close(1011, "Fixture idle drop")
            else socket.send(reply)
        }) { assistant, server ->
            runBlocking {
                assistant.checkConnection()
                assistant.checkConnection()
            }
            assertEquals(2, server.requestCount)
            assertEquals(3, describes.get())
        }
    }

    @Test
    fun distinguishesLostAdmissionFromLostCompletionWithoutReplayingThePrompt() {
        val methods = mutableListOf<String>()
        withGateway(billingError = false, upgrades = 3, onMethod = methods::add) { assistant, server ->
            var accepted = 0
            val noReceipt = assertThrows(HermesTurnException::class.java) {
                runBlocking { assistant.reply(listOf(Message(Role.USER, "disconnect-before-receipt"))) { accepted++ } }
            }
            assertTrue(checkNotNull(noReceipt.message).contains("couldn’t confirm"))
            assertEquals(0, accepted)
            val noCompletion = assertThrows(HermesTurnException::class.java) {
                runBlocking { assistant.reply(listOf(Message(Role.USER, "disconnect"))) { accepted++ } }
            }
            assertTrue(checkNotNull(noCompletion.message).contains("Hermes received"))
            assertEquals(1, accepted)
            assertEquals(2, server.requestCount)
            assertEquals(listOf("session.create", "prompt.submit", "session.resume", "prompt.submit"), methods)
        }
    }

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
    fun malformedAttachmentCannotPersistAnIdOrSendIntoThePreviousChat() {
        val prompts = mutableListOf<String>()
        withGatewayClient(upgrades = 1, gateway = { sessions ->
            TestGateway(false, sessions, onPrompt = prompts::add, omitLiveIdOnCreate = 2)
        }) { client, server ->
            HermesGatewayAssistant(server.url("/").toString(), "test-token", client).use { assistant ->
                runBlocking {
                    val message = listOf(Message(Role.USER, "fixture prompt"))
                    val first = assistant.replyInSession(message, null, {}) {}
                    assertEquals("Reply to fixture prompt", first)
                    assertThrows(HermesTurnException::class.java) {
                        runBlocking {
                            assistant.replyInSession(message, null, { error("Saved an unusable session") }) {}
                        }
                    }
                    assertEquals(listOf("live-1"), prompts)
                }
            }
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
        withGateway(
            billingError = false, onMethod = methods::add, upgradeDelaySeconds = 11,
            onDescribe = { socket, reply ->
                SECONDS.sleep(11)
                socket.send(reply)
            },
        ) { assistant, server ->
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

    @Test
    fun reportsRateLimitFailureInsteadOfGenericCompletionError() {
        withGatewayClient(upgrades = 1, gateway = { sessions ->
            TestGateway(billingError = false, rateLimitError = true, nextSession = sessions)
        }) { client, server ->
            HermesGatewayAssistant(server.url("/").toString(), "test-token", client).use { assistant ->
                val failure = assertThrows(HermesTurnException::class.java) {
                    runBlocking { assistant.reply(listOf(Message(Role.USER, "hello"))) }
                }
                assertEquals("The model provider hit its rate or usage limit. Try again later.", failure.message)
                assertTrue(failure.gatewayResponded)
            }
        }
    }

    @Test
    fun slowSessionCreateDoesNotDropAWarmSocket() {
        val methods = mutableListOf<String>()
        withGatewayClient(upgrades = 1, gateway = { sessions ->
            TestGateway(
                billingError = false,
                nextSession = sessions,
                onMethod = methods::add,
                onCreate = { socket, reply ->
                    SECONDS.sleep(9)
                    socket.send(reply)
                },
            )
        }) { client, server ->
            HermesGatewayAssistant(server.url("/").toString(), "test-token", client).use { assistant ->
                runBlocking {
                    assistant.checkConnection()
                    assertEquals("Reply to slow attach", assistant.reply(listOf(Message(Role.USER, "slow attach"))))
                }
                assertEquals(1, server.requestCount)
                assertEquals(listOf("runtime.describe", "session.create", "prompt.submit"), methods)
            }
        }
    }

    @Test
    fun profileHistoryLoadsLazilyPagesAllResultsAndDedupesAcrossAllLocalChats() {
        val methods = mutableListOf<String>()
        withGatewayClient(upgrades = 2, gateway = { sessions ->
            TestGateway(
                billingError = false,
                nextSession = sessions,
                onMethod = methods::add,
                capabilities = listOf("session-list-cursor-v1"),
                onSessionList = { socket, id, params ->
                    assertEquals("stored", params.getString("scope"))
                    val cursor = params.opt("cursor") as? String
                    val rows = JSONArray()
                    if (cursor == null) {
                        rows.put(
                            JSONObject()
                                .put("id", "ada-root-0")
                                .put("session_id", "ada-tip-0")
                                .put("resolved_id", "ada-tip-0")
                                .put("lineage_root_id", "local-oldest-gateway")
                                .put("title", "Old local Ada chat")
                                .put("source", "ada"),
                        )
                        rows.put(
                            JSONObject()
                                .put("id", "cli-1")
                                .put("session_id", "cli-1")
                                .put("title", "Terminal task")
                                .put("source", "cli"),
                        )
                        rows.put(
                            JSONObject()
                                .put("id", "other-scope-1")
                                .put("session_id", "other-scope-1")
                                .put("title", "Other token chat")
                                .put("source", "telegram"),
                        )
                    } else {
                        assertEquals("page-2", cursor)
                        rows.put(
                            JSONObject()
                                .put("id", "mystery-2")
                                .put("session_id", "mystery-2")
                                .put("title", "Unknown client")
                                .put("source", JSONObject.NULL),
                        )
                    }
                    val result = JSONObject()
                        .put("scope", "stored")
                        .put("sessions", rows)
                        .put("next_cursor", if (cursor == null) "page-2" else JSONObject.NULL)
                    socket.send(JSONObject().put("jsonrpc", "2.0").put("id", id).put("result", result).toString())
                },
            )
        }) { client, server ->
            val sessions = ChatViewModelTest.MemorySessions()
            val primaryScope = HermesCredentials(server.url("/").toString(), "test-token").chatScope()
            val otherScope = HermesCredentials(server.url("/").toString(), "other-token").chatScope()
            sessions.save(
                primaryScope,
                ChatSession(ChatSessionSummary("local-0", "Oldest local"), gatewayId = "local-oldest-gateway"),
            )
            for (index in 1..24) {
                sessions.save(primaryScope, ChatSession(ChatSessionSummary("local-$index", "Local $index")))
            }
            sessions.save(
                otherScope,
                ChatSession(ChatSessionSummary("foreign-0", "Other scope local"), gatewayId = "other-scope-1"),
            )

            withChatModel(client, server, sessions) { chat ->
                assertEquals(0, server.requestCount)
                assertFalse(chat.state.value.profileHistory.loaded)

                chat.openProfileHistory()
                val page1 = chat.state.first { it.profileHistory.loaded }
                assertEquals(listOf("cli-1", "other-scope-1"), page1.profileHistory.chats.map { it.id })
                assertEquals(listOf("CLI", "Telegram"), page1.profileHistory.chats.map { it.source })
                assertEquals("page-2", page1.profileHistory.nextCursor)

                chat.loadProfileHistory()
                val page2 = chat.state.first { it.profileHistory.nextCursor == null }
                assertEquals(listOf("cli-1", "other-scope-1", "mystery-2"), page2.profileHistory.chats.map { it.id })
                assertEquals(listOf("CLI", "Telegram", "Unknown source"), page2.profileHistory.chats.map { it.source })
                assertEquals(listOf("runtime.describe", "session.list", "session.list"), methods)

                // Remote history is never persisted to local disk storage.
                assertNull(sessions.load(primaryScope, "cli-1"))
                assertNull(sessions.load(primaryScope, "mystery-2"))

                assertNull(chat.connectHermes(server.url("/").toString(), "other-token"))
                assertFalse(chat.state.value.profileHistory.loaded)
                assertTrue(chat.state.value.profileHistory.chats.isEmpty())
            }
        }
    }

    @Test
    fun slowHistoryControlSocketDoesNotBlockSendingChats() {
        val historyStarted = CompletableDeferred<Pair<WebSocket, Int>>()
        withGatewayClient(upgrades = 2, gateway = { sessions ->
            TestGateway(
                billingError = false,
                nextSession = sessions,
                capabilities = listOf("session-list-cursor-v1"),
                onSessionList = { socket, id, _ ->
                    historyStarted.complete(socket to id)
                },
            )
        }) { client, server ->
            withChatModel(client, server) { chat ->
                chat.openProfileHistory()
                val (historySocket, historyRpcId) = historyStarted.await()
                assertTrue(chat.state.value.profileHistory.loading)

                chat.editDraft("Send while history is slow")
                chat.send { error("Unexpected local call") }
                val afterSend = chat.state.first { !it.sending && it.messages.size == 2 }
                assertTrue(afterSend.messages.last().text.startsWith("Reply to Send while history is slow"))
                assertTrue(afterSend.profileHistory.loading)

                val result = JSONObject()
                    .put("scope", "stored")
                    .put("next_cursor", JSONObject.NULL)
                    .put("sessions", JSONArray().put(
                        JSONObject().put("id", "tg-1").put("session_id", "tg-1").put("title", "Telegram").put("source", "telegram"),
                    ))
                assertTrue(historySocket.send(
                    JSONObject().put("jsonrpc", "2.0").put("id", historyRpcId).put("result", result).toString(),
                ))
                val finished = chat.state.first { it.profileHistory.loaded && !it.profileHistory.loading }
                assertEquals(listOf("tg-1"), finished.profileHistory.chats.map { it.id })
                assertEquals(2, server.requestCount)
            }
        }
    }

    @Test
    fun opensExternalTranscriptReadOnlyAndPagesOlderMessagesSafely() {
        withGatewayClient(upgrades = 3, gateway = { sessions ->
            TestGateway(
                billingError = false,
                nextSession = sessions,
                capabilities = listOf("session-list-cursor-v1"),
                onSessionList = { socket, id, _ ->
                    val result = JSONObject()
                        .put("scope", "stored")
                        .put("next_cursor", JSONObject.NULL)
                        .put("sessions", JSONArray().put(
                            JSONObject().put("id", "tg-1").put("session_id", "tg-1").put("title", "Telegram trip").put("source", "telegram"),
                        ))
                    socket.send(JSONObject().put("jsonrpc", "2.0").put("id", id).put("result", result).toString())
                },
                onSessionTranscript = { socket, id, params ->
                    assertEquals("tg-1", params.getString("session_id"))
                    assertEquals("latest", params.getString("order"))
                    val cursor = params.opt("cursor") as? String
                    val rows = JSONArray()
                    if (cursor == null) {
                        rows.put(JSONObject().put("row_kind", "compaction").put("role", "system").put("text", "Compacted"))
                        rows.put(JSONObject().put("row_kind", "message").put("role", "tool").put("text", "Tool result"))
                        rows.put(JSONObject().put("row_kind", "message").put("role", "user").put("text", "Latest question"))
                        rows.put(JSONObject().put("row_kind", "message").put("role", "assistant").put("text", "Latest answer"))
                    } else {
                        assertEquals("older-1", cursor)
                        rows.put(JSONObject().put("row_kind", "message").put("role", "user").put("text", "Earlier question"))
                        rows.put(JSONObject().put("row_kind", "message").put("role", "assistant").put("text", "Earlier answer"))
                    }
                    val result = JSONObject()
                        .put("rows", rows)
                        .put("next_cursor", if (cursor == null) "older-1" else JSONObject.NULL)
                        .put("reset", false)
                    socket.send(JSONObject().put("jsonrpc", "2.0").put("id", id).put("result", result).toString())
                },
            )
        }) { client, server ->
            val sessions = ChatViewModelTest.MemorySessions()
            val scope = HermesCredentials(server.url("/").toString(), "test-token").chatScope()
            sessions.save(scope, ChatSession(ChatSessionSummary("ada-1", "Ada chat"), listOf(Message(Role.USER, "Local"))))

            withChatModel(client, server, sessions) { chat ->
                chat.openProfileHistory()
                chat.state.first { it.profileHistory.loaded }

                assertTrue(chat.openProfileTranscript("tg-1"))
                val opened = chat.state.first { it.profileTranscript?.loaded == true }
                assertEquals(
                    listOf(
                        Message(Role.USER, "Latest question"),
                        Message(Role.ASSISTANT, "Latest answer"),
                    ),
                    opened.profileTranscript?.messages,
                )
                assertEquals("older-1", opened.profileTranscript?.nextCursor)

                chat.loadProfileTranscript()
                val paged = chat.state.first { it.profileTranscript?.nextCursor == null && !it.profileTranscript!!.loading }
                assertEquals(
                    listOf(
                        Message(Role.USER, "Earlier question"),
                        Message(Role.ASSISTANT, "Earlier answer"),
                        Message(Role.USER, "Latest question"),
                        Message(Role.ASSISTANT, "Latest answer"),
                    ),
                    paged.profileTranscript?.messages,
                )

                // Read-only view cannot send or mutate the active local chat.
                chat.editDraft("Should not send")
                chat.send { error("Unexpected call") }
                assertFalse(chat.state.value.sending)
                assertNotEquals(null, chat.state.value.profileTranscript)

                // Selecting the active local Ada chat closes the read-only transcript cleanly.
                assertTrue(chat.selectChat("ada-1"))
                assertNull(chat.state.value.profileTranscript)
                assertNull(sessions.load(scope, "tg-1"))
            }
        }
    }

    @Test
    fun handlesOlderGatewayWithoutHistoryCapabilityTruthfully() {
        val methods = mutableListOf<String>()
        withGatewayClient(upgrades = 2, gateway = { sessions ->
            TestGateway(
                billingError = false,
                nextSession = sessions,
                onMethod = methods::add,
                capabilities = emptyList(),
            )
        }) { client, server ->
            withChatModel(client, server) { chat ->
                chat.openProfileHistory()
                val state = chat.state.first { it.profileHistory.unsupported }
                assertEquals("This Hermes gateway doesn’t support profile history.", state.profileHistory.unsupportedReason)
                assertNull(state.profileHistory.error)
                assertEquals(listOf("runtime.describe"), methods)
            }
        }
    }

    @Test
    fun settingsListsTheCatalogTestsSelectedModelsAndSavesTheDefault() {
        val fixture = ModelGatewayFixture(probeFailure = mapOf("plus" to "billing", "starter" to "rate_limit"))
        withGatewayClient(upgrades = 4, gateway = { fixture.listener() }) { client, server ->
            server.enqueue(MockResponse().setBody("""{"ok":false,"confirm_required":true}"""))
            server.enqueue(MockResponse().setBody("""{"ok":true,"provider":"third","model":"ready"}"""))
            withChatModel(client, server) { chat ->
                chat.loadModels(refresh = true)
                val settings = chat.state.first { !it.modelSettings.busy }.modelSettings
                val catalog = requireNotNull(settings.catalog)
                assertEquals(listOf("starter", "plus", "offline", "ready", "locked"), catalog.models.map { it.id.model })
                assertEquals(HermesModelId("primary", "starter"), catalog.defaultModel)
                assertEquals(HermesModelAvailability.UNAVAILABLE, catalog.models.single { it.id.model == "offline" }.availability)
                assertEquals(HermesModelAvailability.AUTH_REQUIRED, catalog.models.single { it.id.model == "locked" }.availability)
                assertEquals(HermesModelAvailability.LISTED, catalog.models.single { it.id.model == "ready" }.availability)

                chat.testSelectedModel()
                assertTrue(chat.state.first { !it.modelSettings.busy }.modelSettings.status.orEmpty().contains("rate or usage limit"))
                chat.chooseModel(HermesModelId("primary", "plus"))
                chat.testSelectedModel()
                assertTrue(chat.state.first { !it.modelSettings.busy }.modelSettings.status.orEmpty().contains("billing or quota"))
                chat.chooseModel(HermesModelId("third", "ready"))
                chat.testSelectedModel()
                assertEquals("ready (third) responded to the test.", chat.state.first { !it.modelSettings.busy }.modelSettings.status)
                assertEquals(3, fixture.deleted.get())

                chat.setSelectedDefault()
                val guarded = chat.state.first { !it.modelSettings.busy }.modelSettings
                assertTrue(guarded.confirmDefault)
                assertEquals(catalog.defaultModel, guarded.catalog?.defaultModel)
                chat.setSelectedDefault()
                val applied = chat.state.first { !it.modelSettings.busy }.modelSettings
                assertEquals(HermesModelId("third", "ready"), applied.catalog?.defaultModel)
                assertFalse(applied.confirmDefault)
                assertTrue(fixture.chatPrompts.isEmpty())
            }
            repeat(4) { assertTrue(server.takeRequest(2, SECONDS) != null) }
            for (confirm in listOf(false, true)) {
                val request = requireNotNull(server.takeRequest(2, SECONDS))
                assertEquals("/api/model/set", request.path)
                assertEquals("POST", request.method)
                assertEquals("Bearer test-token", request.getHeader("Authorization"))
                assertEquals(confirm, JSONObject(request.body.readUtf8()).getBoolean("confirm_expensive_model"))
            }
        }
    }

    @Test
    fun recoversRateLimitAndUnavailableModelWithoutReplayingTheAdmittedMessage() {
        for (reason in listOf("rate_limit", "model_not_found", "usage_window")) {
            val fixture = ModelGatewayFixture(chatFailure = reason, probeFailure = mapOf("plus" to "rate_limit"))
            val releaseProbe = CompletableDeferred<Pair<WebSocket, String>>()
            fixture.beforeProbeCompletion = { socket, result -> releaseProbe.complete(socket to result) }
            withGatewayClient(upgrades = 3, gateway = { fixture.listener() }) { client, server ->
                withChatModel(client, server) { chat ->
                    chat.onChatForeground()
                    chat.state.first { it.connection == HermesConnectionStatus.CONNECTED }
                    chat.editDraft("Set a timer")
                    chat.send { error("Unexpected local call") }
                    val (socket, terminal) = releaseProbe.await()
                    val checking = chat.state.value
                    assertTrue(checking.sending)
                    assertTrue(checking.chatModelNotice.orEmpty().contains("starter (primary)"))
                    assertTrue(checking.chatModelNotice.orEmpty().contains("testing alternatives"))
                    assertTrue(socket.send(terminal))

                    val switched = chat.state.first { !it.sending }
                    assertTrue(switched.chatModelNotice.orEmpty().contains("from starter (primary) to ready (third)"))
                    assertTrue(switched.error.orEmpty().contains("Check whether any requested action happened"))
                    assertEquals("Set a timer", switched.draft)
                    assertEquals(1, fixture.chatPrompts.size)
                    assertEquals(listOf("plus", "ready"), fixture.probeModels.toList())
                    assertEquals(2, fixture.deleted.get())
                    val chatId = switched.sessionId

                    chat.editDraft("What model is selected?")
                    chat.send { error("Unexpected local call") }
                    val replied = chat.state.first { !it.sending }
                    assertEquals(chatId, replied.sessionId)
                    assertEquals("Reply from ready", replied.messages.last().text)
                    assertEquals(listOf("starter", "ready"), fixture.chatPrompts.toList())
                }
            }
        }
    }

    @Test
    fun keepsTheOriginalFailureVisibleWhenNoProbeCanVerifyItsModel() {
        val fixture = ModelGatewayFixture(
            chatFailure = "model_not_found",
            probeFailure = mapOf("plus" to "model_not_found"),
            substitutedProbe = "ready",
        )
        withGatewayClient(upgrades = 2, gateway = { fixture.listener() }) { client, server ->
            withChatModel(client, server) { chat ->
                chat.editDraft("Set a timer")
                chat.send { error("Unexpected local call") }
                val result = chat.state.first { !it.sending }
                assertTrue(result.chatModelNotice.orEmpty().contains("starter (primary) is unavailable"))
                assertTrue(result.chatModelNotice.orEmpty().contains("couldn’t verify a working alternative"))
                assertEquals("Set a timer", result.draft)
                assertEquals(0, fixture.switches.get())
                assertEquals(1, fixture.chatPrompts.size)
                assertEquals(2, fixture.deleted.get())
            }
        }
    }

    @Test
    fun settingsSwitchesTheCurrentChatAndHonorsTheGatewayConfirmation() {
        val fixture = ModelGatewayFixture(requireChatConfirmation = true)
        withGatewayClient(upgrades = 5, gateway = { fixture.listener() }) { client, server ->
            withChatModel(client, server) { chat ->
                chat.onChatForeground()
                chat.state.first { it.connection == HermesConnectionStatus.CONNECTED }
                chat.editDraft("First message")
                chat.send { error("Unexpected local call") }
                chat.state.first { !it.sending }
                chat.loadModels()
                val settings = chat.state.first { !it.modelSettings.busy }.modelSettings
                val original = HermesModelId("primary", "starter")
                val target = HermesModelId("third", "ready")
                assertEquals(original, settings.catalog?.currentModel)
                chat.chooseModel(target)
                chat.setSelectedChatModel()
                val guarded = chat.state.first { !it.modelSettings.busy }.modelSettings
                assertEquals(original, guarded.catalog?.currentModel)
                assertEquals("fixture-confirmation", guarded.chatConfirmation)
                chat.setSelectedChatModel()
                val applied = chat.state.first { !it.modelSettings.busy }.modelSettings
                assertEquals(target, applied.catalog?.currentModel)
                assertEquals(original, applied.catalog?.defaultModel)
                assertEquals(1, fixture.switches.get())
            }
        }
    }

    @Test
    fun fallbackDoesNotConfirmAGuardedSwitch() {
        val fixture = ModelGatewayFixture(chatFailure = "rate_limit", requireChatConfirmation = true)
        withGatewayClient(upgrades = 2, gateway = { fixture.listener() }) { client, server ->
            withChatModel(client, server) { chat ->
                chat.editDraft("Set a timer")
                chat.send { error("Unexpected local call") }
                val result = chat.state.first { !it.sending }
                assertTrue(result.chatModelNotice.orEmpty().contains("Select it in Settings"))
                assertFalse(result.chatModelNotice.orEmpty().contains("Ada switched"))
                assertEquals(0, fixture.switches.get())
                assertEquals(1, fixture.chatPrompts.size)
            }
        }
    }

    @Test
    fun showsTheGatewayFallbackNoticeWhenHermesFinishesTheOriginalTurn() {
        val fixture = ModelGatewayFixture(nativeFallback = true)
        withGatewayClient(upgrades = 1, gateway = { fixture.listener() }) { client, server ->
            withChatModel(client, server) { chat ->
                chat.editDraft("Hello")
                chat.send { error("Unexpected local call") }
                val result = chat.state.first { !it.sending }
                assertEquals("Hermes switched from starter to ready after a rate limit.", result.chatModelNotice)
                assertNull(result.error)
                assertEquals(1, fixture.chatPrompts.size)
                assertEquals(0, fixture.switches.get())
            }
        }
    }

    private class ModelGatewayFixture(
        private val chatFailure: String? = null,
        private val probeFailure: Map<String, String> = emptyMap(),
        private val substitutedProbe: String? = null,
        private val requireChatConfirmation: Boolean = false,
        private val nativeFallback: Boolean = false,
    ) {
        private val next = AtomicInteger()
        private val probes = ConcurrentHashMap<String, HermesModelId>()
        private val starting = HermesModelId("primary", "starter")
        @Volatile private var chatModel = starting
        @Volatile var beforeProbeCompletion: ((WebSocket, String) -> Boolean)? = null
        val deleted = AtomicInteger()
        val switches = AtomicInteger()
        val chatPrompts = CopyOnWriteArrayList<String>()
        val probeModels = CopyOnWriteArrayList<String>()

        fun listener() = object : WebSocketListener() {
            override fun onMessage(webSocket: WebSocket, text: String) {
                val request = JSONObject(text)
                val id = request.getInt("id")
                val params = request.getJSONObject("params")
                val session = params.nonEmptyString("session_id")
                val probe = session?.let(probes::get)
                val result = when (request.getString("method")) {
                    "runtime.describe" -> JSONObject()
                    "model.options" -> JSONObject(MODEL_OPTIONS)
                    "session.create" -> {
                        if (params.optBoolean("hidden")) {
                            val probeId = "probe-${next.incrementAndGet()}"
                            check(params.getString("source") == "oneshot")
                            check(params.getJSONArray("toolsets").length() == 0)
                            check(params.getBoolean("safe_mode"))
                            probes[probeId] = requireNotNull(params.modelId())
                            snapshot(probeId).put("info", probes.getValue(probeId).toJson().put("tool_count", 0)
                                .put("launch_request", JSONObject().put("safe_mode", true)))
                        } else snapshot("chat")
                    }
                    "session.resume" -> snapshot(requireNotNull(session))
                    "session.info" -> if (probe != null && probe.model == substitutedProbe) starting.toJson()
                        else (probe ?: chatModel).toJson()
                    "session.mutate" -> {
                        check(params.getLong("expected_revision") == 4L)
                        check(params.getLong("expected_generation") == 2L)
                        check(params.getString("request_id").isNotEmpty())
                        val payload = params.getJSONObject("payload")
                        if (params.getString("operation") == "delete") {
                            check(probes.remove(requireNotNull(session)) != null)
                            deleted.incrementAndGet()
                            JSONObject()
                        } else {
                            check(session == "chat")
                            if (requireChatConfirmation && payload.optString("confirm") != "fixture-confirmation") {
                                JSONObject().put("status", "confirmation_required").put("confirm", "fixture-confirmation")
                            } else {
                                chatModel = requireNotNull(payload.modelId())
                                switches.incrementAndGet()
                                chatModel.toJson()
                            }
                        }
                    }
                    "prompt.submit" -> {
                        val admission = "admission-$id"
                        if (nativeFallback) {
                            val event = JSONObject().put("session_id", session).put("type", "status.update")
                                .put("admission_id", admission).put("payload", JSONObject()
                                    .put("kind", "fallback")
                                    .put("text", "Hermes switched from starter to ready after a rate limit."))
                            webSocket.send(JSONObject().put("method", "event").put("params", event).toString())
                        }
                        webSocket.send(response(id, JSONObject().put("admission_id", admission)))
                        val reason = if (probe == null) {
                            chatPrompts += chatModel.model
                            chatFailure?.takeIf { chatModel == starting }
                        } else {
                            check(params.getString("text") == "Reply with OK for this model connection test.")
                            probeModels += probe.model
                            probeFailure[probe.model]
                        }
                        val payload = JSONObject().put("status", "complete").put("text", "Reply from ${(probe ?: chatModel).model}")
                        if (reason != null) {
                            payload.put("status", "error").put("outcome", "failed")
                            payload.put("error_surface", (probe ?: chatModel).toJson().put("code", reason))
                        }
                        val event = JSONObject().put("session_id", session).put("type", "message.complete")
                            .put("admission_id", admission).put("payload", payload)
                        val frame = JSONObject().put("method", "event").put("params", event).toString()
                        if (probe == null || beforeProbeCompletion?.invoke(webSocket, frame) != true) webSocket.send(frame)
                        return
                    }
                    else -> error("Unexpected fixture method")
                }
                webSocket.send(response(id, result))
            }
        }

        private fun response(id: Int, result: JSONObject) = JSONObject().put("jsonrpc", "2.0")
            .put("id", id).put("result", result).toString()

        private fun snapshot(session: String) = JSONObject()
            .put("session_id", session).put("stored_session_id", session)
            .put("revision", 4).put("execution_generation", 2)

        private companion object {
            val MODEL_OPTIONS = """
                {"provider":"primary","model":"starter","providers":[
                    {"slug":"primary","name":"Primary","authenticated":true,
                    "models":["starter","plus","offline"],"unavailable_models":["offline"]},
                    {"slug":"third","name":"Third Provider","authenticated":true,"models":["ready"]},
                    {"slug":"signed-out","name":"Signed Out","authenticated":false,"models":["locked"]}
                ]}
            """.trimIndent()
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
        onDescribe: (WebSocket, String) -> Unit = { socket, reply -> socket.send(reply) },
        onServerResponse: () -> Unit = {},
        test: (HermesGatewayAssistant, MockWebServer) -> Unit,
    ) {
        withGatewayClient(rejectedToken, upgradeDelaySeconds, upgrades, { nextSession ->
            TestGateway(
                billingError, nextSession, onMethod, onPrompt,
                onDescribe = onDescribe,
                onServerResponse = onServerResponse,
            )
        }) { client, server ->
            HermesGatewayAssistant(server.url("/").toString(), "test-token", client, onNotificationRequest).use { assistant ->
                test(assistant, server)
            }
        }
    }

    private fun withGatewayClient(
        rejectedToken: Boolean = false,
        upgradeDelaySeconds: Long = 0,
        upgrades: Int,
        gateway: (AtomicInteger) -> WebSocketListener,
        test: (OkHttpClient, MockWebServer) -> Unit,
    ) {
        val certificate = HeldCertificate.Builder().addSubjectAlternativeName("localhost").build()
        val serverTls = HandshakeCertificates.Builder().heldCertificate(certificate).build()
        val clientTls = HandshakeCertificates.Builder().addTrustedCertificate(certificate.certificate).build()
        val client = HermesGatewayAssistant.defaultClient.newBuilder()
            .sslSocketFactory(clientTls.sslSocketFactory(), clientTls.trustManager)
            .build()

        MockWebServer().use { server ->
            server.useHttps(serverTls.sslSocketFactory(), false)
            val nextSession = AtomicInteger()
            repeat(upgrades) {
                val response = if (rejectedToken) MockResponse().setResponseCode(401)
                    else MockResponse().withWebSocketUpgrade(gateway(nextSession))
                server.enqueue(response.setHeadersDelay(upgradeDelaySeconds, SECONDS))
            }
            test(client, server)
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun withChatModel(
        client: OkHttpClient,
        server: MockWebServer,
        sessions: ChatSessionStore = ChatViewModelTest.MemorySessions(),
        test: suspend (ChatViewModel) -> Unit,
    ) {
        Executors.newSingleThreadExecutor().asCoroutineDispatcher().use { main ->
            Dispatchers.setMain(main)
            try {
                runBlocking {
                    withContext(main) {
                        val store = ChatViewModelTest.MemoryStore()
                        store.save(HermesCredentials(server.url("/").toString(), "test-token"))
                        val models = ViewModelStore()
                        val chat = ChatViewModel(store, sessions, client)
                        models.put("fixture-chat", chat)
                        try {
                            withTimeout(3_000) { test(chat) }
                        } finally {
                            models.clear()
                        }
                    }
                }
            } finally {
                Dispatchers.resetMain()
            }
        }
    }

    private class TestGateway(
        private val billingError: Boolean,
        private val nextSession: AtomicInteger,
        private val onMethod: (String) -> Unit = {},
        private val onPrompt: (String) -> Unit = {},
        private val onUpgrade: () -> Unit = {},
        private val onDescribe: (WebSocket, String) -> Unit = { socket, reply -> socket.send(reply) },
        private val onCreate: (WebSocket, String) -> Unit = { socket, reply -> socket.send(reply) },
        private val onServerResponse: () -> Unit = {},
        private val beforeCompletion: (WebSocket, String) -> Boolean = { _, _ -> false },
        private val omitLiveIdOnCreate: Int? = null,
        private val capabilities: List<String> = emptyList(),
        private val onSessionList: ((WebSocket, Int, JSONObject) -> Unit)? = null,
        private val onSessionTranscript: ((WebSocket, Int, JSONObject) -> Unit)? = null,
        private val rateLimitError: Boolean = false,
    ) : WebSocketListener() {
        override fun onOpen(webSocket: WebSocket, response: Response) = onUpgrade()

        override fun onMessage(webSocket: WebSocket, text: String) {
            val request = JSONObject(text)
            if (request.optString("id") == "idle-probe") {
                check(request.getJSONObject("error").getInt("code") == -32601)
                onServerResponse()
                return
            }
            val id = request.getInt("id")
            val method = request.getString("method")
            onMethod(method)
            when (method) {
                "runtime.describe" -> {
                    val result = JSONObject()
                    if (capabilities.isNotEmpty()) result.put("capabilities", JSONArray(capabilities))
                    onDescribe(webSocket, response(id, result))
                }
                "session.list" -> onSessionList?.invoke(webSocket, id, request.optJSONObject("params") ?: JSONObject())
                    ?: webSocket.send(JSONObject().put("jsonrpc", "2.0").put("id", id)
                        .put("error", JSONObject().put("code", -32601)).toString())
                "session.transcript" -> onSessionTranscript?.invoke(webSocket, id, request.optJSONObject("params") ?: JSONObject())
                    ?: webSocket.send(JSONObject().put("jsonrpc", "2.0").put("id", id)
                        .put("error", JSONObject().put("code", -32601)).toString())
                "session.create" -> {
                    val session = nextSession.incrementAndGet()
                    val result = JSONObject().put("stored_session_id", "stored-$session")
                    if (session != omitLiveIdOnCreate) result.put("session_id", "live-$session")
                    onCreate(webSocket, response(id, result))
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
                    if (userText == "disconnect-before-receipt") {
                        webSocket.close(1011, "Fixture disconnect before receipt")
                        return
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
                    val completed = completion(params.getString("session_id"), admission, reply)
                    if (!beforeCompletion(webSocket, completed)) webSocket.send(completed)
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
            else if (rateLimitError) payload.put("status", "error").put("failure_reason", "rate_limit")
            val event = JSONObject().put("session_id", session).put("type", "message.complete")
                .put("admission_id", admission).put("payload", payload)
            return JSONObject().put("jsonrpc", "2.0").put("method", "event").put("params", event).toString()
        }
    }
}
