package dev.ada.mobile

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible

private const val CHANNEL_ID = "ada_reminders"
private const val REMINDER_TEXT = "reminder_text"

internal class AndroidReminders(private val context: Context) {
    suspend fun schedule(text: String, localDateTime: LocalDateTime): PhoneToolResult {
        val offset = ZoneId.systemDefault().rules.getValidOffsets(localDateTime).singleOrNull()
            ?: return PhoneToolResult("invalid_arguments", "Choose a local time outside the clock change.")
        val delay = Duration.between(Instant.now(), localDateTime.toInstant(offset))
        if (delay.isNegative || delay.isZero) {
            return PhoneToolResult("invalid_arguments", "Choose a reminder time in the future.")
        }
        if (delay > Duration.ofDays(365)) {
            return PhoneToolResult("invalid_arguments", "Choose a reminder time within the next 365 days.")
        }

        val notifications = context.getSystemService(NotificationManager::class.java)
        notifications.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Reminders", NotificationManager.IMPORTANCE_DEFAULT),
        )
        if (!notifications.remindersEnabled()) {
            return PhoneToolResult("denied", "Enable Ada’s Reminders notifications in Android Settings, then try again.")
        }

        val work = OneTimeWorkRequestBuilder<ReminderWorker>()
            .setInitialDelay(delay.toMillis(), TimeUnit.MILLISECONDS)
            .setInputData(workDataOf(REMINDER_TEXT to text))
            .build()
        return try {
            runInterruptible(Dispatchers.IO) {
                WorkManager.getInstance(context).enqueue(work).result.get()
            }
            val time = localDateTime.format(reminderDateTimeFormat).replace('T', ' ')
            PhoneToolResult("confirmed", "Ada scheduled a reminder for $time local time. Android may delay the notification.")
        } catch (_: ExecutionException) {
            PhoneToolResult("unconfirmed", "Android couldn’t confirm scheduling the reminder.")
        } catch (_: IllegalStateException) {
            PhoneToolResult("unconfirmed", "Android couldn’t confirm scheduling the reminder.")
        }
    }
}

class ReminderWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val text = inputData.getString(REMINDER_TEXT) ?: return Result.failure()
        val notifications = applicationContext.getSystemService(NotificationManager::class.java)
        if (!notifications.remindersEnabled()) return Result.failure()
        val notification = Notification.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Ada reminder")
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setOnlyAlertOnce(true)
            .build()
        return try {
            notifications.notify(id.toString(), 0, notification)
            Result.success()
        } catch (_: SecurityException) {
            Result.failure()
        }
    }
}

private fun NotificationManager.remindersEnabled(): Boolean =
    areNotificationsEnabled() && getNotificationChannel(CHANNEL_ID)?.importance?.let {
        it != NotificationManager.IMPORTANCE_NONE
    } == true
