package dev.ada.mobile

import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun GoalsScreen(modifier: Modifier) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val store = remember(context) { GoalsStore(context) }
    val sharing = remember(context) { GoalSharing(context) }
    var mode by remember { mutableStateOf(sharing.mode) }
    var sharingStatus by remember { mutableStateOf(sharing.status) }
    var refresh by remember { mutableIntStateOf(0) }
    var apps by remember { mutableStateOf(emptyList<GoalApp>()) }
    var selected by remember { mutableStateOf(store.selectedApps) }
    var limit by remember { mutableStateOf(store.limit.toString()) }
    var target by remember { mutableStateOf(store.target.toString()) }
    var days by remember { mutableStateOf(emptyList<GoalDay>()) }
    var usageAllowed by remember { mutableStateOf(false) }
    var configured by remember { mutableStateOf(store.configured) }
    var recap by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf<String?>(null) }
    var feedback by remember { mutableStateOf<String?>(null) }
    var clip by remember { mutableStateOf(store.clip) }
    val chooseClip = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            try {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                if (clip != uri.toString()) releaseClip(context, clip)
                clip = uri.toString()
                store.preferences.edit().putString("clip", clip).apply()
                feedback = "Motivational clip saved."
            } catch (_: SecurityException) {
                feedback = "Ada couldn’t keep access to this clip. Try another video."
            }
        }
    }
    DisposableEffect(lifecycle, store, sharing) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) refresh++
        }
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == "sharing_status" || key == "sharing_mode") {
                mode = sharing.mode
                sharingStatus = sharing.status
            }
        }
        store.preferences.registerOnSharedPreferenceChangeListener(listener)
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            store.preferences.unregisterOnSharedPreferenceChangeListener(listener)
        }
    }
    LaunchedEffect(refresh) {
        val loaded = withContext(Dispatchers.IO) { Triple(store.availableApps(), store.hasUsageAccess(), store.days()) }
        apps = loaded.first
        usageAllowed = loaded.second
        days = loaded.third
    }
    val today = days.lastOrNull()
    val minutes = limit.toIntOrNull()
    val applications = target.toIntOrNull()
    val hasChanges = !configured || selected != store.selectedApps || minutes != store.limit || applications != store.target

    Column(modifier.verticalScroll(rememberScrollState()).padding(top = 16.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)) {
        AdaSectionCard("Screen time") {
            Text("Set a daily limit for the apps you choose. Ada reads their foreground time through Android Usage Access.")
            Text(if (today?.usageMinutes == null) "Selected-app time unavailable today."
                else "${today.usageMinutes} min today · ${store.limit} min limit")
            if ((today?.usageMinutes ?: 0) >= store.limit) {
                Text("Daily screen-time limit reached.")
            }
            if (!usageAllowed) {
                Text("Usage Access is off. You can restore it in Android Settings.")
            }
            OutlinedTextField(limit, { limit = it.take(3) }, modifier = Modifier.fillMaxWidth(), label = { Text("Daily limit in minutes") },
                singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
            TextButton(onClick = { confirm = "apps" }) { Text("Choose apps (${selected.size})") }
        }

        AdaSectionCard("Job applications") {
            Text("Record each application you submit. App usage is measured separately.")
            OutlinedTextField(target, { target = it.take(2) }, modifier = Modifier.fillMaxWidth(), label = { Text("Daily application target") },
                singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
            AdaPrimaryButton(modifier = Modifier.fillMaxWidth(), enabled = hasChanges && minutes in 1..720 && applications in 1..20, onClick = {
                store.saveSettings(selected, checkNotNull(minutes), checkNotNull(applications))
                configured = true
                sharing.enqueue()
                refresh++
                feedback = "Goals saved."
            }) { Text("Save goals") }
            if (configured) {
                Text("${today?.applications ?: 0} of ${store.target} applications logged today")
                Column {
                    AdaSecondaryButton(onClick = {
                        store.logApplication()
                        sharing.enqueue()
                        refresh++
                    }) { Text("Log application") }
                    TextButton(enabled = (today?.applications ?: 0) > 0, onClick = {
                        store.undoApplication()
                        sharing.enqueue()
                        refresh++
                    }) { Text("Undo check-in") }
                }
            }
        }

        AdaSectionCard("Recap") {
            TextButton(onClick = { recap = !recap; refresh++ }) {
                Text(if (recap) "Hide last 7 days" else "Show last 7 days")
            }
            if (recap && days.isNotEmpty()) {
                val measuredDays = days.mapNotNull { it.usageMinutes }
                Text("${days.sumOf { it.applications }} applications logged in the last 7 days")
                if (measuredDays.isNotEmpty()) {
                    Text("${measuredDays.sum()} min across ${measuredDays.size} measured days")
                }
                days.asReversed().forEach { day ->
                    Text("${day.date} · ${day.usageMinutes?.let { "$it min" } ?: "usage unavailable"} · ${day.applications} logged")
                }
            }
        }

        AdaSectionCard("Hermes coaching") {
            Text("Share today’s selected-app minutes, progress counts and goal targets with your enrolled Hermes gateway. App names, usage events and your clip stay on this phone. Hermes removes daily summaries older than 14 days when it runs a coaching check. Checks and delivery can be delayed.")
            Text("Quiet hours are 10 pm to 8 am on this phone.")
            when (mode) {
                "share" -> {
                    TextButton(onClick = { sharing.stop(delete = false) }) { Text("Pause sharing") }
                    TextButton(onClick = {
                        sharing.snooze()
                        feedback = "Coaching snoozed for one hour."
                    }) { Text("Snooze for one hour") }
                }
                "delete" -> TextButton(onClick = { sharing.enqueue() }) { Text("Retry Hermes deletion") }
                else -> AdaSecondaryButton(enabled = configured, onClick = {
                    feedback = if (sharing.enable()) "Requested sharing with Hermes."
                        else if (mode == "pause") "Enable Ada notifications on the original Hermes connection to resume."
                        else "Connect Hermes and enable Ada notifications to share."
                }) { Text(if (mode == "pause") "Resume sharing with Hermes" else "Share with Hermes") }
            }
            when (sharingStatus) {
                "pending" -> Text("Waiting for Hermes.")
                "retry" -> Text("Ada couldn’t reach Hermes. It will retry.")
                "original_connection_needed" -> Text("Reconnect the original Hermes gateway to finish this request.")
                "notifications_needed" -> Text("Enable and enroll Ada notifications to sync coaching.")
                "server_unavailable", "invalid", "stale", "not_registered" ->
                    Text("Hermes couldn’t accept the request. Check its Ada plugin and enrollment.")
                "shared" -> Text("Hermes received the summary.")
                "schedule_unavailable" -> Text("Hermes received the summary but couldn’t schedule recaps.")
                "paused" -> Text("Hermes confirmed the pause.")
                "deleted" -> Text("Hermes confirmed deletion.")
            }
            if (mode != null && mode != "delete") {
                TextButton(onClick = { confirm = "delete" }) { Text("Delete Hermes goal data") }
            }
        }

        TextButton(onClick = { chooseClip.launch(arrayOf("video/*")) }) {
            Text(if (clip == null) "Choose motivational clip" else "Change motivational clip")
        }
        if (clip != null) {
            TextButton(onClick = { context.startActivity(Intent(context, GoalClipActivity::class.java)) }) { Text("Play clip") }
            TextButton(onClick = {
                releaseClip(context, clip)
                clip = null
                store.preferences.edit().remove("clip").apply()
            }) { Text("Remove clip") }
        }
        TextButton(onClick = { confirm = "clear" }) { Text("Clear local goal data") }
        feedback?.let {
            Text(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        }
    }

    when (confirm) {
        "apps" -> {
            var draft by remember { mutableStateOf(selected) }
            AlertDialog(onDismissRequest = { confirm = null }, title = { Text("Choose apps") },
                text = {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        val list = apps + (draft - apps.map { it.id }.toSet()).map { GoalApp(it, it) }
                        if (list.isEmpty()) Text("No selectable apps found.")
                        list.forEach { app ->
                            val checked = app.id in draft
                            Row(Modifier.fillMaxWidth().toggleable(checked, role = Role.Checkbox) {
                                draft = if (it) draft + app.id else draft - app.id
                            }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(checked, onCheckedChange = null, modifier = Modifier.padding(end = 10.dp))
                                Text(app.name)
                            }
                        }
                    }
                },
                confirmButton = { TextButton(onClick = { selected = draft; confirm = null }) { Text("Done") } },
                dismissButton = { TextButton(onClick = { confirm = null }) { Text("Cancel") } })
        }
        "delete", "clear" -> {
            val local = confirm == "clear"
            AlertDialog(onDismissRequest = { confirm = null },
                title = { Text(if (local) "Clear local goal data?" else "Delete Hermes goal data?") },
                text = { Text(if (local) "This clears goals, check-ins, app selections and clip access, and pauses sharing. Android manages its Usage Access history."
                    else "Ada stops sharing immediately and asks the original Hermes gateway to delete its goal summaries.") },
                confirmButton = {
                    TextButton(onClick = {
                        if (local) {
                            if (mode == "share") sharing.stop(delete = false)
                            releaseClip(context, clip)
                            store.clearLocal()
                            clip = null
                            selected = store.selectedApps
                            limit = store.limit.toString()
                            target = store.target.toString()
                            configured = false
                            refresh++
                        } else sharing.stop(delete = true)
                        confirm = null
                    }) { Text(if (local) "Clear data" else "Delete data") }
                },
                dismissButton = { TextButton(onClick = { confirm = null }) { Text("Cancel") } })
        }
    }
}

private fun releaseClip(context: android.content.Context, clip: String?) {
    if (clip != null) runCatching {
        context.contentResolver.releasePersistableUriPermission(Uri.parse(clip), Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
}
