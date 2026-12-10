package dev.ada.mobile

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.net.Uri
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.content.pm.PackageInfoCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

internal class AdaUpdates(context: Context) {
    val app = context.applicationContext
    val preferences = app.getSharedPreferences("ada_updates", Context.MODE_PRIVATE)
    val packageManager = app.packageManager
    val installer = packageManager.packageInstaller
    private val notifications = app.getSystemService(NotificationManager::class.java)
    val installed: PackageInfo get() = packageManager.getPackageInfo(app.packageName, 0)
    val installedVersion: Long get() = PackageInfoCompat.getLongVersionCode(installed)
    val installedLabel: String get() = "${installed.versionName} (build $installedVersion)"
    val release: AdaRelease?
        get() = AdaRelease.from(preferences.getString(TAG, "").orEmpty(), preferences.getLong(SIZE, 0))
            ?.takeIf { it.version > installedVersion }
    val sessionId: Int get() = preferences.getInt(SESSION, -1)
    val canInstall: Boolean get() = packageManager.canRequestPackageInstalls()

    fun scheduleChecks() {
        val request = PeriodicWorkRequestBuilder<AdaUpdateCheckWorker>(12, TimeUnit.HOURS)
            .setConstraints(network).build()
        WorkManager.getInstance(app).enqueueUniquePeriodicWork(
            "ada-update-check", ExistingPeriodicWorkPolicy.KEEP, request,
        )
    }

    suspend fun check(): AdaRelease? = checkLock.withLock {
        val latest = withContext(Dispatchers.IO) { AdaReleaseChannel.latest(installedVersion) }
        val edit = preferences.edit()
        if (latest == null) {
            edit.remove(TAG).remove(SIZE).apply()
            notifications.cancel(AVAILABLE_ID)
        } else {
            edit.putString(TAG, latest.tag).putLong(SIZE, latest.size).apply()
            if (latest.version > preferences.getInt(ANNOUNCED, 0) && !hasInstallSession()) {
                val update = PendingIntent.getActivity(
                    app, latest.version, entryIntent(latest), PendingIntent.FLAG_IMMUTABLE,
                )
                if (notify(
                        AVAILABLE_ID, "Ada update available", "Build ${latest.version} is ready to install.",
                        openAdaIntent(), "Update" to update,
                    )
                ) {
                    preferences.edit().putInt(ANNOUNCED, latest.version).apply()
                }
            }
        }
        latest
    }

    fun entryIntent(release: AdaRelease) = Intent(app, AdaUpdateActivity::class.java)
        .setAction(START_INSTALL)
        .putExtra(TAG, release.tag)
        .putExtra(SIZE, release.size)

    fun installPermissionIntent() = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${app.packageName}"))

    fun enqueueInstall(release: AdaRelease) {
        val request = OneTimeWorkRequestBuilder<AdaUpdateInstallWorker>()
            .setConstraints(network)
            .setInputData(workDataOf(TAG to release.tag, SIZE to release.size))
            .build()
        WorkManager.getInstance(app).enqueueUniqueWork(INSTALL_WORK, ExistingWorkPolicy.KEEP, request)
    }

    fun hasInstallSession(): Boolean {
        val submitted = preferences.getLong(SUBMITTED, 0)
        return sessionId >= 0 && System.currentTimeMillis() - submitted < TimeUnit.MINUTES.toMillis(30) &&
            installer.getSessionInfo(sessionId)?.isSealed == true
    }

    fun recordSession(id: Int, version: Int): Boolean = preferences.edit()
        .putInt(SESSION, id).putInt(TARGET, version).putLong(SUBMITTED, System.currentTimeMillis())
        .remove(ERROR).remove(CONFIRMING).commit()

    fun confirmIntent(id: Int, confirmation: PendingIntent? = null): PendingIntent? {
        if (id < 0) return null
        val intent = Intent(app, AdaUpdateActivity::class.java).setAction(CONFIRM_INSTALL)
            .putExtra(SESSION, id)
        if (confirmation != null) intent.putExtra(Intent.EXTRA_INTENT, confirmation)
        val mode = if (confirmation == null) PendingIntent.FLAG_NO_CREATE else PendingIntent.FLAG_UPDATE_CURRENT
        return PendingIntent.getActivity(app, id, intent, PendingIntent.FLAG_IMMUTABLE or mode)
    }

    fun requestConfirmation(id: Int, intent: Intent) {
        val systemPrompt = PendingIntent.getActivity(app, id, intent, PendingIntent.FLAG_IMMUTABLE)
        val confirm = confirmIntent(id, systemPrompt) ?: return
        preferences.edit().putBoolean(CONFIRMING, true).apply()
        notifications.cancel(AVAILABLE_ID)
        notify(INSTALL_ID, "Confirm Ada update", "Android needs your approval to install the update.",
            confirm, "Continue" to confirm)
    }

    fun installError(message: String, clearSession: Boolean = false) {
        val edit = preferences.edit().putString(ERROR, message)
        if (clearSession) {
            confirmIntent(sessionId)?.cancel()
            edit.remove(SESSION).remove(TARGET).remove(SUBMITTED).remove(CONFIRMING)
        }
        edit.apply()
        notifications.cancel(AVAILABLE_ID)
        notify(INSTALL_ID, "Ada update", message, openAdaIntent())
    }

    fun installSubmitted() {
        notifications.cancel(AVAILABLE_ID)
    }

    fun finishIfInstalled() {
        val target = preferences.getInt(TARGET, 0)
        if (target == 0 || installedVersion < target) return
        confirmIntent(sessionId)?.cancel()
        preferences.edit().remove(SESSION).remove(TARGET).remove(SUBMITTED).remove(CONFIRMING).remove(ERROR).apply()
        notifications.cancel(AVAILABLE_ID)
        val open = openAdaIntent(settings = false)
        notify(INSTALL_ID, "Ada updated", "Build $installedVersion is installed.", open, "Open Ada" to open)
    }

    private fun openAdaIntent(settings: Boolean = true): PendingIntent {
        val intent = Intent(app, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        if (settings) intent.action = OPEN_UPDATES
        return PendingIntent.getActivity(app, 0, intent, PendingIntent.FLAG_IMMUTABLE)
    }

    private fun notify(id: Int, title: String, body: String, open: PendingIntent, action: Pair<String, PendingIntent>? = null): Boolean {
        notifications.createNotificationChannel(NotificationChannel(CHANNEL, "Ada updates", NotificationManager.IMPORTANCE_DEFAULT))
        if (!notifications.areNotificationsEnabled() ||
            notifications.getNotificationChannel(CHANNEL)?.importance == NotificationManager.IMPORTANCE_NONE
        ) return false
        val notification = NotificationCompat.Builder(app, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(open)
            .setAutoCancel(true)
        action?.let { (label, pendingIntent) -> notification.addAction(0, label, pendingIntent) }
        return try {
            notifications.notify(id, notification.build())
            true
        } catch (_: SecurityException) {
            false
        }
    }

    companion object {
        const val OPEN_UPDATES = "dev.ada.mobile.OPEN_UPDATES"
        const val START_INSTALL = "dev.ada.mobile.START_UPDATE"
        const val CONFIRM_INSTALL = "dev.ada.mobile.CONFIRM_UPDATE"
        const val INSTALL_WORK = "ada-update-install"
        const val TAG = "tag"
        const val SIZE = "size"
        const val SESSION = "session"
        const val ERROR = "error"
        private const val TARGET = "target"
        private const val SUBMITTED = "submitted"
        private const val CONFIRMING = "confirming"
        private const val ANNOUNCED = "announced"
        private const val CHANNEL = "ada_updates"
        private const val AVAILABLE_ID = 5101
        private const val INSTALL_ID = 5102
        private val checkLock = Mutex()
        private val network = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
    }
}

class AdaUpdateCheckWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        return try {
            AdaUpdates(applicationContext).check()
            Result.success()
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            if (runAttemptCount < 2) Result.retry() else Result.failure()
        }
    }
}
