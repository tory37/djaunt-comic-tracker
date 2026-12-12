package com.djaunt.comictracker.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.KeyboardDoubleArrowDown
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TriStateCheckbox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.djaunt.comictracker.data.Repository
import com.djaunt.comictracker.reading.Reading
import com.djaunt.comictracker.model.Group
import com.djaunt.comictracker.model.Heading
import com.djaunt.comictracker.model.IssueNotes
import com.djaunt.comictracker.model.Score
import com.djaunt.comictracker.model.Item
import com.djaunt.comictracker.model.ReadingList
import com.djaunt.comictracker.ui.theme.Comic
import com.djaunt.comictracker.ui.theme.ComicAlertDialog
import com.djaunt.comictracker.ui.theme.ComicCheckbox
import com.djaunt.comictracker.ui.theme.ComicFab
import com.djaunt.comictracker.ui.theme.ComicMenu
import com.djaunt.comictracker.ui.theme.ComicPanel
import com.djaunt.comictracker.ui.theme.ComicTag
import com.djaunt.comictracker.ui.theme.ComicTitle
import com.djaunt.comictracker.ui.theme.ComicTopBar
import com.djaunt.comictracker.ui.theme.InkRule
import com.djaunt.comictracker.ui.theme.comicPage
import com.djaunt.comictracker.ui.theme.leftStripe
import com.djaunt.comictracker.ui.theme.cutCorner
import com.djaunt.comictracker.ui.theme.comicPanel
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.unit.sp
import java.text.DateFormat
import java.util.Date

// ---- Row model: the list flattened for display ----

sealed interface Row {
    val key: String

    data class Notes(val notes: List<String>) : Row {
        override val key = "notes"
    }

    data class HeadingRow(
        val index: Int,
        val heading: Heading,
        val progress: Progress,
        val keys: List<String>,
        val collapsed: Boolean,
    ) : Row {
        override val key = "h$index"
    }

    data class GroupRow(val index: Int, val group: Group, val progress: Progress, val collapsed: Boolean) : Row {
        override val key = "g$index"
    }

    data class ItemRow(
        val index: Int,
        /** Position inside a group, or -1 for a top-level item. */
        val member: Int,
        /** Position in the whole list's reading order. */
        val position: Int,
        val item: Item,
        val read: Boolean,
        val upNext: Boolean,
    ) : Row {
        override val key = if (member < 0) "i$index" else "i$index.$member"
    }
}

/** Where the first unread item is, and which sections/groups must be open to see it. */
data class UpNext(val rowKey: String, val containers: Set<Int>)

fun buildRows(
    list: ReadingList,
    read: Map<String, Long>,
    collapsed: Set<Int>,
    hideRead: Boolean,
    query: String,
): Pair<List<Row>, UpNext?> {
    val entries = list.entries
    val q = query.trim()

    // Items under each heading, until the next heading of the same or higher level.
    val scope = HashMap<Int, MutableList<Item>>()
    val open = ArrayDeque<Int>() // indices of open headings
    var upNext: UpNext? = null
    var position = 0
    val positions = HashMap<String, Int>()
    entries.forEachIndexed { i, e ->
        when (e) {
            is Heading -> {
                while (open.isNotEmpty() && (entries[open.last()] as Heading).level >= e.level) open.removeLast()
                open.addLast(i)
                scope[i] = mutableListOf()
            }
            is Item, is Group -> {
                val members = if (e is Group) e.items else listOf(e as Item)
                members.forEachIndexed { m, item ->
                    open.forEach { scope.getValue(it) += item }
                    val rowKey = if (e is Group) "i$i.$m" else "i$i"
                    positions[rowKey] = position++
                    if (upNext == null && item.key !in read) {
                        upNext = UpNext(rowKey, open.toSet() + if (e is Group) setOf(i) else emptySet())
                    }
                }
            }
        }
    }

    fun visible(item: Item) =
        (!hideRead || item.key !in read) &&
            (q.isEmpty() || item.title.contains(q, ignoreCase = true) || item.notes.any { it.contains(q, ignoreCase = true) })

    val filtering = hideRead || q.isNotEmpty()
    val respectCollapse = q.isEmpty()
    fun progressOf(items: List<Item>) = Progress(items.count { it.key in read }, items.size)

    val rows = mutableListOf<Row>()
    if (list.notes.isNotEmpty() && !filtering) rows += Row.Notes(list.notes)
    var skipUntilLevel = Int.MAX_VALUE // skip entries until a heading at or above this level
    entries.forEachIndexed { i, e ->
        if (e is Heading && e.level <= skipUntilLevel) skipUntilLevel = Int.MAX_VALUE
        if (skipUntilLevel != Int.MAX_VALUE) return@forEachIndexed
        when (e) {
            is Heading -> {
                val items = scope.getValue(i)
                if (filtering && items.none(::visible)) return@forEachIndexed
                val isCollapsed = respectCollapse && i in collapsed
                rows += Row.HeadingRow(i, e, progressOf(items), items.map { it.key }, isCollapsed)
                if (isCollapsed) skipUntilLevel = e.level
            }
            is Group -> {
                if (filtering && e.items.none(::visible)) return@forEachIndexed
                val isCollapsed = respectCollapse && i in collapsed
                rows += Row.GroupRow(i, e, progressOf(e.items), isCollapsed)
                if (!isCollapsed) {
                    e.items.forEachIndexed { m, item ->
                        if (visible(item)) {
                            val key = "i$i.$m"
                            rows += Row.ItemRow(i, m, positions.getValue(key), item, item.key in read, upNext?.rowKey == key)
                        }
                    }
                }
            }
            is Item -> if (visible(e)) {
                val key = "i$i"
                rows += Row.ItemRow(i, -1, positions.getValue(key), e, e.key in read, upNext?.rowKey == key)
            }
        }
    }
    return rows to upNext
}

/** Where the line [itemKey] is, and which sections/groups must be open to see it. */
fun locate(list: ReadingList, itemKey: String): UpNext? {
    val entries = list.entries
    val open = ArrayDeque<Int>()
    entries.forEachIndexed { i, e ->
        when (e) {
            is Heading -> {
                while (open.isNotEmpty() && (entries[open.last()] as Heading).level >= e.level) open.removeLast()
                open.addLast(i)
            }
            is Item -> if (e.key == itemKey) return UpNext("i$i", open.toSet())
            is Group -> e.items.forEachIndexed { m, item -> if (item.key == itemKey) return UpNext("i$i.$m", open.toSet() + i) }
        }
    }
    return null
}

// ---- Screen ----

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun ListScreen(
    repo: Repository,
    listId: String,
    onBack: () -> Unit,
    onEdit: () -> Unit,
    onSources: () -> Unit = {},
    /** Pick a series to follow through the list. */
    onFollow: () -> Unit = {},
    /** A line to open the list at (e.g. one found by search), instead of the first unread one. */
    focusKey: String? = null,
) {
    val state by repo.state.collectAsStateWithLifecycle()
    val stored = state.lists.firstOrNull { it.id == listId }
    if (stored == null) {
        LaunchedEffect(Unit) { onBack() }
        return
    }
    val context = LocalContext.current
    val list = repo.parsed(stored)
    val read = state.progress[listId].orEmpty()

    var collapsed by rememberSaveable { mutableStateOf(emptySet<Int>()) }
    var hideRead by rememberSaveable { mutableStateOf(false) }
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var menuOpen by remember { mutableStateOf(false) }
    var detail by remember { mutableStateOf<Row.ItemRow?>(null) }
    var reading by remember { mutableStateOf<Pair<Item, List<String>>?>(null) }
    val opened = remember { OpenedIssues(context) }
    val readOnDc = Reading.rememberOpener()
    var sectionDialog by remember { mutableStateOf<Row.HeadingRow?>(null) }
    var confirmReset by remember { mutableStateOf(false) }
    var initialScrollDone by rememberSaveable { mutableStateOf(false) }
    var scrollTarget by remember { mutableStateOf<String?>(null) }
    // The line opened from search, marked until the list is left.
    val focus = remember(list, focusKey) { focusKey?.let { locate(list, it) } }

    val (rows, upNext) = remember(list, read, collapsed, hideRead, query) {
        buildRows(list, read, collapsed, hideRead, query)
    }
    val progress = list.progress(read)
    val optional = list.optionalProgress(read)
    val listState = rememberLazyListState()

    fun jumpToUpNext() {
        val target = upNext ?: return
        query = ""
        searching = false
        collapsed = collapsed - target.containers
        scrollTarget = target.rowKey
    }

    LaunchedEffect(Unit) {
        if (!initialScrollDone) {
            initialScrollDone = true
            if (focus != null) {
                collapsed = collapsed - focus.containers
                scrollTarget = focus.rowKey
            } else if (progress.read > 0) {
                jumpToUpNext()
            }
        }
    }
    LaunchedEffect(scrollTarget, rows) {
        val target = scrollTarget ?: return@LaunchedEffect
        val idx = rows.indexOfFirst { it.key == target }
        if (idx >= 0) {
            // Leave a little context above the target.
            listState.animateScrollToItem((idx - 2).coerceAtLeast(0))
            scrollTarget = null
        }
    }

    BackHandler(enabled = searching) { searching = false; query = "" }

    val c = Comic.colors
    val era = Comic.eraColor(stored.builtIn) ?: c.accent
    Scaffold(
        modifier = Modifier.comicPage(),
        containerColor = Color.Transparent,
        topBar = {
                ComicTopBar(
                    rule = era,
                    navigationIcon = {
                        IconButton(onClick = { if (searching) { searching = false; query = "" } else onBack() }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back")
                        }
                    },
                    title = {
                        if (searching) {
                            MastheadSearchField(query, { query = it }, "Search this list")
                        } else {
                            Column {
                                ComicTitle(list.title, style = MaterialTheme.typography.headlineSmall)
                                Text(
                                    buildString {
                                        append("${progress.read} of ${progress.total} read · ${progress.percent}%")
                                        if (optional.total > 0) append(" · +${optional.read}/${optional.total} optional")
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    color = Color.White,
                                )
                            }
                        }
                    },
                    actions = {
                        if (searching) {
                            if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Default.Close, "Clear") }
                        } else {
                            IconButton(onClick = { searching = true }) { Icon(Icons.Default.Search, "Search") }
                            IconButton(onClick = { hideRead = !hideRead }) {
                                Icon(
                                    if (hideRead) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                    if (hideRead) "Show read comics" else "Hide read comics",
                                )
                            }
                            Box {
                                IconButton(onClick = { menuOpen = true }) { Icon(Icons.Default.MoreVert, "More") }
                                ComicMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                                    DropdownMenuItem(text = { Text("Follow a series") }, onClick = { menuOpen = false; onFollow() })
                                    DropdownMenuItem(text = { Text("Edit list") }, onClick = { menuOpen = false; onEdit() })
                                    DropdownMenuItem(text = { Text("Collapse all sections") }, onClick = {
                                        menuOpen = false
                                        collapsed = list.entries.indices.filter { (list.entries[it] as? Heading)?.level == 2 }.toSet()
                                    })
                                    DropdownMenuItem(text = { Text("Expand everything") }, onClick = {
                                        menuOpen = false; collapsed = emptySet()
                                    })
                                    DropdownMenuItem(text = { Text("Share as text") }, onClick = {
                                        menuOpen = false; shareText(context, list.title, stored.text)
                                    })
                                    DropdownMenuItem(text = { Text("Share as JSON") }, onClick = {
                                        menuOpen = false; shareText(context, list.title, com.djaunt.comictracker.model.ListJson.write(list))
                                    })
                                    if (stored.builtIn != null) {
                                        DropdownMenuItem(text = { Text("Sources") }, onClick = {
                                            menuOpen = false; onSources()
                                        })
                                    }
                                    if (stored.builtIn != null) {
                                        HorizontalDivider()
                                        DropdownMenuItem(text = { Text("Reset to original list") }, onClick = {
                                            menuOpen = false; confirmReset = true
                                        })
                                    }
                                }
                            }
                        }
                    },
                    below = {
                        Box(Modifier.fillMaxWidth().height(4.dp).background(Color.White.copy(alpha = 0.12f))) {
                            Box(Modifier.fillMaxWidth(progress.fraction).fillMaxHeight().background(c.accentBright))
                        }
                    },
                )
        },
        floatingActionButton = {
            if (upNext != null && !searching) {
                ComicFab("Up next", Icons.Default.KeyboardDoubleArrowDown, ::jumpToUpNext)
            }
        },
    ) { padding ->
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(bottom = 110.dp),
        ) {
            if (rows.isEmpty()) {
                item(key = "empty") {
                    Text(
                        when {
                            query.isNotBlank() -> "Nothing matches “$query”."
                            hideRead && progress.total > 0 -> "Everything here is read. 🎉"
                            else -> "This list is empty. Use ⋮ → Edit list to add comics."
                        },
                        modifier = Modifier.padding(24.dp),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }
            }
            for (row in rows) {
                when (row) {
                    is Row.Notes -> item(key = row.key, contentType = "notes") { ListNotes(row.notes) }
                    is Row.HeadingRow -> {
                        val toggle = { collapsed = if (row.collapsed) collapsed - row.index else collapsed + row.index }
                        if (row.heading.level == 2) {
                            stickyHeader(key = row.key, contentType = "section") {
                                SectionHeader(row, era, onClick = toggle, onLongClick = { sectionDialog = row })
                            }
                        } else {
                            item(key = row.key, contentType = "subsection") {
                                SubsectionHeader(row, onClick = toggle, onLongClick = { sectionDialog = row })
                            }
                        }
                    }
                    is Row.GroupRow -> item(key = row.key, contentType = "group") {
                        GroupHeader(
                            row,
                            onToggleCollapse = {
                                collapsed = if (row.collapsed) collapsed - row.index else collapsed + row.index
                            },
                            onToggleAll = {
                                val allRead = row.progress.read == row.progress.total
                                repo.setRead(listId, row.group.items.map { it.key }, !allRead)
                            },
                        )
                    }
                    is Row.ItemRow -> item(key = row.key, contentType = "item") {
                        ItemRowView(
                            row,
                            focused = row.key == focus?.rowKey,
                            onToggle = { repo.toggle(listId, row.item.key) },
                            onLongClick = { detail = row },
                            onOpen = {
                                val issues = IssueNotes.issues(row.item)
                                if (issues.size > 1) {
                                    reading = row.item to issues
                                } else {
                                    // One issue, or a book with none listed (a graphic novel): go straight there.
                                    readOnDc(listId, row.item, issues.firstOrNull() ?: row.item.title)
                                }
                            },
                        )
                    }
                }
            }
        }
    }

    detail?.let { row ->
        val readAt = read[row.item.key]
        ComicAlertDialog(
            onDismissRequest = { detail = null },
            title = { Text(row.item.title) },
            text = {
                Column {
                    row.item.notes.forEach { LinkifiedText(it, style = MaterialTheme.typography.bodyMedium) }
                    if (row.item.notes.isNotEmpty()) Spacer(Modifier.height(8.dp))
                    Text(
                        if (readAt != null) "Read on ${DateFormat.getDateInstance().format(Date(readAt))}"
                        else "Not read yet",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "#${row.position + 1} of ${list.items.size} in this list",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    repo.setRead(listId, list.items.take(row.position + 1).map { it.key }, true)
                    detail = null
                }) { Text("Mark read up to here") }
            },
            dismissButton = {
                TextButton(onClick = {
                    val keep = list.items.take(row.position).map { it.key }.toSet()
                    repo.setRead(listId, list.items.drop(row.position).map { it.key }.filter { it !in keep }, false)
                    detail = null
                }) { Text("Unread from here on") }
            },
        )
    }

    reading?.let { (item, issues) ->
        ReadOnDcDialog(
            title = item.title,
            issues = issues,
            lastOpened = opened.get(listId, item.key),
            launchApp = DcInfinite.launchIntent(context),
            onOpen = { issue ->
                reading = null
                readOnDc(listId, item, issue)
            },
            onDismiss = { reading = null },
        )
    }

    sectionDialog?.let { row ->
        ComicAlertDialog(
            onDismissRequest = { sectionDialog = null },
            title = { Text(row.heading.text) },
            text = { Text("${row.progress.read} of ${row.progress.total} read in this section.") },
            confirmButton = {
                TextButton(onClick = { repo.setRead(listId, row.keys, true); sectionDialog = null }) {
                    Text("Mark section read")
                }
            },
            dismissButton = {
                TextButton(onClick = { repo.setRead(listId, row.keys, false); sectionDialog = null }) {
                    Text("Mark section unread")
                }
            },
        )
    }

    if (confirmReset) {
        ComicAlertDialog(
            onDismissRequest = { confirmReset = false },
            title = { Text("Reset to original?") },
            text = { Text("Your edits to this list will be replaced by the version that came with the app. Read progress is kept.") },
            confirmButton = {
                TextButton(onClick = { repo.resetToBuiltIn(listId); confirmReset = false }) { Text("Reset") }
            },
            dismissButton = { TextButton(onClick = { confirmReset = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun ListNotes(notes: List<String>) {
    ComicPanel(Modifier.fillMaxWidth().padding(start = 12.dp, end = 9.dp, top = 14.dp, bottom = 6.dp), shadow = 3.dp) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
            notes.forEach {
                LinkifiedText(
                    it,
                    style = MaterialTheme.typography.bodyMedium.copy(fontStyle = FontStyle.Italic),
                    modifier = Modifier.padding(vertical = 2.dp),
                )
            }
        }
    }
}

/** Section headings are night-sky bars in capitals, with the list's colour down the left edge. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SectionHeader(row: Row.HeadingRow, stripe: Color, onClick: () -> Unit, onLongClick: () -> Unit) {
    val c = Comic.colors
    val done = row.progress.total > 0 && row.progress.read == row.progress.total
    // Opaque strip behind the caption, so rows don't show around it while it's stuck to the top.
    Box(Modifier.fillMaxWidth().background(c.paper).padding(start = 10.dp, end = 8.dp, top = 8.dp, bottom = 4.dp)) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(bottom = 2.dp)
                .comicPanel(c.masthead, c.masthead, c.shadow, cutCorner(14.dp), border = 0.dp, shadow = 2.dp)
                .clip(cutCorner(14.dp))
                .leftStripe(stripe, 5.dp)
                .combinedClickable(onClick = onClick, onLongClick = onLongClick)
                .padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    row.heading.text.uppercase(),
                    style = MaterialTheme.typography.titleMedium,
                    color = c.onMasthead,
                    modifier = Modifier.weight(1f).padding(top = 2.dp),
                )
                ComicTag(
                    if (done) "✓ ${row.progress.total}" else "${row.progress.read}/${row.progress.total}",
                    color = if (done) c.accent else c.group,
                    contentColor = c.onMasthead,
                    modifier = Modifier.padding(start = 8.dp),
                )
                Icon(
                    if (row.collapsed) Icons.Default.ExpandMore else Icons.Default.ExpandLess,
                    if (row.collapsed) "Expand" else "Collapse",
                    tint = c.onMasthead,
                    modifier = Modifier.padding(start = 4.dp),
                )
            }
            if (!row.collapsed) row.heading.notes.forEach {
                LinkifiedText(
                    it,
                    color = c.onMasthead.copy(alpha = 0.75f),
                    style = MaterialTheme.typography.bodySmall.copy(fontStyle = FontStyle.Italic),
                    modifier = Modifier.padding(top = 2.dp, end = 8.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SubsectionHeader(row: Row.HeadingRow, onClick: () -> Unit, onLongClick: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(start = 16.dp, end = 8.dp, top = 14.dp, bottom = 2.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                row.heading.text,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            Text(
                "${row.progress.read}/${row.progress.total}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Icon(
                if (row.collapsed) Icons.Default.ExpandMore else Icons.Default.ExpandLess,
                if (row.collapsed) "Expand" else "Collapse",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 4.dp),
            )
        }
        row.heading.notes.forEach { LinkifiedText(it, modifier = Modifier.padding(top = 2.dp, end = 8.dp)) }
        InkRule(Modifier.padding(top = 4.dp, end = 8.dp), thickness = 2.dp, color = MaterialTheme.colorScheme.primary)
    }
}

/** Crossover events are night-blue panels; their issues hang off a blue rail below. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun GroupHeader(row: Row.GroupRow, onToggleCollapse: () -> Unit, onToggleAll: () -> Unit) {
    val c = Comic.colors
    val state = when (row.progress.read) {
        0 -> ToggleableState.Off
        row.progress.total -> ToggleableState.On
        else -> ToggleableState.Indeterminate
    }
    Column(
        Modifier
            .fillMaxWidth()
            .padding(start = 10.dp, end = 8.dp, top = 10.dp, bottom = 2.dp)
            .padding(bottom = 2.dp)
            .comicPanel(c.group, c.group, c.shadow, cutCorner(10.dp), border = 0.dp, shadow = 2.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ComicCheckbox(state, onToggleAll, contentDescription = "Mark every issue")
            Column(
                Modifier
                    .weight(1f)
                    .combinedClickable(onClick = onToggleCollapse)
                    .padding(vertical = 8.dp)
            ) {
                Text(row.group.label, style = MaterialTheme.typography.titleMedium, color = Color.White)
                Text(
                    "${row.progress.read} of ${row.progress.total} issues read",
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White.copy(alpha = 0.85f),
                )
            }
            IconButton(onClick = onToggleCollapse) {
                Icon(
                    if (row.collapsed) Icons.Default.ExpandMore else Icons.Default.ExpandLess,
                    if (row.collapsed) "Expand" else "Collapse",
                    tint = Color.White,
                )
            }
        }
        row.group.notes.forEach {
            LinkifiedText(
                it,
                color = Color.White.copy(alpha = 0.85f),
                style = MaterialTheme.typography.bodySmall.copy(fontStyle = FontStyle.Italic),
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ItemRowView(row: Row.ItemRow, focused: Boolean = false, onToggle: () -> Unit, onLongClick: () -> Unit, onOpen: () -> Unit) {
    val c = Comic.colors
    val inGroup = row.member >= 0
    val ink = MaterialTheme.colorScheme.onSurface
    Row(
        Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .then(
                if (row.upNext) {
                    Modifier.background(c.highlight).drawBehind {
                        val t = 2.dp.toPx()
                        drawRect(ink, size = Size(size.width, t))
                        drawRect(ink, topLeft = Offset(0f, size.height - t), size = Size(size.width, t))
                    }
                } else {
                    Modifier
                }
            )
            .then(if (focused) Modifier.leftStripe(c.gold, 6.dp) else Modifier)
            .combinedClickable(onClick = onToggle, onLongClick = onLongClick)
            .padding(start = if (inGroup) 10.dp else 4.dp, end = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (inGroup) {
            Box(
                Modifier
                    .padding(start = 22.dp, end = 0.dp)
                    .width(4.dp)
                    .fillMaxHeight()
                    .background(c.accent.copy(alpha = 0.5f))
            )
        }
        ComicCheckbox(row.read, onToggle)
        Column(Modifier.weight(1f).padding(vertical = 10.dp)) {
            Text(
                row.item.title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (row.upNext) FontWeight.Bold else FontWeight.Normal,
                color = if (row.read) MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f)
                else MaterialTheme.colorScheme.onSurface,
            )
            // The score shows as a badge; its note stays in the long-press details.
            row.item.notes.filterNot { Score.isScoreNote(it) }.forEach {
                LinkifiedText(
                    it,
                    style = MaterialTheme.typography.bodySmall.copy(fontStyle = FontStyle.Italic),
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
        Score.of(row.item)?.let { ScoreBadge(it, Modifier.padding(start = 8.dp)) }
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
            Icon(
                Icons.AutoMirrored.Filled.MenuBook,
                "Read on DC Universe Infinite",
                tint = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

/** A critic score out of 10, coloured like a review site's: green for great, gold for fine, red for poor. */
@Composable
private fun ScoreBadge(score: Score, modifier: Modifier = Modifier) {
    val c = Comic.colors
    val (bg, fg) = when {
        score.value >= 8.0 -> c.green to Color.White
        score.value >= 6.0 -> c.gold to c.masthead
        else -> c.red to Color.White
    }
    ComicTag(
        score.label,
        color = bg,
        contentColor = fg,
        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
        modifier = modifier.semantics {
            contentDescription = "Critic score ${score.label} out of 10" +
                (score.reviews?.let { " from $it reviews" } ?: "")
        },
    )
}

/** The issues of one line, each a tap away from DC Universe Infinite. */
@Composable
fun ReadOnDcDialog(
    title: String,
    issues: List<String>,
    lastOpened: String?,
    launchApp: android.content.Intent?,
    onOpen: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val c = Comic.colors
    val context = LocalContext.current
    val last = issues.indexOf(lastOpened)
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = (last - 1).coerceAtLeast(0))
    ComicAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                Text(
                    "Tap an issue to open it on DC Universe Infinite" +
                        (if (launchApp != null) " in the DC app" else "") + ". If DC's search can't find it, " +
                        "its name is copied for you to search for yourself.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                LazyColumn(state = listState, modifier = Modifier.heightIn(max = 400.dp)) {
                    itemsIndexed(issues) { i, issue ->
                        val next = last >= 0 && i == last + 1
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .background(if (next) c.highlight else Color.Transparent)
                                .clickable { onOpen(issue) }
                                .padding(start = 4.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                "${i + 1}.",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.width(30.dp),
                            )
                            Text(
                                issue,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = if (next) FontWeight.Bold else FontWeight.Normal,
                                modifier = Modifier.weight(1f),
                            )
                            if (i == last) {
                                ComicTag("LAST OPENED", modifier = Modifier.padding(start = 6.dp))
                            } else if (next) {
                                ComicTag("NEXT", color = c.accent, contentColor = c.onAccent, modifier = Modifier.padding(start = 6.dp))
                            }
                            Icon(
                                Icons.AutoMirrored.Filled.OpenInNew,
                                null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(start = 8.dp).size(18.dp),
                            )
                        }
                        HorizontalDivider()
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } },
        dismissButton = launchApp?.let { intent ->
            { TextButton(onClick = { onDismiss(); context.startActivity(intent) }) { Text("Open the DC app") } }
        },
    )
}
