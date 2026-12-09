package com.djaunt.comictracker.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.djaunt.comictracker.data.BuiltInLists
import com.djaunt.comictracker.data.Repository
import com.djaunt.comictracker.model.Insights
import com.djaunt.comictracker.data.StoredList
import com.djaunt.comictracker.model.ListFormat
import com.djaunt.comictracker.sync.SyncStatus
import com.djaunt.comictracker.ui.theme.Comic
import com.djaunt.comictracker.ui.theme.ComicAlertDialog
import com.djaunt.comictracker.ui.theme.ComicBadge
import com.djaunt.comictracker.ui.theme.Callout
import com.djaunt.comictracker.ui.theme.ComicFab
import com.djaunt.comictracker.ui.theme.ComicMenu
import com.djaunt.comictracker.ui.theme.ComicPanel
import com.djaunt.comictracker.ui.theme.ComicProgressBar
import com.djaunt.comictracker.ui.theme.DjauntTitle
import com.djaunt.comictracker.ui.theme.ComicTopBar
import com.djaunt.comictracker.ui.theme.comicPage
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    repo: Repository,
    onOpen: (String) -> Unit,
    onEdit: (String) -> Unit,
    onNew: () -> Unit,
    /** Null when sync isn't set up. */
    syncStatus: SyncStatus? = null,
    onSync: () -> Unit = {},
    updateLabel: String = "Check for updates",
    onUpdates: () -> Unit = {},
    onSources: () -> Unit = {},
    onSearch: () -> Unit = {},
    onProgress: () -> Unit = {},
) {
    val state by repo.state.collectAsStateWithLifecycle()
    // When each era should be finished at the current pace, for its card.
    val timeline = remember(state) { Insights.timeline(repo.progressOf(state), BuiltInLists.ids, System.currentTimeMillis()) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var menuOpen by remember { mutableStateOf(false) }
    var showHelp by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf<StoredList?>(null) }

    fun toast(msg: String) = scope.launch { snackbar.showSnackbar(msg) }

    val importList = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val text = withContext(Dispatchers.IO) {
                runCatching { context.contentResolver.openInputStream(uri)!!.bufferedReader().use { it.readText() } }
            }.getOrNull()
            if (text.isNullOrBlank()) {
                toast("Couldn't read that file")
            } else {
                val name = uri.lastPathSegment?.substringAfterLast('/')?.substringBeforeLast('.') ?: "Imported list"
                val full = if (ListFormat.splitTitle(text).first.isEmpty()) ListFormat.joinTitle(name, text) else text
                onOpen(repo.saveList(null, full))
            }
        }
    }
    val backup = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val data = repo.exportBackup()
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching { context.contentResolver.openOutputStream(uri, "wt")!!.bufferedWriter().use { it.write(data) } }.isSuccess
            }
            toast(if (ok) "Backup saved" else "Couldn't save backup")
        }
    }
    val restore = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val text = context.contentResolver.openInputStream(uri)!!.bufferedReader().use { it.readText() }
                    repo.importBackup(text)
                }
            }
            toast(if (result.isSuccess) "Backup restored" else "That file isn't a Djaunt Comic Tracker backup")
        }
    }

    Scaffold(
        modifier = Modifier.comicPage(),
        containerColor = Color.Transparent,
        topBar = {
            ComicTopBar(
                title = { DjauntTitle("Comic Tracker") },
                actions = {
                    IconButton(onClick = onSearch) { Icon(Icons.Default.Search, "Search every list") }
                    IconButton(onClick = onProgress) { Icon(Icons.Default.Insights, "Your progress") }
                    if (syncStatus != null) {
                        IconButton(onClick = onSync) {
                            Icon(
                                syncIcon(syncStatus),
                                when (syncStatus) {
                                    is SyncStatus.Failed -> "Sync problem"
                                    SyncStatus.Syncing -> "Syncing"
                                    else -> "Sync"
                                },
                            )
                        }
                    }
                    Box {
                        IconButton(onClick = { menuOpen = true }) { Icon(Icons.Default.MoreVert, "More") }
                        ComicMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            DropdownMenuItem(text = { Text("Import list from file") }, onClick = {
                                menuOpen = false; importList.launch(arrayOf("text/*"))
                            })
                            DropdownMenuItem(text = { Text("List format help") }, onClick = {
                                menuOpen = false; showHelp = true
                            })
                            DropdownMenuItem(text = { Text("Sources") }, onClick = {
                                menuOpen = false; onSources()
                            })
                            HorizontalDivider()
                            DropdownMenuItem(text = { Text(updateLabel) }, onClick = {
                                menuOpen = false; onUpdates()
                            })
                            DropdownMenuItem(text = { Text("Sync with GitHub") }, onClick = {
                                menuOpen = false; onSync()
                            })
                            DropdownMenuItem(text = { Text("Back up lists & progress") }, onClick = {
                                menuOpen = false; backup.launch("comic-tracker-backup-${LocalDate.now()}.json")
                            })
                            DropdownMenuItem(text = { Text("Restore from backup") }, onClick = {
                                menuOpen = false; restore.launch(arrayOf("application/json", "text/*", "*/*"))
                            })
                            DropdownMenuItem(text = { Text("Restore built-in lists") }, onClick = {
                                menuOpen = false
                                val n = repo.restoreBuiltIns()
                                toast(if (n == 0) "All built-in lists are already here" else "Restored $n list(s)")
                            })
                        }
                    }
                },
            )
        },
        floatingActionButton = { ComicFab("New list", Icons.Default.Add, onNew) },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        if (state.lists.isEmpty()) {
            Column(
                Modifier.fillMaxSize().padding(padding).padding(32.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                ComicBadge(Modifier.size(130.dp)) {
                    Text("EMPTY", style = MaterialTheme.typography.headlineMedium, color = Comic.colors.onAccent)
                }
                Spacer(Modifier.height(20.dp))
                Callout {
                    Text(
                        "No reading lists yet. Tap “New list” and paste in a reading order, or restore the built-in lists from the menu.",
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }
            }
        } else {
            LazyColumn(
                Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(start = 14.dp, end = 12.dp, top = 16.dp, bottom = 110.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(state.lists, key = { it.id }) { stored ->
                    val index = state.lists.indexOf(stored)
                    ListCard(
                        repo = repo,
                        stored = stored,
                        read = state.progress[stored.id].orEmpty(),
                        canMoveUp = index > 0,
                        canMoveDown = index < state.lists.lastIndex,
                        onOpen = { onOpen(stored.id) },
                        onEdit = { onEdit(stored.id) },
                        onShare = { shareText(context, repo.parsed(stored).title, stored.text) },
                        onDelete = { confirmDelete = stored },
                        eta = timeline.eras.firstOrNull { it.listId == stored.id }?.takeIf { it.eta != null }?.let(::eraStatus),
                    )
                }
            }
        }
    }

    confirmDelete?.let { list ->
        ComicAlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text("Delete “${repo.parsed(list).title}”?") },
            text = { Text("This removes the list and its read progress.") },
            confirmButton = {
                TextButton(onClick = { repo.delete(list.id); confirmDelete = null }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text("Cancel") } },
        )
    }

    if (showHelp) FormatHelpDialog(onDismiss = { showHelp = false })
}

@Composable
private fun ListCard(
    repo: Repository,
    stored: StoredList,
    read: Map<String, Long>,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onOpen: () -> Unit,
    onEdit: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
    /** When it should be finished at the current pace, for built-in eras. */
    eta: String? = null,
) {
    val list = repo.parsed(stored)
    val progress = list.progress(read)
    val next = list.upNext(read)
    var menu by remember { mutableStateOf(false) }

    val c = Comic.colors
    val era = Comic.eraColor(stored.builtIn)
    ComicPanel(Modifier.fillMaxWidth(), stripe = era, onClick = onOpen) {
        Column(Modifier.padding(start = if (era != null) 19.dp else 16.dp, top = 8.dp, bottom = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    list.title,
                    style = MaterialTheme.typography.headlineMedium,
                    modifier = Modifier.weight(1f).padding(top = 6.dp),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, "List options") }
                    ComicMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text("Edit") }, onClick = { menu = false; onEdit() })
                        if (canMoveUp) DropdownMenuItem(text = { Text("Move up") }, onClick = { menu = false; repo.move(stored.id, -1) })
                        if (canMoveDown) DropdownMenuItem(text = { Text("Move down") }, onClick = { menu = false; repo.move(stored.id, 1) })
                        DropdownMenuItem(text = { Text("Duplicate") }, onClick = { menu = false; repo.duplicate(stored.id) })
                        DropdownMenuItem(text = { Text("Share as text") }, onClick = { menu = false; onShare() })
                        DropdownMenuItem(text = { Text("Delete") }, onClick = { menu = false; onDelete() })
                    }
                }
            }
            Column(Modifier.padding(end = 16.dp)) {
                ComicProgressBar(progress.fraction, Modifier.padding(top = 2.dp, bottom = 6.dp), fill = era ?: c.accent)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "${progress.read} of ${progress.total} read",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    Text("${progress.percent}%", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
                }
                if (eta != null && next != null) {
                    Text(
                        "$eta at your pace",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.height(8.dp))
                when {
                    progress.total == 0 -> Text(
                        "Empty list — tap ⋮ → Edit to add comics",
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    next == null -> Row(verticalAlignment = Alignment.CenterVertically) {
                        ComicBadge(Modifier.size(56.dp), color = c.green) {
                            Icon(Icons.Default.Check, null, tint = Color.White, modifier = Modifier.size(34.dp))
                        }
                        Spacer(Modifier.width(12.dp))
                        Text("All read!", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary)
                    }
                    else -> Callout(Modifier.fillMaxWidth()) {
                        Column {
                            Text("UP NEXT", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                            Text(
                                next.title,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Bold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun FormatHelpDialog(onDismiss: () -> Unit) {
    ComicAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("List format") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    "Lists are plain text, one comic per line. Paste in a reading order from any site and tidy it up.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Spacer(Modifier.height(12.dp))
                SelectionContainer {
                    Text(
                        ListFormat.HELP,
                        fontFamily = FontFamily.Monospace,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Got it") } },
    )
}
