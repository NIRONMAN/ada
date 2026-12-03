package dev.ada.mobile

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class ChatViewModelTest {
    @Test
    fun callDemoWorksLocallyAndKeepsTheRequestedMessage() {
        val chat = ChatViewModel(MemoryStore())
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
        assertNull(ChatViewModel(store).connectHermes(endpoint, "test-key"))

        val restored = ChatViewModel(store)
        assertEquals(endpoint, restored.state.value.endpoint)
        assertEquals(HermesConnectionStatus.UNVERIFIED, restored.state.value.connection)
        assertEquals("test-key", restored.savedToken())
        assertNull(restored.forgetHermes())
        assertNull(restored.savedToken())
        assertEquals(HermesConnectionStatus.NOT_CONFIGURED, restored.state.value.connection)
        assertNull(ChatViewModel(store).state.value.endpoint)
    }

    @Test
    fun blankTokenKeepsExistingCredentialOnlyForTheSameEndpoint() {
        val store = MemoryStore()
        val chat = ChatViewModel(store)
        assertNull(chat.connectHermes(endpoint, "test-key"))
        assertNull(chat.connectHermes(endpoint, ""))
        assertNotNull(chat.connectHermes("wss://other.example.test", ""))
        assertEquals(endpoint, store.credentials?.endpoint)
        assertEquals("test-key", store.credentials?.token)
    }

    @Test
    fun invalidSettingsPreserveTheCurrentDraft() {
        val chat = ChatViewModel(MemoryStore())
        chat.editDraft("Keep this draft")
        val before = chat.state.value

        assertNotNull(chat.connectHermes("http://hermes.example.test", "test-key"))
        assertNotNull(chat.connectHermes(endpoint, ""))
        assertEquals(before, chat.state.value)
    }

    private class MemoryStore : HermesCredentialStore {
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
