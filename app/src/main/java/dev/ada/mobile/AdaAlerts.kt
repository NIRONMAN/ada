package dev.ada.mobile

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.Person
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal enum class AlertPriority(val wire: String) {
    NOTIFICATION("notification"),
    ESCALATE("escalate"),
    CALL("call");

    companion object {
        fun fromWire(value: String?) = entries.firstOrNull { it.wire == value }
    }
}

internal class AdaAlerts(context: Context) {
    private val app = context.applicationContext
    private val enrollment by lazy { NotificationEnrollment(app) }
    private val manager = app.getSystemService(NotificationManager::class.java)
    private val preferences = app.getSharedPreferences("ada_alerts", Context.MODE_PRIVATE)

    fun callsEnabled() = preferences.getBoolean("calls_enabled", false)

    fun setCallsEnabled(enabled: Boolean) = synchronized(lock) {
        preferences.edit().putBoolean("calls_enabled", enabled).commit()
        if (!enabled) cancelCalls()
    }

    fun cancelCalls() = synchronized(lock) {
        WorkManager.getInstance(app).cancelAllWorkByTag(ESCALATIONS)
        manager.activeNotifications.filter { it.id == CALL_ID }.forEach { manager.cancel(it.tag, it.id) }
    }

    fun fullScreenAllowed() = Build.VERSION.SDK_INT < 34 || manager.canUseFullScreenIntent()

    fun callChannelNeedsAttention(): Boolean = manager.getNotificationChannel(CALL_CHANNEL)?.let {
        it.importance < NotificationManager.IMPORTANCE_HIGH || it.sound == null
    } == true

    fun receive(id: String, body: String, priority: AlertPriority) = synchronized(lock) {
        if (!enrollment.acceptsPush() || !rememberDelivery(id)) return
        val callsEnabled = callsEnabled()
        val immediate = priority == AlertPriority.CALL
        if (immediate && callsEnabled && postCall(id, body)) return
        val title = if (immediate) "Ada call unavailable" else "Ada"
        if (postUpdate(id, title, body) && priority == AlertPriority.ESCALATE && callsEnabled) {
            val work = OneTimeWorkRequestBuilder<AlertEscalationWorker>()
                .setInitialDelay(10, TimeUnit.MINUTES)
                .setInputData(workDataOf("alert_id" to id))
                .addTag(ESCALATIONS)
                .build()
            WorkManager.getInstance(app).enqueueUniqueWork("ada-escalation-$id", ExistingWorkPolicy.KEEP, work)
        }
    }

    fun escalate(id: String) = synchronized(lock) {
        if (!callsEnabled() || !enrollment.acceptsPush()) return
        val outstanding = manager.activeNotifications.firstOrNull { it.tag == id && it.id == UPDATE_ID } ?: return
        // An alert held over by system scheduling should not unexpectedly ring much later.
        if (System.currentTimeMillis() - outstanding.postTime > TimeUnit.MINUTES.toMillis(30)) return
        val body = outstanding.notification.extras.getCharSequence(android.app.Notification.EXTRA_TEXT)?.toString() ?: return
        if (postCall(id, body)) manager.cancel(id, UPDATE_ID)
    }

    fun hasCall(id: String) = callsEnabled() && enrollment.acceptsPush() &&
        manager.activeNotifications.any { it.tag == id && it.id == CALL_ID }

    fun clearCall(id: String) = manager.cancel(id, CALL_ID)

    private fun rememberDelivery(id: String): Boolean {
        val key = "delivered_$id"
        if (preferences.contains(key)) return false
        val now = System.currentTimeMillis()
        val cutoff = now - TimeUnit.DAYS.toMillis(1)
        val edit = preferences.edit().putLong(key, now)
        preferences.all.forEach { (name, value) ->
            if (name.startsWith("delivered_") && value is Long && value < cutoff) edit.remove(name)
        }
        return edit.commit()
    }

    private fun postUpdate(id: String, title: String, body: String): Boolean {
        createAdaNotificationChannel(app)
        val channel = app.getString(R.string.ada_notification_channel)
        val open = PendingIntent.getActivity(
            app, 0,
            Intent(app, MainActivity::class.java)
                .setData(Uri.parse("ada-alert:/$id"))
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE,
        )
        return post(id, UPDATE_ID, channel, NotificationCompat.Builder(app, channel)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(open)
            .setAutoCancel(true)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .build())
    }

    private fun postCall(id: String, body: String): Boolean {
        val sound = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE).build()
        manager.createNotificationChannel(NotificationChannel(CALL_CHANNEL, "Ada calls", NotificationManager.IMPORTANCE_HIGH).apply {
            setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE), sound)
            enableVibration(true)
        })
        val open = PendingIntent.getActivity(
            app, 0, AdaCallActivity.intent(app, body, id), PendingIntent.FLAG_IMMUTABLE,
        )
        val answer = PendingIntent.getActivity(
            app, 0, AdaCallActivity.intent(app, body, id).setAction(AdaCallActivity.ACTION_ANSWER),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val decline = PendingIntent.getBroadcast(
            app, 0, Intent(app, DeclineAdaCallReceiver::class.java).setData(Uri.parse("ada-call:/$id")),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val caller = Person.Builder().setName("Ada").build()
        val notification = NotificationCompat.Builder(app, CALL_CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setStyle(NotificationCompat.CallStyle.forIncomingCall(caller, decline, answer))
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setContentIntent(open)
            .setFullScreenIntent(open, true)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setTimeoutAfter(TimeUnit.MINUTES.toMillis(1))
            .build()
            .apply { flags = flags or Notification.FLAG_INSISTENT }
        return post(id, CALL_ID, CALL_CHANNEL, notification)
    }

    private fun post(id: String, number: Int, channel: String, notification: Notification): Boolean {
        if (!manager.areNotificationsEnabled() ||
            manager.getNotificationChannel(channel).importance == NotificationManager.IMPORTANCE_NONE
        ) return false
        return try {
            manager.notify(id, number, notification)
            true
        } catch (_: SecurityException) {
            // Notification permission can change between checking and posting.
            false
        }
    }

    companion object {
        private val lock = Any()
        private const val UPDATE_ID = 1
        private const val CALL_ID = 2
        const val CALL_CHANNEL = "ada_calls"
        private const val ESCALATIONS = "ada-alert-escalations"

        fun messageId(value: String?): String? = runCatching {
            UUID.fromString(value).toString().takeIf { it == value }
        }.getOrNull()
    }
}

class DeclineAdaCallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        AdaAlerts.messageId(intent.data?.lastPathSegment)?.let(AdaAlerts(context)::clearCall)
    }
}

class AlertEscalationWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.Main) {
        inputData.getString("alert_id")?.let { AdaAlerts(applicationContext).escalate(it) }
        Result.success()
    }
}
