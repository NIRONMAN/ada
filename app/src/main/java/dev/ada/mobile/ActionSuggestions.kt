package dev.ada.mobile

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

private data class Suggestion(val label: String, val icon: Int, val prompt: String)

private val flashlightSuggestions = listOf(
    Suggestion("Toggle flashlight", R.drawable.ic_flashlight, "Toggle the flashlight."),
)

private val suggestions = flashlightSuggestions + listOf(
    Suggestion("Timer", R.drawable.ic_clock, "Set a timer for 5 minutes."),
    Suggestion("Alarm", R.drawable.ic_alarm, "Set an alarm for 7 AM tomorrow."),
    Suggestion("Reminder", R.drawable.ic_notification, "Help me set a reminder."),
    Suggestion("Camera", R.drawable.ic_camera, "Open the camera."),
    Suggestion("Ada alert", R.drawable.ic_ada_alert, "Turn on Ada notifications."),
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ActionSuggestions(
    enabled: Boolean,
    connected: Boolean,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var open by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    FilledTonalButton(
        onClick = { focus.clearFocus(); open = true },
        enabled = enabled,
        modifier = modifier,
        contentPadding = PaddingValues(horizontal = 14.dp),
    ) {
        Icon(painterResource(R.drawable.ic_actions), null, Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text("Actions")
    }
    if (open) {
        ModalBottomSheet(
            onDismissRequest = { open = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = MaterialTheme.colorScheme.surface,
        ) {
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                    .padding(start = 20.dp, end = 20.dp, bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("Add to message", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
                (if (connected) suggestions else flashlightSuggestions).chunked(2).forEach { pair ->
                    Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        pair.forEach { item ->
                            Surface(
                                onClick = { open = false; onSelect(item.prompt) },
                                enabled = enabled,
                                modifier = Modifier.weight(1f).fillMaxHeight(),
                                shape = MaterialTheme.shapes.medium,
                                color = MaterialTheme.colorScheme.surfaceContainer,
                            ) {
                                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Icon(painterResource(item.icon), null, tint = MaterialTheme.colorScheme.primary)
                                    Text(item.label, style = MaterialTheme.typography.titleMedium)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
