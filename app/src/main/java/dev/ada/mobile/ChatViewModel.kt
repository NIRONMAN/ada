package dev.ada.mobile

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import java.net.MalformedURLException
import java.net.URL
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

enum class HermesConnectionStatus {
    NOT_CONFIGURED, UNVERIFIED, CHECKING, CONNECTED, CHECK_FAILED, TOKEN_REJECTED,
}

data class ChatState(
    val endpoint: String? = null,
    val connection: HermesConnectionStatus = HermesConnectionStatus.NOT_CONFIGURED,
    val messages: List<Message> = emptyList(),
    val draft: String = "",
    val sending: Boolean = false,
    val replyAccepted: Boolean = false,
    val error: String? = null,
    val notificationRequest: String? = null,
)

internal class ChatViewModel(private val store: HermesCredentialStore) : ViewModel() {
    private var assistant: Assistant? = null
    private var connectionCheck: Job? = null
    private val handledNotificationRequests = mutableSetOf<String>()
    private var credentials: HermesCredentials? = null
    private val mutableState = MutableStateFlow(ChatState())
    val state = mutableState.asStateFlow()

    init {
        try {
            store.load()?.let { applyConnection(it, createAssistant(it)) }
        } catch (_: Exception) {
            mutableState.value = ChatState(error = "Could not restore your connection. Enter it again in Settings.")
        }
    }

    fun editDraft(text: String) {
        if (state.value.sending) return
        mutableState.value = mutableState.value.copy(draft = text)
    }

    fun savedToken(): String? = credentials?.token

    fun checkHermes(showProgress: Boolean = true) {
        val active = assistant ?: return
        if (state.value.sending || connectionCheck?.isActive == true) return
        if (showProgress || state.value.connection == HermesConnectionStatus.UNVERIFIED) {
            mutableState.value = state.value.copy(connection = HermesConnectionStatus.CHECKING)
        }
        connectionCheck = viewModelScope.launch {
            val status = try {
                active.checkConnection()
                HermesConnectionStatus.CONNECTED
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                failure.connectionStatus()
            }
            if (!state.value.sending) {
                mutableState.value = state.value.copy(connection = status)
            }
        }
    }

    fun connectHermes(address: String, token: String): String? {
        if (state.value.sending) return "Wait for the current reply before changing the connection."
        val endpoint = address.trim()
        val previous = credentials
        val key = token.trim().ifEmpty {
            previous?.takeIf { it.endpoint == endpoint }?.token.orEmpty()
        }
        if (previous?.endpoint == endpoint && previous.token == key) return null

        val updated = HermesCredentials(endpoint, key)
        val connection = try {
            createAssistant(updated)
        } catch (_: MalformedURLException) {
            return "Enter a secure gateway URL and API token."
        } catch (_: IllegalArgumentException) {
            return "Enter a secure gateway URL and API token."
        }
        try {
            store.save(updated)
        } catch (_: Exception) {
            return "Could not save the Hermes connection on this device."
        }
        applyConnection(updated, connection)
        return null
    }

    fun forgetHermes(): String? {
        if (state.value.sending) return "Wait for the current reply before removing the connection."
        try {
            store.clear()
        } catch (_: Exception) {
            return "Could not remove the saved Hermes connection."
        }
        applyConnection(null, null)
        return null
    }

    private fun createAssistant(credentials: HermesCredentials): Assistant {
        val endpoint = credentials.endpoint
        if (endpoint.startsWith("https://")) {
            val url = URL(endpoint)
            if (url.path.endsWith("/v1/chat/completions")) return HermesAssistant(url, credentials.token)
        }
        return HermesGatewayAssistant(endpoint, credentials.token, onNotificationRequest = { requestId ->
            if (handledNotificationRequests.add(requestId)) {
                mutableState.value = state.value.copy(notificationRequest = requestId)
            }
        })
    }

    private fun applyConnection(updated: HermesCredentials?, connection: Assistant?) {
        connectionCheck?.cancel()
        connectionCheck = null
        (assistant as? AutoCloseable)?.close()
        handledNotificationRequests.clear()
        credentials = updated
        assistant = connection
        mutableState.value = ChatState(
            endpoint = updated?.endpoint,
            connection = if (updated == null) HermesConnectionStatus.NOT_CONFIGURED else HermesConnectionStatus.UNVERIFIED,
            draft = state.value.draft,
        )
    }

    override fun onCleared() {
        (assistant as? AutoCloseable)?.close()
    }

    fun send(onCallDemo: (String) -> Unit) {
        val current = state.value
        val text = current.draft.trim()
        if (text.isEmpty() || current.sending) return
        val history = current.messages + Message(Role.USER, text)
        val demo = parseCallDemo(text)
        if (demo != null) {
            mutableState.value = current.copy(messages = history, draft = "", error = null)
            onCallDemo(demo)
            return
        }
        val activeAssistant = assistant
        if (activeAssistant == null) {
            mutableState.value = current.copy(error = "Set up a connection in Settings to send a message.")
            return
        }
        if (activeAssistant !is HermesGatewayAssistant) {
            connectionCheck?.cancel()
            connectionCheck = null
        }
        mutableState.value = current.copy(
            messages = history,
            draft = "",
            sending = true,
            error = null,
            connection = if (current.connection == HermesConnectionStatus.CONNECTED) {
                current.connection
            } else HermesConnectionStatus.CHECKING,
        )
        viewModelScope.launch {
            try {
                val reply = activeAssistant.reply(history) {
                    mutableState.value = state.value.copy(replyAccepted = true, connection = HermesConnectionStatus.CONNECTED)
                }
                mutableState.value = state.value.copy(
                    messages = history + Message(Role.ASSISTANT, reply),
                    sending = false,
                    replyAccepted = false,
                    connection = HermesConnectionStatus.CONNECTED,
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                mutableState.value = state.value.copy(
                    messages = current.messages,
                    draft = current.draft,
                    sending = false,
                    replyAccepted = false,
                    connection = if (failure is HermesTurnException && failure.gatewayResponded) {
                        HermesConnectionStatus.CONNECTED
                    } else failure.connectionStatus(),
                    error = when (failure) {
                        is HermesTurnException -> failure.message
                        is HermesAuthenticationException -> "The API token was rejected. Update it in Settings."
                        else -> "No reply received. Check your connection settings before sending again."
                    },
                )
            }
        }
    }
}

private fun Exception.connectionStatus() = if (this is HermesAuthenticationException) {
    HermesConnectionStatus.TOKEN_REJECTED
} else HermesConnectionStatus.CHECK_FAILED

internal const val CALL_DEMO_MESSAGE = "Hi, this is Ada. Your call demo is working."

internal fun parseCallDemo(text: String): String? {
    val command = text.substringBefore(':').trim().trimEnd('.', '!', '?')
    if (!command.equals("call me", ignoreCase = true)) return null
    return text.substringAfter(':', "").trim().take(500).ifEmpty { CALL_DEMO_MESSAGE }
}
