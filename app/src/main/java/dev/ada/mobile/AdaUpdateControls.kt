package dev.ada.mobile

import android.app.PendingIntent
import android.content.SharedPreferences
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.work.WorkInfo
import androidx.work.WorkManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun AdaUpdateControls() {
    val context = LocalContext.current
    val updates = remember(context) { AdaUpdates(context) }
    val scope = rememberCoroutineScope()
    val work = remember(updates) {
        WorkManager.getInstance(updates.app).getWorkInfosForUniqueWorkFlow(AdaUpdates.INSTALL_WORK)
    }
    val jobs by work.collectAsStateWithLifecycle(initialValue = emptyList())
    var revision by remember { mutableIntStateOf(0) }
    var checking by remember { mutableStateOf(false) }
    var checkStatus by remember { mutableStateOf<String?>(null) }

    DisposableEffect(updates) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> revision++ }
        updates.preferences.registerOnSharedPreferenceChangeListener(listener)
        onDispose { updates.preferences.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { revision++ }
    val release = remember(updates, revision) { updates.release }
    val activeSession = remember(updates, revision, jobs) { updates.hasInstallSession() }
    val confirmation = remember(activeSession, revision) {
        if (activeSession) updates.confirmIntent(updates.sessionId) else null
    }
    val working = jobs.any { !it.state.isFinished }
    val message = when {
        confirmation != null -> "Android needs your approval to finish installing the update."
        activeSession -> "Android is installing the update."
        jobs.any { it.state == WorkInfo.State.RUNNING } -> "Downloading and verifying the update."
        working -> "Update queued. Ada will download it when connected."
        checking -> "Checking for updates…"
        checkStatus != null -> checkStatus
        else -> updates.preferences.getString(AdaUpdates.ERROR, null)
    }

    Text("Installed version ${updates.installedLabel}", style = MaterialTheme.typography.bodyMedium)
    if (release != null) {
        Text("Build ${release.version} is available.", style = MaterialTheme.typography.bodyMedium)
    }
    if (message != null) {
        Text(message, Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            style = MaterialTheme.typography.bodyMedium)
    }

    val button = Modifier.fillMaxWidth().heightIn(min = 48.dp)
    if (confirmation != null) {
        Button(
            onClick = {
                try {
                    confirmation.send()
                } catch (_: PendingIntent.CanceledException) {
                    revision++
                }
            },
            modifier = button,
        ) { Text("Continue installation") }
    } else if (release != null && !working && !activeSession) {
        Button(
            onClick = {
                checkStatus = null
                context.startActivity(updates.entryIntent(release))
            },
            modifier = button,
        ) { Text("Update") }
    }

    OutlinedButton(
        onClick = {
            checking = true
            checkStatus = null
            scope.launch {
                try {
                    if (updates.check() == null) checkStatus = "Ada is up to date."
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    checkStatus = "Couldn’t check for updates. Check your connection and try again."
                } finally {
                    checking = false
                }
            }
        },
        enabled = !checking && !working && !activeSession,
        modifier = button,
    ) { Text("Check for updates") }
}
