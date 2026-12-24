package com.hkrob.autostart

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Clears old Reolink diagnostic logs. Reolink writes about 100 MB a day when left open and never deletes any of it,
 * which eventually fills a wall tablet.
 *
 * Logs sit in one folder per day, named by that day's start in epoch seconds. Only folders named that way are touched.
 */
object ReolinkLogs {
    const val PACKAGE = "com.mcu.reolink"
    const val KEEP_DAYS = 7

    private val DAY_FOLDER = Regex("[0-9]{10}")

    /** Android 11 and later don't let one app into another's Android/data folder. */
    val supported: Boolean get() = Build.VERSION.SDK_INT <= 29

    fun hasPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) ==
            PackageManager.PERMISSION_GRANTED

    @Suppress("DEPRECATION")
    fun folder(): File =
        File(Environment.getExternalStorageDirectory(), "Android/data/$PACKAGE/files/log")

    /** Day folders in [root] that started more than [KEEP_DAYS] days before [nowMillis]. */
    fun expired(root: File, nowMillis: Long): List<File> {
        val cutoff = nowMillis / 1000 - TimeUnit.DAYS.toSeconds(KEEP_DAYS.toLong())
        return root.listFiles().orEmpty().filter {
            it.isDirectory && DAY_FOLDER.matches(it.name) && it.name.toLong() < cutoff
        }
    }

    /** Deletes expired day folders and returns how many went. */
    fun clear(root: File, nowMillis: Long): Int = expired(root, nowMillis).count { it.deleteRecursively() }
}

/** Runs [ReolinkLogs.clear] once a day while the setting is on. */
class ReolinkLogWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val ctx = applicationContext
        if (Config(ctx).clearReolinkLogs && ReolinkLogs.supported && ReolinkLogs.hasPermission(ctx)) {
            val cleared = ReolinkLogs.clear(ReolinkLogs.folder(), System.currentTimeMillis())
            if (cleared > 0) Apps.log(ctx, "Cleared $cleared day(s) of Reolink logs")
        }
        Result.success()
    }

    companion object {
        private const val WORK = "reolink_logs"

        /** Starts or stops the daily job to match the setting. The first run is straight away. */
        fun sync(context: Context) {
            val work = WorkManager.getInstance(context)
            if (Config(context).clearReolinkLogs && ReolinkLogs.supported) {
                work.enqueueUniquePeriodicWork(
                    WORK,
                    ExistingPeriodicWorkPolicy.KEEP,
                    PeriodicWorkRequestBuilder<ReolinkLogWorker>(1, TimeUnit.DAYS).build()
                )
            } else {
                work.cancelUniqueWork(WORK)
            }
        }
    }
}
