package dev.ada.mobile

import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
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
internal fun NotificationEnrollmentControls(onRegistered: (() -> Unit)? = null) {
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
    LaunchedEffect(canReceive) {
        if (canReceive) onRegistered?.invoke()
    }
    Text(
        if (notificationsAllowed) "Android notifications allowed." else "Android notifications are off. Restore access in Android Settings.",
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        style = MaterialTheme.typography.bodyMedium,
    )
    if (!NotificationEnrollment.available(context)) {
        localStatus?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
        Text(
            "Firebase is unavailable in this build.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        return
    }
    val message = localStatus ?: when (status) {
        "registered" -> if (canReceive) "Hermes notifications enabled." else "Allow notifications in Android Settings to receive updates."
        "pending" -> "Registering with Hermes Agent. Ada will retry if the server is unreachable."
        "disabling" -> "Removing this phone’s registration."
        "disabled" -> "Notifications disabled."
        "permission_needed" -> "Allow notifications in Android Settings to finish registration."
        "connection_changed" -> "The Hermes connection changed. Enable notifications again for this connection."
        "not_registered" -> "This phone is no longer registered. Enable notifications again."
        "server_unavailable", "invalid_registration" -> "Hermes Agent could not register this phone."
        else -> null
    }
    if (message != null) {
        Text(
            message,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    if (canReceive || status == "pending") {
        AdaSecondaryButton(
            onClick = { localStatus = null; enrollment.disable() },
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Disable notifications") }
    } else if (status != "disabling" && notificationsAllowed) {
        AdaSecondaryButton(
            onClick = {
                localStatus = if (enrollment.enable()) null else "Connect to the Hermes Agent gateway first."
            },
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Enable notifications") }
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
    Text(
        "Let Hermes ring this phone for urgent alerts or for updates you leave unopened for ten minutes.",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    AdaSecondaryButton(
        onClick = {
            alerts.setCallsEnabled(!enabled)
            enabled = alerts.callsEnabled()
        },
        modifier = Modifier.fillMaxWidth(),
    ) { Text(if (enabled) "Turn off incoming calls" else "Allow incoming calls") }
    if (enabled && !fullScreen && Build.VERSION.SDK_INT >= 34) {
        Text(
            "Full-screen call access is off. Restore access in Android Settings for lock-screen alerts.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    if (enabled && channelNeedsAttention) {
        Text(
            "Allow Ada calls to pop up and play a ringtone in Android notification settings.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        AdaSecondaryButton(
            onClick = {
                context.startActivity(Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                    .putExtra(Settings.EXTRA_CHANNEL_ID, AdaAlerts.CALL_CHANNEL))
            },
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Open Ada call notification settings") }
    }
    AdaSecondaryButton(
        onClick = { onCallDemo(CALL_DEMO_MESSAGE) },
        modifier = Modifier.fillMaxWidth(),
    ) { Text("Try an Ada call") }
}
