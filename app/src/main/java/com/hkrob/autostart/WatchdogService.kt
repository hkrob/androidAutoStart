package com.hkrob.autostart

import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.ServiceInfo
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import androidx.core.app.ServiceCompat

/**
 * Foreground service that launches the chosen app after boot and relaunches it
 * when it has been closed or has crashed.
 *
 * Recovery rule: relaunch only while the screen is on and unlocked, and only once
 * the default home screen has been in front for the grace period. Any other app
 * in front (Settings, a file manager, ...) is left alone, so you can still use the
 * device, and a screen turned off on purpose stays off.
 */
class WatchdogService : Service() {

    private val handler = Handler(Looper.getMainLooper())
    private lateinit var config: Config

    private var foregroundPackage: String? = null
    private var foregroundSince = 0L
    private var lastQuery = 0L
    private var lastLaunch = 0L

    private val tick = object : Runnable {
        override fun run() {
            check()
            handler.postDelayed(this, TICK_MS)
        }
    }

    private val prefsListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == Config.KEY_LAST_EVENT) return@OnSharedPreferenceChangeListener
        if (!config.needsService) stopSelf() else updateNotification()
    }

    override fun onCreate() {
        super.onCreate()
        config = Config(this)
        createChannel()
        lastQuery = System.currentTimeMillis() - LOOKBACK_MS
        config.registerListener(prefsListener)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ServiceCompat.startForeground(
            this, NOTIFICATION_ID, buildNotification(),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        )
        if (!config.needsService) {
            stopSelf()
            return START_NOT_STICKY
        }

        val fromBoot = intent?.getBooleanExtra(EXTRA_FROM_BOOT, false) == true
        val target = config.targetPackage
        if (fromBoot && config.launchOnBoot && target != null) {
            val delay = config.bootDelaySeconds * 1000L
            handler.postDelayed({
                lastLaunch = System.currentTimeMillis()
                Apps.launch(this, target, "boot")
            }, delay)
        }

        handler.removeCallbacks(tick)
        handler.postDelayed(tick, TICK_MS)
        return START_STICKY
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        config.unregisterListener(prefsListener)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun check() {
        val target = config.targetPackage ?: return
        if (!config.relaunchIfClosed) return
        updateForeground()

        val power = getSystemService(PowerManager::class.java)
        val keyguard = getSystemService(KeyguardManager::class.java)
        if (!power.isInteractive || keyguard.isKeyguardLocked) return
        if (!Apps.hasUsageAccess(this)) return

        val home = Apps.homePackage(this) ?: return
        val now = System.currentTimeMillis()
        val grace = config.graceSeconds * 1000L
        val onHome = foregroundPackage == home
        if (onHome && now - foregroundSince >= grace && now - lastLaunch >= maxOf(grace, MIN_RETRY_MS)) {
            lastLaunch = now
            Apps.launch(this, target, "home screen showing")
        }
    }

    /** Follows ACTIVITY_RESUMED usage events to track which app is in front. */
    @Suppress("DEPRECATION")
    private fun updateForeground() {
        val usm = getSystemService(UsageStatsManager::class.java)
        val now = System.currentTimeMillis()
        val events = runCatching { usm.queryEvents(lastQuery, now) }.getOrNull() ?: return
        val event = UsageEvents.Event()
        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            // ACTIVITY_RESUMED (API 29+) has the same value as the older MOVE_TO_FOREGROUND.
            if (event.eventType == UsageEvents.Event.MOVE_TO_FOREGROUND &&
                event.packageName != foregroundPackage
            ) {
                foregroundPackage = event.packageName
                foregroundSince = event.timeStamp
            }
        }
        lastQuery = now
    }

    private fun createChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID, "Watchdog", NotificationManager.IMPORTANCE_MIN
        ).apply { description = "Shown while AutoStart is keeping an app running" }
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    private fun buildNotification(): Notification {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val name = Apps.label(this, config.targetPackage)
        val text = if (config.relaunchIfClosed) "Keeping $name running" else "Will launch $name at boot"
        return Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher)
            .setContentTitle("AutoStart")
            .setContentText(text)
            .setContentIntent(open)
            .setOngoing(true)
            .build()
    }

    private fun updateNotification() {
        getSystemService(NotificationManager::class.java)
            .notify(NOTIFICATION_ID, buildNotification())
    }

    companion object {
        const val EXTRA_FROM_BOOT = "from_boot"
        private const val CHANNEL_ID = "watchdog"
        private const val NOTIFICATION_ID = 1
        private const val TICK_MS = 3_000L
        private const val LOOKBACK_MS = 30 * 60_000L
        private const val MIN_RETRY_MS = 30_000L
    }
}
