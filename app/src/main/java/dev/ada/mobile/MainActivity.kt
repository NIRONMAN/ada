package dev.ada.mobile

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

class MainActivity : ComponentActivity() {
    private val chat by viewModels<ChatViewModel>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MaterialTheme(colorScheme = AdaColors) {
                ChatScreen(chat)
            }
        }
    }
}

private val AdaColors = lightColorScheme(
    primary = Color(0xFF285845),
    primaryContainer = Color(0xFFDCEDE1),
    onPrimaryContainer = Color(0xFF15382C),
    background = Color(0xFFF8F7F2),
    surface = Color(0xFFF8F7F2),
    surfaceVariant = Color(0xFFEBEAE3),
    onSurface = Color(0xFF202821),
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChatScreen(chat: ChatViewModel) {
    val state by chat.state.collectAsStateWithLifecycle()
    var connectionOpen by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()

    LaunchedEffect(state.messages.size) {
        if (state.messages.isNotEmpty()) listState.scrollToItem(state.messages.lastIndex)
    }

    Scaffold(
        modifier = Modifier.imePadding(),
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Ada", fontWeight = FontWeight.Bold)
                        Text(state.assistantName, style = MaterialTheme.typography.labelMedium)
                    }
                },
                actions = {
                    TextButton(onClick = { connectionOpen = true }, enabled = !state.sending) {
                        Text("Assistant")
                    }
                },
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(horizontal = 20.dp)) {
            if (state.messages.isEmpty()) {
                Column(
                    Modifier.weight(1f).fillMaxWidth(),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.Start,
                ) {
                    Text("Start a conversation", style = MaterialTheme.typography.headlineMedium)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        if (state.assistantName == "Local demo")
                            "Try the local demo or connect Hermes from the Assistant menu."
                        else "Messages in this chat are sent to your configured Hermes server.",
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = PaddingValues(vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(state.messages) { message ->
                        MessageBubble(message, state.assistantName)
                    }
                }
            }

            val status = if (state.sending) "Waiting for ${state.assistantName}…" else state.error
            if (status != null) {
                Text(
                    status,
                    modifier = Modifier.padding(bottom = 8.dp)
                        .semantics { liveRegion = LiveRegionMode.Polite },
                    color = if (state.error != null) MaterialTheme.colorScheme.error
                        else MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            Row(
                Modifier.fillMaxWidth().padding(bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedTextField(
                    value = state.draft,
                    onValueChange = chat::editDraft,
                    modifier = Modifier.weight(1f),
                    label = { Text("Message") },
                    enabled = !state.sending,
                    maxLines = 4,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { chat.send() }),
                )
                Button(onClick = chat::send, enabled = state.draft.isNotBlank() && !state.sending) {
                    Text("Send")
                }
            }
        }
    }

    if (connectionOpen) {
        AssistantDialog(
            onDismiss = { connectionOpen = false },
            onDemo = { chat.useDemo(); connectionOpen = false },
            onConnect = { endpoint, token ->
                chat.connectHermes(endpoint, token).also { if (it) connectionOpen = false }
            },
        )
    }
}

@Composable
private fun MessageBubble(message: Message, assistantName: String) {
    val fromUser = message.role == Role.USER
    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (fromUser) Arrangement.End else Arrangement.Start) {
        Surface(
            modifier = Modifier.fillMaxWidth(0.86f),
            shape = MaterialTheme.shapes.large,
            color = if (fromUser) MaterialTheme.colorScheme.primaryContainer
                else MaterialTheme.colorScheme.surfaceVariant,
        ) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                Text(if (fromUser) "You" else assistantName, style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.height(4.dp))
                Text(message.text, style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
}

@Composable
private fun AssistantDialog(
    onDismiss: () -> Unit,
    onDemo: () -> Unit,
    onConnect: (String, String) -> Boolean,
) {
    var endpoint by remember { mutableStateOf("") }
    var token by remember { mutableStateOf("") }
    var invalid by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Choose an assistant") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Switching assistants starts a new chat. Ada keeps chat and connection details in memory.")
                OutlinedTextField(
                    value = endpoint,
                    onValueChange = { endpoint = it; invalid = false },
                    label = { Text("Hermes HTTPS endpoint") },
                    placeholder = { Text("https://host/v1/chat/completions") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    singleLine = true,
                )
                OutlinedTextField(
                    value = token,
                    onValueChange = { token = it; invalid = false },
                    label = { Text("API key") },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    singleLine = true,
                )
                if (invalid) {
                    Text("Enter a valid HTTPS endpoint and API key.", color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { invalid = !onConnect(endpoint, token) }) { Text("Use Hermes") }
        },
        dismissButton = { TextButton(onClick = onDemo) { Text("Use local demo") } },
    )
}
