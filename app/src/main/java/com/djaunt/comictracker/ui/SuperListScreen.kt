package com.djaunt.comictracker.ui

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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.djaunt.comictracker.data.AppState
import com.djaunt.comictracker.data.BuiltInLists
import com.djaunt.comictracker.data.Repository
import com.djaunt.comictracker.data.StoredList
import com.djaunt.comictracker.data.SuperLists
import com.djaunt.comictracker.model.Item
import com.djaunt.comictracker.model.ListJson
import com.djaunt.comictracker.model.ReadingList
import com.djaunt.comictracker.ui.theme.Callout
import com.djaunt.comictracker.ui.theme.Comic
import com.djaunt.comictracker.ui.theme.ComicBadge
import com.djaunt.comictracker.ui.theme.ComicButton
import com.djaunt.comictracker.ui.theme.ComicMenu
import com.djaunt.comictracker.ui.theme.ComicPanel
import com.djaunt.comictracker.ui.theme.ComicProgressBar
import com.djaunt.comictracker.ui.theme.ComicTitle
import com.djaunt.comictracker.ui.theme.ComicTopBar
import com.djaunt.comictracker.ui.theme.comicPage

/** One list of a super list, and how far along it is. [stored] is null if it isn't on this phone. */
data class Member(
    val ref: String,
    val notes: List<String>,
    val stored: StoredList?,
    val list: ReadingList?,
    val progress: Progress,
    /** The next comic to read in it, and the list it's in (a member of a member, for a super list in a super list). */
    val next: Pair<StoredList, Item>?,
)

/** The lists [list] links to, in order, with their progress. Super lists inside it count their own members. */
fun superMembers(repo: Repository, state: AppState, list: ReadingList, seen: Set<String> = emptySet()): List<Member> =
    list.links.map { link ->
        val stored = SuperLists.resolve(state.lists, link.ref)?.takeIf { it.id !in seen }
        val parsed = stored?.let(repo::parsed)
        when {
            stored == null || parsed == null -> Member(link.ref, link.notes, null, null, Progress(0, 0), null)
            parsed.isSuperList -> {
                val inner = superMembers(repo, state, parsed, seen + stored.id)
                Member(link.ref, link.notes, stored, parsed, superProgress(inner), inner.firstNotNullOfOrNull { it.next })
            }
            else -> {
                val read = state.progress[stored.id].orEmpty()
                Member(link.ref, link.notes, stored, parsed, parsed.progress(read), parsed.upNext(read)?.let { stored to it })
            }
        }
    }

fun superProgress(members: List<Member>) = Progress(members.sumOf { it.progress.read }, members.sumOf { it.progress.total })

/** The list a link names, for showing a missing list: a built-in list's title from the library. */
fun linkTitle(context: android.content.Context, ref: String): String =
    if (ref in BuiltInLists.ids) runCatching { com.djaunt.comictracker.model.ListFormat.parse(BuiltInLists.read(context, ref)).title }.getOrDefault(ref)
    else ref

/**
 * A super list: the lists it's made of in reading order, each with its progress, and what's up
 * next across all of them. Its lists open as themselves, so progress is the same in both places.
 */
@Composable
fun SuperListScreen(
    repo: Repository,
    listId: String,
    onBack: () -> Unit,
    onOpen: (String) -> Unit,
    onOpenAt: (listId: String, key: String) -> Unit,
    onEdit: () -> Unit,
) {
    val state by repo.state.collectAsStateWithLifecycle()
    val stored = state.lists.firstOrNull { it.id == listId }
    if (stored == null) {
        // Deleted, e.g. by a sync.
        LaunchedEffect(Unit) { onBack() }
        return
    }
    val list = repo.parsed(stored)
    val members = remember(state, stored) { superMembers(repo, state, list, setOf(stored.id)) }
    val total = superProgress(members)
    val next = members.firstNotNullOfOrNull { m -> m.next?.let { m to it } }
    val context = LocalContext.current
    var menu by remember { mutableStateOf(false) }

    Scaffold(
        modifier = Modifier.comicPage(),
        containerColor = Color.Transparent,
        topBar = {
            ComicTopBar(
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                title = { ComicTitle(list.title, style = MaterialTheme.typography.headlineSmall) },
                actions = {
                    Box {
                        IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, "More") }
                        ComicMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            DropdownMenuItem(text = { Text("Edit") }, onClick = { menu = false; onEdit() })
                            DropdownMenuItem(text = { Text("Share as text") }, onClick = {
                                menu = false; shareText(context, list.title, stored.text)
                            })
                            DropdownMenuItem(text = { Text("Share as JSON") }, onClick = {
                                menu = false; shareText(context, list.title, ListJson.write(list))
                            })
                        }
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 14.dp, end = 12.dp, top = 16.dp, bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(key = "head") {
                ComicPanel(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        list.notes.firstOrNull()?.let {
                            Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.height(10.dp))
                        }
                        ComicProgressBar(total.fraction, Modifier.padding(bottom = 6.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "${total.read} of ${total.total} read · ${members.size} lists",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f),
                            )
                            Text("${total.percent}%", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
                        }
                        if (next != null) {
                            val at = next.second
                            Spacer(Modifier.height(10.dp))
                            Callout(Modifier.fillMaxWidth()) {
                                Column {
                                    Text(
                                        "UP NEXT · ${(at.first.let(repo::parsed).title).uppercase()}",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                    Text(at.second.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Bold)
                                    Spacer(Modifier.height(8.dp))
                                    ComicButton(onClick = { onOpenAt(at.first.id, at.second.key) }) { Text("CONTINUE") }
                                }
                            }
                        } else if (members.isNotEmpty() && members.all { it.stored != null }) {
                            Spacer(Modifier.height(10.dp))
                            Text("All read!", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
            itemsIndexed(members, key = { i, m -> "$i:${m.ref}" }) { i, m ->
                MemberCard(i + 1, m, onOpen = { m.stored?.let { onOpen(it.id) } }, onAdd = {
                    repo.addFromLibrary(m.ref)
                })
            }
            if (members.isEmpty()) item(key = "empty") {
                Callout(Modifier.fillMaxWidth()) {
                    Text("No lists in it yet. Tap ⋮ → Edit to add some.", style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
    }
}

@Composable
private fun MemberCard(number: Int, m: Member, onOpen: () -> Unit, onAdd: () -> Unit) {
    val c = Comic.colors
    val era = Comic.eraColor(m.stored?.builtIn ?: m.ref) ?: c.accent
    val context = LocalContext.current
    val done = m.stored != null && m.progress.total > 0 && m.next == null
    ComicPanel(Modifier.fillMaxWidth(), stripe = era, onClick = if (m.stored != null) onOpen else null) {
        Row(Modifier.padding(start = 19.dp, end = 14.dp, top = 12.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            ComicBadge(Modifier.size(40.dp), color = if (done) c.green else era) {
                if (done) Icon(Icons.Default.Check, "Read", tint = Color.White, modifier = Modifier.size(24.dp))
                else Text("$number", style = MaterialTheme.typography.titleLarge, color = Color.White)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    m.list?.title ?: linkTitle(context, m.ref),
                    style = MaterialTheme.typography.headlineSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                m.notes.firstOrNull()?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                if (m.stored == null) {
                    Spacer(Modifier.height(6.dp))
                    if (m.ref in BuiltInLists.ids) {
                        ComicButton(onClick = onAdd) { Text("ADD TO YOUR LISTS") }
                    } else {
                        Text("This list isn't on this phone.", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.error)
                    }
                } else {
                    ComicProgressBar(m.progress.fraction, Modifier.padding(top = 6.dp, bottom = 2.dp), height = 6.dp, fill = era)
                    Text(
                        when {
                            m.progress.total == 0 -> "Empty"
                            done -> "All ${m.progress.total} read"
                            m.progress.read == 0 -> "${m.progress.total} to read"
                            else -> "${m.progress.read} of ${m.progress.total} read · ${m.progress.percent}%"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}
