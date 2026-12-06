package dev.ada.mobile

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.app.NotificationCompat
import java.time.ZonedDateTime

internal class GoalNotifications(private val context: Context) {
    private val manager = context.getSystemService(NotificationManager::class.java)
    private val store = GoalsStore(context)

    fun receive(data: Map<String, String>) = synchronized(lock) {
        val id = data["id"]?.takeIf { it.matches(Regex("[0-9a-f-]{36}")) } ?: return
        val session = data["session"] ?: return
        val expires = data["expires"]?.toLongOrNull() ?: return
        val body = data["body"]?.takeIf { it.isNotBlank() && it.length <= 500 } ?: return
        val kind = data["kind"]?.takeIf { it in setOf("threshold", "reminder", "daily", "weekly") } ?: return
        val now = ZonedDateTime.now()
        val seconds = now.toEpochSecond()
        if (expires <= seconds || expires > seconds + 1800 || !GoalSharing(context).accepts(session, now)) return
        if (kind == "threshold" && !store.hasUsageAccess()) return
        val seen = context.getSharedPreferences("coaching_deliveries", Context.MODE_PRIVATE)
        if (seen.contains(id)) return
        manager.createNotificationChannel(NotificationChannel(CHANNEL, "Goal coaching", NotificationManager.IMPORTANCE_DEFAULT))
        if (manager.getNotificationChannel(CHANNEL).importance == NotificationManager.IMPORTANCE_NONE) return
        val open = PendingIntent.getActivity(context, 0,
            Intent(context, MainActivity::class.java).setAction(OPEN_GOALS)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE)
        val alert = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Ada Goals")
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setTimeoutAfter((expires - seconds) * 1000)
            .setContentIntent(open)
            .setAutoCancel(true)
        if (store.clip != null) {
            val playIntent = Intent(context, GoalClipActivity::class.java).setData(Uri.parse("ada-coaching:$id"))
                .putExtra("coaching_session", session).putExtra("coaching_expires", expires)
            val play = PendingIntent.getActivity(context, 0, playIntent,
                PendingIntent.FLAG_IMMUTABLE)
            alert.addAction(0, "Play motivational clip", play)
        }
        val edit = seen.edit()
        seen.all.filterValues { it is Long && it <= seconds }.keys.forEach(edit::remove)
        if (!edit.putLong(id, expires).commit()) return
        try {
            manager.notify(TAG, 0, alert.build())
        } catch (_: SecurityException) {
            seen.edit().remove(id).apply()
        }
    }

    fun cancel() = synchronized(lock) { manager.cancel(TAG, 0) }

    companion object {
        const val OPEN_GOALS = "dev.ada.mobile.OPEN_GOALS"
        private const val CHANNEL = "ada_goal_coaching"
        private const val TAG = "coaching"
        private val lock = Any()
    }
}
