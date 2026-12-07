package com.djaunt.comictracker.ui

import android.content.Context
import android.text.format.DateUtils
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.SyncProblem
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.djaunt.comictracker.sync.SyncComparison
import com.djaunt.comictracker.sync.SyncConfig
import com.djaunt.comictracker.sync.SyncManager
import com.djaunt.comictracker.sync.SyncStatus
import com.djaunt.comictracker.ui.theme.Comic
import com.djaunt.comictracker.ui.theme.ComicAlertDialog
import com.djaunt.comictracker.ui.theme.ComicBurst
import com.djaunt.comictracker.ui.theme.ComicButton
import com.djaunt.comictracker.ui.theme.ComicPanel
import com.djaunt.comictracker.ui.theme.ComicTitle
import com.djaunt.comictracker.ui.theme.ComicTopBar
import com.djaunt.comictracker.ui.theme.comicFieldColors
import com.djaunt.comictracker.ui.theme.comicPage
import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.launch

@Composable
fun SyncScreen(sync: SyncManager, onBack: () -> Unit) {
    val config by sync.config.collectAsStateWithLifecycle()
    val status by sync.status.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    SyncContent(
        config = config,
        status = status,
        onConnect = { sync.connect(it) },
        onSyncNow = { sync.requestSync() },
        onDisconnect = { scope.launch { sync.disconnect() } },
        onBack = onBack,
        onCompare = { sync.compare() },
        onPush = { sync.push() },
        onPull = { sync.pull() },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SyncContent(
    config: SyncConfig,
    status: SyncStatus,
    onConnect: suspend (String) -> String?,
    onSyncNow: () -> Unit,
    onDisconnect: () -> Unit,
    onBack: () -> Unit,
    onCompare: suspend () -> Result<SyncComparison> = { Result.failure(IllegalStateException("Not connected.")) },
    onPush: suspend () -> String? = { null },
    onPull: suspend () -> String? = { null },
) {
    Scaffold(
        modifier = Modifier.comicPage(),
        containerColor = Color.Transparent,
        topBar = {
            ComicTopBar(
                title = { ComicTitle("Sync with GitHub", style = MaterialTheme.typography.headlineSmall) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (config.connected) {
                Connected(config, status, onSyncNow, onDisconnect, onCompare, onPush, onPull)
            } else {
                NotConnected(config, onConnect)
            }
        }
    }
}

@Composable
private fun NotConnected(config: SyncConfig, onConnect: suspend (String) -> String?) {
    val uri = LocalUriHandler.current
    val scope = rememberCoroutineScope()
    var token by rememberSaveable { mutableStateOf("") }
    var show by rememberSaveable { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    fun connect() {
        if (busy) return
        busy = true
        error = null
        scope.launch {
            error = onConnect(token)
            busy = false
        }
    }

    Text(
        "Save your lists and reading progress to a secret gist on your GitHub account. It's free, " +
            "it's a backup, it keeps your phones in step, and you can edit lists from any browser.",
        style = MaterialTheme.typography.bodyLarge,
    )
    if (config.gistId != null) {
        Text(
            "This phone synced as @${config.login} before. Connect again to pick up where it left off.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }

    Step(1, "Make a token") {
        Text(
            "This opens GitHub with the right setting (“gist”) already ticked. Choose an expiration " +
                "(“No expiration” saves redoing this), tap Generate token, and copy it.",
            style = MaterialTheme.typography.bodyMedium,
        )
        Spacer(Modifier.height(8.dp))
        ComicButton(
            onClick = { uri.openUri(SyncManager.TOKEN_URL) },
            color = Comic.colors.yellow,
            contentColor = Comic.colors.onCaption,
        ) {
            Icon(Icons.AutoMirrored.Filled.OpenInNew, null, Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text("CREATE TOKEN ON GITHUB")
        }
        Spacer(Modifier.height(4.dp))
        Text(
            "Already synced another phone? Use its token, or make a new one: the app finds your gist either way.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }

    Step(2, "Paste it here") {
        OutlinedTextField(
            value = token,
            onValueChange = { token = it.trim(); error = null },
            label = { Text("GitHub token") },
            singleLine = true,
            visualTransformation = if (show) VisualTransformation.None else PasswordVisualTransformation(),
            trailingIcon = {
                IconButton(onClick = { show = !show }) {
                    Icon(if (show) Icons.Default.VisibilityOff else Icons.Default.Visibility, if (show) "Hide" else "Show")
                }
            },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
            isError = error != null,
            colors = comicFieldColors(),
            supportingText = error?.let { { Text(it) } },
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(8.dp))
        ComicButton(onClick = ::connect, enabled = token.isNotBlank() && !busy) {
            if (busy) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = Color.White)
                Spacer(Modifier.width(8.dp))
                Text("CONNECTING…")
            } else {
                Text("CONNECT")
            }
        }
    }

    Text(
        "The token stays on this phone (it isn't included in Android's backup) and can only touch your gists. " +
            "A secret gist doesn't show up anywhere, but anyone given its link could read your lists.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** Push makes the gist match this phone; Pull makes this phone match the gist. */
enum class Overwrite { Push, Pull }

@Composable
private fun Connected(
    config: SyncConfig,
    status: SyncStatus,
    onSyncNow: () -> Unit,
    onDisconnect: () -> Unit,
    onCompare: suspend () -> Result<SyncComparison>,
    onPush: suspend () -> String?,
    onPull: suspend () -> String?,
) {
    val uri = LocalUriHandler.current
    val scope = rememberCoroutineScope()
    var confirm by remember { mutableStateOf(false) }
    // The button being worked on (checking the gist, or pushing/pulling), and the comparison to confirm.
    var busy by remember { mutableStateOf<Overwrite?>(null) }
    var asking by remember { mutableStateOf<Pair<Overwrite, SyncComparison>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    fun check(direction: Overwrite) {
        if (busy != null) return
        busy = direction
        error = null
        scope.launch {
            onCompare()
                .onSuccess { asking = direction to it }
                .onFailure { error = it.message ?: "Couldn't reach the gist." }
            busy = null
        }
    }

    fun run(direction: Overwrite) {
        asking = null
        busy = direction
        scope.launch {
            error = if (direction == Overwrite.Push) onPush() else onPull()
            busy = null
        }
    }

    ComicPanel(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    syncIcon(status),
                    null,
                    tint = if (status is SyncStatus.Failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                )
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        when (status) {
                            SyncStatus.Syncing -> "Syncing…"
                            is SyncStatus.Synced -> "Synced " + ago(status.at)
                            is SyncStatus.Failed -> "Couldn't sync"
                            SyncStatus.Off -> "Waiting to sync"
                        },
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        "Signed in as @${config.login}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (status is SyncStatus.Failed) {
                Spacer(Modifier.height(8.dp))
                Text(status.message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
            }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ComicButton(onClick = onSyncNow, enabled = status != SyncStatus.Syncing) { Text("SYNC NOW") }
                config.gistUrl?.takeIf { it.isNotEmpty() }?.let { url ->
                    ComicButton(
                        onClick = { uri.openUri(url) },
                        color = Comic.colors.panel,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                    ) {
                        Icon(Icons.AutoMirrored.Filled.OpenInNew, null, Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("OPEN GIST")
                    }
                }
            }
        }
    }

    ComicPanel(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text("PUSH OR PULL", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(2.dp))
            Text(
                "Syncing merges this phone and the gist. To make one an exact copy of the other instead:",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (direction in Overwrite.entries) {
                    ComicButton(
                        onClick = { check(direction) },
                        enabled = busy == null && status != SyncStatus.Syncing,
                        color = Comic.colors.yellow,
                        contentColor = Comic.colors.onCaption,
                    ) {
                        if (busy == direction) {
                            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = Comic.colors.onCaption)
                        } else {
                            Icon(
                                if (direction == Overwrite.Push) Icons.Outlined.CloudUpload else Icons.Outlined.CloudDownload,
                                null,
                                Modifier.size(20.dp),
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Text(if (direction == Overwrite.Push) "PUSH" else "PULL")
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(
                "Push: the gist becomes a copy of this phone.\nPull: this phone becomes a copy of the gist.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            error?.let {
                Spacer(Modifier.height(8.dp))
                Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
            }
        }
    }

    Info(
        "How it works",
        "Changes sync a few seconds after you make them, and whenever you open the app. " +
            "To add another phone, connect it with a token from the same GitHub account.",
    )
    Info(
        "Editing in a browser",
        "Each list is a .txt file in the gist. Edit one on gist.github.com, or add a new .txt file to " +
            "add a list, and the app picks it up on the next sync.",
    )
    Info(
        "If two phones change the same list",
        "Before they've synced, the phone that syncs last wins. Nothing is lost: the gist keeps every " +
            "earlier version under Revisions. Read/unread marks merge comic by comic.",
    )

    TextButton(onClick = { confirm = true }) { Text("Disconnect this phone") }

    asking?.let { (direction, comparison) ->
        OverwriteDialog(direction, comparison, onConfirm = { run(direction) }, onDismiss = { asking = null })
    }

    if (confirm) {
        ComicAlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("Stop syncing this phone?") },
            text = { Text("Your lists stay on this phone and the gist stays on GitHub. The token is forgotten.") },
            confirmButton = { TextButton(onClick = { confirm = false; onDisconnect() }) { Text("Disconnect") } },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancel") } },
        )
    }
}

/** Confirms a push or pull, warning when it would overwrite changes that are newer than the last sync. */
@Composable
fun OverwriteDialog(direction: Overwrite, comparison: SyncComparison, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    val push = direction == Overwrite.Push
    val context = LocalContext.current
    if (!comparison.gistExists && !push) {
        ComicAlertDialog(
            onDismissRequest = onDismiss,
            title = { Text("Nothing to pull") },
            text = { Text("There's no gist yet. Tap Sync now or Push to make one.") },
            confirmButton = { TextButton(onClick = onDismiss) { Text("OK") } },
        )
        return
    }
    if (comparison.same) {
        ComicAlertDialog(
            onDismissRequest = onDismiss,
            title = { Text("Already the same") },
            text = { Text("This phone and the gist have the same lists and the same comics read. There's nothing to ${if (push) "push" else "pull"}.") },
            confirmButton = { TextButton(onClick = onDismiss) { Text("OK") } },
        )
        return
    }
    // Overwriting the gist loses changes made there since the last sync; overwriting the phone, changes made here.
    val warn = if (push) comparison.gistAhead else comparison.phoneAhead
    ComicAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (push) "Push to the gist?" else "Pull from the gist?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    if (push) "The gist will be replaced with exactly what's on this phone: its lists and the comics you've read."
                    else "This phone's lists and the comics you've read will be replaced with exactly what's in the gist."
                )
                Column {
                    Text(
                        "This phone: " + (comparison.phoneChangedAt?.let { "last changed " + dateTime(context, it) } ?: "no changes recorded yet") +
                            if (comparison.phoneAhead) " (not synced yet)" else "",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        "Gist: " + (if (!comparison.gistExists) "none yet" else comparison.gistUpdatedAt?.let { "last updated " + dateTime(context, it) } ?: "") +
                            if (comparison.gistAhead) " (changed since this phone last synced)" else "",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold,
                    )
                }
                if (warn) {
                    Text(
                        if (push) "The gist is newer: it has changes this phone doesn't have. Pushing overwrites them " +
                            "(the gist keeps earlier versions under Revisions on gist.github.com). Sync now would keep both."
                        else "This phone is newer: it has changes that aren't in the gist yet. Pulling throws them away. " +
                            "Sync now would keep both.",
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirm) { Text((if (push) "Push" else "Pull") + if (warn) " anyway" else "") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

private fun dateTime(context: Context, time: Long): String = DateUtils.formatDateTime(
    context,
    time,
    DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_MONTH,
)

@Composable
private fun Step(n: Int, title: String, content: @Composable () -> Unit) {
    ComicPanel(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(start = 12.dp, end = 16.dp, top = 12.dp, bottom = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ComicBurst(Modifier.size(46.dp), points = 9) {
                    Text("$n", style = MaterialTheme.typography.headlineSmall, color = Comic.colors.onCaption)
                }
                Spacer(Modifier.width(10.dp))
                Text(title.uppercase(), style = MaterialTheme.typography.headlineSmall)
            }
            Spacer(Modifier.height(8.dp))
            Column(Modifier.padding(start = 4.dp)) { content() }
        }
    }
}

@Composable
private fun Info(title: String, body: String) {
    Column {
        Text(title.uppercase(), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(2.dp))
        Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private fun ago(time: Long): String {
    val now = System.currentTimeMillis()
    return if (now - time < DateUtils.MINUTE_IN_MILLIS) "just now"
    else DateUtils.getRelativeTimeSpanString(time, now, DateUtils.MINUTE_IN_MILLIS).toString().lowercase()
}

fun syncIcon(status: SyncStatus): ImageVector = when (status) {
    SyncStatus.Syncing -> Icons.Outlined.CloudSync
    is SyncStatus.Synced -> Icons.Outlined.CloudDone
    is SyncStatus.Failed -> Icons.Outlined.SyncProblem
    SyncStatus.Off -> Icons.Outlined.CloudOff
}
