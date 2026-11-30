package dev.ada.mobile

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ChatViewModelTest {
    @Test
    fun demoAddsOneReplyAndIgnoresDuplicateSendWhileWaiting() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val chat = ChatViewModel()
            chat.editDraft("  Hello Ada  ")
            chat.send()
            chat.send()
            assertTrue(chat.state.value.sending)

            runCurrent()

            val state = chat.state.value
            assertFalse(state.sending)
            assertEquals("", state.draft)
            assertEquals(listOf(Role.USER, Role.ASSISTANT), state.messages.map { it.role })
            assertEquals("Hello Ada", state.messages.first().text)
            assertTrue(state.messages.last().text.isNotBlank())
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun invalidHermesSettingsPreserveTheCurrentDraft() {
        val chat = ChatViewModel()
        chat.editDraft("Keep this draft")
        val before = chat.state.value

        assertFalse(chat.connectHermes("http://hermes.example.test/v1/chat/completions", "test-key"))
        assertFalse(chat.connectHermes("https://hermes.example.test/v1/chat/completions", ""))
        assertEquals(before, chat.state.value)
    }

    @Test
    fun switchingAssistantsClearsTheDraft() {
        val chat = ChatViewModel()
        chat.editDraft("Demo draft")

        assertTrue(chat.connectHermes("https://hermes.example.test/v1/chat/completions", "test-key"))
        assertEquals(ChatState(assistantName = "Hermes"), chat.state.value)

        chat.editDraft("Hermes draft")
        chat.useDemo()
        assertEquals(ChatState(), chat.state.value)
    }
}
