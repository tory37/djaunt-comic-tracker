package com.djaunt.comictracker.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.djaunt.comictracker.data.Repository
import com.djaunt.comictracker.model.Issues
import com.djaunt.comictracker.model.Search
import com.djaunt.comictracker.ui.theme.Callout
import com.djaunt.comictracker.ui.theme.Comic
import com.djaunt.comictracker.ui.theme.ComicCheckbox
import com.djaunt.comictracker.ui.theme.ComicPanel
import com.djaunt.comictracker.ui.theme.ComicTag
import com.djaunt.comictracker.ui.theme.ComicTopBar
import com.djaunt.comictracker.ui.theme.comicPage

/** Finds a comic in every list, down to the single issues of each week, and opens the list there. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(
    repo: Repository,
    onBack: () -> Unit,
    onOpen: (listId: String, itemKey: String) -> Unit,
    initialQuery: String = "",
) {
    val state by repo.state.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf(initialQuery) }
    val index = remember(state.lists) { Search.Index(state.lists.map { it.id to repo.parsed(it) }) }
    val hits = remember(index, query) { index.find(query, LIMIT) }
    val titles = remember(state.lists) { state.lists.associate { it.id to repo.parsed(it).title } }
    val builtIns = remember(state.lists) { state.lists.associate { it.id to it.builtIn } }
    val order = remember(state.lists) { state.lists.withIndex().associate { it.value.id to it.index } }
    // Exact matches first, then the rest; each list's hits together, in the lists' order.
    val grouped = remember(hits) {
        hits.groupBy { it.listId }.toList().sortedWith(
            compareByDescending<Pair<String, List<Search.Hit>>> { (_, h) -> h.any { it.exact } }.thenBy { order[it.first] ?: 0 }
        )
    }

    Scaffold(
        modifier = Modifier.comicPage(),
        containerColor = Color.Transparent,
        topBar = {
            ComicTopBar(
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                title = { MastheadSearchField(query, { query = it }, "Search every list") },
                actions = {
                    if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Default.Close, "Clear") }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 12.dp, end = 10.dp, top = 14.dp, bottom = 40.dp),
        ) {
            when {
                Search.normalize(query).length < 2 -> item(key = "hint") {
                    Callout(Modifier.fillMaxWidth()) {
                        Text(
                            "Find any comic in any list, down to single issues: try “Batman 50”, “Doomsday Clock” " +
                                "or “Nightwing”. Tap one to open its list at that week.",
                            style = MaterialTheme.typography.bodyLarge,
                        )
                    }
                }
                hits.isEmpty() -> item(key = "none") {
                    Text("Nothing matches “$query”.", Modifier.padding(12.dp), style = MaterialTheme.typography.bodyLarge)
                }
                else -> {
                    if (hits.size >= LIMIT) item(key = "more") {
                        Text(
                            "Showing the first $LIMIT. Add more to the search to narrow it down.",
                            Modifier.padding(start = 4.dp, bottom = 8.dp),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    for ((listId, listHits) in grouped) {
                        item(key = "list:$listId") {
                            val era = Comic.eraColor(builtIns[listId]) ?: Comic.colors.accent
                            Row(Modifier.padding(top = 10.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.padding(end = 8.dp).background(era).padding(horizontal = 3.dp, vertical = 9.dp))
                                Text(
                                    (titles[listId] ?: "").uppercase(),
                                    style = MaterialTheme.typography.titleMedium,
                                    modifier = Modifier.weight(1f),
                                )
                                ComicTag("${listHits.size}")
                            }
                        }
                        item(key = "hits:$listId") {
                            val read = state.progress[listId].orEmpty()
                            ComicPanel(Modifier.fillMaxWidth(), shadow = 2.dp) {
                                listHits.forEachIndexed { i, hit ->
                                    if (i > 0) HorizontalDivider(color = Comic.colors.ink)
                                    HitRow(
                                        hit,
                                        read = if (hit.issue != null) Issues.isRead(hit.item, hit.issue, read)
                                        else Issues.lineReadAt(hit.item, read) != null,
                                        onClick = { onOpen(listId, hit.item.key) },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private const val LIMIT = 300

@Composable
private fun HitRow(hit: Search.Hit, read: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(start = 4.dp, end = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ComicCheckbox(read, null)
        Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
            Text(
                hit.issue ?: hit.item.title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (hit.exact) FontWeight.Bold else FontWeight.Normal,
            )
            if (hit.issue != null) {
                Text(hit.item.title, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
