package dev.ada.mobile

import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatViewModelTest {
    @Test
    fun phoneToolsValidateTypedArgumentsBeforeExecuting() = runTest {
        val calls = mutableListOf<Boolean?>()
        val tools = PhoneTools(flashlight = {
            calls += it
            PhoneToolResult("confirmed", "The flashlight is on.", true)
        }, timer = { error("Unexpected timer call") }, alarm = { _, _ -> error("Unexpected alarm call") },
            reminder = { _, _ -> error("Unexpected reminder call") }, camera = { error("Unexpected camera call") })
        assertEquals("invalid_arguments", tools.execute("set_flashlight", JSONObject().put("enabled", "true")).status)
        assertEquals("unsupported", tools.execute("unknown", JSONObject()).status)
        assertEquals("confirmed", tools.execute("set_flashlight", JSONObject().put("enabled", true)).status)
        assertEquals("confirmed", tools.execute("set_flashlight", JSONObject()).status)
        assertEquals(listOf(true, null), calls)
    }

    @Test
    fun delayedCallWithoutNotificationsShowsEnrollmentAndKeepsTheDraft() {
        val chat = ChatViewModel(MemoryStore(), MemorySessions()) { AdaCallReadiness.NOTIFICATIONS_OFF }
        assertNull(chat.connectHermes(endpoint, "test-key"))
        val request = "Call me and tell me the task list in 30 Sec"
        chat.editDraft(request)

        chat.send { error("Unexpected local call") }

        assertEquals(request, chat.state.value.draft)
        assertEquals(Role.ASSISTANT, chat.state.value.messages.last().role)
        assertEquals("Tap Enable notifications, allow Android permission if prompted, then send your call request again.",
            chat.state.value.messages.last().text)
        val card = checkNotNull(chat.state.value.notificationRequest)
        chat.dismissNotificationRequest("older-request")
        assertEquals(card, chat.state.value.notificationRequest)
        chat.dismissNotificationRequest(card)
        assertNull(chat.state.value.notificationRequest)
    }

    @Test
    fun requestingNotificationsAfterEnrollmentDoesNotOpenTheChatCard() {
        val chat = ChatViewModel(MemoryStore(), MemorySessions()) { AdaCallReadiness.READY }
        assertNull(chat.connectHermes(endpoint, "test-key"))
        chat.editDraft("Turn on Ada notifications.")

        chat.send { error("Unexpected local call") }

        assertEquals("This phone is already registered for Ada notifications.", chat.state.value.messages.last().text)
        assertNull(chat.state.value.notificationRequest)
    }

    @Test
    fun openClawAlertDraftExplainsHermesRequirementWithoutSending() {
        val chat = ChatViewModel(
            MemoryStore(), MemorySessions(), openClawStore = MemoryStore(),
            initialBackend = AssistantBackend.OPENCLAW,
        ) { error("OpenClaw must not consult Hermes enrollment") }
        assertNull(chat.connectHermes("wss://claw.example.test", "fixture-key"))
        chat.editDraft("Turn on Ada notifications.")

        chat.send { error("Unexpected local call") }

        assertEquals("Ada push notifications require a Hermes Gateway connection. Switch to a Hermes chat to set them up.",
            chat.state.value.messages.last().text)
        assertFalse(chat.state.value.sending)
        assertNull(chat.state.value.notificationRequest)
        assertEquals("", chat.state.value.draft)
    }

    @Test
    fun hermesChatCompletionsAlertDraftExplainsGatewayRequirementWithoutSending() {
        val chat = ChatViewModel(MemoryStore(), MemorySessions()) { error("Gateway required") }
        assertNull(chat.connectHermes("https://hermes.example.test/v1/chat/completions", "fixture-key"))
        chat.editDraft("Turn on Ada notifications.")

        chat.send { error("Unexpected local call") }

        assertEquals("Connect Ada to a Hermes Gateway in Settings to set up Ada push notifications.",
            chat.state.value.messages.last().text)
        assertFalse(chat.state.value.sending)
        assertNull(chat.state.value.notificationRequest)
    }

    @Test
    fun aPhoneWithNotificationsButWithoutCallPermissionShowsTheCallSetting() {
        val chat = ChatViewModel(MemoryStore(), MemorySessions()) { AdaCallReadiness.CALLS_OFF }
        assertNull(chat.connectHermes(endpoint, "test-key"))
        chat.editDraft("Could you call me in 30 seconds?")

        chat.send { error("Unexpected local call") }

        assertEquals("In Ada Settings, choose Allow incoming calls, then send your request again.",
            chat.state.value.messages.last().text)
        assertNull(chat.state.value.notificationRequest)
    }

    @Test
    fun callRoutingDistinguishesPhoneRequestsFromNamingRequests() {
        listOf("Call me", "Call me: The demo starts now.", "Call me tomorrow",
            "Call me and tell me the task list", "Please give me an Ada call", "Schedule a call tonight",
            "Could you please call me in five minutes?",
        ).forEach { assertTrue(it, callRequest.containsMatchIn(it)) }

        listOf("Call me Ishmael", "Could you call me Ishmael?", "What happens if I say call me?",
        ).forEach { assertFalse(it, callRequest.containsMatchIn(it)) }
    }

    @Test
    fun callDemoWorksLocallyAndKeepsTheRequestedMessage() {
        val chat = ChatViewModel(MemoryStore(), MemorySessions())
        chat.editDraft("Call me: The demo starts now.")
        var spokenMessage: String? = null

        chat.send { spokenMessage = it }

        assertEquals("The demo starts now.", spokenMessage)
        assertEquals("", chat.state.value.draft)
        assertEquals(listOf(Message(Role.USER, "Call me: The demo starts now.")), chat.state.value.messages)
        assertNull(chat.state.value.error)
    }

    @Test
    fun callDemoDoesNotInterceptUnrelatedPrompts() {
        assertEquals(CALL_DEMO_MESSAGE, parseCallDemo("CALL ME!"))
        assertNull(parseCallDemo("What happens if I say call me?"))
        assertNull(parseCallDemo("call me tomorrow"))
    }

    @Test
    fun restoredConnectionCanBeForgotten() {
        val store = MemoryStore()
        assertNull(ChatViewModel(store, MemorySessions()).connectHermes(endpoint, "test-key"))

        val restored = ChatViewModel(store, MemorySessions())
        assertEquals(endpoint, restored.state.value.endpoint)
        assertEquals(HermesConnectionStatus.UNVERIFIED, restored.state.value.connection)
        assertEquals("test-key", restored.savedToken())
        assertNull(restored.forgetHermes())
        assertNull(restored.savedToken())
        assertEquals(HermesConnectionStatus.NOT_CONFIGURED, restored.state.value.connection)
        assertNull(ChatViewModel(store, MemorySessions()).state.value.endpoint)
    }

    @Test
    fun blankTokenKeepsExistingCredentialOnlyForTheSameEndpoint() {
        val store = MemoryStore()
        val chat = ChatViewModel(store, MemorySessions())
        assertNull(chat.connectHermes(endpoint, "test-key"))
        assertNull(chat.connectHermes(endpoint, ""))
        assertNotNull(chat.connectHermes("wss://other.example.test", ""))
        assertEquals(endpoint, store.credentials?.endpoint)
        assertEquals("test-key", store.credentials?.token)
    }

    @Test
    fun invalidSettingsPreserveTheCurrentDraft() {
        val chat = ChatViewModel(MemoryStore(), MemorySessions())
        chat.editDraft("Keep this draft")
        val before = chat.state.value

        assertNotNull(chat.connectHermes("http://hermes.example.test", "test-key"))
        assertNotNull(chat.connectHermes(endpoint, ""))
        assertEquals(before, chat.state.value)
    }

    @Test
    fun keepsSeparateTranscriptsAndRestoresTheSelectedChat() {
        val credentials = MemoryStore()
        val sessions = MemorySessions()
        val chat = ChatViewModel(credentials, sessions) { AdaCallReadiness.READY }
        assertNull(chat.connectHermes(endpoint, "test-key"))

        chat.editDraft("Turn on Ada notifications")
        chat.send { error("Unexpected call") }
        val first = checkNotNull(chat.state.value.sessionId)
        val firstMessages = chat.state.value.messages
        assertTrue(chat.renameChat(first, "Notifications help"))
        assertTrue(chat.newChat())
        assertTrue(chat.state.value.messages.isEmpty())
        chat.editDraft("Enable notifications")
        chat.send { error("Unexpected call") }
        val second = checkNotNull(chat.state.value.sessionId)

        val restored = ChatViewModel(credentials, sessions)
        assertEquals(second, restored.state.value.sessionId)
        assertEquals("Enable notifications", restored.state.value.messages.first().text)
        assertEquals(listOf("Enable notifications", "Notifications help"), restored.state.value.sessions.map { it.title })
        assertTrue(restored.selectChat(first))
        assertEquals(firstMessages, restored.state.value.messages)
        assertTrue(restored.deleteChat(first))
        val afterDelete = ChatViewModel(credentials, sessions)
        assertNull(afterDelete.state.value.sessionId)
        assertEquals(listOf(second), afterDelete.state.value.sessions.map { it.id })
        assertFalse(afterDelete.selectChat(first))
    }

    @Test
    fun switchingCredentialsKeepsAnotherConnectionsHistoryAndDraftOutOfTheNewChat() {
        val sessions = MemorySessions()
        val chat = ChatViewModel(MemoryStore(), sessions) { AdaCallReadiness.READY }
        assertNull(chat.connectHermes(endpoint, "test-key"))
        chat.editDraft("Enable notifications")
        chat.send { error("Unexpected call") }
        val first = checkNotNull(chat.state.value.sessionId)
        chat.editDraft("Private draft")

        assertNull(chat.connectHermes(endpoint, "different-key"))
        assertTrue(chat.state.value.sessions.isEmpty())
        assertEquals("", chat.state.value.draft)
        assertFalse(chat.selectChat(first))
        assertNull(chat.connectHermes(endpoint, "test-key"))
        assertEquals(first, chat.state.value.sessionId)
    }

    @Test
    fun switchingAssistantsKeepsCredentialsDraftsAndChatsSeparate() {
        val hermes = MemoryStore()
        val openClaw = MemoryStore()
        val sessions = MemorySessions()
        var selected = AssistantBackend.HERMES
        val chat = ChatViewModel(hermes, sessions, openClawStore = openClaw, saveBackend = { selected = it }) {
            AdaCallReadiness.READY
        }
        assertNull(chat.connectHermes(endpoint, "hermes-key"))
        chat.editDraft("Enable notifications")
        chat.send { error("Unexpected call") }
        val hermesMessages = chat.state.value.messages
        chat.editDraft("Hermes draft")

        assertNull(chat.switchBackend(AssistantBackend.OPENCLAW))
        assertEquals(AssistantBackend.OPENCLAW, selected)
        assertEquals("", chat.state.value.draft)
        assertTrue(chat.state.value.messages.isEmpty())
        assertNotNull(chat.connectHermes("ws://198.51.100.1:18789", "claw-key"))
        assertNull(chat.connectHermes("ws://127.0.0.1:18789", "claw-key"))
        chat.editDraft("OpenClaw draft")
        assertEquals("claw-key", openClaw.credentials?.token)
        assertEquals("hermes-key", hermes.credentials?.token)

        assertNull(chat.switchBackend(AssistantBackend.HERMES))
        assertEquals(hermesMessages, chat.state.value.messages)
        assertEquals("Hermes draft", chat.state.value.draft)
        assertNull(chat.switchBackend(AssistantBackend.OPENCLAW))
        assertEquals("OpenClaw draft", chat.state.value.draft)
        assertTrue(chat.state.value.messages.isEmpty())

        val restored = ChatViewModel(hermes, sessions, openClawStore = openClaw, initialBackend = selected)
        assertEquals(AssistantBackend.OPENCLAW, restored.state.value.backend)
        assertEquals("ws://127.0.0.1:18789", restored.state.value.endpoint)
    }

    @Test
    fun replacingTheLegacyOpenClawUrlKeepsLocalHistoryForTheSameGatewayAndToken() {
        val saved = HermesCredentials("https://claw.example.test/v1/chat/completions", "fixture-key")
        val openClaw = MemoryStore().apply { save(saved) }
        val sessions = MemorySessions()
        val transcript = listOf(Message(Role.USER, "An older chat"))
        sessions.save("openclaw:${saved.chatScope()}", ChatSession(ChatSessionSummary("old-id", "Older"), transcript, gatewayId = null))
        val chat = ChatViewModel(MemoryStore(), sessions, openClawStore = openClaw, initialBackend = AssistantBackend.OPENCLAW)
        assertEquals(transcript, chat.state.value.messages)
        assertNotNull(chat.state.value.connectionDetail)
        assertNotNull(chat.connectHermes(saved.endpoint, saved.token))
        assertNull(chat.connectHermes("wss://claw.example.test", saved.token))
        assertEquals(transcript, chat.state.value.messages)
        assertFalse(chat.state.value.openClawSessionReady)
        val restored = ChatViewModel(MemoryStore(), sessions, openClawStore = openClaw, initialBackend = AssistantBackend.OPENCLAW)
        assertEquals(transcript, restored.state.value.messages)
        assertNull(restored.connectHermes("wss://another.example.test", saved.token))
        assertTrue(restored.state.value.messages.isEmpty())
    }

    @Test
    fun customHermesPersonaKeepsItsOwnHistoryAndDraftOnTheSharedConnection() {
        val credentials = MemoryStore()
        val sessions = MemorySessions()
        val profiles = object : PersonaStore {
            var entries = emptyList<Persona>()
            override fun load() = entries
            override fun save(personas: List<Persona>) { entries = personas }
        }
        val chat = ChatViewModel(credentials, sessions, personaStore = profiles) { AdaCallReadiness.READY }
        assertNull(chat.connectHermes(endpoint, "fixture-token"))
        chat.editDraft("Enable notifications")
        chat.send {}
        val defaultHistory = chat.state.value.messages
        chat.editDraft("Default draft")

        assertNull(chat.addPersona(JSONObject()
            .put("name", "Planner").put("icon", "P").put("backend", "HERMES")
            .put("prompt", "Give two next steps.")))
        val planner = profiles.entries.single()
        assertEquals("Give two next steps.", planner.systemInstruction)
        assertEquals(planner, Persona.parse(planner.toJson(), planner.id))
        assertNull(chat.switchPersona(planner.id))
        assertEquals("", chat.state.value.draft)
        assertTrue(chat.state.value.messages.isEmpty())
        assertFalse(chat.state.value.serverHistoryAvailable)
        assertEquals("fixture-token", chat.savedToken())

        chat.editDraft("Planner draft")
        assertNull(chat.switchPersona("hermes"))
        assertEquals(defaultHistory, chat.state.value.messages)
        assertEquals("Default draft", chat.state.value.draft)
        assertNull(chat.switchPersona(planner.id))
        assertEquals("Planner draft", chat.state.value.draft)

        val restored = ChatViewModel(credentials, sessions, personaStore = profiles, initialPersonaId = planner.id)
        assertEquals(planner, restored.state.value.persona)
        assertTrue(restored.state.value.messages.isEmpty())
    }

    @Test
    fun pagesAllSavedChatsAndSearchesTheirTitlesAcrossPagesWithinTheConnection() {
        val connection = HermesCredentials(endpoint, "test-key")
        val credentials = MemoryStore().apply { save(connection) }
        val sessions = MemorySessions()
        val total = CHAT_SESSION_PAGE_SIZE * 2 + 3
        val oldest = ChatSessionSummary("chat-0", "Café plans")
        val transcript = listOf(Message(Role.USER, "Find a table"))
        val scope = connection.chatScope()
        sessions.save(scope, ChatSession(oldest, transcript, gatewayId = "saved-hermes-id"))
        for (index in 1 until total) {
            sessions.save(scope, ChatSession(ChatSessionSummary("chat-$index", "Chat $index")))
        }
        sessions.select(scope, oldest.id)
        val otherScope = HermesCredentials(endpoint, "other-key").chatScope()
        sessions.save(otherScope, ChatSession(ChatSessionSummary("private", "Café plans")))
        val chat = ChatViewModel(credentials, sessions)

        assertEquals(CHAT_SESSION_PAGE_SIZE, chat.state.value.sessions.size)
        assertTrue(chat.state.value.hasMoreSessions)
        assertEquals(oldest, chat.state.value.selectedSession)
        assertEquals(transcript, chat.state.value.messages)
        chat.searchChats(" CAFÉ ")
        assertEquals(listOf(oldest), chat.state.value.sessions)
        assertFalse(chat.state.value.hasMoreSessions)
        chat.searchChats("")
        chat.loadMoreChats()
        assertEquals(CHAT_SESSION_PAGE_SIZE * 2, chat.state.value.sessions.size)
        assertTrue(chat.state.value.hasMoreSessions)
        chat.loadMoreChats()
        chat.loadMoreChats()
        assertEquals((total - 1 downTo 0).map { "chat-$it" }, chat.state.value.sessions.map { it.id })
        assertFalse(chat.state.value.hasMoreSessions)
    }

    @Test
    fun savesTheSelectedChatsTitleEvenWhenItIsOutsideTheCurrentHistoryResults() {
        val credentials = MemoryStore()
        val sessions = MemorySessions()
        val chat = ChatViewModel(credentials, sessions) { AdaCallReadiness.READY }
        assertNull(chat.connectHermes(endpoint, "test-key"))
        chat.editDraft("Enable notifications")
        chat.send { error("Unexpected call") }
        val id = checkNotNull(chat.state.value.sessionId)
        assertTrue(chat.renameChat(id, "Original title"))
        chat.searchChats("Different title")
        assertTrue(chat.state.value.sessions.isEmpty())

        chat.editDraft("Enable notifications")
        chat.send { error("Unexpected call") }

        assertEquals(id, chat.state.value.sessionId)
        assertEquals(4, chat.state.value.messages.size)
        assertTrue(chat.state.value.sessions.isEmpty())
        assertEquals("Original title", ChatViewModel(credentials, sessions).state.value.selectedSession?.title)
    }

    @Test
    fun restoresAnInterruptedDraftWithoutSendingIt() {
        val credentials = MemoryStore()
        val connection = HermesCredentials(endpoint, "test-key")
        credentials.save(connection)
        val sessions = MemorySessions()
        sessions.save(connection.chatScope(), ChatSession(
            ChatSessionSummary("fixture-chat", "First prompt"), gatewayId = "fixture-gateway-id", pendingDraft = "First prompt",
        ))
        val chat = ChatViewModel(credentials, sessions)

        assertEquals("First prompt", chat.state.value.draft)
        assertTrue(chat.state.value.messages.isEmpty())
        assertFalse(chat.state.value.sending)
        assertNotNull(chat.state.value.error)
    }

    internal class MemorySessions : ChatSessionStore {
        private val records = mutableMapOf<Pair<String, String>, ChatSession>()
        private val selected = mutableMapOf<String, String?>()

        override fun list(scope: String, query: String, offset: Int, limit: Int) =
            records.filterKeys { it.first == scope }.values.reversed()
                .filter { it.summary.title.contains(query, ignoreCase = true) }
                .map { it.summary }
                .drop(offset)
                .take(limit)
        override fun gatewayIds(scope: String) =
            records.filterKeys { it.first == scope }.values.mapNotNull { it.gatewayId }.toSet()
        override fun activeId(scope: String) = selected[scope]
        override fun select(scope: String, id: String?) { selected[scope] = id }
        override fun load(scope: String, id: String) = records[scope to id]
        override fun save(scope: String, session: ChatSession) {
            val key = scope to session.summary.id
            records.remove(key)
            records[key] = session
            select(scope, session.summary.id)
        }
        override fun rename(scope: String, id: String, title: String) {
            val record = checkNotNull(load(scope, id))
            records[scope to id] = record.copy(summary = record.summary.copy(title = title))
        }
        override fun delete(scope: String, id: String) {
            records.remove(scope to id)
            if (activeId(scope) == id) select(scope, null)
        }
    }

    internal class MemoryStore : HermesCredentialStore {
        var credentials: HermesCredentials? = null

        override fun load() = credentials

        override fun save(credentials: HermesCredentials) {
            this.credentials = credentials
        }

        override fun clear() {
            credentials = null
        }
    }

    private companion object {
        const val endpoint = "wss://hermes.example.test"
    }
}
