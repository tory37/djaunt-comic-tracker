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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.MoreVert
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
import com.djaunt.comictracker.model.ListJson
import com.djaunt.comictracker.ui.theme.Comic
import com.djaunt.comictracker.ui.theme.ComicAlertDialog
import com.djaunt.comictracker.ui.theme.ComicBadge
import com.djaunt.comictracker.ui.theme.Callout
import com.djaunt.comictracker.ui.theme.ComicFab
import com.djaunt.comictracker.ui.theme.ComicMenu
import com.djaunt.comictracker.ui.theme.ComicPanel
import com.djaunt.comictracker.ui.theme.ComicProgressBar
import com.djaunt.comictracker.ui.theme.ComicTitle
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

/**
 * Every reading list, each with how far along it is and what's up next: the app's main screen
 * before the home screen became "now reading". Lists are made, imported and managed here.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ListsScreen(
    repo: Repository,
    onBack: () -> Unit,
    onOpen: (String) -> Unit,
    onEdit: (String) -> Unit,
    onNew: (superList: Boolean) -> Unit,
    onLibrary: () -> Unit,
) {
    val state by repo.state.collectAsStateWithLifecycle()
    // When each era should be finished at the current pace, for its card.
    val timeline = remember(state) { Insights.timeline(repo.progressOf(state), BuiltInLists.eras, System.currentTimeMillis()) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var menuOpen by remember { mutableStateOf(false) }
    var showHelp by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf<StoredList?>(null) }
    var choosing by remember { mutableStateOf(false) }

    fun toast(msg: String) = scope.launch { snackbar.showSnackbar(msg) }

    val importList = rememberListImporter(repo, onImported = onOpen, onError = { toast(it) })

    Scaffold(
        modifier = Modifier.comicPage(),
        containerColor = Color.Transparent,
        topBar = {
            ComicTopBar(
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                title = { ComicTitle("Your lists", style = MaterialTheme.typography.headlineSmall) },
                actions = {
                    Box {
                        IconButton(onClick = { menuOpen = true }) { Icon(Icons.Default.MoreVert, "More") }
                        ComicMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            DropdownMenuItem(text = { Text("Library of reading orders") }, onClick = {
                                menuOpen = false; onLibrary()
                            })
                            DropdownMenuItem(text = { Text("Import list from file (text or JSON)") }, onClick = {
                                menuOpen = false; importList()
                            })
                            DropdownMenuItem(text = { Text("List format help") }, onClick = {
                                menuOpen = false; showHelp = true
                            })

                        }
                    }
                },
            )
        },
        floatingActionButton = { ComicFab("New list", Icons.Default.Add, onClick = { choosing = true }) },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 14.dp, end = 12.dp, top = 16.dp, bottom = 110.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(state.lists, key = { it.id }) { stored ->
                val index = state.lists.indexOf(stored)
                FullListCard(
                    repo = repo,
                    stored = stored,
                    read = state.progress[stored.id].orEmpty(),
                    canMoveUp = index > 0,
                    canMoveDown = index < state.lists.lastIndex,
                    onOpen = { onOpen(stored.id) },
                    onEdit = { onEdit(stored.id) },
                    onShare = { shareText(context, repo.parsed(stored).title, stored.text) },
                    onShareJson = { repo.parsed(stored).let { shareText(context, it.title, ListJson.write(it)) } },
                    onDelete = { confirmDelete = stored },
                    eta = timeline.eras.firstOrNull { it.listId == stored.id }?.takeIf { it.eta != null }?.let(::eraStatus),
                )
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

    if (choosing) {
        ComicAlertDialog(
            onDismissRequest = { choosing = false },
            title = { Text("New list") },
            text = {
                Column {
                    NewChoice("Reading list", "Add comics one by one, with DC Universe Infinite's search, or type them in.") {
                        choosing = false; onNew(false)
                    }
                    NewChoice("Super list", "Made of other lists, read one after another, like DC Prime Continuity.") {
                        choosing = false; onNew(true)
                    }
                    NewChoice("From the library", "Reading orders that come with the app.") {
                        choosing = false; onLibrary()
                    }
                    NewChoice("Import a file", "A list in the app's text format, or JSON.") {
                        choosing = false; importList()
                    }
                }
            },
            confirmButton = { TextButton(onClick = { choosing = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun NewChoice(title: String, detail: String, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 10.dp)) {
        Text(title, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
        Text(detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun FullListCard(
    repo: Repository,
    stored: StoredList,
    read: Map<String, Long>,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onOpen: () -> Unit,
    onEdit: () -> Unit,
    onShare: () -> Unit,
    onShareJson: () -> Unit,
    onDelete: () -> Unit,
    /** When it should be finished at the current pace, for built-in eras. */
    eta: String? = null,
) {
    val list = repo.parsed(stored)
    val state by repo.state.collectAsStateWithLifecycle()
    // A super list counts the lists it's made of.
    val members = remember(state, stored) { if (list.isSuperList) superMembers(repo, state, list, setOf(stored.id)) else null }
    val progress = members?.let(::superProgress) ?: list.progress(read)
    val next = members?.firstNotNullOfOrNull { it.next }?.second ?: list.upNext(read)
    val optional = if (members != null) Progress(0, 0) else list.optionalProgress(read)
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
                        DropdownMenuItem(text = { Text("Share as JSON") }, onClick = { menu = false; onShareJson() })
                        DropdownMenuItem(text = { Text("Delete") }, onClick = { menu = false; onDelete() })
                    }
                }
            }
            Column(Modifier.padding(end = 16.dp)) {
                ComicProgressBar(progress.fraction, Modifier.padding(top = 2.dp, bottom = 6.dp), fill = era ?: c.accent)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (members != null) "SUPER LIST · ${members.size} lists · ${progress.read} of ${progress.total} read" else "${progress.read} of ${progress.total} read",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    Text("${progress.percent}%", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
                }
                optionalLine(optional)?.let {
                    Text(it, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
                        Text(if (optional.total > optional.read) "Main story read!" else "All read!", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary)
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

