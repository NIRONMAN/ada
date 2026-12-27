package dev.ada.mobile

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.provider.AlarmClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal class AndroidTimer(private val context: Context) {
    suspend fun execute(durationSeconds: Int): PhoneToolResult = withContext(Dispatchers.Main) {
        val intent = Intent(AlarmClock.ACTION_SET_TIMER)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            .putExtra(AlarmClock.EXTRA_LENGTH, durationSeconds)
            .putExtra(AlarmClock.EXTRA_SKIP_UI, false)
        try {
            context.startActivity(intent)
            PhoneToolResult("handed_off", "Sent a $durationSeconds-second timer request to Android Clock. Check Clock to confirm it started.")
        } catch (_: ActivityNotFoundException) {
            PhoneToolResult("unavailable", "Enable or install a Clock app that supports Android timers, then try again.")
        } catch (_: SecurityException) {
            PhoneToolResult("denied", "Android blocked Ada from opening Clock. Open Clock and set the timer there.")
        }
    }
}
