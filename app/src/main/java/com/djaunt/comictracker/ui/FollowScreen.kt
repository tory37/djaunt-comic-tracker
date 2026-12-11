package com.djaunt.comictracker.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.KeyboardDoubleArrowDown
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.djaunt.comictracker.data.Repository
import com.djaunt.comictracker.reading.Reading
import com.djaunt.comictracker.model.Crossovers
import com.djaunt.comictracker.model.Group
import com.djaunt.comictracker.model.Heading
import com.djaunt.comictracker.model.IssueNotes
import com.djaunt.comictracker.model.Issues
import com.djaunt.comictracker.model.Item
import com.djaunt.comictracker.model.ReadingList
import com.djaunt.comictracker.model.Series
import com.djaunt.comictracker.ui.theme.Comic
import com.djaunt.comictracker.ui.theme.ComicAlertDialog
import com.djaunt.comictracker.ui.theme.ComicCheckbox
import com.djaunt.comictracker.ui.theme.ComicFab
import com.djaunt.comictracker.ui.theme.ComicPanel
import com.djaunt.comictracker.ui.theme.ComicTag
import com.djaunt.comictracker.ui.theme.ComicTitle
import com.djaunt.comictracker.ui.theme.ComicTopBar
import com.djaunt.comictracker.ui.theme.comicFieldColors
import com.djaunt.comictracker.ui.theme.comicPage

/** A row of a list seen through one or more series: headings, and the series' single issues. */
sealed interface FollowRow {
    val key: String

    data class Header(val index: Int, val heading: Heading) : FollowRow {
        override val key = "h$index"
    }

    data class Issue(
        /** Position among the followed issues. */
        val n: Int,
        val item: Item,
        val issue: String,
        val read: Boolean,
        val upNext: Boolean,
        /** Crossovers running the month it came out. */
        val during: List<String>,
    ) : FollowRow {
        override val key = "i$n"
    }
}

data class Followed(val rows: List<FollowRow>, val issues: List<FollowRow.Issue>, val read: Int)

/** [list] cut down to the issues of [series], under the headings they fall in. */
fun followRows(list: ReadingList, series: Set<String>, read: Map<String, Long>, hideRead: Boolean): Followed {
    val running = Crossovers.running(list)
    val rows = mutableListOf<FollowRow>()
    val all = mutableListOf<FollowRow.Issue>()
    // The headings above the next issue, by level, and which of them are already shown.
    val open = sortedMapOf<Int, FollowRow.Header>()
    val shown = HashSet<String>()
    val seen = HashSet<String>()
    var upNextFound = false
    var readCount = 0
    list.entries.forEachIndexed { i, e ->
        val items = when (e) {
            is Heading -> {
                val level = e.level.coerceAtMost(3)
                open.keys.filter { it >= level }.forEach { open.remove(it) }
                open[level] = FollowRow.Header(i, e)
                emptyList()
            }
            is Item -> listOf(e)
            is Group -> e.items
        }
        for (item in items) {
            if (!seen.add(item.key)) continue
            for (issue in IssueNotes.issues(item)) {
                if (Issues.series(issue) !in series) continue
                val isRead = Issues.isRead(item, issue, read)
                val upNext = !isRead && !upNextFound
                if (upNext) upNextFound = true
                if (isRead) readCount++
                val row = FollowRow.Issue(all.size, item, issue, isRead, upNext, running[item.key].orEmpty())
                all += row
                if (hideRead && isRead) continue
                for (h in open.values) if (shown.add(h.key)) rows += h
                rows += row
            }
        }
    }
    return Followed(rows, all, readCount)
}

/** One list cut down to the issues of the series being followed. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun FollowScreen(repo: Repository, listId: String, series: List<String>, label: String, onBack: () -> Unit) {
    val state by repo.state.collectAsStateWithLifecycle()
    val stored = state.lists.firstOrNull { it.id == listId }
    if (stored == null) {
        LaunchedEffect(Unit) { onBack() }
        return
    }
    val context = LocalContext.current
    val readOnDc = Reading.rememberOpener()
    val list = repo.parsed(stored)
    val read = state.progress[listId].orEmpty()
    var hideRead by rememberSaveable { mutableStateOf(false) }
    val followed = remember(list, read, series, hideRead) { followRows(list, series.toSet(), read, hideRead) }
    val total = followed.issues.size
    val fraction = if (total == 0) 0f else followed.read.toFloat() / total
    val listState = rememberLazyListState()
    var scrollTarget by remember { mutableStateOf<String?>(null) }
    var initialScrollDone by rememberSaveable { mutableStateOf(false) }
    var detail by remember { mutableStateOf<FollowRow.Issue?>(null) }
    var week by remember { mutableStateOf<Item?>(null) }
    val upNext = followed.issues.firstOrNull { it.upNext }

    LaunchedEffect(Unit) {
        if (!initialScrollDone) {
            initialScrollDone = true
            if (followed.read > 0) scrollTarget = upNext?.key
        }
    }
    LaunchedEffect(scrollTarget, followed.rows) {
        val target = scrollTarget ?: return@LaunchedEffect
        val idx = followed.rows.indexOfFirst { it.key == target }
        if (idx >= 0) listState.animateScrollToItem((idx - 2).coerceAtLeast(0))
        scrollTarget = null
    }

    val c = Comic.colors
    val era = Comic.eraColor(stored.builtIn) ?: c.accent
    Scaffold(
        modifier = Modifier.comicPage(),
        containerColor = Color.Transparent,
        topBar = {
            ComicTopBar(
                rule = era,
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                title = {
                    Column {
                        ComicTitle(label, style = MaterialTheme.typography.headlineSmall)
                        Text(
                            "In ${list.title} · ${followed.read} of $total issues read",
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White,
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { hideRead = !hideRead }) {
                        Icon(
                            if (hideRead) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                            if (hideRead) "Show read issues" else "Hide read issues",
                        )
                    }
                },
                below = {
                    Box(Modifier.fillMaxWidth().height(4.dp).background(Color.White.copy(alpha = 0.12f))) {
                        Box(Modifier.fillMaxWidth(fraction).fillMaxHeight().background(c.accentBright))
                    }
                },
            )
        },
        floatingActionButton = {
            if (upNext != null) {
                ComicFab("Up next", Icons.Default.KeyboardDoubleArrowDown, {
                    hideRead = false
                    scrollTarget = upNext.key
                })
            }
        },
    ) { padding ->
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(bottom = 110.dp),
        ) {
            if (followed.rows.isEmpty()) {
                item(key = "empty") {
                    Text(
                        if (total > 0) "Every issue here is read. 🎉" else "No issues of this series in this list.",
                        Modifier.padding(24.dp),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }
            }
            items(followed.rows, key = { it.key }) { row ->
                when (row) {
                    is FollowRow.Header -> FollowHeader(row.heading, era)
                    is FollowRow.Issue -> FollowIssueRow(
                        row,
                        onToggle = { repo.markIssues(listId, listOf(row.item to row.issue), !row.read) },
                        onLongClick = { detail = row },
                        onOpen = { readOnDc(listId, row.item, row.issue) },
                        onWeek = { week = row.item },
                    )
                }
            }
        }
    }

    detail?.let { row ->
        ComicAlertDialog(
            onDismissRequest = { detail = null },
            title = { Text(row.issue) },
            text = {
                Column {
                    Text("Out in the ${row.item.title.replaceFirstChar { it.lowercase() }}.", style = MaterialTheme.typography.bodyMedium)
                    if (row.during.isNotEmpty()) {
                        Spacer(Modifier.height(6.dp))
                        Text("Crossovers running then: ${row.during.joinToString(", ")}.", style = MaterialTheme.typography.bodyMedium)
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "#${row.n + 1} of $total issues followed",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    repo.markIssues(listId, followed.issues.take(row.n + 1).filterNot { it.read }.map { it.item to it.issue }, true)
                    detail = null
                }) { Text("Mark read up to here") }
            },
            dismissButton = {
                TextButton(onClick = {
                    repo.markIssues(listId, followed.issues.drop(row.n).filter { it.read }.map { it.item to it.issue }, false)
                    detail = null
                }) { Text("Unread from here on") }
            },
        )
    }

    week?.let { item ->
        val opened = remember { OpenedIssues(context) }
        ReadOnDcDialog(
            title = item.title,
            issues = Issues.of(item),
            lastOpened = opened.get(listId, item.key),
            launchApp = DcInfinite.launchIntent(context),
            onOpen = { issue ->
                week = null
                readOnDc(listId, item, issue)
            },
            onDismiss = { week = null },
        )
    }
}

@Composable
private fun FollowHeader(heading: Heading, era: Color) {
    val c = Comic.colors
    if (heading.level <= 2) {
        Row(
            Modifier.fillMaxWidth().padding(start = 10.dp, end = 8.dp, top = 12.dp, bottom = 2.dp)
                .background(c.masthead).padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.padding(end = 12.dp).background(era).padding(horizontal = 2.5.dp, vertical = 10.dp))
            Text(heading.text.uppercase(), style = MaterialTheme.typography.titleMedium, color = c.onMasthead)
        }
    } else {
        Text(
            heading.text,
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(start = 16.dp, top = 10.dp, bottom = 2.dp),
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FollowIssueRow(row: FollowRow.Issue, onToggle: () -> Unit, onLongClick: () -> Unit, onOpen: () -> Unit, onWeek: () -> Unit) {
    val c = Comic.colors
    Row(
        Modifier
            .fillMaxWidth()
            .then(if (row.upNext) Modifier.background(c.highlight) else Modifier)
            .combinedClickable(onClick = onToggle, onLongClick = onLongClick)
            .padding(start = 4.dp, end = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ComicCheckbox(row.read, onToggle)
        Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
            Text(
                row.issue,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (row.upNext) FontWeight.Bold else FontWeight.Normal,
                color = if (row.read) MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f) else MaterialTheme.colorScheme.onSurface,
            )
            Text(row.item.title, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (row.during.isNotEmpty()) {
                // A crossover is running: the rest of the week may be part of it.
                Text(
                    "During ${row.during.joinToString(", ")} · see the whole week",
                    style = MaterialTheme.typography.bodySmall.copy(fontStyle = FontStyle.Italic),
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 2.dp).clickable(onClick = onWeek),
                )
            }
        }
        if (row.upNext) {
            ComicTag(
                "UP NEXT",
                color = c.accent,
                contentColor = c.onAccent,
                style = MaterialTheme.typography.titleMedium.copy(fontSize = 16.sp),
                modifier = Modifier.padding(start = 8.dp),
            )
        }
        IconButton(onClick = onOpen) {
            Icon(Icons.AutoMirrored.Filled.MenuBook, "Read on DC Universe Infinite", tint = MaterialTheme.colorScheme.primary)
        }
    }
    HorizontalDivider(Modifier.padding(start = 52.dp), color = c.ink)
}

/**
 * Picks the series to follow through a list: one series, or every series with some words in its
 * name ("Batman" takes in Batman, Batman/Superman, All-Star Batman and so on).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SeriesPickerScreen(
    repo: Repository,
    listId: String,
    onBack: () -> Unit,
    onPick: (series: List<String>, label: String) -> Unit,
    initialText: String = "",
) {
    val state by repo.state.collectAsStateWithLifecycle()
    val stored = state.lists.firstOrNull { it.id == listId }
    if (stored == null) {
        LaunchedEffect(Unit) { onBack() }
        return
    }
    val list = repo.parsed(stored)
    val index = remember(list) { Series.index(list) }
    var text by rememberSaveable { mutableStateOf(initialText) }
    val matching = remember(index, text) { Series.matching(index, text) }
    val c = Comic.colors
    Scaffold(
        modifier = Modifier.comicPage(),
        containerColor = Color.Transparent,
        topBar = {
            ComicTopBar(
                rule = Comic.eraColor(stored.builtIn) ?: c.accent,
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                title = { MastheadSearchField(text, { text = it }, "Follow a series in ${list.title}") },
            )
        },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 12.dp, end = 10.dp, top = 14.dp, bottom = 40.dp),
        ) {
            item(key = "intro") {
                Text(
                    "See only one series' issues through ${list.title}, in release order, and tick them off one by one. " +
                        "Type a name to narrow it down, or to follow every series with that name in it.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 4.dp, end = 4.dp, bottom = 10.dp),
                )
            }
            if (index.isEmpty()) {
                item(key = "none") {
                    Text("This list's notes don't list any single issues.", Modifier.padding(8.dp), style = MaterialTheme.typography.bodyLarge)
                }
            }
            if (text.isNotBlank() && matching.size > 1) {
                item(key = "all") {
                    ComicPanel(Modifier.fillMaxWidth().padding(bottom = 8.dp), color = c.highlight, shadow = 2.dp) {
                        PickerRow(
                            "Every series with “${text.trim()}” in its name",
                            "${matching.size} series · ${matching.sumOf { it.issues }} issues: " +
                                matching.take(4).joinToString(", ") { it.name } + if (matching.size > 4) "…" else "",
                            bold = true,
                        ) { onPick(matching.map { it.name }, text.trim()) }
                    }
                }
            }
            items(matching, key = { it.name }) { s ->
                PickerRow(s.name, "${s.issues} issue${if (s.issues == 1) "" else "s"}") { onPick(listOf(s.name), s.name) }
                HorizontalDivider(color = c.ink)
            }
        }
    }
}

@Composable
private fun PickerRow(title: String, detail: String, bold: Boolean = false, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 4.dp, vertical = 9.dp)) {
        Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal)
        Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
