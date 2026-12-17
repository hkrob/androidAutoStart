package com.hkrob.autostart.update

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

/**
 * Checks for a new release twice a day and, when automatic updates are on (the default) and Android allows this app
 * to install, downloads and installs it. A wall tablet has nobody looking at it, which is the whole reason for this.
 * The watchdog restarts itself after the update (BootReceiver handles MY_PACKAGE_REPLACED).
 */
class UpdateWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        try {
            val ctx = applicationContext
            val latest = Releases.latest() ?: return@withContext Result.success()
            if (!Releases.isNewer(latest.version, Releases.installedVersion(ctx))) return@withContext Result.success()
            if (UpdatePrefs(ctx).autoInstall && ApkInstaller.canInstall(ctx)) {
                ApkInstaller.install(ctx, Releases.download(ctx, latest), latest.version)
            } else {
                UpdateNotifier.available(ctx, latest.version)
            }
            Result.success()
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            if (runAttemptCount < 2) Result.retry() else Result.success()
        }
    }

    companion object {
        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<UpdateWorker>(12, TimeUnit.HOURS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork("update", ExistingPeriodicWorkPolicy.KEEP, request)
        }
    }
}

/** The one update setting. */
class UpdatePrefs(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("update", Context.MODE_PRIVATE)
    var autoInstall: Boolean
        get() = prefs.getBoolean("auto_install", true)
        set(value) = prefs.edit().putBoolean("auto_install", value).apply()
}
