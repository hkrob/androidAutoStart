package com.hkrob.autostart

import android.Manifest
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {

    /** Bumped on resume so permission states are re-read after visiting Settings. */
    private var resumeCount by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        com.hkrob.autostart.update.UpdateWorker.schedule(this)
        ReolinkLogWorker.sync(this)
        setContent {
            val dark = isSystemInDarkTheme()
            MaterialTheme(colorScheme = if (dark) darkColorScheme() else lightColorScheme()) {
                Surface(Modifier.fillMaxSize()) { SettingsScreen(resumeCount) }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        resumeCount++
        Config.syncService(this)
    }
}

@Composable
private fun SettingsScreen(resumeCount: Int) {
    val context = LocalContext.current
    val config = remember { Config(context) }

    // Mirror the prefs into Compose state so every change redraws.
    var version by remember { mutableIntStateOf(0) }
    DisposableEffect(Unit) {
        val l = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> version++ }
        config.registerListener(l)
        onDispose { config.unregisterListener(l) }
    }
    // Reading both values subscribes this screen to pref changes and to resumes.
    @Suppress("UNUSED_VARIABLE") val redraw = version + resumeCount

    var picking by remember { mutableStateOf(false) }

    fun changed() = Config.syncService(context)

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(Modifier.widthIn(max = 640.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text("AutoStart", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
            Text(
                "Opens an app when the device starts and brings it back if it closes.",
                style = MaterialTheme.typography.bodyMedium
            )

            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("App", style = MaterialTheme.typography.titleMedium)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AppIcon(Apps.icon(context, config.targetPackage), 40)
                        Spacer(Modifier.size(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(Apps.label(context, config.targetPackage), style = MaterialTheme.typography.bodyLarge)
                            config.targetPackage?.let {
                                Text(it, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                        Button(onClick = { picking = true }) { Text("Choose") }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            enabled = config.targetPackage != null,
                            onClick = { config.targetPackage?.let { Apps.launch(context, it, "manual") } }
                        ) { Text("Launch now") }
                        OutlinedButton(
                            enabled = config.targetPackage != null,
                            onClick = { config.targetPackage = null; changed() }
                        ) { Text("Clear") }
                    }
                }
            }

            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ToggleRow("Launch at startup", "Opens the app after the device boots", config.launchOnBoot) {
                        config.launchOnBoot = it; changed()
                    }
                    HorizontalDivider()
                    ToggleRow(
                        "Relaunch if closed",
                        "Brings the app back when the home screen has been showing for a while. Other apps you open are left alone.",
                        config.relaunchIfClosed
                    ) { config.relaunchIfClosed = it; changed() }
                    HorizontalDivider()
                    StepperRow("Relaunch after", "${config.graceSeconds} s on the home screen", 5) { d ->
                        config.graceSeconds += d
                    }
                    StepperRow("Startup delay", "${config.bootDelaySeconds} s after boot", 5) { d ->
                        config.bootDelaySeconds += d
                    }
                }
            }

            if (ReolinkLogs.supported && config.targetPackage == ReolinkLogs.PACKAGE) {
                // Passed as a value: Compose skips the card if only the contents of config changed.
                ReolinkLogsCard(config.clearReolinkLogs && ReolinkLogs.hasPermission(context)) {
                    config.clearReolinkLogs = it
                    ReolinkLogWorker.sync(context)
                }
            }

            PermissionsCard(resumeCount)

            com.hkrob.autostart.update.UpdatesCard(resumeCount)

            val last = config.lastEvent
            if (last.isNotEmpty()) {
                Text("Last action: $last", style = MaterialTheme.typography.bodySmall)
            }
            Text(
                if (config.needsService) "Watchdog running" else "Watchdog off (choose an app and turn on a switch)",
                style = MaterialTheme.typography.bodySmall
            )
        }
    }

    if (picking) {
        AppPicker(
            onDismiss = { picking = false },
            onPick = { pkg ->
                config.targetPackage = pkg
                picking = false
                changed()
            }
        )
    }
}

@Composable
private fun ReolinkLogsCard(on: Boolean, onChange: (Boolean) -> Unit) {
    val context = LocalContext.current
    val storageLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) onChange(true)
    }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            ToggleRow(
                "Clear old Reolink logs",
                "Once a day, deletes Reolink's diagnostic logs older than ${ReolinkLogs.KEEP_DAYS} days so they don't fill the storage. Recordings and settings are left alone. Needs storage permission.",
                on
            ) { turnOn ->
                if (turnOn && !ReolinkLogs.hasPermission(context)) {
                    storageLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                } else {
                    onChange(turnOn)
                }
            }
        }
    }
}

@Composable
private fun ToggleRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable { onChange(!checked) }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, style = MaterialTheme.typography.bodySmall)
        }
        Spacer(Modifier.size(12.dp))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun StepperRow(title: String, value: String, step: Int, onStep: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(value, style = MaterialTheme.typography.bodySmall)
        }
        OutlinedButton(onClick = { onStep(-step) }) { Text("−") }
        Spacer(Modifier.size(8.dp))
        OutlinedButton(onClick = { onStep(step) }) { Text("+") }
    }
}

@Composable
private fun PermissionsCard(resumeCount: Int) {
    val context = LocalContext.current
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Permissions", style = MaterialTheme.typography.titleMedium)
            PermissionRow(
                "Usage access",
                "Needed to see when the home screen is showing",
                Apps.hasUsageAccess(context)
            ) {
                context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
            }
            PermissionRow(
                "Display over other apps",
                "Needed to open the app from the background",
                Apps.canDrawOverlays(context)
            ) {
                context.startActivity(
                    Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))
                )
            }
            PermissionRow(
                "Unrestricted battery",
                "Stops Android from pausing the watchdog",
                Apps.ignoresBatteryOptimisation(context)
            ) {
                @Suppress("BatteryLife")
                context.startActivity(
                    Intent(
                        Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                        Uri.parse("package:${context.packageName}")
                    )
                )
            }
            if (Build.VERSION.SDK_INT >= 33) {
                val granted = ContextCompat.checkSelfPermission(
                    context, Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED
                PermissionRow("Notifications", "Shows the watchdog's status notification", granted) {
                    notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            }
        }
    }
}

@Composable
private fun PermissionRow(title: String, subtitle: String, granted: Boolean, onGrant: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, style = MaterialTheme.typography.bodySmall)
        }
        if (granted) {
            Text("Granted", color = MaterialTheme.colorScheme.primary)
        } else {
            Button(onClick = onGrant) { Text("Grant") }
        }
    }
}

@Composable
private fun AppPicker(onDismiss: () -> Unit, onPick: (String) -> Unit) {
    val context = LocalContext.current
    val apps by produceState<List<LaunchableApp>?>(null) {
        value = withContext(Dispatchers.Default) { Apps.launchable(context) }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        title = { Text("Choose an app") },
        text = {
            val list = apps
            if (list == null) {
                Text("Loading…")
            } else {
                LazyColumn(Modifier.heightIn(max = 480.dp)) {
                    items(list, key = { it.packageName }) { app ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable { onPick(app.packageName) }
                                .padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AppIcon(app.icon, 36)
                            Spacer(Modifier.size(12.dp))
                            Column {
                                Text(app.label, style = MaterialTheme.typography.bodyLarge)
                                Text(app.packageName, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        }
    )
}

@Composable
private fun AppIcon(drawable: Drawable?, sizeDp: Int) {
    if (drawable == null) {
        Spacer(Modifier.size(sizeDp.dp))
        return
    }
    val bitmap = remember(drawable) { drawable.toBitmap(96, 96).asImageBitmap() }
    Image(bitmap, contentDescription = null, modifier = Modifier.size(sizeDp.dp))
}
