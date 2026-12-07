package com.djaunt.comictracker.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.djaunt.comictracker.update.InstallStatus
import com.djaunt.comictracker.update.UpdateInfo
import com.djaunt.comictracker.update.Updater
import com.djaunt.comictracker.ui.theme.Comic
import com.djaunt.comictracker.ui.theme.ComicAlertDialog

/** The update popup and everything after "Install": shown over whatever screen is open. */
@Composable
fun UpdateDialogs(updater: Updater) {
    val state by updater.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val info = state.available
    when {
        state.install != InstallStatus.Idle && info != null -> InstallDialog(
            info = info,
            status = state.install,
            onOpenSettings = { context.startActivity(updater.permissionSettings()) },
            onRetry = updater::install,
            onClose = updater::closeInstall,
        )
        state.prompt && info != null -> NewVersionDialog(
            info = info,
            installedName = state.installedName,
            onLater = updater::later,
            onInstall = updater::install,
        )
        state.checking -> ComicAlertDialog(
            onDismissRequest = {},
            title = { Text("Checking for updates…") },
            text = { LinearProgressIndicator(Modifier.fillMaxWidth()) },
            confirmButton = {},
        )
        state.result != null -> ComicAlertDialog(
            onDismissRequest = updater::closeResult,
            title = { Text("Updates") },
            text = { Text(state.result.orEmpty()) },
            confirmButton = { TextButton(onClick = updater::closeResult) { Text("OK") } },
        )
    }
}

@Composable
fun NewVersionDialog(info: UpdateInfo, installedName: String, onLater: () -> Unit, onInstall: () -> Unit) {
    ComicAlertDialog(
        onDismissRequest = onLater,
        title = { Text("New version!") },
        text = {
            Column(Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState())) {
                Text("Version ${info.versionName} is ready. You have $installedName. Install it now?")
                Text(
                    "Your lists and progress stay as they are.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
                if (info.notes.any { it.second.isNotBlank() }) {
                    Spacer(Modifier.height(12.dp))
                    Text("What's new", style = MaterialTheme.typography.titleMedium, color = Comic.colors.red)
                    for ((name, notes) in info.notes) {
                        if (notes.isBlank()) continue
                        Text(
                            name,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(top = 6.dp),
                        )
                        Text(notes, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        },
        dismissButton = { TextButton(onClick = onLater) { Text("Later") } },
        confirmButton = { TextButton(onClick = onInstall) { Text("Install") } },
    )
}

@Composable
private fun InstallDialog(
    info: UpdateInfo,
    status: InstallStatus,
    onOpenSettings: () -> Unit,
    onRetry: () -> Unit,
    onClose: () -> Unit,
) {
    when (status) {
        InstallStatus.Idle -> Unit
        is InstallStatus.Downloading -> ComicAlertDialog(
            onDismissRequest = {},
            title = { Text("Downloading ${info.versionName}…") },
            text = {
                val f = status.fraction
                if (f == null) LinearProgressIndicator(Modifier.fillMaxWidth())
                else LinearProgressIndicator(progress = { f }, modifier = Modifier.fillMaxWidth())
            },
            confirmButton = {},
        )
        InstallStatus.Installing -> ComicAlertDialog(
            onDismissRequest = onClose,
            title = { Text("Installing ${info.versionName}") },
            text = { Text("If Android asks whether to update Comic Tracker, tap Update. The app closes and reopens as the new version.") },
            confirmButton = { TextButton(onClick = onClose) { Text("OK") } },
        )
        InstallStatus.NeedsPermission -> ComicAlertDialog(
            onDismissRequest = onClose,
            title = { Text("One-time setup") },
            text = {
                Text(
                    "Android needs your OK before Comic Tracker can install its own updates. " +
                        "Tap Open settings, turn on “Allow from this source”, then come back here and the update carries on."
                )
            },
            dismissButton = { TextButton(onClick = onClose) { Text("Cancel") } },
            confirmButton = { TextButton(onClick = onOpenSettings) { Text("Open settings") } },
        )
        is InstallStatus.Failed -> ComicAlertDialog(
            onDismissRequest = onClose,
            title = { Text("Update didn't install") },
            text = { Text(status.message) },
            dismissButton = { TextButton(onClick = onClose) { Text("Close") } },
            confirmButton = { TextButton(onClick = onRetry) { Text("Try again") } },
        )
    }
}
