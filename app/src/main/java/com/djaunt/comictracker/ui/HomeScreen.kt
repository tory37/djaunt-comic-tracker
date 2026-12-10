package com.djaunt.comictracker.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextDecoration
import com.djaunt.comictracker.model.Crossovers
import com.djaunt.comictracker.model.Issues
import com.djaunt.comictracker.model.Item
import com.djaunt.comictracker.ui.theme.ComicButton
import com.djaunt.comictracker.ui.theme.ComicCheckbox
import com.djaunt.comictracker.ui.theme.ComicTag
import com.djaunt.comictracker.ui.theme.InkRule
import com.djaunt.comictracker.ui.theme.leftStripe
import com.djaunt.comictracker.ui.theme.streaks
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
    /** Opens a list at one of its lines. */
    onOpenAt: (listId: String, itemKey: String) -> Unit = { id, _ -> onOpen(id) },
) {
    val state by repo.state.collectAsStateWithLifecycle()
    // When each era should be finished at the current pace, for its card.
    val lists = remember(state) { repo.progressOf(state) }
    val timeline = remember(lists) { Insights.timeline(lists, BuiltInLists.ids, System.currentTimeMillis()) }
    val badges = remember(lists) { Insights.badges(lists, BuiltInLists.ids) }
    // The list on the "now reading" card: the one read last, unless another was picked from its chips.
    val reading = remember(state) { readingOrder(repo, state) }
    var pinned by rememberSaveable { mutableStateOf<String?>(null) }
    val nowReading = reading.firstOrNull { it.id == pinned } ?: reading.firstOrNull()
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
                    IconButton(onClick = onProgress) { Icon(Icons.Default.Insights, "Your progress") }
                    Box {
                        IconButton(onClick = { menuOpen = true }) { Icon(Icons.Default.MoreVert, "More") }
                        ComicMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            DropdownMenuItem(text = { Text("New list") }, onClick = {
                                menuOpen = false; onNew()
                            })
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
                        "No reading lists yet. Start a new one and paste in a reading order, or restore the built-in lists from the ⋮ menu.",
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }
                Spacer(Modifier.height(20.dp))
                ComicFab("New list", Icons.Default.Add, onNew)
            }
        } else {
            LazyColumn(
                Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(start = 14.dp, end = 12.dp, top = 14.dp, bottom = 40.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item(key = "search", contentType = "search") { SearchBox(onSearch) }
                val hero = nowReading
                if (hero == null) {
                    item(key = "all-read", contentType = "all-read") { AllReadPanel() }
                } else {
                    item(key = "now", contentType = "now") {
                        NowReadingPanel(
                            repo = repo,
                            stored = hero,
                            read = state.progress[hero.id].orEmpty(),
                            era = timeline.eras.firstOrNull { it.listId == hero.id },
                            others = reading.filter { it.id != hero.id && !state.progress[it.id].isNullOrEmpty() },
                            onSwitch = { pinned = it },
                            onContinue = { key -> onOpenAt(hero.id, key) },
                            onDone = { item, undo ->
                                scope.launch {
                                    snackbar.currentSnackbarData?.dismiss()
                                    val result = snackbar.showSnackbar(
                                        "${item.title} read ✓",
                                        actionLabel = "Undo",
                                        duration = SnackbarDuration.Short,
                                    )
                                    if (result == SnackbarResult.ActionPerformed) undo()
                                }
                            },
                        )
                    }
                }
                if (timeline.eras.isNotEmpty()) {
                    item(key = "pace", contentType = "pace") { PaceCard(timeline, onProgress) }
                }
                if (badges.isNotEmpty()) {
                    item(key = "badges", contentType = "badges") { BadgesCard(badges, onProgress) }
                }
                item(key = "lists-title", contentType = "title") {
                    Row(Modifier.padding(top = 12.dp, start = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("YOUR LISTS", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
                        ComicButton(onClick = onNew) {
                            Icon(Icons.Default.Add, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("NEW LIST", modifier = Modifier.padding(top = 2.dp))
                        }
                    }
                }
                items(state.lists, key = { it.id }, contentType = { "list" }) { stored ->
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

/** How many issues of a big week the "now reading" card shows before "Show all". */
private const val SHOWN_ISSUES = 5

/** Looks like a search box; opens the search of every list. */
@Composable
private fun SearchBox(onClick: () -> Unit) {
    ComicPanel(Modifier.fillMaxWidth(), shadow = 2.dp, onClick = onClick) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.Search, null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(10.dp))
            Text(
                "Search every list for a comic",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * What you're reading, outright: the list, how far along it you are, and the next line with its
 * issues to tick off one by one as you read them. When the last is ticked the next line takes
 * its place.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NowReadingPanel(
    repo: Repository,
    stored: StoredList,
    read: Map<String, Long>,
    era: Insights.Era?,
    /** Other lists you've started, to switch to. */
    others: List<StoredList>,
    onSwitch: (String) -> Unit,
    onContinue: (itemKey: String) -> Unit,
    /** A line was finished; [undo] takes that back. */
    onDone: (item: Item, undo: () -> Unit) -> Unit,
) {
    val c = Comic.colors
    val list = repo.parsed(stored)
    val next = list.upNext(read) ?: return
    val progress = list.progress(read)
    val running = remember(list) { Crossovers.running(list) }
    val then = remember(list, read) {
        list.items.dropWhile { it.key != next.key }.drop(1).firstOrNull { it.key !in read }
    }
    val color = Comic.eraColor(stored.builtIn) ?: c.accent
    val issues = Issues.of(next)
    // A book with no issues listed is just its own line: no list of one to tick.
    val showIssues = !(issues.size == 1 && issues[0] == next.title)
    val issuesRead = issues.count { Issues.isRead(next, it, read) }

    fun toggle(issue: String) {
        val was = Issues.isRead(next, issue, read)
        repo.markIssues(stored.id, listOf(next to issue), !was)
        if (!was && issues.all { it == issue || Issues.isRead(next, it, read) }) {
            onDone(next) { repo.markIssues(stored.id, listOf(next to issue), false) }
        }
    }

    ComicPanel(Modifier.fillMaxWidth(), shadow = 4.dp) {
        // The list, in the masthead's night blue.
        Column(
            Modifier
                .fillMaxWidth()
                .background(c.group)
                .streaks(Color.White.copy(alpha = 0.05f))
                .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 14.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ComicTag(
                    if (read.isEmpty()) "START HERE" else "NOW READING",
                    color = color,
                    contentColor = if (color == c.gold) c.masthead else Color.White,
                )
                Spacer(Modifier.weight(1f))
                Text("${progress.percent}%", style = MaterialTheme.typography.headlineMedium, color = Color.White)
            }
            Text(
                list.title,
                style = MaterialTheme.typography.headlineLarge,
                color = Color.White,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 4.dp),
            )
            ComicProgressBar(progress.fraction, Modifier.padding(top = 4.dp, bottom = 6.dp), height = 6.dp, fill = color)
            Text(
                buildString {
                    append("${count(progress.read)} of ${count(progress.total)} read")
                    if (era?.eta != null) append(" · ${eraStatus(era)}")
                },
                style = MaterialTheme.typography.labelLarge,
                color = Color.White.copy(alpha = 0.8f),
            )
        }

        // Up next.
        Column(Modifier.padding(start = 16.dp, end = 14.dp, top = 12.dp, bottom = 14.dp)) {
            Text("UP NEXT", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            Text(next.title, style = MaterialTheme.typography.headlineSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val crossovers = running[next.key].orEmpty()
            if (crossovers.isNotEmpty()) {
                FlowRow(
                    Modifier.padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    crossovers.forEach { ComicTag("★ ${it.uppercase()}", color = c.gold, contentColor = c.masthead) }
                }
            }
            if (showIssues) {
                if (issues.size > 1) {
                    Text(
                        "$issuesRead of ${issues.size} issues read",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
                // A big week shows the next few to read; the rest on request.
                var expanded by remember(next.key) { mutableStateOf(false) }
                val long = issues.size > SHOWN_ISSUES
                val shown = if (long && !expanded) {
                    issues.filter { !Issues.isRead(next, it, read) }.take(SHOWN_ISSUES)
                } else {
                    issues
                }
                Spacer(Modifier.height(4.dp))
                shown.forEach { issue ->
                    val done = Issues.isRead(next, issue, read)
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .toggleable(value = done, role = Role.Checkbox, onValueChange = { toggle(issue) }),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        ComicCheckbox(done, onClick = null, modifier = Modifier.size(34.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(
                            issue,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = if (done) FontWeight.Normal else FontWeight.SemiBold,
                            color = if (done) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                            textDecoration = if (done) TextDecoration.LineThrough else null,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (long) {
                    Text(
                        if (expanded) "Show only what's left" else "Show all ${issues.size} issues",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .clickable { expanded = !expanded }
                            .padding(start = 8.dp, top = 6.dp, bottom = 2.dp, end = 8.dp),
                    )
                }
            }
            Row(Modifier.padding(top = 12.dp)) {
                ComicButton(
                    onClick = {
                        repo.setRead(stored.id, listOf(next.key), true)
                        onDone(next) { repo.setRead(stored.id, listOf(next.key), false) }
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Default.Check, null, Modifier.size(20.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (showIssues && issues.size > 1) "ALL READ" else "MARK READ", modifier = Modifier.padding(top = 2.dp))
                }
                Spacer(Modifier.width(10.dp))
                ComicButton(
                    onClick = { onContinue(next.key) },
                    modifier = Modifier.weight(1f),
                    color = c.panel,
                    contentColor = MaterialTheme.colorScheme.primary,
                ) {
                    Text("OPEN LIST", modifier = Modifier.padding(top = 2.dp))
                    Spacer(Modifier.width(6.dp))
                    Icon(Icons.AutoMirrored.Filled.ArrowForward, null, Modifier.size(20.dp))
                }
            }
            if (then != null) {
                Text(
                    "Then: ${then.title}",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 10.dp),
                )
            }
        }

        if (others.isNotEmpty()) {
            InkRule()
            Column(Modifier.padding(start = 16.dp, end = 14.dp, top = 8.dp, bottom = 12.dp)) {
                Text("ALSO READING", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                FlowRow(
                    Modifier.padding(top = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    others.forEach { other ->
                        val l = repo.parsed(other)
                        val p = l.progress(repo.state.value.progress[other.id].orEmpty())
                        ComicTag(
                            "${l.title} · ${p.percent}%",
                            style = MaterialTheme.typography.labelLarge,
                            modifier = Modifier
                                .clickable { onSwitch(other.id) }
                                .leftStripe(Comic.eraColor(other.builtIn) ?: c.accent, 3.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AllReadPanel() {
    val c = Comic.colors
    ComicPanel(Modifier.fillMaxWidth(), shadow = 4.dp) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            ComicBadge(Modifier.size(56.dp), color = c.green) {
                Icon(Icons.Default.Check, null, tint = Color.White, modifier = Modifier.size(34.dp))
            }
            Spacer(Modifier.width(14.dp))
            Column {
                Text("ALL CAUGHT UP", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary)
                Text("Every list is read. Nothing left but what DC puts out next.", style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

/** A heading on a home-screen card, with "See all" when the card opens somewhere. */
@Composable
private fun CardTitle(text: String, detail: String? = null) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
        if (detail != null) {
            Text(detail, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(8.dp))
        }
        Icon(Icons.AutoMirrored.Filled.ArrowForward, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
    }
}

/** Pace, streak and the timeline of eras, at a glance. Opens the progress screen. */
@Composable
private fun PaceCard(t: Insights.Timeline, onClick: () -> Unit) {
    val c = Comic.colors
    ComicPanel(Modifier.fillMaxWidth(), onClick = onClick) {
        Column(Modifier.padding(start = 16.dp, end = 14.dp, top = 12.dp, bottom = 14.dp)) {
            CardTitle("YOUR PACE")
            Row(Modifier.padding(top = 8.dp)) {
                Stat(t.pace?.let { if (it >= 10) "%.0f".format(it) else "%.1f".format(it) } ?: "–", "issues a week", Modifier.weight(1f), c.accent)
                Stat("${t.streak}", if (t.streak == 1) "week in a row" else "weeks in a row", Modifier.weight(1f), c.red)
                Stat(count(t.issuesRead), "issues read", Modifier.weight(1f))
            }
            TimelineBar(t, Modifier.padding(top = 10.dp))
            paceSentence(t).takeIf { it.isNotEmpty() }?.let {
                Text(it, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 8.dp))
            }
        }
    }
}

/** The badge you got last and the ones you're closest to. Opens the progress screen. */
@Composable
private fun BadgesCard(badges: List<Insights.Badge>, onClick: () -> Unit) {
    val latest = Insights.latest(badges)
    val closest = Insights.closest(badges, if (latest == null) 3 else 2)
        .ifEmpty { badges.filter { !it.earned && it.kind == Insights.Kind.Milestone }.take(if (latest == null) 3 else 2) }
    ComicPanel(Modifier.fillMaxWidth(), onClick = onClick) {
        Column(Modifier.padding(start = 16.dp, end = 14.dp, top = 12.dp, bottom = 8.dp)) {
            CardTitle("BADGES", "${badges.count { it.earned }} of ${badges.size}")
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                latest?.let { BadgeSlot("LATEST", it) }
                closest.forEach { BadgeSlot("ALMOST THERE", it) }
            }
        }
    }
}

@Composable
private fun BadgeSlot(label: String, badge: Insights.Badge) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
        BadgeTile(badge)
    }
}

/** One list: how far along it is and what's next. */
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
) {
    val list = repo.parsed(stored)
    val progress = list.progress(read)
    val next = list.upNext(read)
    var menu by remember { mutableStateOf(false) }

    val c = Comic.colors
    val era = Comic.eraColor(stored.builtIn)
    ComicPanel(Modifier.fillMaxWidth(), stripe = era, onClick = onOpen, shadow = 2.dp) {
        Column(Modifier.padding(start = if (era != null) 19.dp else 16.dp, top = 4.dp, bottom = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    list.title,
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.weight(1f).padding(top = 6.dp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    "${progress.percent}%",
                    style = MaterialTheme.typography.titleLarge,
                    color = if (next == null && progress.total > 0) c.green else MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 6.dp),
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
                ComicProgressBar(progress.fraction, Modifier.padding(bottom = 6.dp), height = 6.dp, fill = era ?: c.accent)
                Text(
                    when {
                        progress.total == 0 -> "Empty list — tap ⋮ → Edit to add comics"
                        next == null -> "All ${count(progress.total)} read ✓"
                        else -> "${count(progress.read)} of ${count(progress.total)} · Next: ${next.title}"
                    },
                    style = MaterialTheme.typography.labelLarge,
                    color = if (next == null && progress.total > 0) c.green else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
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
