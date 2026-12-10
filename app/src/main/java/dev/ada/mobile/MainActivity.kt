package dev.ada.mobile

import android.content.ClipData
import android.content.ClipboardManager
import android.os.Bundle
import android.os.PersistableBundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
    private var goalOpenRequest by mutableStateOf(0)
    private var updateOpenRequest by mutableStateOf(0)

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        if (intent.action == GoalNotifications.OPEN_GOALS) goalOpenRequest++
        if (intent.action == AdaUpdates.OPEN_UPDATES) updateOpenRequest++
    }

    private val chat by viewModels<ChatViewModel> {
        viewModelFactory {
            initializer {
                val enrollment = NotificationEnrollment(applicationContext)
                val alerts = AdaAlerts(applicationContext)
                ChatViewModel(AndroidHermesCredentialStore(applicationContext), AndroidChatSessionStore(applicationContext)) {
                    when {
                        !NotificationEnrollment.available(applicationContext) -> AdaCallReadiness.UNAVAILABLE
                        enrollment.status != "registered" || !enrollment.acceptsPush() -> AdaCallReadiness.NOTIFICATIONS_OFF
                        !alerts.callsEnabled() -> AdaCallReadiness.CALLS_OFF
                        else -> AdaCallReadiness.READY
                    }
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        createAdaNotificationChannel(this)
        if (intent.action == GoalNotifications.OPEN_GOALS) goalOpenRequest++
        if (intent.action == AdaUpdates.OPEN_UPDATES) updateOpenRequest++
        val preferences = getSharedPreferences("appearance", MODE_PRIVATE)
        val onboarding = getSharedPreferences("permission_onboarding", MODE_PRIVATE)
        setContent {
            var onboardingComplete by remember { mutableStateOf(onboarding.getInt("version", 0) >= PERMISSION_ONBOARDING_VERSION) }
            var appearance by remember {
                val saved = preferences.getString("theme", null)
                mutableStateOf(AdaAppearance.entries.firstOrNull { it.name == saved } ?: AdaAppearance.SYSTEM)
            }
            val darkTheme = when (appearance) {
                AdaAppearance.SYSTEM -> isSystemInDarkTheme()
                AdaAppearance.LIGHT -> false
                AdaAppearance.DARK -> true
            }
            LaunchedEffect(darkTheme) { applyAdaSystemBars(darkTheme) }
            AdaTheme(darkTheme) {
                if (onboardingComplete) {
                    AdaScreen(
                        chat = chat,
                        goalOpenRequest = goalOpenRequest,
                        updateOpenRequest = updateOpenRequest,
                        appearance = appearance,
                        onAppearanceChange = { choice ->
                            appearance = choice
                            preferences.edit().putString("theme", choice.name).apply()
                        },
                        onCallDemo = { body -> startActivity(AdaCallActivity.intent(this, body)) },
                    )
                    LaunchedEffect(Unit) {
                        AdaUpdates(this@MainActivity).scheduleChecks()
                        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                            NotificationEnrollment(this@MainActivity).reconcile()
                            GoalSharing(this@MainActivity).enqueue(keepExisting = true)
                            chat.checkHermes()
                            while (true) {
                                delay(30_000)
                                chat.checkHermes(showProgress = false)
                            }
                        }
                    }
                } else {
                    PermissionOnboarding(this, onboarding) {
                        onboarding.edit().putInt("version", PERMISSION_ONBOARDING_VERSION).apply()
                        onboardingComplete = true
                    }
                }
            }
        }
    }
}

@Composable
private fun AdaScreen(
    chat: ChatViewModel,
    goalOpenRequest: Int,
    updateOpenRequest: Int,
    appearance: AdaAppearance,
    onAppearanceChange: (AdaAppearance) -> Unit,
    onCallDemo: (String) -> Unit,
) {
    val state by chat.state.collectAsStateWithLifecycle()
    var showSettings by rememberSaveable { mutableStateOf(false) }
    var showChats by rememberSaveable { mutableStateOf(false) }
    var showGoals by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(goalOpenRequest) {
        if (goalOpenRequest > 0) {
            showGoals = true
            showSettings = false
            showChats = false
        }
    }
    LaunchedEffect(updateOpenRequest) {
        if (updateOpenRequest > 0) {
            showSettings = true
            showGoals = false
            showChats = false
        }
    }
    BackHandler(enabled = showSettings || showChats || showGoals) {
        showGoals = false
        showSettings = false
        showChats = false
    }

    Scaffold(
        modifier = Modifier.imePadding(),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            AdaHeader(
                showSettings = showSettings,
                showChats = showChats,
                showGoals = showGoals,
                title = state.sessions.firstOrNull { it.id == state.sessionId }?.title ?: "Ada",
                chatsEnabled = state.endpoint != null && !state.sending,
                connection = state.connection,
                onNavigate = {
                    when {
                        showGoals -> showGoals = false
                        showChats -> showChats = false
                        else -> showSettings = !showSettings
                    }
                },
                onChats = { showChats = true },
                onGoals = { showGoals = true },
            )
        },
    ) { padding ->
        Box(
            Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding),
            contentAlignment = Alignment.TopCenter,
        ) {
            val content = Modifier.widthIn(max = 680.dp).fillMaxSize().padding(horizontal = 20.dp)
            if (showGoals) {
                GoalsScreen(modifier = content)
            } else if (showSettings) {
                AdaSettings(
                    modifier = content,
                    appearance = appearance,
                    onAppearanceChange = onAppearanceChange,
                    sending = state.sending,
                    savedEndpoint = state.endpoint,
                    connection = state.connection,
                    onCheck = { chat.checkHermes() },
                    onRevealToken = chat::savedToken,
                    onForget = chat::forgetHermes,
                    onCallDemo = onCallDemo,
                    onSave = { endpoint, token ->
                        chat.connectHermes(endpoint, token).also {
                            if (it == null) {
                                chat.checkHermes()
                                showSettings = false
                            }
                        }
                    },
                )
            } else if (showChats) {
                ChatHistoryScreen(
                    sessions = state.sessions,
                    selected = state.sessionId,
                    modifier = content,
                    onNew = { chat.newChat().also { if (it) showChats = false } },
                    onOpen = { id -> chat.selectChat(id).also { if (it) showChats = false } },
                    onRename = chat::renameChat,
                    onDelete = chat::deleteChat,
                )
            } else {
                ChatScreen(chat, state, content, onCallDemo) { showSettings = true }
            }
        }
    }
}

@Composable
private fun AdaHeader(
    showSettings: Boolean,
    showChats: Boolean,
    showGoals: Boolean,
    title: String,
    chatsEnabled: Boolean,
    connection: HermesConnectionStatus,
    onNavigate: () -> Unit,
    onChats: () -> Unit,
    onGoals: () -> Unit,
) {
    val inChat = !showSettings && !showChats && !showGoals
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
                    if (!inChat) {
                        IconButton(onClick = onNavigate) {
                            Icon(painterResource(R.drawable.ic_back), contentDescription = "Back to chat")
                        }
                    } else {
                        AdaMark(42.dp)
                    }
                    Column(Modifier.weight(1f)) {
                        Text(
                            when {
                                showGoals -> "Goals"
                                showSettings -> "Settings"
                                showChats -> "Chats"
                                else -> title
                            },
                            modifier = Modifier.semantics { heading() },
                            style = MaterialTheme.typography.titleLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (inChat) {
                            ConnectionStatusPill(connection)
                        }
                    }
                    if (inChat) {
                        TextButton(onClick = onGoals) { Text("Goals") }
                        TextButton(onClick = onChats, enabled = chatsEnabled) { Text("Chats") }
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
private fun ConnectionStatusPill(status: HermesConnectionStatus) {
    val colors = MaterialTheme.colorScheme
    val (label, tint, background) = when (status) {
        HermesConnectionStatus.NOT_CONFIGURED -> Triple("Set up a connection", colors.onSurfaceVariant, colors.surfaceVariant)
        HermesConnectionStatus.UNVERIFIED -> Triple("Connection unconfirmed", colors.onSurfaceVariant, colors.surfaceVariant)
        HermesConnectionStatus.CHECKING -> Triple("Connecting", colors.onPrimaryContainer, colors.primaryContainer)
        HermesConnectionStatus.CONNECTED -> Triple("Connected", colors.onTertiaryContainer, colors.tertiaryContainer)
        HermesConnectionStatus.CHECK_FAILED -> Triple("Connection unconfirmed", colors.onErrorContainer, colors.errorContainer)
        HermesConnectionStatus.TOKEN_REJECTED -> Triple("Token rejected", colors.onErrorContainer, colors.errorContainer)
    }
    Surface(shape = CircleShape, color = background, contentColor = tint) {
        Row(
            Modifier.padding(horizontal = 9.dp, vertical = 4.dp).semantics { liveRegion = LiveRegionMode.Polite },
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (status == HermesConnectionStatus.CHECKING) {
                CircularProgressIndicator(Modifier.size(10.dp), color = tint, strokeWidth = 1.5.dp)
            } else {
                Box(Modifier.size(6.dp).background(tint, CircleShape))
            }
            Text(label, style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
internal fun AdaMark(size: Dp) {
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
    LaunchedEffect(state.sessionId, state.messages.size, state.sending) {
        if (state.messages.isNotEmpty()) {
            listState.scrollToItem(if (state.sending) state.messages.size else state.messages.lastIndex)
        }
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
                        if (state.endpoint == null) "Connect an assistant to start a conversation."
                        else "Ada sends your messages to your connected assistant.",
                        modifier = Modifier.widthIn(max = 300.dp),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                    if (state.endpoint == null) {
                        Spacer(Modifier.height(20.dp))
                        Button(onClick = onSettings, modifier = Modifier.heightIn(min = 48.dp)) {
                            Text("Connect an assistant")
                        }
                    }
                }
            }
        } else {
            val hasReply = state.messages.last().role == Role.ASSISTANT
            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(vertical = 20.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                items(if (hasReply) state.messages.dropLast(1) else state.messages) { message ->
                    MessageBubble(message)
                }
                val replyIndex = state.messages.size - if (hasReply) 1 else 0
                if (state.sending || hasReply) item(key = "reply-$replyIndex") {
                    AnimatedContent(
                        targetState = state,
                        contentKey = { it.sending },
                        transitionSpec = {
                            (fadeIn(tween(250, delayMillis = 100)) togetherWith fadeOut(tween(290))).using(null)
                        },
                        label = "Chat reply",
                    ) { turn ->
                        if (turn.sending) {
                            AdaReplyLoader(turn.connection == HermesConnectionStatus.CHECKING, turn.replyAccepted)
                        } else {
                            MessageBubble(turn.messages.last())
                        }
                    }
                }
            }
        }

        state.notificationRequest?.let { request ->
            key(request) {
                SettingsCard("Notifications") {
                    NotificationEnrollmentControls(onRegistered = { chat.dismissNotificationRequest(request) })
                    OutlinedButton(onClick = { chat.dismissNotificationRequest(request) }) { Text("Dismiss") }
                }
                Spacer(Modifier.height(8.dp))
            }
        }

        state.error?.let { error ->
            Surface(
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.errorContainer,
            ) {
                Text(
                    error,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                        .semantics { liveRegion = LiveRegionMode.Polite },
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
        ChatComposer(state, chat::editDraft) { chat.send(onCallDemo) }
    }
}

@Composable
private fun AdaReplyLoader(connecting: Boolean, accepted: Boolean) {
    var takingLonger by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(12_000)
        takingLonger = true
    }
    Surface(
        modifier = Modifier.width(248.dp),
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
    ) {
        Row(
            modifier = Modifier.padding(start = 10.dp, end = 18.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            AdaReplyDots(connecting)
            Text(
                when {
                    connecting && takingLonger -> "Still connecting…"
                    connecting -> "Connecting…"
                    takingLonger -> "Still waiting for a reply…"
                    accepted -> "Preparing a reply…"
                    else -> "Waiting for a reply…"
                },
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

@Composable
private fun AdaReplyDots(connecting: Boolean) {
    val pulse = rememberInfiniteTransition(label = "Connecting pulse").animateFloat(
        initialValue = 0f,
        targetValue = (2 * PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(1_100, easing = LinearEasing)),
        label = "Pulse phase",
    )
    val pulseStrength = animateFloatAsState(if (connecting) 1f else 0f, tween(240), label = "Pulse strength")
    val rotation = if (connecting) null else {
        rememberInfiniteTransition(label = "Waiting rotation").animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(tween(3_200, easing = LinearEasing)),
            label = "Dot angle",
        )
    }
    val plum = MaterialTheme.colorScheme.primary
    Canvas(Modifier.size(54.dp)) {
        val pulseAlpha = 1f - pulseStrength.value * .34f * (1f - cos(pulse.value))
        rotate(rotation?.value ?: 0f) {
            for (ring in replyDotRings) {
                for (index in 0 until ring.count) {
                    val angle = ring.offset + (2 * PI * index / ring.count).toFloat()
                    val radius = size.minDimension * ring.radius
                    drawCircle(
                        color = plum,
                        radius = (1f + (index % 5) * .24f).dp.toPx(),
                        center = center + Offset(cos(angle) * radius, sin(angle) * radius),
                        alpha = (.68f + .28f * sin(angle)) * pulseAlpha,
                    )
                }
            }
        }
    }
}

private data class ReplyDotRing(val count: Int, val radius: Float, val offset: Float)

private val replyDotRings = listOf(ReplyDotRing(16, .37f, 0f), ReplyDotRing(12, .22f, .24f))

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
                placeholder = { Text(if (state.endpoint == null) "Try “call me”" else "Type a message") },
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
        if (fromUser) {
            Text(
                "You",
                modifier = Modifier.padding(horizontal = 4.dp),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AdaSettings(
    modifier: Modifier,
    appearance: AdaAppearance,
    onAppearanceChange: (AdaAppearance) -> Unit,
    sending: Boolean,
    savedEndpoint: String?,
    connection: HermesConnectionStatus,
    onCheck: () -> Unit,
    onRevealToken: () -> String?,
    onForget: () -> String?,
    onCallDemo: (String) -> Unit,
    onSave: (String, String) -> String?,
) {
    var endpoint by remember(savedEndpoint) { mutableStateOf(savedEndpoint.orEmpty()) }
    var token by remember(savedEndpoint) { mutableStateOf("") }
    var replacingToken by remember(savedEndpoint) { mutableStateOf(false) }
    var revealedToken by remember(savedEndpoint) { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val usesSavedEndpoint = savedEndpoint != null && endpoint.trim() == savedEndpoint
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { revealedToken = null }
    revealedToken?.let { SavedTokenDialog(it) { revealedToken = null } }

    Column(
        modifier = modifier.verticalScroll(rememberScrollState()).padding(vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        SettingsCard("App updates") { AdaUpdateControls() }
        SettingsCard("Appearance") {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                AdaAppearance.entries.forEachIndexed { index, choice ->
                    SegmentedButton(
                        selected = appearance == choice,
                        onClick = { onAppearanceChange(choice) },
                        shape = SegmentedButtonDefaults.itemShape(index, AdaAppearance.entries.size),
                        colors = SegmentedButtonDefaults.colors(
                            activeContainerColor = MaterialTheme.colorScheme.primary,
                            activeContentColor = MaterialTheme.colorScheme.onPrimary,
                            activeBorderColor = MaterialTheme.colorScheme.primary,
                        ),
                        icon = {},
                    ) {
                        Text(choice.label)
                    }
                }
            }
        }
        SettingsCard("Hermes connection") {
            ConnectionStatusPill(connection)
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
            if (usesSavedEndpoint && !replacingToken) {
                Text("API token saved", style = MaterialTheme.typography.bodyMedium)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(onClick = { revealedToken = onRevealToken() }, modifier = Modifier.weight(1f)) {
                        Text("Show token")
                    }
                    TextButton(onClick = { replacingToken = true }, enabled = !sending, modifier = Modifier.weight(1f)) {
                        Text("Replace token")
                    }
                }
            } else {
                OutlinedTextField(
                    value = token,
                    onValueChange = { token = it; error = null },
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.medium,
                    label = { Text(if (usesSavedEndpoint) "New API token" else "API token") },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    singleLine = true,
                )
                if (replacingToken && usesSavedEndpoint) {
                    TextButton(onClick = { token = ""; replacingToken = false; error = null }) {
                        Text("Keep saved token")
                    }
                }
            }
            error?.let {
                Text(
                    it,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
            if (sending) Text("Wait for the current reply before changing the connection.")
            Button(
                onClick = { error = onSave(endpoint, if (usesSavedEndpoint && !replacingToken) "" else token) },
                enabled = !sending && (!replacingToken || token.isNotBlank()),
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) {
                Text("Save connection")
            }
            if (savedEndpoint != null) {
                if (usesSavedEndpoint && !replacingToken) {
                    OutlinedButton(
                        onClick = onCheck,
                        enabled = !sending && connection != HermesConnectionStatus.CHECKING,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    ) {
                        Text("Check connection")
                    }
                }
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

@Composable
private fun SavedTokenDialog(token: String, onDismiss: () -> Unit) {
    val clipboard = LocalContext.current.getSystemService(ClipboardManager::class.java)
    AlertDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn),
        title = { Text("Saved API token") },
        text = {
            Text(token, Modifier.heightIn(max = 220.dp).verticalScroll(rememberScrollState()))
        },
        confirmButton = {
            TextButton(onClick = {
                val clip = ClipData.newPlainText("Hermes API token", token)
                clip.description.extras = PersistableBundle().apply {
                    putBoolean("android.content.extra.IS_SENSITIVE", true)
                }
                clipboard.setPrimaryClip(clip)
                onDismiss()
            }) { Text("Copy token") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Hide") } },
    )
}
