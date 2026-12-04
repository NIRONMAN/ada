package dev.ada.mobile

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import java.net.MalformedURLException
import java.net.URL
import java.util.UUID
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

internal enum class AdaCallReadiness { UNAVAILABLE, NOTIFICATIONS_OFF, CALLS_OFF, READY }

internal class ChatViewModel(
    private val store: HermesCredentialStore,
    private val callReadiness: () -> AdaCallReadiness = { AdaCallReadiness.UNAVAILABLE },
) : ViewModel() {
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

    fun dismissNotificationRequest(request: String) {
        if (state.value.notificationRequest == request) {
            mutableState.value = state.value.copy(notificationRequest = null)
        }
    }

    fun send(onCallDemo: (String) -> Unit) {
        val current = state.value
        val text = current.draft.trim()
        if (text.isEmpty() || current.sending) return
        val history = current.messages + Message(Role.USER, text)
        val activeAssistant = assistant
        val demo = if (activeAssistant is HermesGatewayAssistant) null else parseCallDemo(text)
        if (demo != null) {
            mutableState.value = current.copy(messages = history, draft = "", error = null)
            onCallDemo(demo)
            return
        }
        if (activeAssistant == null) {
            mutableState.value = current.copy(error = "Set up a connection in Settings to send a message.")
            return
        }
        val wantsNotifications = enableNotifications.matches(text)
        val wantsCall = callRequest.containsMatchIn(text)
        if (activeAssistant is HermesGatewayAssistant && (wantsNotifications || wantsCall)) {
            val readiness = callReadiness()
            val reply = when {
                readiness == AdaCallReadiness.UNAVAILABLE -> "Notifications are unavailable in this build of Ada."
                readiness == AdaCallReadiness.NOTIFICATIONS_OFF && wantsCall ->
                    "Tap Enable notifications, allow Android permission if prompted, then send your call request again."
                readiness == AdaCallReadiness.NOTIFICATIONS_OFF -> "Tap Enable notifications and allow Android permission if prompted."
                wantsNotifications -> "Notifications are already enabled."
                readiness == AdaCallReadiness.CALLS_OFF -> "In Ada Settings, choose Allow incoming calls, then send your request again."
                else -> null
            }
            if (reply != null) {
                mutableState.value = current.copy(
                    messages = history + Message(Role.ASSISTANT, reply),
                    draft = if (wantsCall) current.draft else "",
                    error = null,
                    notificationRequest = if (readiness == AdaCallReadiness.NOTIFICATIONS_OFF) UUID.randomUUID().toString() else null,
                )
                return
            }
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
                val outgoing = if (activeAssistant is HermesGatewayAssistant) {
                    val instructions = if (wantsCall) "$hermesScheduleInstructions $adaCallInstructions" else hermesScheduleInstructions
                    history.dropLast(1) + Message(Role.USER, "$text\n\n$instructions")
                } else history
                val reply = activeAssistant.reply(outgoing) {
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

private val enableNotifications = Regex(
    "(?:please\\s+)?(?:enable|turn on)\\s+(?:ada\\s+)?notifications[.!?]*", RegexOption.IGNORE_CASE,
)
private val callRequest = Regex(
    "^(?:please\\s+)?(?:call me\\b|(?:give me|schedule)\\s+(?:an?\\s+)?(?:ada\\s+)?call\\b)", RegexOption.IGNORE_CASE,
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
