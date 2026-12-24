package com.hkrob.autostart

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Starts the watchdog after boot, and again after the app itself is updated. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val fromBoot = intent.action != Intent.ACTION_MY_PACKAGE_REPLACED
        Config.syncService(context, fromBoot = fromBoot)
        com.hkrob.autostart.update.UpdateWorker.schedule(context)
        ReolinkLogWorker.sync(context)
    }
}
