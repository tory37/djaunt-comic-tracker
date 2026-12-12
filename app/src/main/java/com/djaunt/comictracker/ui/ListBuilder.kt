package com.djaunt.comictracker.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.djaunt.comictracker.ComicTrackerApp
import com.djaunt.comictracker.data.AppState
import com.djaunt.comictracker.data.BuiltInLists
import com.djaunt.comictracker.data.Repository
import com.djaunt.comictracker.model.DcLinks
import com.djaunt.comictracker.model.Entry
import com.djaunt.comictracker.model.Group
import com.djaunt.comictracker.model.Heading
import com.djaunt.comictracker.model.Item
import com.djaunt.comictracker.model.Link
import com.djaunt.comictracker.model.ListFormat
import com.djaunt.comictracker.model.ReadingList
import com.djaunt.comictracker.ui.theme.Comic
import com.djaunt.comictracker.ui.theme.ComicAlertDialog
import com.djaunt.comictracker.ui.theme.ComicMenu
import com.djaunt.comictracker.ui.theme.ComicTag
import com.djaunt.comictracker.ui.theme.comicFieldColors
import kotlinx.coroutines.delay
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong

/** A line of a list in the builder. A [RowKind.GroupComic] belongs to the group above it. */
data class BuilderRow(val id: Long, val kind: RowKind, val text: String, val notes: List<String> = emptyList())

enum class RowKind { Section, Subsection, Comic, Group, GroupComic, Link }

/** Converting between the builder's rows and a [ReadingList]. */
object BuilderRows {
    private val ids = AtomicLong()
    fun nextId() = ids.incrementAndGet()

    fun from(list: ReadingList): List<BuilderRow> = buildList {
        list.links.forEach { add(BuilderRow(nextId(), RowKind.Link, it.ref, it.notes)) }
        for (e in list.entries) when (e) {
            is Heading -> add(BuilderRow(nextId(), if (e.level <= 2) RowKind.Section else RowKind.Subsection, e.text, e.notes))
            is Item -> add(BuilderRow(nextId(), RowKind.Comic, e.title, e.notes))
            is Group -> {
                add(BuilderRow(nextId(), RowKind.Group, e.label, e.notes))
                e.items.forEach { add(BuilderRow(nextId(), RowKind.GroupComic, it.title, it.notes)) }
            }
        }
    }

    fun toList(title: String, notes: List<String>, rows: List<BuilderRow>): ReadingList {
        val entries = mutableListOf<Entry>()
        val links = mutableListOf<Link>()
        var group: Pair<BuilderRow, MutableList<Item>>? = null
        fun close() {
            group?.let { (g, items) -> entries += Group(g.text.trim(), g.notes, items.toList()) }
            group = null
        }
        fun items(r: BuilderRow): List<Item> {
            val titles = ListFormat.expand(ListFormat.safeTitle(r.text))
            return titles.mapIndexed { i, t -> Item(ListFormat.keyFor(t), t, if (i == titles.lastIndex) r.notes else emptyList()) }
        }
        for (r in rows) when (r.kind) {
            RowKind.Link -> links += Link(r.text.trim(), r.notes)
            RowKind.Section, RowKind.Subsection -> {
                close(); entries += Heading(if (r.kind == RowKind.Section) 2 else 3, r.text.trim(), r.notes)
            }
            RowKind.Group -> { close(); group = r to mutableListOf() }
            RowKind.GroupComic -> group?.second?.addAll(items(r)) ?: entries.addAll(items(r))
            RowKind.Comic -> { close(); entries += items(r) }
        }
        close()
        return ReadingList(title.trim().ifEmpty { "Untitled list" }, notes, entries, links)
    }
}

/** Where an add goes: after the row at [after], or at the end when null. */
private data class AddAt(val after: Int?)

/**
 * The builder: a list as rows to tap and edit, move and delete, with buttons to add comics (found
 * with DC Universe Infinite's search, or typed), sections, groups and, for a super list, lists.
 */
@Composable
fun ListBuilder(
    repo: Repository,
    state: AppState,
    selfId: String?,
    superList: Boolean,
    rows: List<BuilderRow>,
    onRowsChange: (List<BuilderRow>) -> Unit,
    header: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    var editing by remember { mutableStateOf<Int?>(null) }
    var addComic by remember { mutableStateOf<AddAt?>(null) }
    var addList by remember { mutableStateOf(false) }

    fun insert(new: List<BuilderRow>, at: AddAt?) {
        val i = at?.after?.let { it + 1 } ?: rows.size
        onRowsChange(rows.toMutableList().apply { addAll(i.coerceIn(0, size), new) })
    }
    /** A comic added after a group, or one of its comics, joins the group. */
    fun comicKindAt(at: AddAt?): RowKind {
        val prev = (at?.after ?: rows.lastIndex).let { rows.getOrNull(it) }
        return if (prev?.kind == RowKind.Group || prev?.kind == RowKind.GroupComic) RowKind.GroupComic else RowKind.Comic
    }

    Column(modifier) {
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(bottom = 16.dp),
        ) {
            item(key = "header") { header() }
            if (rows.isEmpty()) item(key = "empty") {
                Text(
                    if (superList) "No lists yet. Add the lists to read, in order: each keeps its own progress, and this one adds them up."
                    else "No comics yet. Add them one at a time, search DC Universe Infinite, or type a run like “Batman (2016) #1-12”.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 24.dp, horizontal = 4.dp),
                )
            }
            itemsIndexed(rows, key = { _, r -> r.id }) { i, r ->
                RowLine(
                    repo = repo,
                    state = state,
                    row = r,
                    onClick = { editing = i },
                    onMove = { d ->
                        val j = i + d
                        if (j in rows.indices) onRowsChange(rows.toMutableList().apply { add(j, removeAt(i)) })
                    },
                    canUp = i > 0,
                    canDown = i < rows.lastIndex,
                    onAddBelow = if (r.kind == RowKind.Link) ({ addList = true }) else ({ addComic = AddAt(i) }),
                    onDelete = { onRowsChange(rows.toMutableList().apply { removeAt(i) }) },
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
        }
        // The add buttons.
        Row(
            Modifier.fillMaxWidth().padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (superList) {
                AddButton("+ LIST", Modifier.weight(1f)) { addList = true }
            } else {
                AddButton("+ COMIC", Modifier.weight(1f)) { addComic = AddAt(null) }
                AddButton("+ SECTION", Modifier.weight(1f)) {
                    insert(listOf(BuilderRow(BuilderRows.nextId(), RowKind.Section, "New section")), null)
                    editing = rows.size
                }
                AddButton("+ GROUP", Modifier.weight(1f)) {
                    insert(listOf(BuilderRow(BuilderRows.nextId(), RowKind.Group, "New event reading order")), null)
                    editing = rows.size
                }
            }
        }
    }

    editing?.let { i ->
        rows.getOrNull(i)?.let { r ->
            EditRowDialog(
                row = r,
                title = if (r.kind == RowKind.Link) listName(repo, state, r.text) else null,
                onDismiss = { editing = null },
                onSave = { updated ->
                    onRowsChange(rows.toMutableList().apply { set(i, updated) })
                    editing = null
                },
            )
        } ?: run { editing = null }
    }

    addComic?.let { at ->
        var after by remember(at) { mutableStateOf(at.after) }
        AddComicDialog(
            onAdd = { title ->
                val kind = comicKindAt(AddAt(after))
                insert(listOf(BuilderRow(BuilderRows.nextId(), kind, title)), AddAt(after))
                // The next one goes after it, so a run of adds stays in order.
                after = (after ?: (rows.size - 1)) + 1
            },
            onDismiss = { addComic = null },
        )
    }

    if (addList) {
        AddListDialog(
            repo = repo,
            state = state,
            selfId = selfId,
            already = rows.filter { it.kind == RowKind.Link }.map { it.text }.toSet(),
            onPick = { ref ->
                insert(listOf(BuilderRow(BuilderRows.nextId(), RowKind.Link, ref)), null)
                addList = false
            },
            onDismiss = { addList = false },
        )
    }
}

@Composable
private fun AddButton(text: String, modifier: Modifier, onClick: () -> Unit) {
    com.djaunt.comictracker.ui.theme.ComicButton(onClick = onClick, modifier = modifier) {
        Text(text, maxLines = 1)
    }
}

/** A list a link names, by title. */
fun listName(repo: Repository, state: AppState, ref: String): String? =
    com.djaunt.comictracker.data.SuperLists.resolve(state.lists, ref)?.let { repo.parsed(it).title }

@Composable
private fun RowLine(
    repo: Repository,
    state: AppState,
    row: BuilderRow,
    onClick: () -> Unit,
    onMove: (Int) -> Unit,
    canUp: Boolean,
    canDown: Boolean,
    onAddBelow: () -> Unit,
    onDelete: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val indent = when (row.kind) {
        RowKind.Subsection -> 10.dp
        RowKind.GroupComic -> 22.dp
        else -> 0.dp
    }
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(start = 4.dp + indent, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            when (row.kind) {
                RowKind.Section, RowKind.Subsection -> Text(
                    row.text.uppercase(),
                    style = if (row.kind == RowKind.Section) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                RowKind.Group -> Row(verticalAlignment = Alignment.CenterVertically) {
                    ComicTag("GROUP")
                    Spacer(Modifier.width(6.dp))
                    Text(row.text, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                RowKind.Link -> {
                    val name = listName(repo, state, row.text)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ComicTag("LIST", color = Comic.eraColor(row.text) ?: Comic.colors.accent, contentColor = Comic.colors.onAccent)
                        Spacer(Modifier.width(6.dp))
                        Text(
                            name ?: linkTitle(context, row.text),
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (name == null) Text(
                        if (row.text in BuiltInLists.ids) "From the library: added when you save" else "Not on this phone",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                else -> Text(row.text, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            row.notes.firstOrNull()?.let {
                Text(
                    if (row.notes.size > 1) "$it  (+${row.notes.size - 1})" else it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Box {
            IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, "Line options") }
            ComicMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(text = { Text("Edit") }, onClick = { menu = false; onClick() })
                if (canUp) DropdownMenuItem(text = { Text("Move up") }, onClick = { menu = false; onMove(-1) })
                if (canDown) DropdownMenuItem(text = { Text("Move down") }, onClick = { menu = false; onMove(1) })
                DropdownMenuItem(
                    text = { Text(if (row.kind == RowKind.Link) "Add a list" else "Add comics below") },
                    onClick = { menu = false; onAddBelow() },
                )
                DropdownMenuItem(text = { Text("Delete") }, onClick = { menu = false; onDelete() })
            }
        }
    }
}

@Composable
private fun EditRowDialog(row: BuilderRow, title: String?, onDismiss: () -> Unit, onSave: (BuilderRow) -> Unit) {
    var text by remember(row.id) { mutableStateOf(row.text) }
    var notes by remember(row.id) { mutableStateOf(row.notes.joinToString("\n")) }
    var kind by remember(row.id) { mutableStateOf(row.kind) }
    ComicAlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                when (row.kind) {
                    RowKind.Section, RowKind.Subsection -> "Section"
                    RowKind.Group -> "Group"
                    RowKind.Link -> title ?: "List"
                    else -> "Comic"
                }
            )
        },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (row.kind != RowKind.Link) {
                    OutlinedTextField(
                        value = text,
                        onValueChange = { text = it },
                        label = {
                            Text(
                                when (row.kind) {
                                    RowKind.Comic, RowKind.GroupComic -> "Comic, e.g. Batman (2016) #1 or #1-12"
                                    RowKind.Group -> "Name, e.g. Night of the Owls"
                                    else -> "Name"
                                }
                            )
                        },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                        colors = comicFieldColors(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (row.kind == RowKind.Section || row.kind == RowKind.Subsection) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp)) {
                        TextButton(onClick = { kind = RowKind.Section }) {
                            Text((if (kind == RowKind.Section) "● " else "○ ") + "Section")
                        }
                        TextButton(onClick = { kind = RowKind.Subsection }) {
                            Text((if (kind == RowKind.Subsection) "● " else "○ ") + "Subsection")
                        }
                    }
                }
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Notes, one per line (optional)") },
                    supportingText = {
                        if (row.kind == RowKind.Comic || row.kind == RowKind.GroupComic) {
                            Text("To list the issues a book collects: “In order: Batman #1 → Nightwing #1”")
                        }
                    },
                    minLines = 3,
                    colors = comicFieldColors(),
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = row.kind == RowKind.Link || text.isNotBlank(),
                onClick = {
                    onSave(row.copy(kind = kind, text = text.trim(), notes = notes.lines().map { it.trim() }.filter { it.isNotEmpty() }))
                },
            ) { Text("Done") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

private val printedFormat = DateTimeFormatter.ofPattern("MMM yyyy", Locale.US)

/**
 * Adding comics: type one (or a run, "#1-12") and add it, or pick from what DC Universe
 * Infinite's search finds as you type. Stays open to add several in a row.
 */
@Composable
private fun AddComicDialog(onAdd: (String) -> Unit, onDismiss: () -> Unit) {
    val app = LocalContext.current.applicationContext as? ComicTrackerApp
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<DcLinks.Candidate>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }
    var searched by remember { mutableStateOf("") }
    var added by remember { mutableStateOf(listOf<String>()) }

    LaunchedEffect(query) {
        val q = query.trim()
        if (q.length < 3 || app == null) { results = emptyList(); searching = false; return@LaunchedEffect }
        delay(600) // Wait for a pause in typing: DC's search is asked at most once a second.
        searching = true
        // "Batman #1-12": search for the series.
        results = app.dcSearch.suggest(q.replace(Regex("""\s*[-–]\s*#?\d+$"""), ""))
        searched = q
        searching = false
    }
    fun add(title: String) {
        onAdd(title)
        added = added + title
    }

    ComicAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add comics") },
        text = {
            Column {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text("Search, or type e.g. Batman (2016) #1-12") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { if (query.isNotBlank()) { add(query.trim()); query = "" } }),
                    colors = comicFieldColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (query.isNotBlank()) {
                    TextButton(onClick = { add(query.trim()); query = "" }) {
                        Text("Add “${query.trim()}” as typed", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                Column(Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState())) {
                    if (searching) Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                        Text("Searching DC Universe Infinite…", style = MaterialTheme.typography.labelMedium)
                    } else if (results.isNotEmpty()) {
                        Text(
                            "ON DC UNIVERSE INFINITE",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 4.dp, bottom = 2.dp),
                        )
                    } else if (searched.isNotEmpty() && searched == query.trim()) {
                        Text(
                            "Nothing found on DC Universe Infinite (or you're offline). You can still add it as typed.",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 6.dp),
                        )
                    }
                    for (c in results) {
                        val title = c.listTitle
                        val done = title in added
                        Row(
                            Modifier.fillMaxWidth().clickable { add(title) }.padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(title, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                c.printed?.let {
                                    Text(it.format(printedFormat), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            if (done) Icon(Icons.Default.Check, "Added", tint = Comic.colors.green)
                        }
                    }
                    if (added.isNotEmpty()) {
                        Text(
                            "Added ${added.size}: ${added.takeLast(3).joinToString(", ")}",
                            style = MaterialTheme.typography.labelMedium,
                            color = Comic.colors.green,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 6.dp),
                        )
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } },
    )
}

/** Picking a list for a super list: one of yours, or one from the library (added when the super list is saved). */
@Composable
private fun AddListDialog(
    repo: Repository,
    state: AppState,
    selfId: String?,
    already: Set<String>,
    onPick: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    // A built-in list is linked by its built-in id, so the link works on every phone.
    val yours = state.lists.filter { it.id != selfId }.map { (it.builtIn ?: it.id) to repo.parsed(it).title }
    val library = BuiltInLists.ids.filter { b -> state.lists.none { it.builtIn == b } }.map { it to linkTitle(context, it) }
    ComicAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add a list") },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                if (yours.isNotEmpty()) Text("YOUR LISTS", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                for ((ref, title) in yours) PickLine(title, ref in already) { onPick(ref) }
                if (library.isNotEmpty()) Text(
                    "FROM THE LIBRARY",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 10.dp),
                )
                for ((ref, title) in library) PickLine(title, ref in already) { onPick(ref) }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun PickLine(title: String, added: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        if (added) Text("already in", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
