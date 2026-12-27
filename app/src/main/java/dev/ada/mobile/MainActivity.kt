package dev.ada.mobile

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.os.Bundle
import android.os.PersistableBundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.Image
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.isSystemInDarkTheme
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
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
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
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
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
                val usage = AppUsageReport(applicationContext)
                val assistantPreferences = getSharedPreferences("assistant_selection", MODE_PRIVATE)
                val openClawIdentity = lazy { OpenClawIdentity.load(applicationContext) }
                ChatViewModel(
                    AndroidHermesCredentialStore(applicationContext),
                    AndroidChatSessionStore(applicationContext),
                    readAppUsage = usage::today,
                    phoneTools = PhoneTools(
                        AndroidFlashlight(applicationContext)::execute,
                        AndroidClock(applicationContext)::setTimer,
                        AndroidClock(applicationContext)::setAlarm,
                        AndroidReminders(applicationContext)::schedule,
                        AndroidCamera(applicationContext)::open,
                    ),
                    hasUsageAccess = usage::hasUsageAccess,
                    openClawStore = AndroidHermesCredentialStore(applicationContext, AssistantBackend.OPENCLAW),
                    openClawIdentity = openClawIdentity::value,
                    initialBackend = AssistantBackend.entries.firstOrNull {
                        it.name == assistantPreferences.getString("backend", null)
                    } ?: AssistantBackend.HERMES,
                    personaStore = AndroidPersonaStore(assistantPreferences),
                    initialPersonaId = assistantPreferences.getString("persona", null),
                    savePersonaSelection = { persona ->
                        check(assistantPreferences.edit()
                            .putString("backend", persona.backend.name)
                            .putString("persona", persona.id)
                            .commit())
                    },
                ) {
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
    var updatesFirst by rememberSaveable { mutableStateOf(false) }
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
    fun startNewChat(): Boolean = chat.newChat().also { started ->
        if (started) navigate(AdaDestination.CHAT)
    }
    LaunchedEffect(goalOpenRequest) {
        if (goalOpenRequest > 0) navigate(AdaDestination.GOALS)
    }
    LaunchedEffect(updateOpenRequest) {
        if (updateOpenRequest > 0) {
            updatesFirst = true
            navigate(AdaDestination.SETTINGS)
        }
    }
    BackHandler(enabled = drawer.isOpen || destination != AdaDestination.CHAT || state.profileTranscript != null) {
        when {
            drawer.isOpen -> navigate(destination)
            destination != AdaDestination.CHAT -> navigate(AdaDestination.CHAT)
            else -> chat.closeProfileTranscript()
        }
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { chat.refreshUsageAccess() }

    if (state.usageAccessRequested) {
        val context = LocalContext.current
        var settingsUnavailable by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = chat::dismissUsageShare,
            title = { Text("Allow Usage Access for Ada") },
            text = {
                Text(if (settingsUnavailable) {
                    "Open Android Settings and search for Usage Access. Select Ada, turn on Permit usage access, then return here."
                } else {
                    "Android requires Usage Access to read time spent in apps. In Settings, select Ada, turn on Permit usage access, then return here."
                })
            },
            confirmButton = {
                TextButton(onClick = {
                    try {
                        context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
                    } catch (_: ActivityNotFoundException) {
                        settingsUnavailable = true
                    } catch (_: SecurityException) {
                        settingsUnavailable = true
                    }
                }) { Text("Open Usage Access") }
            },
            dismissButton = { TextButton(onClick = chat::dismissUsageShare) { Text("Cancel") } },
        )
    }

    if (state.usageShareRequested) {
        AlertDialog(
            onDismissRequest = chat::dismissUsageShare,
            title = { Text("Share today’s app usage?") },
            text = { Text("Ada will send app names and foreground durations to your connected agent. Its reply will appear in this chat.") },
            confirmButton = { TextButton(onClick = chat::confirmUsageShare) { Text("Share and send") } },
            dismissButton = { TextButton(onClick = chat::dismissUsageShare) { Text("Cancel") } },
        )
    }

    var showPersonaEditor by rememberSaveable { mutableStateOf(false) }
    var personaError by remember { mutableStateOf<String?>(null) }
    val selectPersona: (String) -> Unit = { id ->
        personaError = chat.switchPersona(id)
        if (personaError == null) navigate(AdaDestination.CHAT)
    }
    if (showPersonaEditor) PersonaEditor(chat::addPersona) { showPersonaEditor = false }
    personaError?.let { error ->
        AlertDialog(
            onDismissRequest = { personaError = null },
            text = { Text(error) },
            confirmButton = { TextButton(onClick = { personaError = null }) { Text("OK") } },
        )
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
                    onPersona = selectPersona,
                    onAddPersona = { showPersonaEditor = true },
                    destination = destination,
                    isOpen = drawer.isOpen,
                    onChat = { chat.closeProfileTranscript(); navigate(AdaDestination.CHAT) },
                    onGoals = { navigate(AdaDestination.GOALS) },
                    onSettings = { updatesFirst = false; navigate(AdaDestination.SETTINGS) },
                    onClose = { navigate(destination) },
                    onNew = ::startNewChat,
                    onOpen = { id -> chat.selectChat(id).also { if (it) navigate(AdaDestination.CHAT) } },
                    onSearch = chat::searchChats,
                    onLoadMore = chat::loadMoreChats,
                    onRename = chat::renameChat,
                    onDelete = chat::deleteChat,
                    onLoadProfile = chat::openProfileHistory,
                    onRefreshProfile = { chat.loadProfileHistory(refresh = true) },
                    onNextProfilePage = { chat.loadProfileHistory() },
                    onReadProfileChat = { id ->
                        chat.openProfileTranscript(id).also { if (it) navigate(AdaDestination.CHAT) }
                    },
                )
            }
        },
    ) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            topBar = {
                AdaHeader(
                    title = when (destination) {
                        AdaDestination.CHAT -> "Ada"
                        AdaDestination.GOALS -> "Goals"
                        AdaDestination.SETTINGS -> "Settings"
                    },
                    backend = state.backend,
                    personaSelector = {
                        if (destination == AdaDestination.CHAT) {
                            PersonaSelector(state, selectPersona) { showPersonaEditor = true }
                        }
                    },
                    connection = state.connection.takeIf { destination == AdaDestination.CHAT && state.profileTranscript == null },
                    onNewChat = if (destination == AdaDestination.CHAT) {
                        { startNewChat() }
                    } else null,
                    newChatEnabled = state.endpoint != null && !state.sending && !state.modelSettings.busy,
                    onReturn = if (destination == AdaDestination.CHAT) null else {
                        { navigate(AdaDestination.CHAT) }
                    },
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
                        val transcript = state.profileTranscript
                        if (transcript == null) {
                            key(state.persona.id) {
                                ChatScreen(chat, state, content, onCallDemo) {
                                    updatesFirst = false
                                    navigate(AdaDestination.SETTINGS)
                                }
                            }
                        } else {
                            key(transcript.chat.id) {
                                ProfileChatView(
                                    transcript, content, chat::closeProfileTranscript, chat::loadProfileTranscript,
                                )
                            }
                        }
                    }
                    AdaDestination.GOALS -> GoalsScreen(modifier = content)
                    AdaDestination.SETTINGS -> AdaSettings(
                        modifier = content,
                        updatesFirst = updatesFirst,
                        appearance = appearance,
                        onAppearanceChange = onAppearanceChange,
                        sending = state.sending,
                        backend = state.backend,
                        onSwitch = chat::switchBackend,
                        modelManagement = if (chat.canManageModels()) {
                            { ChatModelSettings(chat, state) }
                        } else null,
                        modelRequestBusy = state.modelSettings.busy,
                        savedEndpoint = state.endpoint,
                        connection = state.connection,
                        connectionDetail = state.connectionDetail,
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
private fun AdaHeader(
    title: String,
    connection: HermesConnectionStatus?,
    backend: AssistantBackend,
    onMenu: () -> Unit,
    onReturn: (() -> Unit)?,
    onNewChat: (() -> Unit)?,
    newChatEnabled: Boolean,
    personaSelector: @Composable () -> Unit,
) {
    Surface(color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing.only(
            WindowInsetsSides.Top + WindowInsetsSides.Horizontal,
        ))) {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Row(
                    Modifier.widthIn(max = 680.dp).fillMaxWidth().padding(start = 8.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onMenu) {
                        Icon(painterResource(R.drawable.ic_menu), contentDescription = "Open menu")
                    }
                    if (connection != null) AdaMark(36.dp)
                    Column(Modifier.weight(1f)) {
                        Text(
                            title,
                            modifier = Modifier.semantics { heading() },
                            style = MaterialTheme.typography.titleLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (connection != null) ConnectionLabel(connection, backend)
                    }
                    if (onNewChat != null) {
                        IconButton(onClick = onNewChat, enabled = newChatEnabled) {
                            Icon(painterResource(R.drawable.ic_new_chat), contentDescription = "New chat")
                        }
                        personaSelector()
                    } else if (onReturn != null) {
                        IconButton(onClick = onReturn) {
                            Icon(painterResource(R.drawable.ic_close), "Return to chat")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ConnectionLabel(status: HermesConnectionStatus, backend: AssistantBackend = AssistantBackend.HERMES) {
    Text(
        when (status) {
            HermesConnectionStatus.NOT_CONFIGURED -> "No assistant connected"
            HermesConnectionStatus.UNVERIFIED, HermesConnectionStatus.CHECK_FAILED -> "Connection unverified"
            HermesConnectionStatus.CHECKING -> "Connecting…"
            HermesConnectionStatus.CONNECTED -> "${backend.label} connected"
            HermesConnectionStatus.TOKEN_REJECTED -> "API token rejected"
        },
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
internal fun AdaMark(size: Dp) {
    Surface(shape = RoundedCornerShape(28), color = colorResource(R.color.ada_midnight)) {
        Image(painterResource(R.drawable.ada_logo), contentDescription = null, modifier = Modifier.size(size))
    }
}

@Composable
private fun AssistantSelector(backend: AssistantBackend, enabled: Boolean, onSwitch: (AssistantBackend) -> Unit) {
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        AssistantBackend.entries.forEachIndexed { index, choice ->
            SegmentedButton(
                selected = backend == choice,
                onClick = { onSwitch(choice) },
                enabled = enabled,
                shape = SegmentedButtonDefaults.itemShape(index, AssistantBackend.entries.size),
                icon = {},
            ) { Text(choice.label) }
        }
    }
}

@Composable
private fun ChatScreen(
    chat: ChatViewModel, state: ChatState, modifier: Modifier,
    onCallDemo: (String) -> Unit, onSettings: () -> Unit,
) {
    var welcomeReady by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { welcomeReady = true }
    val welcomeProgress by animateFloatAsState(
        targetValue = if (welcomeReady) 1f else 0f,
        animationSpec = tween(durationMillis = 240),
        label = "Welcome",
    )
    var switchError by remember(state.backend) { mutableStateOf<String?>(null) }
    Column(modifier) {
        AssistantSelector(state.backend, !state.sending && !state.modelSettings.busy) {
            switchError = chat.switchBackend(it)
        }
        switchError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        if (state.messages.isEmpty()) {
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                Column(
                    Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                        .heightIn(min = maxHeight)
                        .padding(vertical = 16.dp)
                        .graphicsLayer {
                            alpha = welcomeProgress
                            translationY = 10.dp.toPx() * (1f - welcomeProgress)
                        },
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Horizon()
                    Spacer(Modifier.height(24.dp))
                    Text(
                        if (state.endpoint == null) "Hi, I’m Ada." else "How can I help?",
                        modifier = Modifier.fillMaxWidth().semantics { heading() },
                        style = MaterialTheme.typography.displaySmall,
                    )
                    Spacer(Modifier.height(8.dp))
                    if (state.endpoint == null) {
                        Text(
                            "Connect an assistant to start chatting, or try an incoming call on this phone.",
                            modifier = Modifier.fillMaxWidth(),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(24.dp))
                        Button(onClick = onSettings, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                            Text("Connect assistant")
                        }
                        TextButton(onClick = { onCallDemo(CALL_DEMO_MESSAGE) }) {
                            Icon(painterResource(R.drawable.ic_ada_call_answer), null, Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Try a demo call")
                        }
                    } else if (state.draft.isBlank()) {
                        Spacer(Modifier.height(16.dp))
                        listOf("Help me plan my day", "Show me my app usage today").forEach { prompt ->
                            Surface(
                                onClick = { chat.editDraft(prompt) },
                                enabled = !state.sending && !state.modelSettings.busy,
                                shape = MaterialTheme.shapes.medium,
                                modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                            ) {
                                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text(prompt, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                                    Icon(painterResource(R.drawable.ic_add), null, tint = MaterialTheme.colorScheme.primary)
                                }
                            }
                        }
                    }
                }
            }
        } else {
            key(state.sessionId) {
                ChatTranscript(state.messages, state.sending, Modifier.weight(1f).fillMaxWidth(), state.streamingReply)
            }
        }

        state.notificationRequest?.let { request ->
            key(request) {
                val dismiss = { chat.dismissNotificationRequest(request) }
                AlertDialog(
                    onDismissRequest = dismiss,
                    title = { Text("Notifications") },
                    text = {
                        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            NotificationEnrollmentControls(onRegistered = dismiss)
                        }
                    },
                    confirmButton = { TextButton(onClick = dismiss) { Text("Dismiss") } },
                )
            }
        }

        if (state.openClawTools.isNotEmpty()) {
            Column(Modifier.heightIn(max = 112.dp).verticalScroll(rememberScrollState()).padding(horizontal = 14.dp)
                .semantics { liveRegion = LiveRegionMode.Polite }) {
                state.openClawTools.forEach { tool ->
                    Text("${tool.name} · ${tool.status}", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        (state.chatModelNotice ?: state.openClawNotice)?.let { notice ->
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
        val needsSetup = state.endpoint == null && state.draft.isNotBlank() &&
            parseCallDemo(state.draft) == null
        if (needsSetup) {
            Text("Connect an assistant to send this draft.", style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        ChatComposer(state, chat::editDraft, needsSetup) {
            if (needsSetup) onSettings()
            else chat.send(onCallDemo)
        }
    }
}

@Composable
private fun ChatTranscript(messages: List<Message>, sending: Boolean, modifier: Modifier, streamingReply: String = "") {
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
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.Bottom),
    ) {
        items(count = itemCount, key = { itemCount - 1 - it }) { position ->
            val index = itemCount - 1 - position
            when {
                index < messages.size -> MessageBubble(messages[index])
                streamingReply.isNotBlank() -> MessageBubble(Message(Role.ASSISTANT, streamingReply))
                else -> TypingIndicator()
            }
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
    onEdit: (String) -> Unit,
    needsSetup: Boolean,
    onSend: () -> Unit,
) {
    val enabled = !state.sending && !state.modelSettings.busy
    Surface(
        modifier = Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 12.dp),
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 2.dp,
        shape = RoundedCornerShape(24.dp),
        border = BorderStroke(
            1.dp,
            if (state.draft.isBlank()) MaterialTheme.colorScheme.outlineVariant
            else MaterialTheme.colorScheme.outline,
        ),
    ) {
        Column(Modifier.padding(horizontal = 6.dp, vertical = 4.dp)) {
            TextField(
                value = state.draft,
                onValueChange = onEdit,
                modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Message" },
                placeholder = { Text(if (state.endpoint == null) "Try “call me”" else "Message Ada") },
                enabled = enabled,
                maxLines = 4,
                keyboardOptions = KeyboardOptions(imeAction = if (needsSetup) ImeAction.Go else ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { onSend() }, onGo = { onSend() }),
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
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                ActionSuggestions(
                    enabled = enabled,
                    connected = state.endpoint != null,
                    onSelect = { onEdit(appendToDraft(state.draft, it)) },
                    modifier = Modifier.padding(start = 6.dp),
                )
                Spacer(Modifier.weight(1f))
                key(state.endpoint, state.sessionId) {
                    VoiceInput(enabled) { onEdit(appendToDraft(state.draft, it)) }
                }
                FilledIconButton(onClick = onSend, enabled = enabled && state.draft.isNotBlank()) {
                    if (needsSetup) Icon(painterResource(R.drawable.ic_link), "Connect before sending")
                    else Icon(painterResource(R.drawable.ic_send), "Send message")
                }
            }
        }
    }
}

@Composable
internal fun MessageBubble(message: Message) {
    val fromUser = message.role == Role.USER
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (fromUser) Alignment.End else Alignment.Start,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (fromUser) {
            BoxWithConstraints {
                Surface(
                    modifier = Modifier.widthIn(max = minOf(500.dp, maxWidth * 0.82f)),
                    shape = RoundedCornerShape(
                        topStart = 22.dp, topEnd = 22.dp, bottomStart = 22.dp, bottomEnd = 6.dp,
                    ),
                    color = MaterialTheme.colorScheme.primary,
                ) {
                    Text(
                        message.text,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }
            }
        } else {
            Column(Modifier.widthIn(max = 560.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    AdaMark(24.dp)
                    Text("Ada", style = MaterialTheme.typography.titleSmall)
                }
                SelectionContainer { Text(message.text, style = MaterialTheme.typography.bodyLarge) }
            }
        }
    }
}

@Composable
internal fun SettingsCard(title: String, icon: Int, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 1.dp,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.primaryContainer) {
                    Icon(painterResource(icon), null, Modifier.padding(7.dp).size(20.dp))
                }
                Text(
                    title,
                    modifier = Modifier.semantics { heading() },
                    style = MaterialTheme.typography.titleLarge,
                )
            }
            content()
        }
    }
}

@Composable
private fun SettingsSection(
    title: String,
    icon: Int,
    initiallyOpen: Boolean = false,
    summary: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    var expanded by rememberSaveable(initiallyOpen) { mutableStateOf(initiallyOpen) }
    val angle by animateFloatAsState(if (expanded) 180f else 0f, tween(200), label = "Section arrow")
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large) {
        Column {
            Row(
                Modifier.fillMaxWidth().clickable { expanded = !expanded }
                    .semantics { stateDescription = if (expanded) "Expanded" else "Collapsed" }
                    .padding(horizontal = 18.dp, vertical = 18.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(painterResource(icon), null, tint = MaterialTheme.colorScheme.primary)
                Column(Modifier.weight(1f)) {
                    Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
                    summary?.invoke()
                }
                Icon(painterResource(R.drawable.ic_expand), null, Modifier.rotate(angle))
            }
            AnimatedVisibility(visible = expanded) {
                Column(
                    Modifier.padding(start = 18.dp, end = 18.dp, bottom = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    content = content,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AdaSettings(
    updatesFirst: Boolean,
    modifier: Modifier,
    appearance: AdaAppearance,
    onAppearanceChange: (AdaAppearance) -> Unit,
    sending: Boolean,
    backend: AssistantBackend,
    onSwitch: (AssistantBackend) -> String?,
    modelManagement: (@Composable () -> Unit)?,
    modelRequestBusy: Boolean,
    savedEndpoint: String?,
    connection: HermesConnectionStatus,
    connectionDetail: String?,
    onCheck: () -> Unit,
    onRevealToken: () -> String?,
    onForget: () -> String?,
    onCallDemo: (String) -> Unit,
    onSave: (String, String) -> String?,
) {
    var confirmForget by remember(backend, savedEndpoint) { mutableStateOf(false) }
    var endpoint by remember(backend, savedEndpoint) { mutableStateOf(savedEndpoint.orEmpty()) }
    var token by remember(backend, savedEndpoint) { mutableStateOf("") }
    var replacingToken by remember(backend, savedEndpoint) { mutableStateOf(false) }
    var revealedToken by remember(backend, savedEndpoint) { mutableStateOf<String?>(null) }
    var error by remember(backend) { mutableStateOf<String?>(null) }
    if (confirmForget) {
        AlertDialog(
            onDismissRequest = { confirmForget = false },
            title = { Text("Forget connection?") },
            text = { Text("Ada will remove the saved server URL and API token from this phone. You’ll need both to reconnect.") },
            confirmButton = {
                TextButton(onClick = { confirmForget = false; error = onForget() }) {
                    Text("Forget connection", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { confirmForget = false }) { Text("Cancel") } },
        )
    }
    val usesSavedEndpoint = savedEndpoint != null && endpoint.trim() == savedEndpoint
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { revealedToken = null }
    revealedToken?.let { SavedTokenDialog(it) { revealedToken = null } }

    val scroll = rememberScrollState()
    LaunchedEffect(updatesFirst) { if (updatesFirst) scroll.scrollTo(0) }
    Column(
        modifier = modifier.verticalScroll(scroll).padding(top = 8.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (updatesFirst) SettingsSection("App updates", R.drawable.ic_updates, initiallyOpen = true) { AdaUpdateControls() }
        AssistantSelector(backend, !sending && !modelRequestBusy) { error = onSwitch(it) }
        SettingsSection(
            "${backend.label} connection", R.drawable.ic_link,
            initiallyOpen = (savedEndpoint == null || connectionDetail != null) && !updatesFirst,
            summary = {
                Column {
                    ConnectionLabel(connection, backend)
                    connectionDetail?.let {
                        Text(it, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                    }
                }
            },
        ) {
            Text(
                "Ada stores your ${backend.label} URL and token securely on this phone.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium,
            )
            if (backend == AssistantBackend.OPENCLAW) {
                Text(openClawConnectionHelp, style = MaterialTheme.typography.bodyMedium)
            }
            OutlinedTextField(
                value = endpoint,
                onValueChange = { endpoint = it; error = null },
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.medium,
                label = { Text(if (backend == AssistantBackend.OPENCLAW) "Gateway WebSocket URL" else "Server URL") },
                placeholder = { Text("wss://assistant.example.com") },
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
                enabled = !sending && !modelRequestBusy && (!replacingToken || token.isNotBlank()),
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
                    onClick = { confirmForget = true },
                    enabled = !sending && !modelRequestBusy,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) {
                    Text("Forget connection", color = MaterialTheme.colorScheme.error)
                }
            }
        }
        modelManagement?.invoke()
        SettingsSection(
            "Appearance", R.drawable.ic_appearance,
            summary = { Text(appearance.label, style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant) },
        ) {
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
        SettingsSection("Notifications", R.drawable.ic_notification) { NotificationEnrollmentControls() }
        SettingsSection("Ada calls", R.drawable.ic_ada_call_answer) {
            CallSettings(onCallDemo)
        }
        if (!updatesFirst) SettingsSection("App updates", R.drawable.ic_updates) { AdaUpdateControls() }
    }
}

@Composable
private fun ChatModelSettings(chat: ChatViewModel, state: ChatState) {
    val settings = state.modelSettings
    val catalog = settings.catalog
    val selected = catalog?.models?.firstOrNull { it.id == settings.selected }
    val enabled = !state.sending && !settings.busy
    var showModels by remember { mutableStateOf(false) }

    SettingsSection("Models", R.drawable.ic_models) {
        LaunchedEffect(state.endpoint, state.sessionId, state.sending) {
            if (!state.sending && settings.catalog == null && settings.status == null) chat.loadModels()
        }
        catalog?.defaultModel?.let { Text("Default for new chats: ${it.display}") }
        catalog?.currentModel?.let { Text("Current in this chat: ${it.display}") }
        if (catalog?.models?.isNotEmpty() == true) {
            OutlinedButton(
                onClick = { showModels = true },
                enabled = enabled,
                modifier = Modifier.fillMaxWidth(),
            ) { Text(selected?.id?.display ?: "Choose model") }
        }
        selected?.let { model ->
            Text(model.availability.label, style = MaterialTheme.typography.bodyMedium)
            if (state.backend == AssistantBackend.HERMES) {
                Button(
                    onClick = chat::testSelectedModel,
                    enabled = enabled && model.selectable,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Test model") }
                OutlinedButton(
                    onClick = chat::setSelectedDefault,
                    enabled = enabled && model.selectable && catalog?.defaultModel != model.id,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(if (settings.confirmDefault) "Confirm default" else "Set as default") }
            }
            if (catalog?.currentModel != null || state.openClawSessionReady) {
                OutlinedButton(
                    onClick = chat::setSelectedChatModel,
                    enabled = enabled && model.selectable && catalog?.currentModel != model.id,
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
            title = { Text("Choose a model") },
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
                val clip = ClipData.newPlainText("Ada API token", token)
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
