package dev.ada.mobile

import org.junit.Assert.assertEquals
import org.junit.Test

class DraftInputTest {
    @Test
    fun missingOrEmptySpeechLeavesDraftUntouched() {
        assertEquals("Keep this ", appendToDraft("Keep this ", null))
        assertEquals("Keep this ", appendToDraft("Keep this ", "  "))
    }

    @Test
    fun suggestionsAndSpeechPreserveExistingText() {
        val draft = appendToDraft("", "Set a timer for 5 minutes.")
        assertEquals("Set a timer for 5 minutes.\nAfter lunch", appendToDraft(draft, " After lunch "))
        assertEquals("After lunch", appendToDraft("  ", "After lunch"))
    }
}
