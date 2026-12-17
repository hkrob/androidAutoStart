package com.hkrob.autostart.update

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private sealed interface Status {
    data object Idle : Status
    data object Checking : Status
    data object UpToDate : Status
    data class Available(val release: Release) : Status
    data class Downloading(val pct: Int) : Status
    data class Installing(val version: String) : Status
    data class Failed(val message: String) : Status
}

/** Version, the automatic-update switch, and a manual check-and-install for when someone is standing at the tablet. */
@Composable
fun UpdatesCard(resumeCount: Int) {
    val context = LocalContext.current
    val prefs = remember { UpdatePrefs(context) }
    val scope = rememberCoroutineScope()
    var auto by remember { mutableStateOf(prefs.autoInstall) }
    var status by remember { mutableStateOf<Status>(Status.Idle) }
    // Re-read on resume: coming back from the "install unknown apps" screen should drop the Allow button.
    @Suppress("UNUSED_VARIABLE") val redraw = resumeCount
    val canInstall = ApkInstaller.canInstall(context)

    fun check() {
        status = Status.Checking
        scope.launch {
            status = try {
                val latest = withContext(Dispatchers.IO) { Releases.latest() }
                if (latest != null && Releases.isNewer(latest.version, Releases.installedVersion(context))) {
                    Status.Available(latest)
                } else {
                    Status.UpToDate
                }
            } catch (e: Exception) {
                Status.Failed("Couldn't check: ${e.message ?: "no connection"}")
            }
        }
    }

    fun install(release: Release) {
        status = Status.Downloading(0)
        scope.launch {
            status = try {
                withContext(Dispatchers.IO) {
                    val file = Releases.download(context, release) { pct -> status = Status.Downloading(pct) }
                    ApkInstaller.install(context, file, release.version)
                }
                Status.Installing(release.version)
            } catch (e: Exception) {
                Status.Failed(e.message ?: "Update failed")
            }
        }
    }

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Updates", style = MaterialTheme.typography.titleMedium)
            Text("Version ${Releases.installedVersion(context)}", style = MaterialTheme.typography.bodySmall)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Install updates automatically", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        "Checks twice a day and installs new versions in the background. Android may ask you to confirm the first one.",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                Switch(checked = auto, onCheckedChange = { auto = it; prefs.autoInstall = it })
            }
            if (!canInstall) {
                HorizontalDivider()
                Text(
                    "Allow AutoStart to install apps, or updates can't be installed.",
                    style = MaterialTheme.typography.bodySmall
                )
                OutlinedButton(onClick = {
                    context.startActivity(
                        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                }) { Text("Allow installs") }
            }
            HorizontalDivider()
            when (val s = status) {
                Status.Idle -> OutlinedButton(onClick = ::check) { Text("Check for updates") }
                Status.Checking -> Text("Checking…", style = MaterialTheme.typography.bodyMedium)
                Status.UpToDate -> {
                    Text("Up to date.", style = MaterialTheme.typography.bodyMedium)
                    OutlinedButton(onClick = ::check) { Text("Check again") }
                }
                is Status.Available -> {
                    Text("Version ${s.release.version} is available.", style = MaterialTheme.typography.bodyMedium)
                    if (s.release.notes.isNotBlank()) Text(s.release.notes.trim(), style = MaterialTheme.typography.bodySmall)
                    Button(enabled = canInstall, onClick = { install(s.release) }) { Text("Install ${s.release.version}") }
                }
                is Status.Downloading -> {
                    Text("Downloading… ${s.pct}%", style = MaterialTheme.typography.bodyMedium)
                    LinearProgressIndicator(progress = { s.pct / 100f }, modifier = Modifier.fillMaxWidth())
                }
                is Status.Installing -> Text(
                    "Installing ${s.version}… AutoStart will close and restart on the new version.",
                    style = MaterialTheme.typography.bodyMedium
                )
                is Status.Failed -> {
                    Text(s.message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                    OutlinedButton(onClick = ::check) { Text("Try again") }
                }
            }
        }
    }
}
