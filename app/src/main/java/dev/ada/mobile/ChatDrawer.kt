package dev.ada.mobile

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ChatDrawer(
    state: ChatState,
    destination: AdaDestination,
    onPersona: (String) -> Unit,
    onAddPersona: () -> Unit,
    isOpen: Boolean,
    onChat: () -> Unit,
    onGoals: () -> Unit,
    onSettings: () -> Unit,
    onClose: () -> Unit,
    onNew: () -> Boolean,
    onOpen: (String) -> Boolean,
    onSearch: (String) -> Unit,
    onLoadMore: () -> Unit,
    onRename: (String, String) -> Boolean,
    onDelete: (String) -> Boolean,
    onLoadProfile: () -> Unit,
    onRefreshProfile: () -> Unit,
    onNextProfilePage: () -> Unit,
    onReadProfileChat: (String) -> Boolean,
) {
    var showProfile by rememberSaveable(state.persona.id, state.serverHistoryAvailable) { mutableStateOf(false) }
    val sessions = state.sessions
    val canChangeChat = state.endpoint != null && !state.sending
    var renameId by rememberSaveable { mutableStateOf<String?>(null) }
    var deleteId by rememberSaveable { mutableStateOf<String?>(null) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    val listState = rememberLazyListState()
    LaunchedEffect(isOpen, showProfile, state.endpoint) {
        if (isOpen && showProfile) onLoadProfile()
        if (!isOpen) listState.scrollToItem(0)
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Row(
            Modifier.fillMaxWidth().padding(start = 12.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            AdaMark(32.dp)
            Text("Ada", Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleLarge)
            IconButton(onClick = onClose) {
                Icon(painterResource(R.drawable.ic_close), contentDescription = "Close menu")
            }
        }
        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            contentPadding = PaddingValues(bottom = 12.dp),
        ) {
            item(key = "navigation") {
                DrawerDestination("Chat", R.drawable.ic_chat, destination == AdaDestination.CHAT, onChat)
                DrawerDestination("Goals", R.drawable.ic_goals, destination == AdaDestination.GOALS, onGoals)
                HorizontalDivider(Modifier.padding(vertical = 12.dp))
                Text("Personas", Modifier.padding(start = 12.dp).semantics { heading() },
                    style = MaterialTheme.typography.titleMedium)
            }
            items(state.personas, key = { "persona:${it.id}" }) { persona ->
                NavigationDrawerItem(
                    label = { Text(persona.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    icon = { Text(persona.icon) },
                    selected = persona.id == state.persona.id,
                    onClick = { onPersona(persona.id) },
                )
            }
            item(key = "saved-chats") {
                TextButton(onClick = onAddPersona) { Text("Add persona") }
                HorizontalDivider(Modifier.padding(vertical = 12.dp))
                Row(Modifier.fillMaxWidth().padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Saved chats", Modifier.weight(1f).semantics { heading() },
                        style = MaterialTheme.typography.titleMedium)
                    if (state.endpoint != null) {
                        TextButton(enabled = canChangeChat, onClick = {
                            showProfile = false
                            error = if (onNew()) null else "Could not start a new chat."
                        }) {
                            Icon(painterResource(R.drawable.ic_add), null, Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("New chat")
                        }
                    }
                }
                if (state.endpoint != null && state.serverHistoryAvailable) {
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                        listOf("This phone", "Server").forEachIndexed { index, label ->
                            SegmentedButton(
                                selected = showProfile == (index == 1),
                                onClick = { showProfile = index == 1 },
                                shape = SegmentedButtonDefaults.itemShape(index, 2),
                                icon = {},
                            ) { Text(label) }
                        }
                    }
                }
            }
            if (showProfile && state.endpoint != null) {
                profileHistoryItems(state.profileHistory, onRefreshProfile, onNextProfilePage, onReadProfileChat)
            } else {
                if (sessions.isNotEmpty() || state.historyQuery.isNotEmpty()) {
                    item(key = "search") {
                        OutlinedTextField(
                            value = state.historyQuery,
                            onValueChange = { error = null; onSearch(it) },
                            placeholder = { Text("Search chats") },
                            shape = MaterialTheme.shapes.large,
                            trailingIcon = if (state.historyQuery.isEmpty()) null else {
                                {
                                    IconButton(onClick = { error = null; onSearch("") }) {
                                        Icon(painterResource(R.drawable.ic_close), contentDescription = "Clear search")
                                    }
                                }
                            },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        )
                    }
                }
                val message = state.historyError ?: error ?: when {
                    sessions.isNotEmpty() -> null
                    state.historyQuery.isNotBlank() -> "No chats match your search."
                    state.endpoint == null -> "Set up your connection to start saving chats."
                    else -> "Your conversations will appear here."
                }
                if (message != null) {
                    item(key = "history-message") {
                        Text(
                            message,
                            color = if (state.historyError != null || error != null) MaterialTheme.colorScheme.error
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(12.dp).semantics { liveRegion = LiveRegionMode.Polite },
                        )
                    }
                }
                items(sessions, key = { it.id }) { session ->
                    ChatHistoryRow(
                        session, destination == AdaDestination.CHAT && state.sessionId == session.id, canChangeChat,
                        onOpen = { error = if (onOpen(session.id)) null else "Could not open that chat." },
                        onRename = { error = null; renameId = session.id },
                        onDelete = { error = null; deleteId = session.id },
                    )
                }
                if (state.hasMoreSessions || state.historyError != null) {
                    item(key = "more") {
                        TextButton(onClick = onLoadMore, modifier = Modifier.padding(start = 4.dp)) {
                            Text(if (state.historyError == null) "Load older chats" else "Try again")
                        }
                    }
                }
            }
        }
        HorizontalDivider()
        Box(Modifier.padding(vertical = 8.dp)) {
            DrawerDestination("Settings", R.drawable.ic_settings, destination == AdaDestination.SETTINGS, onSettings)
        }
    }

    sessions.firstOrNull { it.id == renameId }?.let { session ->
        key(session.id) {
            var title by rememberSaveable { mutableStateOf(session.title) }
            AlertDialog(
                onDismissRequest = { renameId = null },
                title = { Text("Rename chat") },
                text = {
                    OutlinedTextField(title, { title = it.take(100) }, label = { Text("Chat title") }, singleLine = true)
                },
                confirmButton = {
                    TextButton(enabled = title.isNotBlank(), onClick = {
                        if (!onRename(session.id, title)) error = "Could not rename that chat."
                        renameId = null
                    }) { Text("Save") }
                },
                dismissButton = { TextButton(onClick = { renameId = null }) { Text("Cancel") } },
            )
        }
    }
    sessions.firstOrNull { it.id == deleteId }?.let { session ->
        AlertDialog(
            onDismissRequest = { deleteId = null },
            title = { Text("Delete chat from this phone?") },
            text = { Text("Ada will remove “${session.title}” from this phone. A copy may still be on the server.") },
            confirmButton = {
                TextButton(onClick = {
                    if (!onDelete(session.id)) error = "Could not delete that chat."
                    deleteId = null
                }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { deleteId = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun DrawerDestination(label: String, icon: Int, active: Boolean, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.medium,
        color = if (active) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
        modifier = Modifier.fillMaxWidth().semantics { selected = active },
    ) {
        Row(
            Modifier.heightIn(min = 52.dp).padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Icon(painterResource(icon), null, Modifier.size(22.dp))
            Text(label, style = MaterialTheme.typography.titleMedium)
        }
    }
}

@Composable
private fun ChatHistoryRow(
    session: ChatSessionSummary,
    isSelected: Boolean,
    enabled: Boolean,
    onOpen: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = if (isSelected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            TextButton(
                onClick = onOpen,
                enabled = enabled,
                modifier = Modifier.weight(1f).heightIn(min = 48.dp).semantics { selected = isSelected },
            ) {
                Text(
                    session.title,
                    modifier = Modifier.fillMaxWidth(),
                    color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Box {
                IconButton(enabled = enabled, onClick = { menu = true }) {
                    Icon(painterResource(R.drawable.ic_more), contentDescription = "Options for ${session.title}")
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text("Rename") }, onClick = { menu = false; onRename() })
                    DropdownMenuItem(text = { Text("Delete from phone") }, onClick = { menu = false; onDelete() })
                }
            }
        }
    }
}


private fun LazyListScope.profileHistoryItems(
    history: ProfileHistory,
    onRefresh: () -> Unit,
    onMore: () -> Unit,
    onRead: (String) -> Boolean,
) {
    item(key = "profile-header") {
        Row(
            Modifier.fillMaxWidth().padding(start = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "Server chats",
                Modifier.weight(1f).semantics { heading() },
                style = MaterialTheme.typography.titleMedium,
            )
            TextButton(onClick = onRefresh, enabled = !history.loading && !history.unsupported) {
                Text("Refresh")
            }
        }
        val status = when {
            history.loading -> "Loading server chats…"
            history.unsupported -> "This connection doesn’t support server chat history."
            history.error != null -> history.error
            history.loaded && history.chats.isEmpty() && history.nextCursor == null ->
                "No other chats on this server."
            else -> null
        }
        if (status != null) {
            Text(
                status,
                Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    .semantics { liveRegion = LiveRegionMode.Polite },
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
    items(history.chats, key = { "profile-" + it.id }) { chat ->
        Surface(
            onClick = { onRead(chat.id) },
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            shape = MaterialTheme.shapes.medium,
        ) {
            Column(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 14.dp, vertical = 10.dp)) {
                Text(chat.title, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
    if (history.nextCursor != null && !history.unsupported) {
        item(key = "profile-next") {
            TextButton(onClick = onMore, enabled = !history.loading) { Text("Load older chats") }
        }
    }
}
