package dev.ada.mobile

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.content.pm.Signature
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.IntentCompat
import androidx.core.content.pm.PackageInfoCompat
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File

class AdaUpdateInstallWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val updates = AdaUpdates(applicationContext)
        val release = AdaRelease.from(
            inputData.getString(AdaUpdates.TAG).orEmpty(), inputData.getLong(AdaUpdates.SIZE, 0),
        ) ?: return@withContext Result.failure()
        if (release.version <= updates.installedVersion || updates.hasInstallSession()) return@withContext Result.success()

        val apk = File(applicationContext.cacheDir, "ada-update.apk")
        var id: Int? = null
        var submitted = false
        try {
            if (!updates.canInstall) throw UpdateFailure("Allow Ada to install updates in Android Settings, then retry.")
            // Unfinished sessions can survive a stopped worker or a reboot.
            updates.installer.mySessions.filter { it.appPackageName == applicationContext.packageName }
                .forEach { updates.installer.abandonSession(it.sessionId) }
            updates.preferences.edit().remove(AdaUpdates.ERROR).apply()
            AdaReleaseChannel.download(release, apk)
            ensureActive()
            verifyUpdate(updates, release, apk)

            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                setAppPackageName(applicationContext.packageName)
                setSize(release.size)
                if (Build.VERSION.SDK_INT >= 31) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
            }
            val sessionId = updates.installer.createSession(params)
            id = sessionId
            updates.installer.openSession(sessionId).use { session ->
                session.openWrite("Ada.apk", 0, release.size).use { output ->
                    apk.inputStream().use { it.copyTo(output) }
                    session.fsync(output)
                }
                ensureActive()
                if (release.version <= updates.installedVersion) return@withContext Result.success()
                if (!updates.recordSession(sessionId, release.version)) {
                    throw UpdateFailure("Ada could not save the update session. Try again.")
                }
                val callback = PendingIntent.getBroadcast(
                    applicationContext, sessionId,
                    Intent(applicationContext, AdaUpdateReceiver::class.java).setAction(INSTALL_RESULT),
                    PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                )
                updates.installSubmitted()
                session.commit(callback.intentSender)
                submitted = true
            }
            Result.success()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: UpdateFailure) {
            updates.installError(error.message.orEmpty(), clearSession = true)
            Result.failure()
        } catch (_: Exception) {
            updates.installError("Ada couldn’t download or install the update. Check your connection and try again.", clearSession = true)
            Result.failure()
        } finally {
            if (!submitted) id?.let { runCatching { updates.installer.abandonSession(it) } }
            apk.delete()
        }
    }

    @Suppress("DEPRECATION")
    private fun verifyUpdate(updates: AdaUpdates, release: AdaRelease, apk: File) {
        val flags = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES
            else PackageManager.GET_SIGNATURES
        val installed = updates.packageManager.getPackageInfo(applicationContext.packageName, flags)
        val candidate = updates.packageManager.getPackageArchiveInfo(apk.path, flags)
            ?: throw UpdateFailure("Ada couldn’t verify the downloaded APK. Try checking for updates again.")
        val candidateVersion = PackageInfoCompat.getLongVersionCode(candidate)
        if (candidate.packageName != installed.packageName || candidateVersion != release.version.toLong() ||
            candidateVersion <= PackageInfoCompat.getLongVersionCode(installed)
        ) {
            throw UpdateFailure("The downloaded APK doesn’t match the available Ada update.")
        }
        val knownSigners = installed.currentSigners()
        if (knownSigners.isEmpty() || candidate.currentSigners() != knownSigners) {
            throw UpdateFailure("The downloaded APK uses a different signing key than this installation of Ada.")
        }
    }

    @Suppress("DEPRECATION")
    private fun PackageInfo.currentSigners(): Set<Signature> {
        return if (Build.VERSION.SDK_INT >= 28) signingInfo?.apkContentsSigners.orEmpty().toSet()
            else signatures.orEmpty().toSet()
    }

    private class UpdateFailure(message: String) : Exception(message)
}

private const val INSTALL_RESULT = "dev.ada.mobile.UPDATE_RESULT"

class AdaUpdateReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val updates = AdaUpdates(context)
        if (intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            updates.finishIfInstalled()
            return
        }
        val id = intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1)
        if (intent.action != INSTALL_RESULT || id < 0 || id != updates.sessionId) return
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_SUCCESS -> updates.finishIfInstalled()
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirmation = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java)
                if (confirmation != null) {
                    updates.requestConfirmation(id, confirmation)
                } else {
                    runCatching { updates.installer.abandonSession(id) }
                    updates.installError("Android couldn’t open the update confirmation. Try again.", clearSession = true)
                }
            }
            PackageInstaller.STATUS_FAILURE_ABORTED ->
                updates.installError("The update was canceled. You can try again in Settings.", clearSession = true)
            else ->
                updates.installError("Android couldn’t install the update. You can try again in Settings.", clearSession = true)
        }
    }
}

class AdaUpdateActivity : ComponentActivity() {
    // This activity has no FragmentActivity or fragment lifecycle.
    @SuppressLint("InvalidFragmentVersionForActivityResult")
    private val installPermission = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        startUpdate()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val updates = AdaUpdates(this)
        when (intent.action) {
            AdaUpdates.START_INSTALL -> {
                if (updates.canInstall) {
                    if (savedInstanceState == null) startUpdate()
                } else if (savedInstanceState == null) {
                    try {
                        installPermission.launch(updates.installPermissionIntent())
                    } catch (_: android.content.ActivityNotFoundException) {
                        startUpdate()
                    }
                }
            }
            AdaUpdates.CONFIRM_INSTALL -> {
                val id = intent.getIntExtra(AdaUpdates.SESSION, -1)
                val prompt = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, PendingIntent::class.java)
                if (id >= 0 && id == updates.sessionId) {
                    try {
                        prompt?.send() ?: throw PendingIntent.CanceledException()
                    } catch (_: PendingIntent.CanceledException) {
                        runCatching { updates.installer.abandonSession(id) }
                        updates.installError("Android couldn’t open the update confirmation. Try again.", clearSession = true)
                    }
                }
                finish()
            }
            else -> finish()
        }
    }

    private fun startUpdate() {
        val updates = AdaUpdates(this)
        val release = AdaRelease.from(
            intent.getStringExtra(AdaUpdates.TAG).orEmpty(), intent.getLongExtra(AdaUpdates.SIZE, 0),
        )
        if (release != null && release == updates.release) {
            if (updates.canInstall) {
                updates.enqueueInstall(release)
            } else {
                updates.installError("Allow Ada to install updates in Android Settings, then retry.")
            }
        } else if (updates.release != null) {
            // A newer check superseded this notification. Ask for a fresh tap.
            startActivity(Intent(this, MainActivity::class.java).setAction(AdaUpdates.OPEN_UPDATES)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
        }
        finish()
    }
}
