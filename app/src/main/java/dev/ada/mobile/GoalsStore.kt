package dev.ada.mobile

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.os.Process
import android.os.UserManager
import java.time.LocalDate
import java.time.ZoneId

internal data class GoalApp(val id: String, val name: String)
internal data class GoalDay(val date: LocalDate, val usageMinutes: Int?, val applications: Int)

internal class GoalsStore(context: Context) {
    private val app = context.applicationContext
    val preferences = app.getSharedPreferences("goals", Context.MODE_PRIVATE)
    val selectedApps: Set<String> get() = preferences.getStringSet("apps", emptySet()).orEmpty()
    val limit: Int get() = preferences.getInt("limit", 60)
    val target: Int get() = preferences.getInt("target", 1)
    val configured: Boolean get() = preferences.contains("target")
    val clip: String? get() = preferences.getString("clip", null)

    fun saveSettings(apps: Set<String>, limit: Int, target: Int) {
        preferences.edit().putStringSet("apps", apps.toSet()).putInt("limit", limit)
            .putInt("target", target).apply()
    }

    fun logApplication(date: LocalDate = LocalDate.now()) = synchronized(checkInsLock) {
        val key = "application-$date"
        val edit = preferences.edit()
        preferences.all.keys.filter { it.startsWith("application-") && it < "application-${date.minusDays(30)}" }
            .forEach(edit::remove)
        edit.putInt(key, (preferences.getInt(key, 0) + 1).coerceAtMost(1000)).apply()
    }

    fun undoApplication(date: LocalDate = LocalDate.now()) = synchronized(checkInsLock) {
        val key = "application-$date"
        val count = preferences.getInt(key, 0)
        if (count > 0) preferences.edit().putInt(key, count - 1).apply()
    }

    fun clearLocal() = synchronized(checkInsLock) {
        val edit = preferences.edit()
        preferences.all.keys.filter { it.startsWith("application-") }.forEach(edit::remove)
        edit.remove("apps").remove("limit").remove("target").remove("clip").apply()
    }

    fun availableApps(): List<GoalApp> {
        val manager = app.packageManager
        return manager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
            .map { GoalApp(it.activityInfo.packageName, it.loadLabel(manager).toString()) }
            .filter { it.id != app.packageName }
            .distinctBy { it.id }
            .sortedBy { it.name.lowercase() }
    }

    @Suppress("DEPRECATION")
    fun hasUsageAccess(): Boolean =
        app.getSystemService(AppOpsManager::class.java).checkOpNoThrow(
            AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), app.packageName,
        ) == AppOpsManager.MODE_ALLOWED

    fun days(now: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()): List<GoalDay> {
        val today = java.time.Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val apps = selectedApps
        val first = today.minusDays(6)
        val history = if (apps.isEmpty() || !hasUsageAccess() ||
            !app.getSystemService(UserManager::class.java).isUserUnlocked
        ) null else readUsage(first.minusDays(1).atStartOfDay(zone).toInstant().toEpochMilli(), now, apps)
        return (0L..6L).map { offset ->
            val date = first.plusDays(offset)
            val start = date.atStartOfDay(zone).toInstant().toEpochMilli()
            val end = minOf(now, date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli())
            val minutes = history?.takeIf { it.earliestEvent < end }?.let {
                (selectedForegroundMillis(it.selectedEvents.asSequence(), start, end) / 60_000).toInt()
            }
            GoalDay(date, minutes,
                preferences.getInt("application-$date", 0))
        }
    }

    private data class UsageHistory(val earliestEvent: Long, val selectedEvents: List<GoalUsageEvent>)

    private fun readUsage(start: Long, end: Long, apps: Set<String>): UsageHistory? = try {
        app.getSystemService(UsageStatsManager::class.java).queryEvents(start, end)?.let { source ->
            var earliest = Long.MAX_VALUE
            val selectedEvents = buildList {
                val event = UsageEvents.Event()
                while (source.hasNextEvent() && source.getNextEvent(event)) {
                    earliest = minOf(earliest, event.timeStamp)
                    when (event.eventType) {
                        UsageEvents.Event.SCREEN_NON_INTERACTIVE, UsageEvents.Event.DEVICE_SHUTDOWN,
                        UsageEvents.Event.DEVICE_STARTUP -> add(GoalUsageEvent(event.timeStamp, UsageTransition.RESET))
                        UsageEvents.Event.ACTIVITY_RESUMED, UsageEvents.Event.ACTIVITY_PAUSED,
                        UsageEvents.Event.ACTIVITY_STOPPED -> if (event.packageName in apps) {
                            val transition = if (event.eventType == UsageEvents.Event.ACTIVITY_RESUMED)
                                UsageTransition.RESUME else UsageTransition.PAUSE
                            add(GoalUsageEvent(event.timeStamp, transition, "${event.packageName}/${event.className}"))
                        }
                    }
                }
            }
            UsageHistory(earliest, selectedEvents)
        }
    } catch (_: SecurityException) {
        null
    }

    companion object {
        private val checkInsLock = Any()
    }
}
