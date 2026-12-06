package dev.ada.mobile

import android.app.NotificationManager
import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.google.firebase.FirebaseApp
import com.google.firebase.messaging.FirebaseMessaging
import java.io.IOException
import java.security.MessageDigest
import java.util.UUID
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine
import org.json.JSONException
import org.json.JSONObject

internal class NotificationEnrollment(context: Context) {
    private val app = context.applicationContext
    private val preferences = app.getSharedPreferences("notification_enrollment", Context.MODE_PRIVATE)
    private val work get() = WorkManager.getInstance(app)
    val updates get() = work.getWorkInfosForUniqueWorkFlow(WORK_NAME)
    val status get() = preferences.getString("status", null)

    fun enable(): Boolean {
        val connection = connection() ?: return false
        if (!available(app) || !allowed()) return false
        val saved = synchronized(lock) {
            preferences.edit()
                .putString("installation", preferences.getString("installation", null) ?: UUID.randomUUID().toString())
                .putString("connection", connection.identity())
                .putString("operation", "enable")
                .putString("revision", UUID.randomUUID().toString())
                .putString("status", "pending")
                .commit()
        }
        if (!saved) return false
        FirebaseMessaging.getInstance().isAutoInitEnabled = true
        enqueue()
        return true
    }

    fun disable() {
        change("disable")
        AdaAlerts(app).cancelCalls()
        if (available(app)) FirebaseMessaging.getInstance().isAutoInitEnabled = false
    }

    fun acceptsPush(): Boolean =
        allowed() &&
            preferences.getString("operation", null) in listOf("enable", "refresh") &&
            connection()?.identity() == preferences.getString("connection", null)

    fun coachingInstallation(): String? =
        if (acceptsPush() && status == "registered") preferences.getString("installation", null) else null

    fun reconcile() {
        if (!allowed() && preferences.getString("operation", null) in listOf("enable", "refresh")) {
            disable()
        } else if (status in listOf("pending", "disabling")) {
            enqueue(ExistingWorkPolicy.KEEP)
        } else {
            refresh()
        }
    }

    fun refresh() {
        if (!allowed() || connection()?.identity() != preferences.getString("connection", null)) return
        change("refresh")
    }

    private fun change(operation: String) {
        val saved = synchronized(lock) {
            if (!preferences.contains("installation")) return
            if (operation == "refresh" &&
                (preferences.getString("operation", null) != "refresh" || status !in listOf("registered", "pending"))
            ) return
            preferences.edit().putString("operation", operation)
                .putString("revision", UUID.randomUUID().toString())
                .putString("status", if (operation == "disable") "disabling" else "pending")
                .commit()
        }
        if (saved) enqueue()
    }

    private fun enqueue(policy: ExistingWorkPolicy = ExistingWorkPolicy.APPEND_OR_REPLACE) {
        work.enqueueUniqueWork(
            WORK_NAME,
            policy,
            OneTimeWorkRequestBuilder<NotificationEnrollmentWorker>()
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build(),
        )
    }

    suspend fun sync(): Boolean {
        val snapshot = synchronized(lock) { preferences.all }
        val operation = snapshot["operation"] as? String ?: return true
        val installation = snapshot["installation"] as? String ?: return true
        val connection = connection()
        if (connection == null || connection.identity() != snapshot["connection"]) {
            finish(snapshot, "connection_changed")
            return true
        }
        if (operation != "disable" && (!allowed() || !available(app))) {
            finish(snapshot, "permission_needed")
            return true
        }
        try {
            val params = JSONObject().put("operation", operation).put("installation", installation)
            if (operation != "disable") {
                params.put("token", currentToken())
            }
            val result = HermesGatewayAssistant(connection.endpoint, connection.token).use {
                it.updateNotificationRegistration(params)
            }
            finish(snapshot, result)
            return true
        } catch (_: HermesRpcRejected) {
            finish(snapshot, "server_unavailable")
            return true
        } catch (_: JSONException) {
            finish(snapshot, "server_unavailable")
            return true
        } catch (_: IOException) {
            return false
        }
    }

    private fun finish(snapshot: Map<String, *>, status: String) {
        synchronized(lock) {
            if (snapshot["revision"] == preferences.getString("revision", null)) {
                val edit = preferences.edit().putString("status", status)
                if (status == "registered") edit.putString("operation", "refresh")
                if (status == "disabled") edit.remove("operation")
                edit.commit()
            }
        }
    }

    private fun allowed() = app.getSystemService(NotificationManager::class.java).areNotificationsEnabled()

    private fun connection() = runCatching { AndroidHermesCredentialStore(app).load() }.getOrNull()
        ?.takeUnless { it.endpoint.startsWith("https://") && it.endpoint.endsWith("/v1/chat/completions") }

    private fun HermesCredentials.identity(): String = MessageDigest.getInstance("SHA-256")
        .digest("$endpoint\u0000$token".toByteArray()).joinToString("") { "%02x".format(it) }

    private suspend fun currentToken(): String = suspendCancellableCoroutine { continuation ->
        FirebaseMessaging.getInstance().token.addOnCompleteListener { task ->
            if (task.isSuccessful && !task.result.isNullOrBlank()) continuation.resume(task.result)
            else continuation.resumeWithException(IOException("Firebase registration is unavailable"))
        }
    }

    companion object {
        private const val WORK_NAME = "ada-notification-enrollment"
        private val lock = Any()
        fun available(context: Context) = FirebaseApp.getApps(context).isNotEmpty()
    }
}

class NotificationEnrollmentWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result =
        if (NotificationEnrollment(applicationContext).sync()) Result.success() else Result.retry()
}
