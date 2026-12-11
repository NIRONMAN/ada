package dev.ada.mobile

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

@Composable
internal fun ProfileChatView(
    transcript: ProfileTranscript,
    modifier: Modifier,
    onClose: () -> Unit,
    onLoad: () -> Unit,
) {
    Column(modifier) {
        Row(
            Modifier.fillMaxWidth().padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            TextButton(onClick = onClose) { Text("Back to Ada") }
            Text(
                "${transcript.chat.source} · Read-only",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        HorizontalDivider()
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.Bottom),
            reverseLayout = true,
        ) {
            itemsIndexed(
                transcript.messages.asReversed(),
                key = { index, _ -> index },
            ) { _, message ->
                val isUser = message.role == Role.USER
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = if (isUser) MaterialTheme.colorScheme.primaryContainer
                        else MaterialTheme.colorScheme.surfaceContainerLow,
                ) {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
                        Text(
                            if (isUser) "User" else "Assistant",
                            style = MaterialTheme.typography.labelMedium,
                        )
                        Text(message.text, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
            item(key = "status") {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    val status = when {
                        transcript.loading -> "Loading transcript…"
                        transcript.unsupported -> "This gateway can’t open Hermes transcripts."
                        transcript.error != null -> transcript.error
                        transcript.messages.isEmpty() && transcript.nextCursor == null -> "This chat has no messages."
                        else -> null
                    }
                    if (status != null) {
                        Text(
                            status,
                            Modifier.padding(12.dp).semantics { liveRegion = LiveRegionMode.Polite },
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (!transcript.loading && !transcript.unsupported) {
                        when {
                            transcript.error != null -> TextButton(onClick = onLoad) { Text("Try again") }
                            transcript.nextCursor != null -> TextButton(onClick = onLoad) { Text("Load earlier messages") }
                        }
                    }
                }
            }
        }
    }
}
