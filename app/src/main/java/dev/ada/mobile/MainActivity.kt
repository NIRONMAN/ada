package dev.ada.mobile

import android.animation.ValueAnimator
import android.content.ClipData
import android.content.ClipboardManager
import android.os.Bundle
import android.os.PersistableBundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.graphics.graphicsLayer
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
            ModalDrawerSheet(
                modifier = Modifier.widthIn(max = 340.dp),
                drawerContainerColor = MaterialTheme.colorScheme.surface,
            ) {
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
                        modelManagement = if (chat.canManageModels()) {
                            { HermesModelSettings(chat, state) }
                        } else null,
                        modelRequestBusy = state.modelSettings.busy,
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
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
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

private fun HermesConnectionStatus.labelText(): String = when (this) {
    HermesConnectionStatus.NOT_CONFIGURED -> "Hermes not connected"
    HermesConnectionStatus.UNVERIFIED, HermesConnectionStatus.CHECK_FAILED -> "Connection unconfirmed"
    HermesConnectionStatus.CHECKING -> "Connecting to Hermes…"
    HermesConnectionStatus.CONNECTED -> "Connected to Hermes"
    HermesConnectionStatus.TOKEN_REJECTED -> "Hermes token rejected"
}

private fun HermesConnectionStatus.statusTone(): AdaStatusTone = when (this) {
    HermesConnectionStatus.NOT_CONFIGURED -> AdaStatusTone.NEUTRAL
    HermesConnectionStatus.UNVERIFIED, HermesConnectionStatus.CHECK_FAILED, HermesConnectionStatus.CHECKING -> AdaStatusTone.WARNING
    HermesConnectionStatus.CONNECTED -> AdaStatusTone.POSITIVE
    HermesConnectionStatus.TOKEN_REJECTED -> AdaStatusTone.ERROR
}

@Composable
private fun HermesConnectionLabel(status: HermesConnectionStatus) {
    val dotColor by animateColorAsState(
        targetValue = when (status.statusTone()) {
            AdaStatusTone.POSITIVE -> MaterialTheme.colorScheme.tertiary
            AdaStatusTone.WARNING -> MaterialTheme.colorScheme.primary
            AdaStatusTone.ERROR -> MaterialTheme.colorScheme.error
            AdaStatusTone.NEUTRAL -> MaterialTheme.colorScheme.onSurfaceVariant
        },
        animationSpec = tween(150, easing = AdaEaseOut),
        label = "ConnectionDot",
    )
    Row(
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(7.dp).background(dotColor, CircleShape))
        Text(
            status.labelText(),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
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
    val suggestionsVisibility = remember { MutableTransitionState(false) }
    Column(modifier) {
        if (state.messages.isEmpty()) {
            val welcomeOpacity by animateFloatAsState(
                targetValue = if (suggestionsVisibility.targetState || suggestionsVisibility.currentState) 0.12f else 1f,
                animationSpec = tween(150, easing = AdaEaseOut),
                label = "Welcome behind suggestions",
            )
            val animatorsEnabled = remember { ValueAnimator.areAnimatorsEnabled() }
            val entrance = remember { Animatable(if (animatorsEnabled) 0f else 1f) }
            LaunchedEffect(Unit) {
                if (animatorsEnabled && entrance.value < 1f) {
                    entrance.animateTo(1f, tween(520, easing = AdaEaseEnter))
                }
            }
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                Column(
                    Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                        .heightIn(min = maxHeight).padding(vertical = 24.dp)
                        .graphicsLayer {
                            alpha = entrance.value * welcomeOpacity
                            translationY = (1f - entrance.value) * 14.dp.toPx()
                        },
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    AdaMark(84.dp)
                    Spacer(Modifier.height(22.dp))
                    Text(
                        if (state.endpoint == null) "Hi, I’m Ada." else "How can I help?",
                        modifier = Modifier.semantics { heading() },
                        style = MaterialTheme.typography.displaySmall,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        if (state.endpoint == null) {
                            "Connect Hermes to start chatting."
                        } else {
                            "Send a message to Hermes or tap + for suggestions."
                        },
                        modifier = Modifier.widthIn(max = 320.dp),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                    if (state.endpoint == null) {
                        Spacer(Modifier.height(22.dp))
                        AdaPrimaryButton(onClick = onSettings) {
                            Text("Set up Hermes")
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
                AdaSectionCard("Notifications") {
                    NotificationEnrollmentControls(onRegistered = { chat.dismissNotificationRequest(request) })
                    AdaSecondaryButton(
                        onClick = { chat.dismissNotificationRequest(request) },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Dismiss") }
                }
                Spacer(Modifier.height(8.dp))
            }
        }

        state.chatModelNotice?.let { notice ->
            Text(
                notice,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                    .semantics { liveRegion = LiveRegionMode.Polite },
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        state.error?.let { error ->
            Surface(
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.errorContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.25f)),
            ) {
                Text(
                    error,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                        .semantics { liveRegion = LiveRegionMode.Polite },
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
        ChatComposer(state, suggestionsVisibility, chat::editDraft) { chat.send(onCallDemo) }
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
private fun ChatComposer(
    state: ChatState,
    suggestionsVisibility: MutableTransitionState<Boolean>,
    onEdit: (String) -> Unit,
    onSend: () -> Unit,
) {
    val enabled = !state.sending && !state.modelSettings.busy
    val borderColor by animateColorAsState(
        targetValue = if (enabled && state.draft.isNotBlank()) MaterialTheme.colorScheme.outline
        else MaterialTheme.colorScheme.outlineVariant,
        animationSpec = tween(150, easing = AdaEaseOut),
        label = "ComposerBorder",
    )
    Surface(
        modifier = Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 12.dp),
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(26.dp),
        border = BorderStroke(1.dp, borderColor),
    ) {
        Row(Modifier.padding(horizontal = 6.dp, vertical = 4.dp), verticalAlignment = Alignment.Bottom) {
            ActionSuggestions(
                enabled = enabled,
                visibility = suggestionsVisibility,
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
                        topStart = 20.dp, topEnd = 20.dp, bottomStart = 20.dp, bottomEnd = 6.dp,
                    ),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Text(
                        message.text,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
            }
        } else {
            Text(message.text, Modifier.padding(horizontal = 4.dp), style = MaterialTheme.typography.bodyLarge)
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
    modelManagement: (@Composable () -> Unit)?,
    modelRequestBusy: Boolean,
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
        AdaSectionCard("App updates") { AdaUpdateControls() }
        AdaSectionCard(
            title = "Hermes connection",
            badge = {
                val badgeLabel = when (connection) {
                    HermesConnectionStatus.NOT_CONFIGURED -> "Not set"
                    HermesConnectionStatus.UNVERIFIED, HermesConnectionStatus.CHECK_FAILED -> "Unconfirmed"
                    HermesConnectionStatus.CHECKING -> "Checking"
                    HermesConnectionStatus.CONNECTED -> "Connected"
                    HermesConnectionStatus.TOKEN_REJECTED -> "Token error"
                }
                AdaStatusPill(badgeLabel, connection.statusTone())
            },
        ) {
            Text(
                "Ada encrypts your gateway URL and API token on this device.",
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
                Text("API token saved on this device", style = MaterialTheme.typography.bodyMedium)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    AdaSecondaryButton(onClick = { revealedToken = onRevealToken() }, modifier = Modifier.weight(1f)) {
                        Text("Show token")
                    }
                    TextButton(
                        onClick = { replacingToken = true },
                        enabled = !sending,
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    ) {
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
                    TextButton(
                        onClick = { token = ""; replacingToken = false; error = null },
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Text("Keep saved token")
                    }
                }
            }
            error?.let {
                Text(
                    it,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
            if (sending) {
                Text(
                    "Wait for the current reply before changing the connection.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            AdaPrimaryButton(
                onClick = { error = onSave(endpoint, if (usesSavedEndpoint && !replacingToken) "" else token) },
                enabled = !sending && !modelRequestBusy && (!replacingToken || token.isNotBlank()),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Save connection")
            }
            if (savedEndpoint != null) {
                if (usesSavedEndpoint && !replacingToken) {
                    AdaSecondaryButton(
                        onClick = onCheck,
                        enabled = !sending && connection != HermesConnectionStatus.CHECKING,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Check connection")
                    }
                }
                TextButton(
                    onClick = { error = onForget() },
                    enabled = !sending && !modelRequestBusy,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) {
                    Text("Forget connection", color = MaterialTheme.colorScheme.error)
                }
            }
        }
        modelManagement?.invoke()
        AdaSectionCard("Appearance") {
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
                            inactiveContainerColor = MaterialTheme.colorScheme.surface,
                            inactiveContentColor = MaterialTheme.colorScheme.onSurface,
                            inactiveBorderColor = MaterialTheme.colorScheme.outlineVariant,
                        ),
                        icon = {},
                    ) {
                        Text(choice.label, style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }
        AdaSectionCard("Notifications") { NotificationEnrollmentControls() }
        AdaSectionCard("Ada calls") {
            CallSettings(onCallDemo)
        }
    }
}

@Composable
private fun HermesModelSettings(chat: ChatViewModel, state: ChatState) {
    val settings = state.modelSettings
    val catalog = settings.catalog
    val selected = catalog?.models?.firstOrNull { it.id == settings.selected }
    val enabled = !state.sending && !settings.busy
    var showModels by remember { mutableStateOf(false) }

    LaunchedEffect(state.endpoint, state.sessionId, state.sending) {
        if (!state.sending && settings.catalog == null && settings.status == null) chat.loadModels()
    }

    AdaSectionCard("Hermes models") {
        catalog?.defaultModel?.let { Text("Default for new chats: ${it.display}") }
        catalog?.currentModel?.let { Text("Current in this chat: ${it.display}") }
        if (catalog?.models?.isNotEmpty() == true) {
            AdaSecondaryButton(
                onClick = { showModels = true },
                enabled = enabled,
                modifier = Modifier.fillMaxWidth(),
            ) { Text(selected?.id?.display ?: "Choose model") }
        }
        selected?.let { model ->
            Text(model.availability.label, style = MaterialTheme.typography.bodyMedium)
            AdaPrimaryButton(
                onClick = chat::testSelectedModel,
                enabled = enabled && model.selectable,
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Test model") }
            AdaSecondaryButton(
                onClick = chat::setSelectedDefault,
                enabled = enabled && model.selectable && catalog?.defaultModel != model.id,
                modifier = Modifier.fillMaxWidth(),
            ) { Text(if (settings.confirmDefault) "Confirm default" else "Set as default") }
            if (catalog?.currentModel != null) {
                AdaSecondaryButton(
                    onClick = chat::setSelectedChatModel,
                    enabled = enabled && model.selectable && catalog.currentModel != model.id,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(if (settings.chatConfirmation != null) "Confirm chat model" else "Use in this chat") }
            }
        }
        settings.status?.let {
            Text(it, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        }
        TextButton(onClick = { chat.loadModels(refresh = true) }, enabled = enabled) { Text("Refresh models") }
    }
    if (showModels && catalog != null) {
        AlertDialog(
            onDismissRequest = { showModels = false },
            title = { Text("Choose a Hermes model") },
            text = {
                LazyColumn(Modifier.heightIn(max = 480.dp)) {
                    items(catalog.models) { model ->
                        TextButton(
                            onClick = {
                                chat.chooseModel(model.id)
                                showModels = false
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(Modifier.fillMaxWidth()) {
                                Text(model.id.model)
                                Text("${model.providerName} · ${model.availability.label}")
                                if (model.id == catalog.defaultModel) Text("Default for new chats")
                                if (model.id == catalog.currentModel) Text("Current in this chat")
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showModels = false }) { Text("Close") } },
        )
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
