package dev.ada.mobile

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class ChatViewModelTest {
    @Test
    fun delayedCallWithoutNotificationsShowsEnrollmentAndKeepsTheDraft() {
        val chat = ChatViewModel(MemoryStore()) { AdaCallReadiness.NOTIFICATIONS_OFF }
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
        val chat = ChatViewModel(MemoryStore()) { AdaCallReadiness.READY }
        assertNull(chat.connectHermes(endpoint, "test-key"))
        chat.editDraft("Turn on Ada notifications.")

        chat.send { error("Unexpected local call") }

        assertEquals("Notifications are already enabled.", chat.state.value.messages.last().text)
        assertNull(chat.state.value.notificationRequest)
    }

    @Test
    fun aPhoneWithNotificationsButWithoutCallPermissionShowsTheCallSetting() {
        val chat = ChatViewModel(MemoryStore()) { AdaCallReadiness.CALLS_OFF }
        assertNull(chat.connectHermes(endpoint, "test-key"))
        chat.editDraft("Call me in 30 seconds")

        chat.send { error("Unexpected local call") }

        assertEquals("In Ada Settings, choose Allow incoming calls, then send your request again.",
            chat.state.value.messages.last().text)
        assertNull(chat.state.value.notificationRequest)
    }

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
