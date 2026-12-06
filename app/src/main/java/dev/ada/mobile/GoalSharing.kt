package dev.ada.mobile

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.io.IOException
import java.security.MessageDigest
import java.time.ZonedDateTime
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONException
import org.json.JSONObject

internal class GoalSharing(context: Context) {
    private val app = context.applicationContext
    private val store = GoalsStore(app)
    private val preferences = store.preferences
    private val enrollment = NotificationEnrollment(app)

    val mode: String? get() = preferences.getString("sharing_mode", null)
    val status: String? get() = preferences.getString("sharing_status", null)

    fun enable(): Boolean {
        if (!store.configured) return false
        val credentials = credentials() ?: return false
        val installation = enrollment.coachingInstallation() ?: return false
        synchronized(lock) {
            if (mode != null && (mode == "delete" || credentials.identity() != owner() || installation != installation())) {
                return false
            }
            if (!change("share", credentials.identity(), installation)) return false
        }
        WorkManager.getInstance(app).enqueueUniquePeriodicWork(
            "ada-goals-periodic", ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<GoalSyncWorker>(15, TimeUnit.MINUTES).setConstraints(network).build(),
        )
        enqueue()
        return true
    }

    fun stop(delete: Boolean) {
        synchronized(lock) {
            val owner = owner() ?: return
            val installation = installation() ?: return
            if (!change(if (delete) "delete" else "pause", owner, installation)) return
        }
        WorkManager.getInstance(app).cancelUniqueWork("ada-goals-periodic")
        GoalNotifications(app).cancel()
        enqueue()
    }

    fun snooze() {
        synchronized(lock) {
            preferences.edit().putLong("snooze", System.currentTimeMillis() + 60 * 60_000).apply()
        }
        GoalNotifications(app).cancel()
    }

    fun enqueue(keepExisting: Boolean = false) {
        if (mode == null) return
        WorkManager.getInstance(app).enqueueUniqueWork(
            "ada-goals-sync", if (keepExisting) ExistingWorkPolicy.KEEP else ExistingWorkPolicy.APPEND_OR_REPLACE,
            OneTimeWorkRequestBuilder<GoalSyncWorker>().setConstraints(network).build(),
        )
    }

    fun accepts(session: String, now: ZonedDateTime): Boolean = synchronized(lock) {
        mode == "share" && preferences.getString("sharing_session", null) == session &&
            credentials()?.identity() == owner() && enrollment.acceptsPush() &&
            coachingAllowed(now, preferences.getLong("snooze", 0))
    }

    suspend fun sync(): Boolean = syncMutex.withLock {
        val snapshot = synchronized(lock) { preferences.all }
        val mode = snapshot["sharing_mode"] as? String ?: return true
        val credentials = credentials()
        fun finish(status: String, clear: Boolean = false) {
            synchronized(lock) {
                if (snapshot["sharing_generation"] != preferences.all["sharing_generation"]) return
                val edit = preferences.edit().putString("sharing_status", status)
                if (clear) edit.remove("sharing_mode").remove("sharing_owner").remove("sharing_installation")
                edit.apply()
            }
        }
        if (credentials == null || credentials.identity() != snapshot["sharing_owner"]) {
            finish("original_connection_needed")
            return true
        }
        if (mode == "share" && enrollment.coachingInstallation() != snapshot["sharing_installation"]) {
            finish("notifications_needed")
            return true
        }
        val params = JSONObject()
            .put("operation", mode)
            .put("generation", snapshot["sharing_generation"])
            .put("installation", snapshot["sharing_installation"])
            .put("session", snapshot["sharing_session"])
        if (mode == "share") {
            val now = ZonedDateTime.now()
            val day = store.days(now.toInstant().toEpochMilli(), now.zone).last()
            val snooze = snapshot["snooze"] as? Long ?: 0
            params.put("date", day.date.toString())
                .put("zone", now.zone.id)
                .put("usage_minutes", day.usageMinutes ?: JSONObject.NULL)
                .put("applications", day.applications)
                .put("limit", store.limit)
                .put("target", store.target)
                .put("threshold", day.usageMinutes?.let { it >= store.limit } == true && coachingAllowed(now, snooze))
        }
        if (snapshot["sharing_generation"] != preferences.all["sharing_generation"]) return true
        try {
            val result = HermesGatewayAssistant(credentials.endpoint, credentials.token).use { it.updateGoals(params) }
            finish(result, clear = mode == "delete" && result == "deleted")
            result != "retry"
        } catch (_: HermesRpcRejected) {
            finish("server_unavailable")
            true
        } catch (_: JSONException) {
            finish("server_unavailable")
            true
        } catch (_: IOException) {
            finish("retry")
            false
        }
    }

    private fun owner() = preferences.getString("sharing_owner", null)
    private fun installation() = preferences.getString("sharing_installation", null)

    private fun change(mode: String, owner: String, installation: String): Boolean {
        val generation = maxOf(System.currentTimeMillis(), preferences.getLong("sharing_generation", 0) + 1)
        return preferences.edit().putString("sharing_mode", mode).putString("sharing_owner", owner)
            .putString("sharing_installation", installation).putLong("sharing_generation", generation)
            .putString("sharing_session", UUID.randomUUID().toString()).putString("sharing_status", "pending").commit()
    }

    private fun credentials() = runCatching { AndroidHermesCredentialStore(app).load() }.getOrNull()
        ?.takeUnless { it.endpoint.startsWith("https://") && it.endpoint.endsWith("/v1/chat/completions") }

    private fun HermesCredentials.identity(): String = MessageDigest.getInstance("SHA-256")
        .digest("$endpoint\u0000$token".toByteArray()).joinToString("") { "%02x".format(it) }

    companion object {
        private val lock = Any()
        private val syncMutex = Mutex()
        private val network = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
    }
}

class GoalSyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result =
        if (GoalSharing(applicationContext).sync()) Result.success() else Result.retry()
}
