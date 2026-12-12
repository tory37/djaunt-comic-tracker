package com.djaunt.comictracker.ui

import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.djaunt.comictracker.data.BuiltInLists
import com.djaunt.comictracker.data.Repository
import com.djaunt.comictracker.model.Issues
import com.djaunt.comictracker.model.ListFormat
import com.djaunt.comictracker.model.ListJson
import com.djaunt.comictracker.model.Optional
import com.djaunt.comictracker.ui.theme.Callout
import com.djaunt.comictracker.ui.theme.Comic
import com.djaunt.comictracker.ui.theme.ComicButton
import com.djaunt.comictracker.ui.theme.ComicPanel
import com.djaunt.comictracker.ui.theme.ComicTag
import com.djaunt.comictracker.ui.theme.ComicTitle
import com.djaunt.comictracker.ui.theme.ComicTopBar
import com.djaunt.comictracker.ui.theme.comicPage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** A list in the library, as shown on its card. */
private data class Entry(
    val id: String,
    val title: String,
    val blurb: String?,
    /** "6 eras" for a super list, "255 weeks" for a list. */
    val size: String,
    val issues: Int,
    /** The titles of the lists a super list is made of. */
    val parts: List<String>,
)

private fun entries(context: Context): Map<String, Entry> {
    val parsed = BuiltInLists.ids.associateWith { ListFormat.parse(BuiltInLists.read(context, it)) }
    fun issues(id: String): Int = parsed.getValue(id).let { l ->
        if (l.isSuperList) l.links.sumOf { if (it.ref in parsed && it.ref != id) issues(it.ref) else 0 }
        else Optional.mainItems(l).sumOf { Issues.of(it).size }
    }
    return parsed.mapValues { (id, l) ->
        Entry(
            id = id,
            title = l.title,
            blurb = l.notes.firstOrNull(),
            size = if (l.isSuperList) "${l.links.size} lists" else "${Optional.mainItems(l).size} lines",
            issues = issues(id),
            parts = l.links.mapNotNull { parsed[it.ref]?.title },
        )
    }
}

/**
 * The library: the reading orders that come with the app, on shelves, to add to your lists. On a
 * new phone it's the welcome screen. Making your own list or importing one starts here too.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LibraryScreen(
    repo: Repository,
    welcome: Boolean,
    onBack: () -> Unit,
    onOpen: (String) -> Unit,
    onNew: (superList: Boolean) -> Unit,
    /** Opens Sync & backup, to bring back lists from another phone (on the welcome screen). */
    onSync: (() -> Unit)? = null,
) {
    val state by repo.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val catalog by produceState<Map<String, Entry>?>(null) { value = withContext(Dispatchers.Default) { entries(context) } }
    val import = rememberListImporter(repo, onImported = onOpen, onError = { scope.launch { snackbar.showSnackbar(it) } })

    Scaffold(
        modifier = Modifier.comicPage(),
        containerColor = Color.Transparent,
        topBar = {
            ComicTopBar(
                navigationIcon = {
                    if (!welcome) IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
                },
                title = { ComicTitle(if (welcome) "Welcome" else "Library", style = MaterialTheme.typography.headlineSmall) },
                actions = {
                    if (welcome) TextButton(onClick = onBack) {
                        Text(if (state.lists.isEmpty()) "SKIP" else "DONE", color = Comic.colors.onMasthead)
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 14.dp, end = 12.dp, top = 16.dp, bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(key = "intro") {
                Callout(Modifier.fillMaxWidth()) {
                    Text(
                        if (welcome) "Pick a reading order to start with. Every comic in the order it came out, ready to tick off. You can add more, or make your own, any time."
                        else "Reading orders to add to your lists. Adding one again after deleting it starts it fresh.",
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }
                if (welcome && onSync != null) {
                    TextButton(onClick = onSync, modifier = Modifier.padding(top = 4.dp)) {
                        Text("Used Comic Tracker before? Bring your lists back with Sync & backup")
                    }
                }
            }
            for (shelf in BuiltInLists.shelves) {
                item(key = "shelf:${shelf.title}") {
                    Column(Modifier.padding(top = 10.dp, start = 2.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            ComicTag(shelf.publisher, color = Comic.colors.accent, contentColor = Comic.colors.onAccent)
                            Spacer(Modifier.width(8.dp))
                            Text(shelf.title.uppercase(), style = MaterialTheme.typography.headlineSmall)
                        }
                        Text(shelf.blurb, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                items(shelf.ids, key = { "${shelf.title}:$it" }) { id ->
                    val entry = catalog?.get(id)
                    val have = state.lists.firstOrNull { it.builtIn == id }
                    LibraryCard(
                        id = id,
                        entry = entry,
                        featured = id in BuiltInLists.superLists,
                        added = have != null,
                        onAdd = {
                            val before = state.lists.size
                            val listId = repo.addFromLibrary(id)
                            val added = repo.state.value.lists.size - before
                            scope.launch {
                                snackbar.showSnackbar(
                                    if (added > 1) "Added ${entry?.title ?: id} and ${added - 1} lists in it" else "Added ${entry?.title ?: id}"
                                )
                            }
                            if (welcome && id in BuiltInLists.superLists) onOpen(listId)
                        },
                        onOpen = { have?.let { onOpen(it.id) } },
                    )
                }
            }
            item(key = "own") {
                Column(Modifier.padding(top = 14.dp, start = 2.dp)) {
                    Text("MAKE YOUR OWN", style = MaterialTheme.typography.headlineSmall)
                    Text(
                        "Any reading order you like: add comics one by one with DC Universe Infinite's search, type or paste a list, or bring one in as a file.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(10.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        ComicButton(onClick = { onNew(false) }) {
                            Icon(Icons.Default.Add, null, Modifier.size(18.dp)); Text(" NEW LIST")
                        }
                        ComicButton(onClick = { onNew(true) }, color = Comic.colors.panel, contentColor = MaterialTheme.colorScheme.onSurface) {
                            Text("NEW SUPER LIST")
                        }
                        ComicButton(onClick = import, color = Comic.colors.panel, contentColor = MaterialTheme.colorScheme.onSurface) {
                            Text("IMPORT FILE")
                        }
                    }
                    Text(
                        "A super list is made of other lists, read one after another, like DC Prime Continuity. Import takes the app's text format or JSON.",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LibraryCard(id: String, entry: Entry?, featured: Boolean, added: Boolean, onAdd: () -> Unit, onOpen: () -> Unit) {
    val c = Comic.colors
    val era = Comic.eraColor(id) ?: c.accent
    ComicPanel(
        Modifier.fillMaxWidth(),
        stripe = era,
        color = if (featured) c.highlight else c.panel,
        shadow = if (featured) 5.dp else 3.dp,
        onClick = if (added) onOpen else onAdd,
    ) {
        Column(Modifier.padding(start = 19.dp, end = 14.dp, top = 12.dp, bottom = 14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    if (featured) Text("START HERE", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                    Text(
                        entry?.title ?: id,
                        style = if (featured) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.headlineSmall,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (entry != null) Text(
                        "${entry.size} · ${"%,d".format(entry.issues)} issues",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.width(8.dp))
                if (added) {
                    ComicButton(onClick = onOpen, color = c.green, contentColor = Color.White) {
                        Icon(Icons.Default.Check, null, Modifier.size(18.dp)); Text(" OPEN")
                    }
                } else {
                    ComicButton(onClick = onAdd) {
                        Icon(Icons.Default.Add, null, Modifier.size(18.dp)); Text(" ADD")
                    }
                }
            }
            entry?.blurb?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = if (featured) 4 else 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
            if (entry != null && entry.parts.isNotEmpty()) {
                FlowRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    entry.parts.forEach { ComicTag(it) }
                }
            }
        }
    }
}

/**
 * Opens a file picker and adds the list in the file: the app's text format, or JSON (see
 * [ListJson]). Returns what starts it.
 */
@Composable
fun rememberListImporter(repo: Repository, onImported: (String) -> Unit, onError: (String) -> Unit): () -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val text = withContext(Dispatchers.IO) {
                runCatching { context.contentResolver.openInputStream(uri)!!.bufferedReader().use { it.readText() } }
            }.getOrNull()
            if (text.isNullOrBlank()) {
                onError("Couldn't read that file")
                return@launch
            }
            val name = uri.lastPathSegment?.substringAfterLast('/')?.substringBeforeLast('.') ?: "Imported list"
            val full = runCatching { importedText(text, name) }
            full.onSuccess { onImported(repo.saveList(null, it)) }.onFailure { onError(it.message ?: "That file isn't a list") }
        }
    }
    return { launcher.launch(arrayOf("text/*", "application/json", "application/octet-stream")) }
}

/** A file's list in the text format: JSON is converted, text without a title gets [name]. */
fun importedText(text: String, name: String): String {
    val t = text.trimStart('﻿').trim()
    if (t.startsWith("{") || t.startsWith("[")) return ListJson.toText(t, name)
    return if (ListFormat.splitTitle(t).first.isEmpty()) ListFormat.joinTitle(name, t) else t + "\n"
}
