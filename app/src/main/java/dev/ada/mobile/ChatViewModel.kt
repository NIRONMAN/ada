package dev.ada.mobile

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import java.net.MalformedURLException
import java.net.URL
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class ChatState(
    val assistantName: String = "Local demo",
    val messages: List<Message> = emptyList(),
    val draft: String = "",
    val sending: Boolean = false,
    val error: String? = null,
)

class ChatViewModel : ViewModel() {
    private var assistant: Assistant = DemoAssistant
    private val mutableState = MutableStateFlow(ChatState())
    val state = mutableState.asStateFlow()

    fun editDraft(text: String) {
        if (state.value.sending) return
        mutableState.value = mutableState.value.copy(draft = text)
    }

    fun connectHermes(address: String, token: String): Boolean {
        if (state.value.sending) return false
        val connection = try {
            val endpoint = address.trim()
            val key = token.trim()
            if (endpoint.startsWith("https://") && URL(endpoint).path.endsWith("/v1/chat/completions")) {
                HermesAssistant(URL(endpoint), key)
            } else {
                HermesGatewayAssistant(endpoint, key)
            }
        } catch (_: MalformedURLException) {
            return false
        } catch (_: IllegalArgumentException) {
            return false
        }
        (assistant as? AutoCloseable)?.close()
        assistant = connection
        mutableState.value = ChatState(assistantName = "Hermes")
        return true
    }

    fun useDemo() {
        if (state.value.sending || assistant === DemoAssistant) return
        (assistant as? AutoCloseable)?.close()
        assistant = DemoAssistant
        mutableState.value = ChatState()
    }

    override fun onCleared() {
        (assistant as? AutoCloseable)?.close()
    }

    fun send() {
        val current = state.value
        val text = current.draft.trim()
        if (text.isEmpty() || current.sending) return
        val history = current.messages + Message(Role.USER, text)
        mutableState.value = current.copy(messages = history, draft = "", sending = true, error = null)
        viewModelScope.launch {
            try {
                val reply = assistant.reply(history)
                mutableState.value = state.value.copy(
                    messages = history + Message(Role.ASSISTANT, reply),
                    sending = false,
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                mutableState.value = state.value.copy(
                    messages = current.messages,
                    draft = current.draft,
                    sending = false,
                    error = if (failure is HermesTurnException) failure.message else
                        "No reply received. Check your connection settings before sending again.",
                )
            }
        }
    }
}
