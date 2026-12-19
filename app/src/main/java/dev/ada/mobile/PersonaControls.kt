package dev.ada.mobile

import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role as SemanticsRole
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.json.JSONObject

@Composable
internal fun PersonaSelector(state: ChatState, onSelect: (String) -> Unit, onAdd: () -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    val select by rememberUpdatedState(onSelect)
    val enabled = !state.sending && !state.modelSettings.busy
    val persona = state.persona
    Box {
        IconButton(
            onClick = { expanded = true },
            modifier = Modifier.semantics { contentDescription = "Switch persona, ${persona.name} selected" }
                .pointerInput(persona.id, state.personas, enabled) {
                    if (!enabled) return@pointerInput
                    var distance = 0f
                    detectHorizontalDragGestures(
                        onDragStart = { distance = 0f },
                        onDragEnd = {
                            if (kotlin.math.abs(distance) >= 24.dp.toPx()) {
                                val index = state.personas.indexOf(persona)
                                val step = if (distance < 0) 1 else -1
                                select(state.personas[(index + step).mod(state.personas.size)].id)
                            }
                        },
                    ) { change, amount ->
                        change.consume()
                        distance += amount
                    }
                },
        ) {
            Surface(
                shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp, bottomEnd = 16.dp, bottomStart = 5.dp),
                color = MaterialTheme.colorScheme.tertiaryContainer,
                contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
            ) {
                Box(Modifier.size(38.dp).padding(4.dp), contentAlignment = Alignment.Center) {
                    Text(persona.icon, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            state.personas.forEach { option ->
                DropdownMenuItem(
                    text = { Text(option.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    leadingIcon = { Text(option.icon) },
                    trailingIcon = if (option.id == persona.id) { { Text("✓") } } else null,
                    enabled = enabled,
                    onClick = { expanded = false; onSelect(option.id) },
                )
            }
            HorizontalDivider()
            DropdownMenuItem(text = { Text("Add persona") }, onClick = { expanded = false; onAdd() })
        }
    }
}

@Composable
internal fun PersonaEditor(onSave: (JSONObject) -> String?, onClose: () -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    var icon by rememberSaveable { mutableStateOf("") }
    var backend by rememberSaveable { mutableStateOf(AssistantBackend.HERMES) }
    var prompt by rememberSaveable { mutableStateOf("") }
    var importing by rememberSaveable { mutableStateOf(false) }
    var json by rememberSaveable { mutableStateOf("") }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Add persona") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = { importing = !importing; error = null }) {
                    Text(if (importing) "Enter profile manually" else "Import profile JSON")
                }
                if (importing) {
                    OutlinedTextField(json, { json = it }, label = { Text("Profile JSON") }, minLines = 3, maxLines = 6)
                } else {
                    OutlinedTextField(name, { name = it.take(48) }, label = { Text("Name") }, singleLine = true)
                    OutlinedTextField(icon, { icon = it.take(12) }, label = { Text("Icon or initials") }, singleLine = true)
                    AssistantBackend.entries.forEach { option ->
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(
                                selected = backend == option,
                                role = SemanticsRole.RadioButton,
                                onClick = { backend = option },
                            ),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            RadioButton(selected = backend == option, onClick = null)
                            Text(option.label)
                        }
                    }
                    OutlinedTextField(prompt, { prompt = it.take(4000) }, label = { Text("System prompt") },
                        minLines = 3, maxLines = 6, supportingText = { Text("Sent to the selected backend.") })
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val profile = if (importing) runCatching { JSONObject(json) }.getOrNull()
                else Persona("", name, icon, backend, prompt).toJson()
                error = if (profile == null) "Enter a valid profile JSON object." else onSave(profile)
                if (error == null) onClose()
            }) { Text("Save persona") }
        },
        dismissButton = { TextButton(onClick = onClose) { Text("Cancel") } },
    )
}
