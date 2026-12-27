package dev.ada.mobile

import org.json.JSONObject
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import java.net.MalformedURLException
import java.net.URL
import java.security.MessageDigest
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient

enum class HermesConnectionStatus {
    NOT_CONFIGURED, UNVERIFIED, CHECKING, CONNECTED, CHECK_FAILED, TOKEN_REJECTED,
}

internal enum class AssistantBackend(val label: String) { HERMES("Hermes"), OPENCLAW("OpenClaw") }

internal data class ChatState(
    val backend: AssistantBackend = AssistantBackend.HERMES,
    val persona: Persona = Persona.defaults.first { it.backend == backend },
    val personas: List<Persona> = Persona.defaults,
    val endpoint: String? = null,
    val connection: HermesConnectionStatus = HermesConnectionStatus.NOT_CONFIGURED,
    val messages: List<Message> = emptyList(),
    val draft: String = "",
    val sending: Boolean = false,
    val usageAccessRequested: Boolean = false,
    val usageShareRequested: Boolean = false,
    val replyAccepted: Boolean = false,
    val error: String? = null,
    val notificationRequest: String? = null,
    val sessions: List<ChatSessionSummary> = emptyList(),
    val historyQuery: String = "",
    val hasMoreSessions: Boolean = false,
    val historyError: String? = null,
    val selectedSession: ChatSessionSummary? = null,
    val profileHistory: ProfileHistory = ProfileHistory(),
    val profileTranscript: ProfileTranscript? = null,
    val modelSettings: ModelSettings = ModelSettings(),
    val chatModelNotice: String? = null,
    val connectionDetail: String? = null,
    val streamingReply: String = "",
    val openClawTools: List<OpenClawToolEvent> = emptyList(),
    val openClawNotice: String? = null,
    val openClawSessionReady: Boolean = false,
) {
    val serverHistoryAvailable: Boolean get() = backend == AssistantBackend.OPENCLAW ||
        personas.none { it.backend == backend && it !in Persona.defaults }

    val sessionId: String? get() = selectedSession?.id
}

internal data class ModelSettings(
    val catalog: HermesModels? = null,
    val selected: HermesModelId? = null,
    val busy: Boolean = false,
    val status: String? = null,
    val confirmDefault: Boolean = false,
    val chatConfirmation: String? = null,
)

internal data class ProfileHistory(
    val chats: List<HermesHistoryChat> = emptyList(),
    val nextCursor: String? = null,
    val loaded: Boolean = false,
    val loading: Boolean = false,
    val error: String? = null,
    val unsupported: Boolean = false,
)

internal data class ProfileTranscript(
    val chat: HermesHistoryChat,
    val messages: List<Message> = emptyList(),
    val nextCursor: String? = null,
    val loading: Boolean = false,
    val error: String? = null,
    val unsupported: Boolean = false,
)

internal const val CHAT_SESSION_PAGE_SIZE = 20

internal enum class AdaCallReadiness { UNAVAILABLE, NOTIFICATIONS_OFF, CALLS_OFF, READY }

internal class ChatViewModel(
    private val store: HermesCredentialStore,
    private val sessions: ChatSessionStore,
    private val gatewayClient: OkHttpClient = HermesGatewayAssistant.defaultClient,
    private val readAppUsage: suspend () -> String? = { null },
    private val hasUsageAccess: () -> Boolean = { true },
    private val openClawStore: HermesCredentialStore? = null,
    initialBackend: AssistantBackend = AssistantBackend.HERMES,
    private val saveBackend: (AssistantBackend) -> Unit = {},
    private val personaStore: PersonaStore? = null,
    initialPersonaId: String? = null,
    private val savePersonaSelection: (Persona) -> Unit = {},
    private val openClawIdentity: () -> OpenClawIdentity = lazy { OpenClawIdentity.generate() }::value,
    private val phoneTools: PhoneTools? = null,
    private val callReadiness: () -> AdaCallReadiness = { AdaCallReadiness.UNAVAILABLE },
) : ViewModel() {
    private var assistant: Assistant? = null
    private val personaDrafts = mutableMapOf<String, String>()
    private var connectionCheck: Job? = null
    private var foreground = false
    private val handledNotificationRequests = mutableSetOf<String>()
    private var credentials: HermesCredentials? = null
    private var sessionScope: String? = null
    private var gatewaySessionId: String? = null
    private var profileHistoryJob: Job? = null
    private var profileTranscriptJob: Job? = null
    private var profileChats = emptyList<HermesHistoryChat>()
    private val initialPersonas = Persona.defaults + personaStore?.load().orEmpty()
    private val initialPersona = initialPersonas.firstOrNull { it.id == initialPersonaId }
        ?: Persona.defaults.first { it.backend == initialBackend }
    private val initialState = ChatState(initialPersona.backend, initialPersona, initialPersonas)
    private val mutableState = MutableStateFlow(initialState)
    val state = mutableState.asStateFlow()

    init {
        try {
            activeStore().load()?.let { applyConnection(it, restoreAssistant(it, initialPersona)) }
        } catch (_: Exception) {
            mutableState.value = initialState.copy(error = "Could not restore your connection. Enter it again in Settings.")
        }
    }

    fun editDraft(text: String) {
        if (state.value.sending) return
        mutableState.value = mutableState.value.copy(draft = text, usageAccessRequested = false, usageShareRequested = false)
    }

    fun canManageModels(): Boolean = assistant is HermesGatewayAssistant || assistant is OpenClawAssistant

    fun savedToken(): String? = credentials?.token

    fun newChat() = selectChat(null)

    fun searchChats(query: String) {
        if (query == state.value.historyQuery) return
        mutableState.value = state.value.copy(
            historyQuery = query, sessions = emptyList(), hasMoreSessions = false,
        )
        refreshChats()
    }

    fun loadMoreChats() {
        val current = state.value
        if (current.historyError != null) {
            val limit = if (current.hasMoreSessions) current.sessions.size + CHAT_SESSION_PAGE_SIZE
                else maxOf(CHAT_SESSION_PAGE_SIZE, current.sessions.size)
            readChats(emptyList(), limit)
        } else if (current.hasMoreSessions) {
            readChats(current.sessions, CHAT_SESSION_PAGE_SIZE)
        }
    }

    private fun refreshChats() = readChats(emptyList(), maxOf(CHAT_SESSION_PAGE_SIZE, state.value.sessions.size))

    private fun readChats(previous: List<ChatSessionSummary>, limit: Int) {
        val scope = sessionScope ?: return
        val current = state.value
        try {
            val page = sessions.list(scope, current.historyQuery.trim(), previous.size, limit + 1)
            mutableState.value = current.copy(
                sessions = previous + page.take(limit),
                hasMoreSessions = page.size > limit,
                historyError = null,
            )
        } catch (_: Exception) {
            mutableState.value = current.copy(historyError = "Couldn’t load saved chats.")
        }
    }

    fun openProfileHistory() {
        val history = state.value.profileHistory
        if (!history.loaded && !history.loading && history.error == null && !history.unsupported) {
            loadProfileHistory()
        }
    }

    fun loadProfileHistory(refresh: Boolean = false) {
        val scope = sessionScope ?: return
        val current = state.value.profileHistory
        if (current.loading || current.unsupported) return
        val gateway = assistant
        if ((gateway !is HermesGatewayAssistant && gateway !is OpenClawAssistant) || !state.value.serverHistoryAvailable) {
            updateProfileHistory(current.copy(unsupported = true))
            return
        }
        val cursor = current.nextCursor.takeUnless { refresh }
        if (current.loaded && cursor == null && !refresh && current.error == null) return
        updateProfileHistory(current.copy(loading = true, error = null))
        profileHistoryJob = viewModelScope.launch {
            try {
                val page = when (gateway) {
                    is OpenClawAssistant -> gateway.listStoredChats(cursor)
                    is HermesGatewayAssistant -> gateway.listStoredChats(cursor)
                    else -> error("Server history unavailable")
                }
                check(cursor == null || cursor != page.nextCursor)
                val previous = profileChats.takeUnless { cursor == null }.orEmpty()
                profileChats = (previous + page.chats).distinctBy { it.id }
                updateProfileHistory(ProfileHistory(
                    chats = if (gateway is OpenClawAssistant) profileChats
                        else profileChats.withoutLocalMatches(sessions.gatewayIds(scope)),
                    nextCursor = page.nextCursor,
                    loaded = true,
                ))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                updateProfileHistory(current.copy(
                    loading = false,
                    unsupported = failure.isHistoryUnsupported(),
                    error = if (failure.isHistoryUnsupported()) null
                        else failure.historyError("Couldn’t load server chats."),
                ))
            }
        }
    }

    private fun updateProfileHistory(history: ProfileHistory) {
        mutableState.value = state.value.copy(profileHistory = history)
    }

    private fun refreshProfileMatches(scope: String) {
        val history = state.value.profileHistory
        if (profileChats.isEmpty() || assistant is OpenClawAssistant) return
        try {
            updateProfileHistory(history.copy(chats = profileChats.withoutLocalMatches(sessions.gatewayIds(scope))))
        } catch (_: Exception) {
            updateProfileHistory(history.copy(chats = emptyList(), error = "Couldn’t match your saved Ada chats."))
        }
    }

    fun openProfileTranscript(id: String): Boolean {
        val chat = state.value.profileHistory.chats.firstOrNull { it.id == id } ?: return false
        closeProfileTranscript()
        mutableState.value = state.value.copy(profileTranscript = ProfileTranscript(chat))
        loadProfileTranscript()
        return true
    }

    fun loadProfileTranscript() {
        val current = state.value.profileTranscript ?: return
        val gateway = assistant
        if (gateway !is HermesGatewayAssistant && gateway !is OpenClawAssistant) return
        if (current.loading || current.unsupported ||
            current.messages.isNotEmpty() && current.nextCursor == null && current.error == null
        ) return
        updateProfileTranscript(current.copy(loading = true, error = null))
        profileTranscriptJob = viewModelScope.launch {
            try {
                val page = when (gateway) {
                    is OpenClawAssistant -> gateway.readStoredTranscript(current.chat.id, current.nextCursor)
                    is HermesGatewayAssistant -> gateway.readStoredTranscript(current.chat.id, current.nextCursor)
                    else -> error("Server history unavailable")
                }
                check(page.reset || current.nextCursor == null || current.nextCursor != page.nextCursor)
                updateProfileTranscript(current.copy(
                    messages = page.messages + current.messages.takeUnless { page.reset }.orEmpty(),
                    nextCursor = page.nextCursor,
                    loading = false,
                    error = null,
                ))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                updateProfileTranscript(current.copy(
                    loading = false,
                    unsupported = failure.isHistoryUnsupported(),
                    error = if (failure.isHistoryUnsupported()) null
                        else failure.historyError("Couldn’t load this transcript."),
                ))
            }
        }
    }

    fun closeProfileTranscript() {
        profileTranscriptJob?.cancel()
        profileTranscriptJob = null
        if (state.value.profileTranscript != null) updateProfileTranscript(null)
    }

    private fun updateProfileTranscript(transcript: ProfileTranscript?) {
        mutableState.value = state.value.copy(profileTranscript = transcript)
    }

    fun selectChat(id: String?): Boolean = changeSessions("Could not open that chat.") { scope ->
        closeProfileTranscript()
        if (id != null && id == state.value.sessionId) return@changeSessions
        val session = id?.let { checkNotNull(sessions.load(scope, it)) }
        sessions.select(scope, id)
        showSession(session)
    }

    fun renameChat(id: String, title: String): Boolean {
        val clean = title.trim()
        if (clean.isEmpty() || clean.length > 100) return false
        return changeSessions("Could not rename that chat.") { scope ->
            sessions.rename(scope, id, clean)
            mutableState.value = state.value.copy(
                selectedSession = state.value.selectedSession?.let { if (it.id == id) it.copy(title = clean) else it },
                error = null,
            )
            refreshChats()
        }
    }

    fun deleteChat(id: String): Boolean = changeSessions("Could not delete that chat from this phone.") { scope ->
        sessions.delete(scope, id)
        refreshProfileMatches(scope)
        if (state.value.sessionId == id) showSession(null)
        mutableState.value = state.value.copy(error = null)
        refreshChats()
    }

    private inline fun changeSessions(error: String, change: (String) -> Unit): Boolean {
        val scope = sessionScope ?: return false
        if (state.value.sending || state.value.modelSettings.busy) return false
        return try {
            change(scope)
            true
        } catch (_: Exception) {
            mutableState.value = state.value.copy(error = error)
            false
        }
    }

    private fun showSession(session: ChatSession?) {
        gatewaySessionId = session?.gatewayId
        mutableState.value = state.value.copy(
            selectedSession = session?.summary,
            messages = session?.messages.orEmpty(),
            draft = session?.pendingDraft.orEmpty(),
            usageAccessRequested = false,
            usageShareRequested = false,
            notificationRequest = null,
            chatModelNotice = null,
            streamingReply = "",
            openClawTools = emptyList(),
            openClawNotice = null,
            openClawSessionReady = assistant is OpenClawAssistant && gatewaySessionId != null,
            modelSettings = ModelSettings(),
            error = session?.pendingDraft?.let {
                "A previous send didn’t finish in Ada. Check whether any requested action happened before sending again."
            },
        )
    }

    private fun saveTurn(messages: List<Message>, pendingDraft: String? = null) {
        val scope = sessionScope ?: return
        val current = state.value
        val summary = current.selectedSession ?: ChatSessionSummary(
            UUID.randomUUID().toString(),
            (messages.firstOrNull()?.text ?: checkNotNull(pendingDraft))
                .trim().lineSequence().first().take(72),
        )
        try {
            sessions.save(scope, ChatSession(summary, messages, gatewaySessionId, pendingDraft))
        } catch (_: Exception) {
            throw ChatSaveException()
        }
        mutableState.value = current.copy(selectedSession = summary)
        refreshProfileMatches(scope)
        refreshChats()
    }

    fun checkHermes(showProgress: Boolean = true) {
        val active = assistant ?: return
        if (state.value.sending || connectionCheck?.isActive == true) return
        if (showProgress || state.value.connection == HermesConnectionStatus.UNVERIFIED) {
            mutableState.value = state.value.copy(connection = HermesConnectionStatus.CHECKING)
        }
        connectionCheck = viewModelScope.launch {
            var detail: String? = null
            val status = try {
                active.checkConnection()
                active.confirmedConnectionStatus()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                detail = (failure as? OpenClawException)?.message
                failure.connectionStatus()
            }
            if (assistant === active && !state.value.sending) {
                mutableState.value = state.value.copy(connection = status, connectionDetail = detail)
            }
        }
    }

    fun onChatForeground() {
        foreground = true
        checkHermes()
    }

    fun onChatBackground() {
        foreground = false
        cancelConnectionCheck()
        if (!state.value.sending) releaseIdleGateway()
    }

    private fun cancelConnectionCheck() {
        connectionCheck?.cancel()
        connectionCheck = null
    }

    private fun releaseIdleGateway() {
        val gateway = assistant as? AutoCloseable ?: return
        if (assistant is OpenClawAssistant &&
            (state.value.modelSettings.busy || profileHistoryJob?.isActive == true || profileTranscriptJob?.isActive == true)
        ) return
        gateway.close()
        if (state.value.connection in setOf(HermesConnectionStatus.CONNECTED, HermesConnectionStatus.CHECKING)) {
            mutableState.value = state.value.copy(connection = HermesConnectionStatus.UNVERIFIED)
        }
    }

    fun loadModels(refresh: Boolean = false) = runModelOperation("Loading models…") { gateway, session, settings ->
        val catalog = when (gateway) {
            is OpenClawAssistant -> gateway.listModels(session, refresh)
            is HermesGatewayAssistant -> gateway.listModels(session, refresh)
            else -> error("Model management unavailable")
        }
        settings.copy(
            catalog = catalog,
            selected = settings.selected?.takeIf { id -> catalog.models.any { it.id == id } }
                ?: catalog.currentModel ?: catalog.defaultModel ?: catalog.models.firstOrNull()?.id,
            status = if (catalog.models.isEmpty()) "This connection returned no models." else null,
            confirmDefault = false,
            chatConfirmation = null,
        )
    }

    fun chooseModel(model: HermesModelId) {
        val settings = state.value.modelSettings
        if (settings.busy || settings.catalog?.models?.none { it.id == model } != false) return
        mutableState.value = state.value.copy(modelSettings = settings.copy(
            selected = model, status = null, confirmDefault = false, chatConfirmation = null,
        ))
    }

    fun testSelectedModel() = withSelectedModel("Testing the selected model…") { gateway, _, settings, model ->
        settings.copy(status = (gateway as HermesGatewayAssistant).testModel(model).message, confirmDefault = false, chatConfirmation = null)
    }

    fun setSelectedDefault() = withSelectedModel("Saving the default model…") { gateway, _, settings, model ->
        if ((gateway as HermesGatewayAssistant).setDefaultModel(model, settings.confirmDefault)) {
            settings.copy(
                catalog = settings.catalog?.copy(defaultModel = model),
                status = "${model.display} is the default for new chats.",
                confirmDefault = false,
                chatConfirmation = null,
            )
        } else settings.copy(
            chatConfirmation = null,
            status = "The server flagged this model as potentially expensive. Confirm to set it as the profile default.",
            confirmDefault = true,
        )
    }

    fun setSelectedChatModel() = withSelectedModel("Switching this chat’s model…") { gateway, session, settings, model ->
        val result = when {
            session == null -> HermesModelSwitch.Unconfirmed
            gateway is HermesGatewayAssistant -> gateway.setChatModel(session, model, settings.chatConfirmation)
            gateway is OpenClawAssistant && gateway.setChatModel(session, model) -> HermesModelSwitch.Applied
            else -> HermesModelSwitch.Unconfirmed
        }
        when (result) {
            HermesModelSwitch.Applied -> settings.copy(
                catalog = settings.catalog?.copy(currentModel = model),
                status = "This chat now uses ${model.display}.",
                chatConfirmation = null,
                confirmDefault = false,
            )
            is HermesModelSwitch.Confirmation -> settings.copy(
                status = "The server flagged a cost or context change. Confirm to use this model in this chat.",
                chatConfirmation = result.token,
                confirmDefault = false,
            )
            HermesModelSwitch.Unconfirmed -> settings.copy(
                status = "Ada couldn’t confirm the switch. Refresh models to check the current model.",
                chatConfirmation = null,
                confirmDefault = false,
            )
        }
    }

    private fun withSelectedModel(
        progress: String,
        operation: suspend (Assistant, String?, ModelSettings, HermesModelId) -> ModelSettings,
    ) = runModelOperation(progress) { gateway, session, settings ->
        val model = settings.selected
        if (model == null || settings.catalog?.models?.any { it.id == model && it.selectable } != true) settings
        else operation(gateway, session, settings, model)
    }

    private fun runModelOperation(
        progress: String,
        operation: suspend (Assistant, String?, ModelSettings) -> ModelSettings,
    ) {
        val gateway = assistant
        if (gateway !is HermesGatewayAssistant && gateway !is OpenClawAssistant) return
        val current = state.value
        val settings = current.modelSettings
        if (current.sending || settings.busy) return
        val session = gatewaySessionId
        mutableState.value = current.copy(modelSettings = settings.copy(busy = true, status = progress))
        viewModelScope.launch {
            val updated = try {
                operation(gateway, session, settings)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                settings.copy(
                    confirmDefault = false,
                    chatConfirmation = null,
                    status = when (failure) {
                        is HermesAuthenticationException -> "The server rejected the saved token."
                        is OpenClawException -> failure.message
                        else -> "Ada couldn’t complete the model request. Check the server and try again."
                    },
                )
            }
            if (assistant === gateway && gatewaySessionId == session && state.value.modelSettings.busy) {
                mutableState.value = state.value.copy(modelSettings = updated)
            }
            if (!foreground && gateway is OpenClawAssistant) releaseIdleGateway()
        }
    }

    private fun activeStore(backend: AssistantBackend = state.value.backend): HermesCredentialStore =
        if (backend == AssistantBackend.HERMES) store else checkNotNull(openClawStore)

    fun switchBackend(backend: AssistantBackend): String? =
        if (backend == state.value.backend) null
        else switchPersona(Persona.defaults.first { it.backend == backend }.id)

    fun addPersona(profile: JSONObject): String? {
        val persona = try {
            Persona.parse(profile)
        } catch (_: Exception) {
            return "Enter a name, backend and prompt within the displayed limits."
        }
        val personas = state.value.personas + persona
        try {
            checkNotNull(personaStore).save(personas.filterNot { it in Persona.defaults })
        } catch (_: Exception) {
            return "Could not save the persona on this phone."
        }
        mutableState.value = state.value.copy(personas = personas)
        if (!state.value.serverHistoryAvailable) {
            profileHistoryJob?.cancel()
            profileHistoryJob = null
            profileChats = emptyList()
            closeProfileTranscript()
            updateProfileHistory(ProfileHistory())
        }
        return null
    }

    fun switchPersona(id: String): String? {
        val previous = state.value
        if (id == previous.persona.id) return null
        if (previous.sending || previous.modelSettings.busy) return "Wait for the current request before switching personas."
        val persona = previous.personas.firstOrNull { it.id == id } ?: return "This persona is unavailable."
        try {
            val updated = activeStore(persona.backend).load()
            val connection = updated?.let { restoreAssistant(it, persona) }
            saveBackend(persona.backend)
            savePersonaSelection(persona)
            personaDrafts[previous.persona.id] = previous.draft
            applyConnection(updated, connection, persona)
            personaDrafts.remove(id)?.let(::editDraft)
        } catch (_: Exception) {
            return "Could not switch personas on this phone."
        }
        if (foreground) checkHermes()
        return null
    }

    fun connectHermes(address: String, token: String): String? {
        if (state.value.sending || state.value.modelSettings.busy) return "Wait for the current request before changing the connection."
        val endpoint = address.trim()
        val previous = credentials
        val key = token.trim().ifEmpty {
            previous?.takeIf { it.endpoint == endpoint }?.token.orEmpty()
        }
        if (assistant != null && previous?.endpoint == endpoint && previous.token == key) return null

        val isOpenClaw = state.value.backend == AssistantBackend.OPENCLAW
        val historyEndpoint = previous?.takeIf { isOpenClaw && it.token == key }?.let {
            val trimmed = endpoint.trimEnd('/')
            it.historyEndpoint?.takeIf { _ -> it.endpoint.trimEnd('/') == trimmed }
                ?: it.endpoint.takeIf { old -> legacyOpenClawWebSocketEndpoint(old) == trimmed }
        }
        val updated = HermesCredentials(endpoint, key, historyEndpoint)
        val connection = try {
            createAssistant(updated)
        } catch (_: MalformedURLException) {
            return "Enter a secure server URL and API token."
        } catch (_: IllegalArgumentException) {
            return if (isOpenClaw) openClawConnectionHelp else "Enter a secure server URL and API token."
        }
        try {
            activeStore().save(updated)
        } catch (_: Exception) {
            return "Could not save the connection on this device."
        }
        applyConnection(updated, connection)
        return null
    }

    fun forgetHermes(): String? {
        if (state.value.sending || state.value.modelSettings.busy) return "Wait for the current request before removing the connection."
        try {
            activeStore().clear()
        } catch (_: Exception) {
            return "Could not remove the saved connection."
        }
        applyConnection(null, null)
        return null
    }

    private fun createAssistant(credentials: HermesCredentials, persona: Persona = state.value.persona): Assistant {
        val endpoint = credentials.endpoint
        if (persona.backend == AssistantBackend.OPENCLAW) {
            val namespace = MessageDigest.getInstance("SHA-256")
                .digest("${persona.id}:${credentials.chatScope()}".toByteArray(Charsets.UTF_8))
                .take(16).joinToString("") { "%02x".format(it) }
            return OpenClawAssistant(
                endpoint, credentials.token, openClawIdentity, "ada-$namespace", gatewayClient, persona.systemInstruction,
                phoneTools = phoneTools,
                onConnectionLost = { gateway ->
                    viewModelScope.launch {
                        if (assistant === gateway && !gateway.hasOpenConnection && !state.value.sending &&
                            state.value.connection == HermesConnectionStatus.CONNECTED
                        ) mutableState.value = state.value.copy(connection = HermesConnectionStatus.UNVERIFIED)
                    }
                },
            )
        }
        if (endpoint.startsWith("https://")) {
            val url = URL(endpoint)
            if (url.path.endsWith("/v1/chat/completions")) return HermesAssistant(url, credentials.token, persona.systemInstruction)
        }
        return HermesGatewayAssistant(
            endpoint, credentials.token, gatewayClient,
            systemInstruction = persona.systemInstruction,
            phoneTools = phoneTools,
            onNotificationRequest = { requestId ->
                if (handledNotificationRequests.add(requestId)) {
                    mutableState.value = state.value.copy(notificationRequest = requestId)
                }
            },
            onConnectionLost = { gateway ->
                viewModelScope.launch {
                    if (assistant === gateway && !gateway.hasOpenConnection && !state.value.sending &&
                        connectionCheck?.isActive != true && state.value.connection == HermesConnectionStatus.CONNECTED
                    ) {
                        mutableState.value = state.value.copy(connection = HermesConnectionStatus.UNVERIFIED)
                        if (foreground) checkHermes()
                    }
                }
            },
        )
    }

    private fun restoreAssistant(credentials: HermesCredentials, persona: Persona): Assistant? {
        if (persona.backend == AssistantBackend.OPENCLAW && legacyOpenClawWebSocketEndpoint(credentials.endpoint) != null) {
            return null
        }
        return createAssistant(credentials, persona)
    }

    private fun applyConnection(
        updated: HermesCredentials?, connection: Assistant?, persona: Persona = state.value.persona,
    ) {
        cancelConnectionCheck()
        profileHistoryJob?.cancel()
        profileHistoryJob = null
        profileChats = emptyList()
        closeProfileTranscript()
        (assistant as? AutoCloseable)?.close()
        handledNotificationRequests.clear()
        val draft = state.value.draft.takeIf { persona.id == state.value.persona.id && credentials == null && updated != null }.orEmpty()
        credentials = updated
        assistant = connection
        sessionScope = updated?.chatScope()?.let { scope ->
            when (persona.id) {
                "hermes" -> scope
                "openclaw" -> "openclaw:$scope"
                else -> "persona:${persona.id}:$scope"
            }
        }
        gatewaySessionId = null
        mutableState.value = ChatState(
            backend = persona.backend,
            persona = persona,
            personas = state.value.personas,
            endpoint = updated?.endpoint,
            connectionDetail = openClawConnectionHelp.takeIf { persona.backend == AssistantBackend.OPENCLAW && updated != null && connection == null },
            connection = if (updated == null) HermesConnectionStatus.NOT_CONFIGURED else HermesConnectionStatus.UNVERIFIED,
            draft = draft,
        )
        val scope = sessionScope ?: return
        refreshChats()
        changeSessions("Could not restore saved chats on this phone.") {
            sessions.activeId(scope)?.let { id -> showSession(sessions.load(scope, id)) }
        }
    }

    override fun onCleared() {
        (assistant as? AutoCloseable)?.close()
    }

    fun dismissNotificationRequest(request: String) {
        if (state.value.notificationRequest == request) {
            mutableState.value = state.value.copy(notificationRequest = null)
        }
    }

    fun send(onCallDemo: (String) -> Unit) = send(onCallDemo, shareUsage = false)

    fun dismissUsageShare() {
        mutableState.value = state.value.copy(usageAccessRequested = false, usageShareRequested = false)
    }

    fun refreshUsageAccess() {
        if (!state.value.usageAccessRequested || !hasUsageAccess()) return
        dismissUsageShare()
        send {}
    }

    fun confirmUsageShare() {
        if (!state.value.usageShareRequested) return
        dismissUsageShare()
        send({}, shareUsage = true)
    }

    private fun send(onCallDemo: (String) -> Unit, shareUsage: Boolean) {
        val current = state.value
        val text = current.draft.trim()
        if (text.isEmpty() || current.sending || current.modelSettings.busy || current.profileTranscript != null) return
        val history = current.messages + Message(Role.USER, text)
        val activeAssistant = assistant
        val demo = if (activeAssistant is HermesGatewayAssistant || current.backend == AssistantBackend.OPENCLAW) null else parseCallDemo(text)
        if (demo != null) {
            if (!saveBeforeSend(history)) return
            mutableState.value = state.value.copy(messages = history, draft = "", error = null)
            onCallDemo(demo)
            return
        }
        val wantsUsage = isAppUsageRequest(text)
        if (wantsUsage && !hasUsageAccess()) {
            mutableState.value = current.copy(usageAccessRequested = true, error = null)
            return
        }
        if (activeAssistant == null) {
            mutableState.value = current.copy(error = "Set up a connection in Settings to send a message.")
            return
        }
        if (wantsUsage && !shareUsage) {
            mutableState.value = current.copy(usageShareRequested = true, error = null)
            return
        }
        val wantsNotifications = enableNotifications.matches(text)
        val wantsCall = callRequest.containsMatchIn(text)
        if (wantsNotifications || (wantsCall && activeAssistant is HermesGatewayAssistant)) {
            val readiness = if (activeAssistant is HermesGatewayAssistant) callReadiness() else null
            val reply = when {
                current.backend == AssistantBackend.OPENCLAW ->
                    "Ada push notifications require a Hermes Gateway connection. Switch to a Hermes chat to set them up."
                readiness == null ->
                    "Connect Ada to a Hermes Gateway in Settings to set up Ada push notifications."
                readiness == AdaCallReadiness.UNAVAILABLE -> "Notifications are unavailable in this build of Ada."
                readiness == AdaCallReadiness.NOTIFICATIONS_OFF && wantsCall ->
                    "Tap Enable notifications, allow Android permission if prompted, then send your call request again."
                readiness == AdaCallReadiness.NOTIFICATIONS_OFF -> "Review notification setup for this phone."
                wantsNotifications -> "This phone is already registered for Ada notifications."
                readiness == AdaCallReadiness.CALLS_OFF -> "In Ada Settings, choose Allow incoming calls, then send your request again."
                else -> null
            }
            if (reply != null) {
                val localHistory = history + Message(Role.ASSISTANT, reply)
                if (!saveBeforeSend(localHistory)) return
                mutableState.value = state.value.copy(
                    messages = localHistory,
                    draft = if (wantsCall) current.draft else "",
                    error = null,
                    notificationRequest = if (readiness == AdaCallReadiness.NOTIFICATIONS_OFF) UUID.randomUUID().toString() else null,
                )
                return
            }
        }
        if (!wantsUsage && !saveBeforeSend(current.messages, current.draft)) return
        cancelConnectionCheck()
        mutableState.value = state.value.copy(
            messages = history,
            draft = "",
            sending = true,
            chatModelNotice = null,
            streamingReply = "",
            openClawTools = emptyList(),
            openClawNotice = null,
            connectionDetail = null,
            error = null,
            connection = if (current.connection == HermesConnectionStatus.CONNECTED &&
                activeAssistant.confirmedConnectionStatus() == HermesConnectionStatus.CONNECTED
            ) {
                current.connection
            } else HermesConnectionStatus.CHECKING,
        )
        viewModelScope.launch {
            var deviceResult: Message? = null
            val showPhoneResult: (PhoneToolResult) -> Unit = { result ->
                val message = Message(Role.ASSISTANT, result.message)
                deviceResult = message
                mutableState.value = state.value.copy(messages = history + message)
            }
            try {
                val usage = if (wantsUsage) readAppUsage() else null
                if (wantsUsage && usage == null) {
                    val needsAccess = !hasUsageAccess()
                    mutableState.value = state.value.copy(
                        messages = current.messages,
                        draft = current.draft,
                        sending = false,
                        connection = current.connection,
                        usageAccessRequested = needsAccess,
                        error = if (needsAccess) null else "Ada couldn’t read app usage from Android. Try again.",
                    )
                    return@launch
                }
                if (wantsUsage) saveTurn(current.messages, current.draft)
                val request = if (usage == null) text else "$text\n\n$usage"
                val outgoing = if (activeAssistant is HermesGatewayAssistant) {
                    val instructions = if (wantsCall) "$hermesScheduleInstructions $adaCallInstructions" else hermesScheduleInstructions
                    history.dropLast(1) + Message(Role.USER, "$request\n\n$instructions")
                } else current.messages + Message(Role.USER, request)
                val onAccepted = {
                    mutableState.value = state.value.copy(replyAccepted = true, connection = HermesConnectionStatus.CONNECTED)
                }
                val reply = when (activeAssistant) {
                    is HermesGatewayAssistant -> activeAssistant.replyInSession(outgoing, gatewaySessionId, onPhoneResult = showPhoneResult, onSession = { id ->
                        gatewaySessionId = id
                        saveTurn(current.messages, current.draft)
                    }, onAccepted = onAccepted, onModelStatus = { notice ->
                        mutableState.value = state.value.copy(chatModelNotice = notice, modelSettings = ModelSettings())
                    })
                    is OpenClawAssistant -> activeAssistant.replyInSession(
                        outgoing, checkNotNull(state.value.sessionId), { gatewaySessionId },
                        onSession = { id ->
                            gatewaySessionId = id
                            saveTurn(current.messages, current.draft)
                            mutableState.value = state.value.copy(openClawSessionReady = true, modelSettings = ModelSettings())
                            updateProfileHistory(ProfileHistory())
                        },
                        onText = { mutableState.value = state.value.copy(streamingReply = it) },
                        onTool = { event ->
                            val tools = state.value.openClawTools
                            val updated = if (tools.any { it.id == event.id }) tools.map { if (it.id == event.id) event else it }
                                else (tools + event).takeLast(6)
                            mutableState.value = state.value.copy(openClawTools = updated)
                        },
                        onPhoneResult = showPhoneResult,
                        onAccepted = onAccepted,
                    )
                    else -> activeAssistant.reply(outgoing, onAccepted)
                }
                val completed = history + listOfNotNull(deviceResult, reply?.let { Message(Role.ASSISTANT, it) }
                    ?.takeUnless { it == deviceResult })
                val saveError = try {
                    saveTurn(completed)
                    null
                } catch (_: ChatSaveException) {
                    "This reply is visible here, but Ada couldn’t save it on this phone."
                }
                mutableState.value = state.value.copy(
                    messages = completed,
                    sending = false,
                    replyAccepted = false,
                    streamingReply = "",
                    openClawNotice = if (reply == null) "OpenClaw finished. Check the server transcript for any saved reply." else null,
                    connection = activeAssistant.confirmedConnectionStatus(),
                    error = saveError,
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                val completedAction = deviceResult?.let { history + it }
                completedAction?.let { saveBeforeSend(it) }
                mutableState.value = state.value.copy(
                    messages = completedAction ?: current.messages,
                    draft = if (completedAction == null) current.draft else "",
                    sending = false,
                    replyAccepted = false,
                    streamingReply = "",
                    connection = if ((failure is ChatSaveException || failure is OpenClawException ||
                            failure is HermesTurnException && failure.gatewayResponded) &&
                        activeAssistant.confirmedConnectionStatus() == HermesConnectionStatus.CONNECTED
                    ) {
                        HermesConnectionStatus.CONNECTED
                    } else failure.connectionStatus(),
                    error = when (failure) {
                        is ChatSaveException -> "Ada couldn’t save this chat on this phone. Your message wasn’t sent."
                        is HermesTurnException -> failure.message
                        is OpenClawException -> failure.message
                        is HermesAuthenticationException -> "The API token was rejected. Update it in Settings."
                        else -> "No reply received. Check your connection settings before sending again."
                    },
                )
            } finally {
                if (!foreground) releaseIdleGateway()
            }
        }
    }

    private fun saveBeforeSend(messages: List<Message>, pendingDraft: String? = null): Boolean = try {
        saveTurn(messages, pendingDraft)
        true
    } catch (_: ChatSaveException) {
        mutableState.value = state.value.copy(error = "Could not save the chat on this phone.")
        false
    }
}

private fun List<HermesHistoryChat>.withoutLocalMatches(localIds: Set<String>): List<HermesHistoryChat> =
    filterNot { chat -> chat.gatewayIds.any { it in localIds } }

private fun Exception.isHistoryUnsupported(): Boolean =
    this is HermesHistoryUnsupported || this is HermesRpcRejected && code == -32601

private fun Exception.historyError(fallback: String): String =
    when (this) {
        is HermesAuthenticationException -> "The API token was rejected. Update it in Settings."
        is OpenClawException -> message ?: fallback
        else -> fallback
    }

private class ChatSaveException : Exception()

private fun Assistant.confirmedConnectionStatus(): HermesConnectionStatus =
    when {
        this is HermesGatewayAssistant && !hasOpenConnection -> HermesConnectionStatus.UNVERIFIED
        this is OpenClawAssistant && !hasOpenConnection -> HermesConnectionStatus.UNVERIFIED
        else -> HermesConnectionStatus.CONNECTED
    }

private fun Exception.connectionStatus() = if (this is HermesAuthenticationException || this is OpenClawAuthenticationException) {
    HermesConnectionStatus.TOKEN_REJECTED
} else HermesConnectionStatus.CHECK_FAILED

internal const val openClawConnectionHelp =
    "Enter a wss:// Gateway URL or ws://127.0.0.1 for local testing, and a Gateway token."

private fun legacyOpenClawWebSocketEndpoint(endpoint: String): String? {
    val websocket = when {
        endpoint.startsWith("https://") -> "wss://" + endpoint.removePrefix("https://")
        endpoint.startsWith("http://") -> "ws://" + endpoint.removePrefix("http://")
        else -> return null
    }.trimEnd('/').removeSuffix("/v1/chat/completions").trimEnd('/')
    return runCatching { OpenClawAssistant.validateEndpoint(websocket) }.getOrNull()
}

internal const val CALL_DEMO_MESSAGE = "Hi, this is Ada. Your call demo is working."

private val enableNotifications = Regex(
    "(?:please\\s+)?(?:enable|turn on)\\s+(?:ada\\s+)?notifications[.!?]*", RegexOption.IGNORE_CASE,
)
internal val callRequest = Regex(
    "^(?:please\\s+)?(?:(?:can|could|would|will) you\\s+)?(?:please\\s+)?" +
        "(?:call me(?=\\s*[:,.!?]|$|\\s+(?:now|right now|back|later|today|tonight|tomorrow|" +
        "this|next|in|at|on|after|before|when|every|around|as soon as|and|to|with|please|" +
        "Monday|Tuesday|Wednesday|Thursday|Friday|Saturday|Sunday)\\b)" +
        "|(?:give me|schedule)\\s+(?:an?\\s+)?(?:ada\\s+)?call\\b)",
    RegexOption.IGNORE_CASE,
)
private const val hermesScheduleInstructions = "For requests to do work later or on a recurring schedule, " +
    "create a persistent Hermes scheduler job. Use Hermes cronjob_manage for general tasks. " +
    "Do not sleep or wait in this chat. Confirm only the schedule that Hermes saved."

private const val adaCallInstructions = "This is a request for an incoming Ada call notification. " +
    "Use send_ada_call with the requested spoken message and either a relative delay in seconds or a Hermes schedule. " +
    "If the request needs fresh information at the scheduled time, schedule the work in Hermes and have the job " +
    "invoke send_ada_call when ready. Use an Ada call notification."

internal fun parseCallDemo(text: String): String? {
    val command = text.substringBefore(':').trim().trimEnd('.', '!', '?')
    if (!command.equals("call me", ignoreCase = true)) return null
    return text.substringAfter(':', "").trim().take(500).ifEmpty { CALL_DEMO_MESSAGE }
}
