package dev.ada.mobile

import android.Manifest
import android.app.NotificationManager
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
internal fun NotificationEnrollmentControls(onRegistered: (() -> Unit)? = null) {
    val context = LocalContext.current
    val enrollment = remember(context) { NotificationEnrollment(context) }
    var localStatus by remember { mutableStateOf<String?>(null) }
    var openSettings by remember { mutableStateOf(false) }
    val work by remember(enrollment) { enrollment.updates }.collectAsState(initial = emptyList())
    val status = remember(work) { enrollment.status }
    val canReceive = status == "registered" && enrollment.acceptsPush()
    LaunchedEffect(canReceive) {
        if (canReceive) onRegistered?.invoke()
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            if (!enrollment.enable()) localStatus = "Connect to the Hermes Agent gateway first."
        } else {
            localStatus = "Notifications are off. Allow them in Android Settings."
            openSettings = true
        }
    }
    if (!NotificationEnrollment.available(context)) {
        Text("Firebase is unavailable in this build.")
        return
    }
    val message = localStatus ?: when (status) {
        "registered" -> if (canReceive) "Notifications enabled." else "Allow notifications in Android Settings to receive updates."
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
        Text(message, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
    }
    if (canReceive || status == "pending") {
        OutlinedButton(onClick = { localStatus = null; enrollment.disable() }) { Text("Disable notifications") }
    } else if (status != "disabling") {
        OutlinedButton(onClick = {
            localStatus = null
            val manager = context.getSystemService(NotificationManager::class.java)
            if (manager.areNotificationsEnabled()) {
                if (!enrollment.enable()) localStatus = "Connect to the Hermes Agent gateway first."
            } else if (Build.VERSION.SDK_INT >= 33 && !openSettings) {
                permission.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                context.startActivity(
                    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName),
                )
            }
        }) { Text(if (openSettings) "Open Android notification settings" else "Enable notifications") }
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
    Text("Let Hermes ring this phone for urgent alerts or for updates you leave unopened for ten minutes.")
    OutlinedButton(onClick = {
        alerts.setCallsEnabled(!enabled)
        enabled = alerts.callsEnabled()
    }) { Text(if (enabled) "Turn off incoming calls" else "Allow incoming calls") }
    if (enabled && !fullScreen && Build.VERSION.SDK_INT >= 34) {
        Text("Allow full-screen alerts to show incoming calls over the lock screen.")
        OutlinedButton(onClick = {
            context.startActivity(Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT)
                .setData(android.net.Uri.parse("package:${context.packageName}")))
        }) { Text("Open full-screen alert settings") }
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
