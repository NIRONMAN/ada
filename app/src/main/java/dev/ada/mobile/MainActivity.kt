package dev.ada.mobile

import android.content.ClipData
import android.content.ClipboardManager
import android.os.Bundle
import android.os.PersistableBundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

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
                            chat.onChatForeground()
                            try {
                                while (true) {
                                    delay(30_000)
                                    chat.checkHermes(showProgress = false)
                                }
                            } finally {
                                chat.onChatBackground()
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

internal enum class AdaDestination { CHAT, GOALS, SETTINGS }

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
    var destination by rememberSaveable { mutableStateOf(AdaDestination.CHAT) }
    val drawer = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    val screenState = rememberSaveableStateHolder()
    fun navigate(next: AdaDestination) {
        focus.clearFocus()
        destination = next
        scope.launch { drawer.close() }
    }
    LaunchedEffect(goalOpenRequest) {
        if (goalOpenRequest > 0) navigate(AdaDestination.GOALS)
    }
    LaunchedEffect(updateOpenRequest) {
        if (updateOpenRequest > 0) navigate(AdaDestination.SETTINGS)
    }
    BackHandler(enabled = drawer.isOpen || destination != AdaDestination.CHAT || state.profileTranscript != null) {
        when {
            drawer.isOpen -> navigate(destination)
            destination == AdaDestination.CHAT && state.profileTranscript != null -> chat.closeProfileTranscript()
            else -> navigate(AdaDestination.CHAT)
        }
    }

    ModalNavigationDrawer(
        modifier = Modifier.imePadding(),
        drawerState = drawer,
        drawerContent = {
            ModalDrawerSheet(Modifier.widthIn(max = 340.dp)) {
                ChatDrawer(
                    state = state,
                    destination = destination,
                    isOpen = drawer.isOpen,
                    onChat = { navigate(AdaDestination.CHAT) },
                    onGoals = { navigate(AdaDestination.GOALS) },
                    onSettings = { navigate(AdaDestination.SETTINGS) },
                    onClose = { navigate(destination) },
                    onNew = { chat.newChat().also { if (it) navigate(AdaDestination.CHAT) } },
                    onOpen = { id -> chat.selectChat(id).also { if (it) navigate(AdaDestination.CHAT) } },
                    onSearch = chat::searchChats,
                    onLoadMore = chat::loadMoreChats,
                    onRename = chat::renameChat,
                    onDelete = chat::deleteChat,
                    onOpenProfileHistory = chat::openProfileHistory,
                    onRefreshProfileHistory = { chat.loadProfileHistory(refresh = true) },
                    onLoadMoreProfileHistory = { chat.loadProfileHistory() },
                    onOpenProfileChat = { id -> chat.openProfileTranscript(id).also { if (it) navigate(AdaDestination.CHAT) } },
                )
            }
        },
    ) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            topBar = {
                AdaHeader(
                    title = when (destination) {
                        AdaDestination.CHAT -> state.profileTranscript?.chat?.title ?: state.selectedSession?.title ?: "Ada"
                        AdaDestination.GOALS -> "Goals"
                        AdaDestination.SETTINGS -> "Settings"
                    },
                    connection = state.connection.takeIf { destination == AdaDestination.CHAT },
                    onMenu = {
                        focus.clearFocus()
                        scope.launch { drawer.open() }
                    },
                )
            },
        ) { padding ->
            Box(
                Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding),
                contentAlignment = Alignment.TopCenter,
            ) {
                val content = Modifier.widthIn(max = 680.dp).fillMaxSize().padding(horizontal = 20.dp)
                when (destination) {
                    AdaDestination.CHAT -> screenState.SaveableStateProvider("chat") {
                        ChatScreen(chat, state, content, onCallDemo) { navigate(AdaDestination.SETTINGS) }
                    }
                    AdaDestination.GOALS -> GoalsScreen(modifier = content)
                    AdaDestination.SETTINGS -> AdaSettings(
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
                                    navigate(AdaDestination.CHAT)
                                }
                            }
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun AdaHeader(title: String, connection: HermesConnectionStatus?, onMenu: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing.only(
            WindowInsetsSides.Top + WindowInsetsSides.Horizontal,
        ))) {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Row(
                    Modifier.widthIn(max = 680.dp).fillMaxWidth().padding(start = 8.dp, end = 20.dp, top = 10.dp, bottom = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onMenu) {
                        Icon(painterResource(R.drawable.ic_menu), contentDescription = "Open menu")
                    }
                    Column(Modifier.weight(1f)) {
                        Text(
                            title,
                            modifier = Modifier.semantics { heading() },
                            style = MaterialTheme.typography.titleLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (connection != null) {
                            HermesConnectionLabel(connection)
                        }
                    }
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        }
    }
}

@Composable
private fun HermesConnectionLabel(status: HermesConnectionStatus) {
    Text(
        when (status) {
            HermesConnectionStatus.NOT_CONFIGURED -> "Connect an assistant"
            HermesConnectionStatus.UNVERIFIED, HermesConnectionStatus.CHECK_FAILED -> "Connection unconfirmed"
            HermesConnectionStatus.CHECKING -> "Connecting to Hermes…"
            HermesConnectionStatus.CONNECTED -> "Connected to Hermes"
            HermesConnectionStatus.TOKEN_REJECTED -> "Hermes token rejected"
        },
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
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
    val profileTranscript = state.profileTranscript
    if (profileTranscript != null) {
        ProfileTranscriptScreen(
            transcript = profileTranscript,
            modifier = modifier,
            onLoadMore = chat::loadProfileTranscript,
            onClose = chat::closeProfileTranscript,
        )
        return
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
                    if (state.endpoint == null) {
                        Spacer(Modifier.height(10.dp))
                        Text(
                            "Connect an assistant to start a conversation.",
                            modifier = Modifier.widthIn(max = 300.dp),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(20.dp))
                        Button(onClick = onSettings, modifier = Modifier.heightIn(min = 48.dp)) {
                            Text("Connect an assistant")
                        }
                    }
                }
            }
        } else {
            key(state.sessionId) {
                ChatTranscript(state.messages, state.sending, Modifier.weight(1f).fillMaxWidth())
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
private fun ChatTranscript(messages: List<Message>, sending: Boolean, modifier: Modifier) {
    val listState = rememberLazyListState()
    val itemCount = messages.size + if (sending) 1 else 0
    var previousItemCount by remember { mutableIntStateOf(itemCount) }
    SideEffect {
        // Stable keys keep the reader's position. When already at the bottom, follow new items.
        if (itemCount != previousItemCount &&
            listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset == 0
        ) {
            listState.requestScrollToItem(0)
        }
        previousItemCount = itemCount
    }

    LazyColumn(
        state = listState,
        modifier = modifier,
        reverseLayout = true,
        contentPadding = PaddingValues(vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp, Alignment.Bottom),
    ) {
        items(count = itemCount, key = { itemCount - 1 - it }) { position ->
            val index = itemCount - 1 - position
            if (index == messages.size) TypingIndicator() else MessageBubble(messages[index])
        }
    }
}

@Composable
private fun ProfileTranscriptScreen(
    transcript: ProfileTranscript,
    modifier: Modifier,
    onLoadMore: () -> Unit,
    onClose: () -> Unit,
) {
    Column(modifier) {
        Surface(
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Row(
                Modifier.fillMaxWidth().padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    "${transcript.chat.source} · Read-only",
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                TextButton(onClick = onClose, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text("Back to Ada")
                }
            }
        }
        val listState = rememberLazyListState()
        val messages = transcript.messages
        val hasFooter = transcript.loading || transcript.unsupported || transcript.error != null ||
            transcript.nextCursor != null
        if (messages.isEmpty() && !hasFooter && transcript.loaded) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text(
                    "No user or assistant messages in this chat.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        } else {
            key(transcript.chat.id) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    reverseLayout = true,
                    contentPadding = PaddingValues(vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp, Alignment.Bottom),
                ) {
                    items(count = messages.size, key = { position -> "msg:$position" }) { position ->
                        val index = messages.size - 1 - position
                        MessageBubble(messages[index])
                    }
                    if (hasFooter) {
                        item(key = "older") {
                            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                                when {
                                    transcript.loading -> Row(
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                                        Text(
                                            "Loading transcript…",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    transcript.unsupported -> Text(
                                        "This Hermes gateway doesn’t support reading stored transcripts.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        textAlign = TextAlign.Center,
                                    )
                                    transcript.error != null -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        Text(
                                            transcript.error,
                                            color = MaterialTheme.colorScheme.error,
                                            style = MaterialTheme.typography.bodyMedium,
                                            textAlign = TextAlign.Center,
                                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                                        )
                                        TextButton(onClick = onLoadMore) { Text("Try again") }
                                    }
                                    transcript.nextCursor != null -> OutlinedButton(onClick = onLoadMore) {
                                        Text("Load older messages")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        Surface(
            modifier = Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 12.dp),
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Text(
                "Read-only ${transcript.chat.source} transcript. Return to Ada to continue chatting.",
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun TypingIndicator() {
    val phase by rememberInfiniteTransition(label = "Typing").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1_200, easing = LinearEasing)),
        label = "Dot rhythm",
    )
    val tint = MaterialTheme.colorScheme.onSurfaceVariant
    Surface(
        shape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp, bottomStart = 5.dp, bottomEnd = 18.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.semantics {
            contentDescription = "Waiting for a reply"
            liveRegion = LiveRegionMode.Polite
        },
    ) {
        Canvas(Modifier.padding(horizontal = 14.dp, vertical = 12.dp).size(width = 30.dp, height = 8.dp)) {
            val radius = 3.dp.toPx()
            repeat(3) { dot ->
                val pulse = (1 + cos((phase - dot * .18f) * 2 * PI)).toFloat() / 2
                drawCircle(tint, radius, Offset(radius + dot * 12.dp.toPx(), center.y), alpha = .38f + .62f * pulse)
            }
        }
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
            HermesConnectionLabel(connection)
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
