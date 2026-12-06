package dev.ada.mobile

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

internal fun createAdaNotificationChannel(context: Context) {
    val manager = context.getSystemService(NotificationManager::class.java)
    manager.createNotificationChannel(
        NotificationChannel(
            context.getString(R.string.ada_notification_channel),
            context.getString(R.string.ada_notification_channel_name),
            NotificationManager.IMPORTANCE_DEFAULT,
        ),
    )
}

class AdaMessagingService : FirebaseMessagingService() {
    override fun onNewToken(token: String) {
        NotificationEnrollment(this).refresh()
    }

    override fun onMessageReceived(message: RemoteMessage) {
        if (message.data["type"] == "ada_coaching") {
            GoalNotifications(this).receive(message.data)
            return
        }
        if (message.data["type"] == "ada_alert") {
            val id = AdaAlerts.messageId(message.data["id"]) ?: return
            val body = message.data["body"]?.trim()?.takeIf { it.isNotEmpty() && it.length <= 500 } ?: return
            val priority = AlertPriority.fromWire(message.data["priority"]) ?: return
            AdaAlerts(this).receive(id, body, priority)
            return
        }
        val notification = message.notification ?: return
        val body = notification.body?.takeIf { it.isNotBlank() } ?: return
        val manager = getSystemService(NotificationManager::class.java)
        if (!manager.areNotificationsEnabled()) return

        createAdaNotificationChannel(this)
        val openAda = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val alert = NotificationCompat.Builder(this, getString(R.string.ada_notification_channel))
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(notification.title ?: getString(R.string.ada_notification_channel_name))
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setContentIntent(openAda)
            .setAutoCancel(true)
            .build()
        try {
            manager.notify(message.messageId, 0, alert)
        } catch (_: SecurityException) {
            // The user can revoke permission between the check and the post.
        }
    }
}
