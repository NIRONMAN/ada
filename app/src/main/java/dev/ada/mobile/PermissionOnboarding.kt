package dev.ada.mobile

import android.Manifest
import android.app.NotificationManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect

internal const val PERMISSION_ONBOARDING_VERSION = 2

internal enum class NotificationPermissionAction { REQUEST, SETTINGS }

internal data class OnboardingPermissions(
    private val sdk: Int,
    val notificationsAllowed: Boolean,
    val fullScreenAllowed: Boolean,
    val usageAccessAllowed: Boolean,
    private val notificationRequested: Boolean,
    private val showNotificationRationale: Boolean,
) {
    val requiresFullScreenAccess get() = sdk >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE
    val requiredCount get() = if (requiresFullScreenAccess) 3 else 2
    val grantedCount get() = listOf(notificationsAllowed, usageAccessAllowed, requiresFullScreenAccess && fullScreenAllowed).count { it }
    val canContinue get() = grantedCount == requiredCount
    val notificationAction get() = when {
        notificationsAllowed -> null
        sdk < Build.VERSION_CODES.TIRAMISU -> NotificationPermissionAction.SETTINGS
        !notificationRequested || showNotificationRationale -> NotificationPermissionAction.REQUEST
        else -> NotificationPermissionAction.SETTINGS
    }
    val showNotificationSettingsShortcut get() =
        notificationRequested && notificationAction == NotificationPermissionAction.REQUEST
}

internal fun Context.notificationsAllowed() =
    getSystemService(NotificationManager::class.java).areNotificationsEnabled()

internal fun Context.openAdaPermissionSettings(action: String): Boolean {
    val packageUri = Uri.fromParts("package", packageName, null)
    val destination = Intent(action).apply {
        when (action) {
            Settings.ACTION_APP_NOTIFICATION_SETTINGS -> putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
            Settings.ACTION_USAGE_ACCESS_SETTINGS -> Unit
            else -> data = packageUri
        }
    }
    return try {
        startActivity(destination)
        true
    } catch (_: ActivityNotFoundException) {
        if (action == Settings.ACTION_USAGE_ACCESS_SETTINGS) return false
        try {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri))
            true
        } catch (_: ActivityNotFoundException) {
            false
        }
    }
}

@Composable
internal fun PermissionOnboarding(
    activity: ComponentActivity,
    preferences: SharedPreferences,
    onContinue: () -> Unit,
) {
    val alerts = remember(activity) { AdaAlerts(activity) }
    val goals = remember(activity) { GoalsStore(activity) }
    fun readPermissions() = OnboardingPermissions(
        sdk = Build.VERSION.SDK_INT,
        notificationsAllowed = activity.notificationsAllowed(),
        fullScreenAllowed = alerts.fullScreenAllowed(),
        usageAccessAllowed = goals.hasUsageAccess(),
        notificationRequested = preferences.getBoolean("notifications_requested", false),
        showNotificationRationale = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            activity.shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS),
    )

    var permissions by remember { mutableStateOf(readPermissions()) }
    var settingsError by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        permissions = readPermissions()
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        permissions = readPermissions()
    }
    fun openSettings(action: String) {
        settingsError = !activity.openAdaPermissionSettings(action)
    }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Box(
            modifier = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier.widthIn(max = 480.dp).fillMaxWidth()
                    .verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Horizon()
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Set up Ada",
                        modifier = Modifier.semantics { heading() },
                        style = MaterialTheme.typography.headlineLarge,
                    )
                    Text(
                        if (permissions.canContinue) "You’re ready to continue."
                        else "Allow the permissions below to continue. You can connect an assistant afterward.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text("${permissions.grantedCount} of ${permissions.requiredCount} permissions allowed",
                        style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    LinearProgressIndicator(
                        progress = { permissions.grantedCount.toFloat() / permissions.requiredCount },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                PermissionCard(
                    title = "Notifications",
                    description = "Let Ada show assistant updates and incoming call alerts.",
                    allowed = permissions.notificationsAllowed,
                ) {
                    when (permissions.notificationAction) {
                        NotificationPermissionAction.REQUEST -> OutlinedButton(onClick = {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                settingsError = false
                                preferences.edit().putBoolean("notifications_requested", true).apply()
                                launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            }
                        }) { Text("Allow notifications") }
                        NotificationPermissionAction.SETTINGS -> OutlinedButton(onClick = {
                            openSettings(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        }) { Text("Open Android notification settings") }
                        null -> Unit
                    }
                    if (permissions.showNotificationSettingsShortcut) {
                        TextButton(onClick = { openSettings(Settings.ACTION_APP_NOTIFICATION_SETTINGS) }) {
                            Text("Open Android notification settings")
                        }
                    }
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    PermissionCard(
                        title = "Full-screen call alerts",
                        description = "Let Ada show incoming calls over the lock screen.",
                        allowed = permissions.fullScreenAllowed,
                    ) {
                        if (!permissions.fullScreenAllowed) {
                            OutlinedButton(onClick = { openSettings(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT) }) {
                                Text("Open full-screen alert settings")
                            }
                        }
                    }
                }
                PermissionCard(
                    title = "Usage Access",
                    description = "Choose Ada in Android Settings. Goals tracks time in apps you select. You decide separately whether to share summaries.",
                    allowed = permissions.usageAccessAllowed,
                ) {
                    if (!permissions.usageAccessAllowed) {
                        OutlinedButton(onClick = { openSettings(Settings.ACTION_USAGE_ACCESS_SETTINGS) }) {
                            Text("Open Usage Access")
                        }
                    }
                }
                if (settingsError) {
                    Text(
                        "Android Settings couldn’t open. Find Ada in Android Settings and allow the required access.",
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                Button(
                    onClick = {
                        permissions = readPermissions()
                        if (permissions.canContinue) onContinue()
                    },
                    enabled = permissions.canContinue,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) { Text("Continue") }
            }
        }
    }
}

@Composable
private fun PermissionCard(title: String, description: String, allowed: Boolean, actions: @Composable () -> Unit) {
    Surface(shape = MaterialTheme.shapes.large, modifier = Modifier.fillMaxWidth(), shadowElevation = 1.dp) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(title, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleLarge)
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = if (allowed) MaterialTheme.colorScheme.tertiaryContainer
                        else MaterialTheme.colorScheme.surfaceContainer,
                ) {
                    Text(
                        if (allowed) "Allowed" else "Required",
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            .semantics { liveRegion = LiveRegionMode.Polite },
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
            }
            Text(description, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
            actions()
        }
    }
}
