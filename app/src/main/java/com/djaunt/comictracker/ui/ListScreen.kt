package com.djaunt.comictracker.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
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
import com.djaunt.comictracker.model.Group
import com.djaunt.comictracker.model.Heading
import com.djaunt.comictracker.model.Item
import com.djaunt.comictracker.model.ReadingList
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
        (!hideRead || item.key !in read) && (q.isEmpty() || item.title.contains(q, ignoreCase = true))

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

// ---- Screen ----

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun ListScreen(
    repo: Repository,
    listId: String,
    onBack: () -> Unit,
    onEdit: () -> Unit,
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
    var sectionDialog by remember { mutableStateOf<Row.HeadingRow?>(null) }
    var confirmReset by remember { mutableStateOf(false) }
    var initialScrollDone by rememberSaveable { mutableStateOf(false) }
    var scrollTarget by remember { mutableStateOf<String?>(null) }

    val (rows, upNext) = remember(list, read, collapsed, hideRead, query) {
        buildRows(list, read, collapsed, hideRead, query)
    }
    val progress = list.progress(read)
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
            if (progress.read > 0) jumpToUpNext()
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

    Scaffold(
        topBar = {
            Column {
                TopAppBar(
                    navigationIcon = {
                        IconButton(onClick = { if (searching) { searching = false; query = "" } else onBack() }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back")
                        }
                    },
                    title = {
                        if (searching) {
                            val focus = remember { FocusRequester() }
                            TextField(
                                value = query,
                                onValueChange = { query = it },
                                placeholder = { Text("Search this list") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                colors = TextFieldDefaults.colors(
                                    focusedContainerColor = Color.Transparent,
                                    unfocusedContainerColor = Color.Transparent,
                                ),
                                modifier = Modifier.fillMaxWidth().focusRequester(focus),
                            )
                            LaunchedEffect(Unit) { focus.requestFocus() }
                        } else {
                            Column {
                                Text(list.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    "${progress.read} of ${progress.total} read · ${progress.percent}%",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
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
                                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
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
                )
                LinearProgressIndicator(
                    progress = { progress.fraction },
                    modifier = Modifier.fillMaxWidth(),
                    drawStopIndicator = {},
                    gapSize = 0.dp,
                )
            }
        },
        floatingActionButton = {
            if (upNext != null && !searching) {
                ExtendedFloatingActionButton(
                    onClick = ::jumpToUpNext,
                    icon = { Icon(Icons.Default.KeyboardDoubleArrowDown, null) },
                    text = { Text("Up next") },
                )
            }
        },
    ) { padding ->
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(bottom = 96.dp),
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
                                SectionHeader(row, onClick = toggle, onLongClick = { sectionDialog = row })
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
                            onToggle = { repo.toggle(listId, row.item.key) },
                            onLongClick = { detail = row },
                        )
                    }
                }
            }
        }
    }

    detail?.let { row ->
        val readAt = read[row.item.key]
        AlertDialog(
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

    sectionDialog?.let { row ->
        AlertDialog(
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
        AlertDialog(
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
    Card(
        Modifier.fillMaxWidth().padding(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
    ) {
        Column(Modifier.padding(16.dp)) {
            notes.forEach {
                LinkifiedText(it, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(vertical = 2.dp))
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SectionHeader(row: Row.HeadingRow, onClick: () -> Unit, onLongClick: () -> Unit) {
    val done = row.progress.total > 0 && row.progress.read == row.progress.total
    Column(
        Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.secondaryContainer)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                row.heading.text,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.weight(1f),
            )
            Text(
                if (done) "✓ ${row.progress.total}" else "${row.progress.read}/${row.progress.total}",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
            )
            Icon(
                if (row.collapsed) Icons.Default.ExpandMore else Icons.Default.ExpandLess,
                if (row.collapsed) "Expand" else "Collapse",
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.padding(start = 4.dp),
            )
        }
        if (!row.collapsed) row.heading.notes.forEach {
            LinkifiedText(it, color = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.padding(top = 4.dp, end = 8.dp))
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
            .padding(start = 16.dp, end = 8.dp, top = 14.dp, bottom = 4.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                row.heading.text,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary,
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
        HorizontalDivider(Modifier.padding(top = 6.dp, end = 8.dp), color = MaterialTheme.colorScheme.primary.copy(alpha = 0.3f))
    }
}

@Composable
private fun GroupHeader(row: Row.GroupRow, onToggleCollapse: () -> Unit, onToggleAll: () -> Unit) {
    val state = when (row.progress.read) {
        0 -> ToggleableState.Off
        row.progress.total -> ToggleableState.On
        else -> ToggleableState.Indeterminate
    }
    Column(
        Modifier
            .fillMaxWidth()
            .padding(start = 8.dp, end = 8.dp, top = 6.dp)
            .background(MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.5f), MaterialTheme.shapes.small)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TriStateCheckbox(state = state, onClick = onToggleAll)
            Column(
                Modifier
                    .weight(1f)
                    .combinedClickable(onClick = onToggleCollapse)
                    .padding(vertical = 10.dp)
            ) {
                Text(row.group.label, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(
                    "${row.progress.read} of ${row.progress.total} issues read",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = onToggleCollapse) {
                Icon(
                    if (row.collapsed) Icons.Default.ExpandMore else Icons.Default.ExpandLess,
                    if (row.collapsed) "Expand" else "Collapse",
                )
            }
        }
        row.group.notes.forEach { LinkifiedText(it, modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp)) }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ItemRowView(row: Row.ItemRow, onToggle: () -> Unit, onLongClick: () -> Unit) {
    val inGroup = row.member >= 0
    val highlight = if (row.upNext) MaterialTheme.colorScheme.primaryContainer else Color.Transparent
    Row(
        Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .background(highlight)
            .combinedClickable(onClick = onToggle, onLongClick = onLongClick)
            .padding(start = if (inGroup) 8.dp else 4.dp, end = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (inGroup) {
            Box(
                Modifier
                    .padding(start = 20.dp, end = 4.dp)
                    .width(3.dp)
                    .fillMaxHeight()
                    .background(MaterialTheme.colorScheme.tertiary.copy(alpha = 0.5f))
            )
        }
        Checkbox(checked = row.read, onCheckedChange = { onToggle() })
        Column(Modifier.weight(1f).padding(vertical = 10.dp)) {
            Text(
                row.item.title,
                style = MaterialTheme.typography.bodyLarge,
                color = if (row.read) MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                else MaterialTheme.colorScheme.onSurface,
            )
            if (row.upNext) {
                Text(
                    "UP NEXT",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
            row.item.notes.forEach { LinkifiedText(it, modifier = Modifier.padding(top = 2.dp)) }
        }
    }
}
