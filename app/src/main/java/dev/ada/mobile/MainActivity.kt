package dev.ada.mobile

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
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
                AdaScreen(chat)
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
private fun AdaScreen(chat: ChatViewModel) {
    val state by chat.state.collectAsStateWithLifecycle()
    var settingsSelected by rememberSaveable { mutableStateOf(false) }
    BackHandler(enabled = settingsSelected) { settingsSelected = false }

    Scaffold(
        modifier = Modifier.imePadding(),
        topBar = {
            Column {
                TopAppBar(
                    title = {
                        Column {
                            Text("Ada", fontWeight = FontWeight.Bold)
                            Text(state.assistantName, style = MaterialTheme.typography.labelMedium)
                        }
                    },
                )
                PrimaryTabRow(selectedTabIndex = if (settingsSelected) 1 else 0) {
                    Tab(selected = !settingsSelected, onClick = { settingsSelected = false }, text = { Text("Chat") })
                    Tab(selected = settingsSelected, onClick = { settingsSelected = true }, text = { Text("Settings") })
                }
            }
        },
    ) { padding ->
        val content = Modifier.fillMaxSize().padding(padding).padding(horizontal = 20.dp)
        if (settingsSelected) {
            HermesSettings(
                modifier = content,
                sending = state.sending,
                onDemo = { chat.useDemo(); settingsSelected = false },
                onConnect = { endpoint, token ->
                    chat.connectHermes(endpoint, token).also { if (it) settingsSelected = false }
                },
            )
        } else {
            ChatScreen(chat, state, content)
        }
    }
}

@Composable
private fun ChatScreen(chat: ChatViewModel, state: ChatState, modifier: Modifier) {
    val listState = rememberLazyListState()
    LaunchedEffect(state.messages.size) {
        if (state.messages.isNotEmpty()) listState.scrollToItem(state.messages.lastIndex)
    }

    Column(modifier) {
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
                        "Try the local demo or connect Hermes in Settings."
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
private fun HermesSettings(
    modifier: Modifier,
    sending: Boolean,
    onDemo: () -> Unit,
    onConnect: (String, String) -> Boolean,
) {
    var endpoint by remember { mutableStateOf("") }
    var token by remember { mutableStateOf("") }
    var invalid by remember { mutableStateOf(false) }

    Column(
        modifier = modifier.verticalScroll(rememberScrollState()).padding(vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Hermes connection", style = MaterialTheme.typography.titleLarge)
        Text("Ada keeps connection details in memory. Switching assistants starts a new chat.")
        OutlinedTextField(
            value = endpoint,
            onValueChange = { endpoint = it; invalid = false },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Hermes HTTPS endpoint") },
            placeholder = { Text("https://host/v1/chat/completions") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
            singleLine = true,
        )
        OutlinedTextField(
            value = token,
            onValueChange = { token = it; invalid = false },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("API token") },
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            singleLine = true,
        )
        if (invalid) {
            Text(
                "Enter a valid HTTPS endpoint and API token.",
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
        if (sending) Text("Wait for the current reply before switching assistants.")
        Button(onClick = { invalid = !onConnect(endpoint, token) }, enabled = !sending) {
            Text("Use Hermes")
        }
        OutlinedButton(onClick = onDemo, enabled = !sending) {
            Text("Use local demo")
        }
    }
}
