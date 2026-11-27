package com.hkrob.autostart

import android.app.AppOpsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.PowerManager
import android.os.Process
import android.provider.Settings
import java.text.DateFormat
import java.util.Date

data class LaunchableApp(val packageName: String, val label: String, val icon: Drawable)

/** Package-manager and permission helpers shared by the UI and the watchdog. */
object Apps {

    fun launchable(context: Context): List<LaunchableApp> {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return pm.queryIntentActivities(intent, 0)
            .map { it.activityInfo.packageName }
            .distinct()
            .filter { it != context.packageName }
            .mapNotNull { pkg ->
                runCatching {
                    val info = pm.getApplicationInfo(pkg, 0)
                    LaunchableApp(pkg, pm.getApplicationLabel(info).toString(), pm.getApplicationIcon(info))
                }.getOrNull()
            }
            .sortedBy { it.label.lowercase() }
    }

    fun label(context: Context, pkg: String?): String {
        if (pkg == null) return "None"
        val pm = context.packageManager
        return runCatching { pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString() }
            .getOrDefault("$pkg (not installed)")
    }

    fun icon(context: Context, pkg: String?): Drawable? =
        pkg?.let { runCatching { context.packageManager.getApplicationIcon(it) }.getOrNull() }

    /** The package of the current default home screen, or null if none is set. */
    fun homePackage(context: Context): String? {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val ri = context.packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
            ?: return null
        val pkg = ri.activityInfo?.packageName ?: return null
        // "android" means no default is chosen and the system chooser would show.
        return pkg.takeIf { it != "android" }
    }

    /** Starts [pkg]'s launcher activity. Returns false if it has none. */
    fun launch(context: Context, pkg: String, reason: String): Boolean {
        val intent = context.packageManager.getLaunchIntentForPackage(pkg) ?: run {
            log(context, "Can't launch ${label(context, pkg)}: not installed")
            return false
        }
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        return runCatching { context.startActivity(intent) }
            .onSuccess { log(context, "Launched ${label(context, pkg)} ($reason)") }
            .onFailure { log(context, "Launch failed: ${it.message}") }
            .isSuccess
    }

    fun log(context: Context, message: String) {
        val time = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date())
        Config(context).lastEvent = "$time  $message"
    }

    // --- Permissions -------------------------------------------------------

    fun hasUsageAccess(context: Context): Boolean {
        val ops = context.getSystemService(AppOpsManager::class.java)
        val op = AppOpsManager.OPSTR_GET_USAGE_STATS
        val mode = if (Build.VERSION.SDK_INT >= 29) {
            ops.unsafeCheckOpNoThrow(op, Process.myUid(), context.packageName)
        } else {
            @Suppress("DEPRECATION")
            ops.checkOpNoThrow(op, Process.myUid(), context.packageName)
        }
        return mode == AppOpsManager.MODE_ALLOWED
    }

    fun canDrawOverlays(context: Context): Boolean = Settings.canDrawOverlays(context)

    fun ignoresBatteryOptimisation(context: Context): Boolean =
        context.getSystemService(PowerManager::class.java)
            .isIgnoringBatteryOptimizations(context.packageName)
}
