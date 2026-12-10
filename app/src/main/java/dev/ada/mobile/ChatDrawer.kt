package dev.ada.mobile

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@Composable
internal fun ChatDrawer(
    state: ChatState,
    destination: AdaDestination,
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
) {
    val sessions = state.sessions
    val canChangeChat = state.endpoint != null && !state.sending
    var renameId by rememberSaveable { mutableStateOf<String?>(null) }
    var deleteId by rememberSaveable { mutableStateOf<String?>(null) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    val listState = rememberLazyListState()
    LaunchedEffect(isOpen) {
        if (!isOpen) listState.scrollToItem(0)
    }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 16.dp),
    ) {
        item(key = "navigation") {
            Row(
                Modifier.fillMaxWidth().padding(start = 12.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "Ada",
                    Modifier.weight(1f).semantics { heading() },
                    style = MaterialTheme.typography.headlineSmall,
                )
                IconButton(onClick = onClose) {
                    Icon(painterResource(R.drawable.ic_close), contentDescription = "Close menu")
                }
            }
            NavigationDrawerItem(label = { Text("Chat") }, selected = destination == AdaDestination.CHAT, onClick = onChat)
            NavigationDrawerItem(label = { Text("Goals") }, selected = destination == AdaDestination.GOALS, onClick = onGoals)
            NavigationDrawerItem(label = { Text("Settings") }, selected = destination == AdaDestination.SETTINGS, onClick = onSettings)
            HorizontalDivider(Modifier.padding(vertical = 12.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Saved chats",
                    Modifier.weight(1f).padding(start = 12.dp).semantics { heading() },
                    style = MaterialTheme.typography.titleMedium,
                )
                TextButton(enabled = canChangeChat, onClick = {
                    error = if (onNew()) null else "Could not start a new chat."
                }) {
                    Icon(painterResource(R.drawable.ic_add), contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("New chat")
                }
            }
            Text(
                "Saved on this phone for this connection.",
                Modifier.padding(start = 12.dp, end = 12.dp, bottom = 8.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
            )
        }
        if (sessions.isNotEmpty() || state.historyQuery.isNotEmpty()) {
            item(key = "search") {
                OutlinedTextField(
                    value = state.historyQuery,
                    onValueChange = { error = null; onSearch(it) },
                    label = { Text("Search chat titles") },
                    trailingIcon = if (state.historyQuery.isEmpty()) null else {
                        {
                            IconButton(onClick = { error = null; onSearch("") }) {
                                Icon(painterResource(R.drawable.ic_close), contentDescription = "Clear search")
                            }
                        }
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
                )
            }
        }
        val message = state.historyError ?: error ?: when {
            sessions.isNotEmpty() -> null
            state.historyQuery.isNotBlank() -> "No chats match your search."
            state.endpoint == null -> "Connect an assistant to start saving chats."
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
            text = { Text("Ada will remove “${session.title}” from this phone. Hermes may still have a copy.") },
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
        color = if (isSelected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            TextButton(
                onClick = onOpen,
                enabled = enabled,
                modifier = Modifier.weight(1f).heightIn(min = 48.dp).semantics { selected = isSelected },
            ) {
                Text(session.title, Modifier.fillMaxWidth(), maxLines = 2, overflow = TextOverflow.Ellipsis)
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
