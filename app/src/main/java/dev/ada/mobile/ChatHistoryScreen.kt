package dev.ada.mobile

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@Composable
internal fun ChatHistoryScreen(
    sessions: List<ChatSessionSummary>,
    selected: String?,
    modifier: Modifier,
    onNew: () -> Boolean,
    onOpen: (String) -> Boolean,
    onRename: (String, String) -> Boolean,
    onDelete: (String) -> Boolean,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var renameId by rememberSaveable { mutableStateOf<String?>(null) }
    var deleteId by rememberSaveable { mutableStateOf<String?>(null) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    val results = sessions.filter { it.title.contains(query.trim(), ignoreCase = true) }

    Column(modifier.padding(top = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Button(onClick = { if (!onNew()) error = "Could not start a new chat." }) {
            Icon(painterResource(R.drawable.ic_add), contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text("New chat")
        }
        if (sessions.isNotEmpty()) {
            OutlinedTextField(
                value = query, onValueChange = { query = it }, label = { Text("Search chat titles") },
                singleLine = true, modifier = Modifier.fillMaxWidth(),
            )
        }
        error?.let {
            Text(it, color = MaterialTheme.colorScheme.error,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        }
        if (results.isEmpty()) {
            Text(
                if (sessions.isEmpty()) "Your conversations will appear here." else "No chats match your search.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp), contentPadding = PaddingValues(bottom = 16.dp)) {
            items(results, key = { it.id }) { session ->
                ChatHistoryRow(
                    session, selected == session.id,
                    onOpen = { if (!onOpen(session.id)) error = "Could not open that chat." },
                    onRename = { error = null; renameId = session.id },
                    onDelete = { error = null; deleteId = session.id },
                )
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
    onOpen: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = if (isSelected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface,
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            TextButton(
                onClick = onOpen,
                modifier = Modifier.weight(1f).heightIn(min = 48.dp).semantics { selected = isSelected },
            ) {
                Text(session.title, Modifier.fillMaxWidth(), maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Box {
                IconButton(onClick = { menu = true }) {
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
