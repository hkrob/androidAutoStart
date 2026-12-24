package com.hkrob.autostart

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences

/** User settings, stored in plain SharedPreferences. */
class Config(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("config", Context.MODE_PRIVATE)

    /** Package name of the app to keep running, or null when none is chosen. */
    var targetPackage: String?
        get() = prefs.getString(KEY_TARGET, null)
        set(value) = prefs.edit().putString(KEY_TARGET, value).apply()

    var launchOnBoot: Boolean
        get() = prefs.getBoolean(KEY_BOOT, true)
        set(value) = prefs.edit().putBoolean(KEY_BOOT, value).apply()

    var relaunchIfClosed: Boolean
        get() = prefs.getBoolean(KEY_RELAUNCH, true)
        set(value) = prefs.edit().putBoolean(KEY_RELAUNCH, value).apply()

    /** Seconds the home screen must be showing before the app is relaunched. */
    var graceSeconds: Int
        get() = prefs.getInt(KEY_GRACE, 15)
        set(value) = prefs.edit().putInt(KEY_GRACE, value.coerceIn(5, 300)).apply()

    /** Seconds to wait after boot before launching. */
    var bootDelaySeconds: Int
        get() = prefs.getInt(KEY_BOOT_DELAY, 10)
        set(value) = prefs.edit().putInt(KEY_BOOT_DELAY, value.coerceIn(0, 300)).apply()

    /** Deletes Reolink's old diagnostic logs once a day. Off until asked for, because it deletes files. */
    var clearReolinkLogs: Boolean
        get() = prefs.getBoolean(KEY_REOLINK_LOGS, false)
        set(value) = prefs.edit().putBoolean(KEY_REOLINK_LOGS, value).apply()

    var lastEvent: String
        get() = prefs.getString(KEY_LAST_EVENT, "") ?: ""
        set(value) = prefs.edit().putString(KEY_LAST_EVENT, value).apply()

    /** True when the watchdog has any work to do. */
    val needsService: Boolean
        get() = targetPackage != null && (launchOnBoot || relaunchIfClosed)

    fun registerListener(l: SharedPreferences.OnSharedPreferenceChangeListener) =
        prefs.registerOnSharedPreferenceChangeListener(l)

    fun unregisterListener(l: SharedPreferences.OnSharedPreferenceChangeListener) =
        prefs.unregisterOnSharedPreferenceChangeListener(l)

    companion object {
        private const val KEY_TARGET = "target"
        private const val KEY_BOOT = "launch_on_boot"
        private const val KEY_RELAUNCH = "relaunch"
        private const val KEY_GRACE = "grace_s"
        private const val KEY_BOOT_DELAY = "boot_delay_s"
        private const val KEY_REOLINK_LOGS = "clear_reolink_logs"
        const val KEY_LAST_EVENT = "last_event"

        /** Starts or stops the watchdog to match the current settings. */
        fun syncService(context: Context, fromBoot: Boolean = false) {
            val cfg = Config(context)
            val intent = Intent(context, WatchdogService::class.java)
            if (cfg.needsService) {
                intent.putExtra(WatchdogService.EXTRA_FROM_BOOT, fromBoot)
                context.startForegroundService(intent)
            } else {
                context.stopService(intent)
            }
        }
    }
}
