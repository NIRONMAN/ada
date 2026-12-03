package dev.ada.mobile

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory

class MainActivity : ComponentActivity() {
    private val chat by viewModels<ChatViewModel> {
        viewModelFactory {
            initializer { ChatViewModel(AndroidHermesCredentialStore(applicationContext)) }
        }
    }

    override fun onStart() {
        super.onStart()
        NotificationEnrollment(this).reconcile()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        createAdaNotificationChannel(this)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(android.graphics.Color.TRANSPARENT, 0xFF280132.toInt()),
        )
        setContent {
            MaterialTheme(colorScheme = AdaColors) {
                AdaScreen(chat)
            }
        }
    }
}

private val AdaColors = lightColorScheme(
    primary = Color(0xFF60266E),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFEEDAF2),
    onPrimaryContainer = Color(0xFF32133B),
    secondary = Color(0xFF844A27),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFFFDFCB),
    onSecondaryContainer = Color(0xFF391A07),
    tertiary = Color(0xFF844A27),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFFDFCB),
    onTertiaryContainer = Color(0xFF391A07),
    background = Color(0xFFFFF9F4),
    onBackground = Color(0xFF2A1928),
    surface = Color(0xFFFFF9F4),
    onSurface = Color(0xFF2A1928),
    surfaceVariant = Color(0xFFF5E9EE),
    onSurfaceVariant = Color(0xFF594651),
    surfaceTint = Color(0xFF60266E),
    outline = Color(0xFF86717E),
    outlineVariant = Color(0xFFD9C5D1),
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AdaScreen(chat: ChatViewModel) {
    val state by chat.state.collectAsStateWithLifecycle()
    var showSettings by rememberSaveable { mutableStateOf(false) }
    BackHandler(enabled = showSettings) { showSettings = false }

    Scaffold(
        modifier = Modifier.imePadding(),
        topBar = {
            TopAppBar(
                title = { Text(if (showSettings) "Settings" else "Ada", fontWeight = FontWeight.Bold) },
                actions = {
                    if (showSettings) {
                        TextButton(onClick = { showSettings = false }) { Text("Done") }
                    } else {
                        IconButton(onClick = { showSettings = true }) {
                            Icon(painterResource(R.drawable.ic_settings), contentDescription = "Settings")
                        }
                    }
                },
            )
        },
    ) { padding ->
        val content = Modifier.fillMaxSize().padding(padding).padding(horizontal = 20.dp)
        if (showSettings) {
            HermesSettings(
                modifier = content,
                sending = state.sending,
                savedEndpoint = state.endpoint,
                onForget = chat::forgetHermes,
                onSave = { endpoint, token ->
                    chat.connectHermes(endpoint, token).also { if (it == null) showSettings = false }
                },
            )
        } else {
            ChatScreen(chat, state, content) { showSettings = true }
        }
    }
}

@Composable
private fun ChatScreen(chat: ChatViewModel, state: ChatState, modifier: Modifier, onSettings: () -> Unit) {
    val listState = rememberLazyListState()
    LaunchedEffect(state.messages.size) {
        if (state.messages.isNotEmpty()) listState.scrollToItem(state.messages.lastIndex)
    }

    Column(modifier) {
        if (state.messages.isEmpty()) {
            Column(
                Modifier.weight(1f).fillMaxWidth(),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = colorResource(R.color.ada_plum),
                ) {
                    Image(
                        painter = painterResource(R.drawable.ada_logo),
                        contentDescription = null,
                        modifier = Modifier.size(72.dp),
                    )
                }
                Spacer(Modifier.height(16.dp))
                Text(
                    "Hi, I’m Ada.",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    if (state.endpoint == null)
                        "Connect Hermes in Settings to start chatting."
                    else "What can I help you with?",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                if (state.endpoint == null) {
                    Spacer(Modifier.height(12.dp))
                    Button(onClick = onSettings) { Text("Open Settings") }
                } else {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Messages are sent to your configured Hermes server.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(state.messages) { message ->
                    MessageBubble(message)
                }
            }
        }

        state.notificationRequest?.let { request ->
            key(request) { NotificationEnrollmentControls() }
        }

        val status = if (state.sending) "Waiting for Hermes…" else state.error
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
            ActionSuggestions()
            OutlinedTextField(
                value = state.draft,
                onValueChange = chat::editDraft,
                modifier = Modifier.weight(1f),
                label = { Text("Message") },
                enabled = state.endpoint != null && !state.sending,
                maxLines = 4,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { chat.send() }),
            )
            Button(onClick = chat::send, enabled = state.endpoint != null && state.draft.isNotBlank() && !state.sending) {
                Text("Send")
            }
        }
    }
}

@Composable
private fun ActionSuggestions() {
    var expanded by remember { mutableStateOf(false) }
    Box {
        IconButton(
            onClick = { expanded = true },
            modifier = Modifier.semantics { contentDescription = "Action suggestions" },
        ) {
            Text("+", style = MaterialTheme.typography.headlineSmall)
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            for (action in listOf("Flashlight", "Timer", "Alarm", "Reminder", "Camera", "Ada alert")) {
                DropdownMenuItem(
                    text = { Text(action) },
                    trailingIcon = { Text("Coming soon", style = MaterialTheme.typography.labelSmall) },
                    enabled = false,
                    onClick = {},
                )
            }
        }
    }
}

@Composable
private fun MessageBubble(message: Message) {
    val fromUser = message.role == Role.USER
    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (fromUser) Arrangement.End else Arrangement.Start) {
        Surface(
            modifier = Modifier.fillMaxWidth(0.86f),
            shape = MaterialTheme.shapes.large,
            color = if (fromUser) MaterialTheme.colorScheme.primaryContainer
                else MaterialTheme.colorScheme.secondaryContainer,
        ) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                Text(if (fromUser) "You" else "Hermes", style = MaterialTheme.typography.labelMedium)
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
    savedEndpoint: String?,
    onForget: () -> String?,
    onSave: (String, String) -> String?,
) {
    var endpoint by remember(savedEndpoint) { mutableStateOf(savedEndpoint.orEmpty()) }
    var token by remember(savedEndpoint) { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = modifier.verticalScroll(rememberScrollState()).padding(vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Hermes connection", style = MaterialTheme.typography.titleLarge)
        Text("Ada saves your connection securely on this device.")
        OutlinedTextField(
            value = endpoint,
            onValueChange = { endpoint = it; error = null },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Hermes gateway URL") },
            placeholder = { Text("wss://hermes.example.com") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
            singleLine = true,
        )
        OutlinedTextField(
            value = token,
            onValueChange = { token = it; error = null },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("API token") },
            supportingText = if (savedEndpoint != null && endpoint.trim() == savedEndpoint) {
                { Text("Leave blank to keep the saved token.") }
            } else null,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            singleLine = true,
        )
        error?.let {
            Text(
                it,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
        if (sending) Text("Wait for the current reply before changing the connection.")
        Button(onClick = { error = onSave(endpoint, token) }, enabled = !sending) {
            Text("Save connection")
        }
        if (savedEndpoint != null) {
            OutlinedButton(onClick = { error = onForget() }, enabled = !sending) {
                Text("Forget connection")
            }
        }
        HorizontalDivider()
        Text("Notifications", style = MaterialTheme.typography.titleLarge)
        NotificationEnrollmentControls()
    }
}
