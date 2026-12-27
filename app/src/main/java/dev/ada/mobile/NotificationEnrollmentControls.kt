package dev.ada.mobile

import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect

@Composable
internal fun NotificationEnrollmentControls() {
    val context = LocalContext.current
    val enrollment = remember(context) { NotificationEnrollment(context) }
    var localStatus by remember { mutableStateOf<String?>(null) }
    var notificationsAllowed by remember { mutableStateOf(context.notificationsAllowed()) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        notificationsAllowed = context.notificationsAllowed()
        localStatus = null
    }
    val work by remember(enrollment) { enrollment.updates }.collectAsState(initial = emptyList())
    val status = remember(work) { enrollment.status }
    val canReceive = notificationsAllowed && status == "registered" && enrollment.acceptsPush()
    Text(
        if (notificationsAllowed) "Android notifications allowed." else "Android notifications are off. Restore access in Android Settings.",
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
    )
    if (!notificationsAllowed) {
        OutlinedButton(onClick = {
            if (!context.openAdaPermissionSettings(Settings.ACTION_APP_NOTIFICATION_SETTINGS)) {
                localStatus = "Open Android Settings and allow notifications for Ada."
            }
        }) { Text("Open Android notification settings") }
    }
    if (!NotificationEnrollment.available(context)) {
        localStatus?.let { Text(it) }
        Text("Firebase is unavailable in this build.")
        return
    }
    val message = localStatus ?: when (status) {
        "registered" -> when {
            canReceive -> "This phone is registered for Ada notifications."
            notificationsAllowed -> "The Hermes connection changed. Enable notifications again for this connection."
            else -> "Allow notifications in Android Settings to receive updates."
        }
        "pending" -> "Registering this phone for notifications. Ada will retry if the server is unreachable."
        "disabling" -> "Removing this phone’s registration."
        "disabled" -> "Notifications disabled."
        "permission_needed" -> "Allow notifications in Android Settings to finish registration."
        "connection_changed" -> "The server connection changed. Enable notifications again for this connection."
        "not_registered" -> "This phone is no longer registered. Enable notifications again."
        "server_unavailable", "invalid_registration" -> "The server could not register this phone."
        else -> null
    }
    if (message != null) {
        Text(message, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
    }
    if (canReceive || status == "pending") {
        OutlinedButton(onClick = { localStatus = null; enrollment.disable() }) { Text("Disable notifications") }
    } else if (status != "disabling" && notificationsAllowed) {
        Text("Enabling sends this phone’s Firebase registration token to your configured Hermes Gateway for Ada notifications.")
        OutlinedButton(onClick = {
            localStatus = if (enrollment.enable()) null else "Set up a Hermes Gateway connection in Ada Settings first."
        }) { Text("Enable notifications") }
    }
}

@Composable
internal fun CallSettings(onCallDemo: (String) -> Unit) {
    val context = LocalContext.current
    val alerts = remember(context) { AdaAlerts(context) }
    var enabled by remember { mutableStateOf(alerts.callsEnabled()) }
    var fullScreen by remember { mutableStateOf(alerts.fullScreenAllowed()) }
    var channelNeedsAttention by remember { mutableStateOf(alerts.callChannelNeedsAttention()) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        fullScreen = alerts.fullScreenAllowed()
        channelNeedsAttention = alerts.callChannelNeedsAttention()
    }
    Text("Let Ada ring this phone for urgent alerts or for updates you leave unopened for ten minutes.")
    OutlinedButton(onClick = {
        alerts.setCallsEnabled(!enabled)
        enabled = alerts.callsEnabled()
    }) { Text(if (enabled) "Turn off incoming calls" else "Allow incoming calls") }
    if (enabled && !fullScreen && Build.VERSION.SDK_INT >= 34) {
        Text("Full-screen call access is off. Restore access in Android Settings for lock-screen alerts.")
    }
    if (enabled && channelNeedsAttention) {
        Text("Allow Ada calls to pop up and play a ringtone in Android notification settings.")
        OutlinedButton(onClick = {
            context.startActivity(Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                .putExtra(Settings.EXTRA_CHANNEL_ID, AdaAlerts.CALL_CHANNEL))
        }) { Text("Open Ada call notification settings") }
    }
    OutlinedButton(onClick = { onCallDemo(CALL_DEMO_MESSAGE) }) { Text("Try an Ada call") }
}
