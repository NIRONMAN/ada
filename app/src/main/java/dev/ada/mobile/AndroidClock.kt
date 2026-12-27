package dev.ada.mobile

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.provider.AlarmClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal class AndroidClock(private val context: Context) {
    suspend fun setTimer(durationSeconds: Int): PhoneToolResult {
        val intent = Intent(AlarmClock.ACTION_SET_TIMER)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            .putExtra(AlarmClock.EXTRA_LENGTH, durationSeconds)
            .putExtra(AlarmClock.EXTRA_SKIP_UI, false)
        return launch(intent, "timer", "a $durationSeconds-second timer")
    }

    suspend fun setAlarm(hour: Int, minute: Int): PhoneToolResult {
        val time = "%02d:%02d".format(java.util.Locale.ROOT, hour, minute)
        val intent = Intent(AlarmClock.ACTION_SET_ALARM)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            .putExtra(AlarmClock.EXTRA_HOUR, hour)
            .putExtra(AlarmClock.EXTRA_MINUTES, minute)
            .putExtra(AlarmClock.EXTRA_SKIP_UI, false)
        return launch(intent, "alarm", "a $time alarm")
    }

    private suspend fun launch(intent: Intent, action: String, request: String): PhoneToolResult =
        withContext(Dispatchers.Main) {
            try {
                context.startActivity(intent)
                PhoneToolResult("handed_off", "Sent $request request to Android Clock. Check Clock to confirm it was set.")
            } catch (_: ActivityNotFoundException) {
                PhoneToolResult("unavailable", "Enable or install a Clock app that supports Android ${action}s, then try again.")
            } catch (_: SecurityException) {
                PhoneToolResult("denied", "Android blocked Ada from opening Clock. Open Clock and set the $action there.")
            }
        }
}
