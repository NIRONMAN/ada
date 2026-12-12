package dev.ada.mobile

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.res.painterResource

internal fun appendToDraft(draft: String, text: String?): String {
    val addition = text?.trim().orEmpty()
    if (addition.isEmpty()) return draft
    return if (draft.isBlank()) addition else "$draft\n$addition"
}

@Composable
internal fun VoiceInput(enabled: Boolean, onTranscript: (String) -> Unit) {
    var explained by rememberSaveable { mutableStateOf(false) }
    var explain by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK && enabled) {
            val text = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull { it.isNotBlank() }
            if (text == null) error = "No speech detected. Try again or type your message."
            else onTranscript(text)
        } else if (result.resultCode != Activity.RESULT_CANCELED) {
            error = "Couldn’t add speech to this draft. Try again or type your message."
        }
    }
    fun dictate() {
        try {
            launcher.launch(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak your message for Ada")
                putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            })
        } catch (_: ActivityNotFoundException) {
            error = "Enable a speech recognition app on this phone or type your message."
        } catch (_: SecurityException) {
            error = "Check microphone access for your speech recognition app or type your message."
        }
    }
    IconButton(onClick = { if (explained) dictate() else explain = true }, enabled = enabled) {
        Icon(painterResource(R.drawable.ic_mic), "Dictate message")
    }
    if (explain) {
        AlertDialog(
            onDismissRequest = { explain = false },
            title = { Text("Dictate a message") },
            text = { Text("Your phone’s speech service may process audio online. Ada receives the text for you to edit and sends it only when you tap Send.") },
            confirmButton = {
                TextButton(onClick = { explain = false; explained = true; dictate() }, enabled = enabled) {
                    Text("Start dictation")
                }
            },
            dismissButton = { TextButton(onClick = { explain = false }) { Text("Cancel") } },
        )
    }
    error?.let { message ->
        AlertDialog(
            onDismissRequest = { error = null },
            title = { Text("Voice input unavailable") },
            text = { Text(message) },
            confirmButton = { TextButton(onClick = { error = null }) { Text("OK") } },
        )
    }
}
