package dev.ada.mobile

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
            MaterialTheme(colorScheme = AdaColors, typography = AdaTypography) {
                AdaScreen(chat) { body -> startActivity(AdaCallActivity.intent(this, body)) }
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
    background = Color(0xFFFFFAF7),
    onBackground = Color(0xFF2A1928),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF2A1928),
    surfaceVariant = Color(0xFFF5EDF3),
    onSurfaceVariant = Color(0xFF594651),
    surfaceTint = Color(0xFF60266E),
    outline = Color(0xFF86717E),
    outlineVariant = Color(0xFFD9C5D1),
)

private val AdaTypography = Typography(
    displaySmall = TextStyle(
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.Normal,
        fontSize = 44.sp,
        lineHeight = 50.sp,
        letterSpacing = (-1.5).sp,
    ),
    headlineSmall = TextStyle(
        fontFamily = FontFamily.Serif,
        fontSize = 26.sp,
        lineHeight = 32.sp,
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.Serif,
        fontSize = 23.sp,
        lineHeight = 28.sp,
    ),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 24.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 21.sp),
    labelLarge = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 20.sp),
)

@Composable
private fun AdaScreen(chat: ChatViewModel, onCallDemo: (String) -> Unit) {
    val state by chat.state.collectAsStateWithLifecycle()
    var showSettings by rememberSaveable { mutableStateOf(false) }
    BackHandler(enabled = showSettings) { showSettings = false }

    Scaffold(
        modifier = Modifier.imePadding(),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            AdaHeader(
                showSettings = showSettings,
                configured = state.endpoint != null,
                onNavigate = { showSettings = !showSettings },
            )
        },
    ) { padding ->
        Box(
            Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding),
            contentAlignment = Alignment.TopCenter,
        ) {
            val content = Modifier.widthIn(max = 680.dp).fillMaxSize().padding(horizontal = 20.dp)
            if (showSettings) {
                HermesSettings(
                    modifier = content,
                    sending = state.sending,
                    savedEndpoint = state.endpoint,
                    onForget = chat::forgetHermes,
                    onCallDemo = onCallDemo,
                    onSave = { endpoint, token ->
                        chat.connectHermes(endpoint, token).also { if (it == null) showSettings = false }
                    },
                )
            } else {
                ChatScreen(chat, state, content, onCallDemo) { showSettings = true }
            }
        }
    }
}

@Composable
private fun AdaHeader(showSettings: Boolean, configured: Boolean, onNavigate: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing.only(
            WindowInsetsSides.Top + WindowInsetsSides.Horizontal,
        ))) {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Row(
                    Modifier.widthIn(max = 680.dp).fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (showSettings) {
                        IconButton(onClick = onNavigate) {
                            Icon(painterResource(R.drawable.ic_back), contentDescription = "Back to chat")
                        }
                    } else {
                        AdaMark(42.dp)
                    }
                    Column(Modifier.weight(1f)) {
                        Text(
                            if (showSettings) "Settings" else "Ada",
                            modifier = Modifier.semantics { heading() },
                            style = MaterialTheme.typography.titleLarge,
                        )
                        if (!showSettings) {
                            Text(
                                if (configured) "Hermes configured" else "Hermes not configured",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    if (!showSettings) {
                        FilledTonalIconButton(onClick = onNavigate) {
                            Icon(painterResource(R.drawable.ic_settings), contentDescription = "Settings")
                        }
                    }
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        }
    }
}

@Composable
private fun AdaMark(size: Dp) {
    Surface(shape = RoundedCornerShape(28), color = colorResource(R.color.ada_plum)) {
        Image(painterResource(R.drawable.ada_logo), contentDescription = null, modifier = Modifier.size(size))
    }
}

@Composable
private fun ChatScreen(
    chat: ChatViewModel, state: ChatState, modifier: Modifier,
    onCallDemo: (String) -> Unit, onSettings: () -> Unit,
) {
    val listState = rememberLazyListState()
    LaunchedEffect(state.messages.size) {
        if (state.messages.isNotEmpty()) listState.scrollToItem(state.messages.lastIndex)
    }

    Column(modifier) {
        if (state.messages.isEmpty()) {
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                Column(
                    Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                        .heightIn(min = maxHeight).padding(vertical = 24.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    AdaMark(88.dp)
                    Spacer(Modifier.height(20.dp))
                    Text(
                        if (state.endpoint == null) "Hi, I’m Ada." else "How can I help?",
                        modifier = Modifier.semantics { heading() },
                        style = MaterialTheme.typography.displaySmall,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        if (state.endpoint == null) "Connect Hermes to start a conversation."
                        else "Messages are sent to your configured Hermes server.",
                        modifier = Modifier.widthIn(max = 300.dp),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                    if (state.endpoint == null) {
                        Spacer(Modifier.height(20.dp))
                        Button(onClick = onSettings, modifier = Modifier.heightIn(min = 48.dp)) {
                            Text("Connect Hermes")
                        }
                    }
                }
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(vertical = 20.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                items(state.messages) { message -> MessageBubble(message) }
            }
        }

        state.notificationRequest?.let { request ->
            key(request) {
                SettingsCard("Notifications") { NotificationEnrollmentControls() }
                Spacer(Modifier.height(8.dp))
            }
        }

        val status = if (state.sending) "Waiting for Hermes…" else state.error
        if (status != null) {
            Surface(
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                shape = MaterialTheme.shapes.medium,
                color = if (state.error != null) MaterialTheme.colorScheme.errorContainer
                    else MaterialTheme.colorScheme.surfaceVariant,
            ) {
                Text(
                    status,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                        .semantics { liveRegion = LiveRegionMode.Polite },
                    color = if (state.error != null) MaterialTheme.colorScheme.onErrorContainer
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
        ChatComposer(state, chat::editDraft) { chat.send(onCallDemo) }
    }
}

@Composable
private fun ChatComposer(state: ChatState, onEdit: (String) -> Unit, onSend: () -> Unit) {
    val enabled = !state.sending
    Surface(
        modifier = Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 12.dp),
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(25.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(Modifier.padding(horizontal = 6.dp, vertical = 4.dp), verticalAlignment = Alignment.Bottom) {
            ActionSuggestions(
                enabled = !state.sending,
                onSelect = { prompt ->
                    onEdit(if (state.draft.isBlank()) prompt else state.draft + "\n" + prompt)
                },
                modifier = Modifier.padding(bottom = 4.dp),
            )
            TextField(
                value = state.draft,
                onValueChange = onEdit,
                modifier = Modifier.weight(1f).semantics { contentDescription = "Message" },
                placeholder = { Text(if (state.endpoint == null) "Try “call me”" else "Message Hermes") },
                enabled = enabled,
                maxLines = 4,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { onSend() }),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent,
                    unfocusedContainerColor = Color.Transparent,
                    disabledContainerColor = Color.Transparent,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                    disabledIndicatorColor = Color.Transparent,
                    disabledPlaceholderColor = MaterialTheme.colorScheme.onSurfaceVariant,
                ),
            )
            FilledIconButton(
                onClick = onSend,
                enabled = enabled && state.draft.isNotBlank(),
                modifier = Modifier.padding(bottom = 4.dp),
            ) {
                Icon(painterResource(R.drawable.ic_send), contentDescription = "Send message")
            }
        }
    }
}

@Composable
private fun MessageBubble(message: Message) {
    val fromUser = message.role == Role.USER
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (fromUser) Alignment.End else Alignment.Start,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            if (fromUser) "You" else "Hermes",
            modifier = Modifier.padding(horizontal = 4.dp),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (fromUser) {
            BoxWithConstraints {
                Surface(
                    modifier = Modifier.widthIn(max = minOf(500.dp, maxWidth * 0.84f)),
                    shape = RoundedCornerShape(
                        topStart = 22.dp, topEnd = 22.dp, bottomStart = 22.dp, bottomEnd = 6.dp,
                    ),
                    color = MaterialTheme.colorScheme.primaryContainer,
                ) {
                    Text(
                        message.text,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }
            }
        } else {
            Text(message.text, Modifier.padding(horizontal = 4.dp), style = MaterialTheme.typography.bodyLarge)
        }
    }
}

@Composable
private fun SettingsCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                title,
                modifier = Modifier.semantics { heading() },
                style = MaterialTheme.typography.headlineSmall,
            )
            content()
        }
    }
}

@Composable
private fun HermesSettings(
    modifier: Modifier,
    sending: Boolean,
    savedEndpoint: String?,
    onForget: () -> String?,
    onCallDemo: (String) -> Unit,
    onSave: (String, String) -> String?,
) {
    var endpoint by remember(savedEndpoint) { mutableStateOf(savedEndpoint.orEmpty()) }
    var token by remember(savedEndpoint) { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = modifier.verticalScroll(rememberScrollState()).padding(vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        SettingsCard("Hermes connection") {
            Text(
                "Ada saves your connection securely on this device.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium,
            )
            OutlinedTextField(
                value = endpoint,
                onValueChange = { endpoint = it; error = null },
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.medium,
                label = { Text("Hermes gateway URL") },
                placeholder = { Text("wss://hermes.example.com") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                singleLine = true,
            )
            OutlinedTextField(
                value = token,
                onValueChange = { token = it; error = null },
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.medium,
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
            Button(
                onClick = { error = onSave(endpoint, token) },
                enabled = !sending,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) {
                Text("Save connection")
            }
            if (savedEndpoint != null) {
                OutlinedButton(
                    onClick = { error = onForget() },
                    enabled = !sending,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) {
                    Text("Forget connection")
                }
            }
        }
        SettingsCard("Notifications") { NotificationEnrollmentControls() }
        SettingsCard("Ada calls") {
            CallSettings(onCallDemo)
        }
    }
}
