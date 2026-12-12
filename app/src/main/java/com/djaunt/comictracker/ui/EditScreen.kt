package com.djaunt.comictracker.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.djaunt.comictracker.data.BuiltInLists
import com.djaunt.comictracker.data.SuperLists
import com.djaunt.comictracker.model.ListJson
import com.djaunt.comictracker.model.ReadingList
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.djaunt.comictracker.data.Repository
import com.djaunt.comictracker.model.Group
import com.djaunt.comictracker.model.Heading
import com.djaunt.comictracker.model.ListFormat
import com.djaunt.comictracker.ui.theme.Comic
import com.djaunt.comictracker.ui.theme.ComicAlertDialog
import com.djaunt.comictracker.ui.theme.ComicButton
import com.djaunt.comictracker.ui.theme.ComicTitle
import com.djaunt.comictracker.ui.theme.ComicTopBar
import com.djaunt.comictracker.ui.theme.comicFieldColors
import com.djaunt.comictracker.ui.theme.comicPage
import androidx.compose.foundation.layout.size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight

/** How a list is being edited. All three edit the same list; switching converts it. */
enum class EditMode(val label: String) { Build("BUILD"), Text("TEXT"), Json("JSON") }

/**
 * Making or editing a list, three ways: [EditMode.Build] (tap to add and edit comics, with DC
 * Universe Infinite's search), [EditMode.Text] (the plain-text format) and [EditMode.Json].
 * A list saved unchanged keeps its text exactly, so a built-in list still gets updates.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditScreen(repo: Repository, listId: String?, newSuperList: Boolean = false, onDone: (String?) -> Unit) {
    val state by repo.state.collectAsStateWithLifecycle()
    val original = remember(listId) { listId?.let { repo.find(it)?.text } }
    val start = remember(original) {
        original?.let { ListFormat.parse(it) } ?: ReadingList("", emptyList(), emptyList())
    }
    val superList = remember(start) { newSuperList || start.isSuperList }

    var mode by rememberSaveable { mutableStateOf(EditMode.Build) }
    var title by rememberSaveable { mutableStateOf(original?.let { ListFormat.splitTitle(it).first } ?: "") }
    var description by rememberSaveable { mutableStateOf(start.notes.joinToString("\n")) }
    var rows by remember { mutableStateOf(BuilderRows.from(start)) }
    var body by rememberSaveable { mutableStateOf("") }
    var json by rememberSaveable { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var showHelp by remember { mutableStateOf(false) }
    var confirmDiscard by remember { mutableStateOf(false) }

    /** The list as it is now, in the text format; null with [error] set if the JSON isn't valid. */
    fun current(): String? = when (mode) {
        EditMode.Build -> ListFormat.write(BuilderRows.toList(title, description.lines().map { it.trim() }.filter { it.isNotEmpty() }, rows))
        EditMode.Text -> ListFormat.joinTitle(title, body)
        EditMode.Json -> runCatching { ListJson.toText(json, title.ifBlank { "Untitled list" }) }
            .onFailure { error = it.message ?: "That isn't a list" }.getOrNull()
    }

    fun load(text: String, into: EditMode) {
        val parsed = ListFormat.parse(text)
        title = parsed.title.takeUnless { it == "Untitled list" && title.isBlank() } ?: ""
        when (into) {
            EditMode.Build -> {
                description = parsed.notes.joinToString("\n")
                rows = BuilderRows.from(parsed)
            }
            EditMode.Text -> body = ListFormat.splitTitle(text).second
            EditMode.Json -> json = ListJson.write(parsed)
        }
        mode = into
        error = null
    }

    fun switchTo(m: EditMode) {
        if (m == mode) return
        // Text written by hand moves to the other modes as is; the others are written out afresh.
        val text = current() ?: return
        load(text, m)
    }

    /** Whether it differs from what was saved: the same list written differently doesn't count, except in text mode. */
    fun changed(): Boolean {
        val now = current() ?: return true
        if (original == null) return ListFormat.parse(now).let { it.items.isNotEmpty() || it.links.isNotEmpty() } || title.isNotBlank()
        if (mode == EditMode.Text) return now.trimEnd() != original.trimEnd()
        return ListFormat.parse(now) != ListFormat.parse(original)
    }

    fun save() {
        val text = current() ?: return
        if (title.isBlank() && ListFormat.parse(text).title == "Untitled list") {
            error = "Give the list a name"
            return
        }
        if (original != null && !changed()) { onDone(listId); return }
        // Lists from the library that this super list links to come with it.
        ListFormat.parse(text).links.map { it.ref }
            .filter { it in BuiltInLists.ids && SuperLists.resolve(repo.state.value.lists, it) == null }
            .forEach { repo.addFromLibrary(it) }
        onDone(repo.saveList(listId, text))
    }
    fun close() = if (changed()) confirmDiscard = true else onDone(null)

    BackHandler(onBack = ::close)

    Scaffold(
        modifier = Modifier.comicPage(),
        containerColor = Color.Transparent,
        topBar = {
            ComicTopBar(
                navigationIcon = { IconButton(onClick = ::close) { Icon(Icons.Default.Close, "Cancel") } },
                title = {
                    ComicTitle(
                        when {
                            listId != null -> "Edit list"
                            superList -> "New super list"
                            else -> "New list"
                        },
                        style = MaterialTheme.typography.headlineSmall,
                    )
                },
                actions = {
                    IconButton(onClick = { showHelp = true }) {
                        Icon(Icons.AutoMirrored.Filled.HelpOutline, "Format help")
                    }
                    ComicButton(
                        onClick = ::save,
                        modifier = Modifier.padding(start = 4.dp, end = 8.dp),
                    ) {
                        Icon(Icons.Default.Check, null, Modifier.size(20.dp))
                        Text("SAVE", modifier = Modifier.padding(start = 4.dp))
                    }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
                .padding(horizontal = 16.dp)
                .padding(top = 10.dp)
        ) {
            // The mode tabs.
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (m in EditMode.entries) {
                    val on = m == mode
                    ComicButton(
                        onClick = { switchTo(m) },
                        modifier = Modifier.weight(1f),
                        color = if (on) Comic.colors.accent else Comic.colors.panel,
                        contentColor = if (on) Comic.colors.onAccent else MaterialTheme.colorScheme.onSurface,
                    ) { Text(m.label) }
                }
            }
            error?.let {
                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 6.dp))
            }
            if (mode != EditMode.Json) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it; error = null },
                    label = { Text("List name") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                    textStyle = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold),
                    colors = comicFieldColors(),
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                )
            }
            when (mode) {
                EditMode.Build -> ListBuilder(
                    repo = repo,
                    state = state,
                    selfId = listId,
                    superList = superList,
                    rows = rows,
                    onRowsChange = { rows = it },
                    header = {
                        OutlinedTextField(
                            value = description,
                            onValueChange = { description = it },
                            label = { Text("Description (optional)") },
                            maxLines = 4,
                            colors = comicFieldColors(),
                            modifier = Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 8.dp),
                        )
                    },
                    modifier = Modifier.weight(1f),
                )
                EditMode.Text -> {
                    val summary = remember(body) {
                        val parsed = ListFormat.parse(body)
                        val sections = parsed.entries.count { it is Heading }
                        val groups = parsed.entries.count { it is Group }
                        buildString {
                            if (parsed.links.isNotEmpty()) append("${parsed.links.size} lists · ")
                            append("${parsed.items.size} comics")
                            append(" · $sections headings")
                            if (groups > 0) append(" · $groups groups")
                        }
                    }
                    Row(Modifier.padding(vertical = 6.dp)) {
                        Text(
                            summary,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            "Renaming a comic resets its ✓",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    OutlinedTextField(
                        value = body,
                        onValueChange = { body = it },
                        label = { Text(if (superList) "@list lines, one per list" else "Comics, one per line") },
                        textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        colors = comicFieldColors(),
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                        modifier = Modifier.fillMaxWidth().weight(1f).padding(bottom = 12.dp),
                    )
                }
                EditMode.Json -> {
                    Text(
                        "Paste a list as JSON: {\"title\": …, \"entries\": […]}, or just an array of comic names.",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 6.dp),
                    )
                    OutlinedTextField(
                        value = json,
                        onValueChange = { json = it; error = null },
                        label = { Text("JSON") },
                        textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        colors = comicFieldColors(),
                        modifier = Modifier.fillMaxWidth().weight(1f).padding(bottom = 12.dp),
                    )
                }
            }
        }
    }

    if (showHelp) FormatHelpDialog(onDismiss = { showHelp = false })

    if (confirmDiscard) {
        ComicAlertDialog(
            onDismissRequest = { confirmDiscard = false },
            title = { Text("Discard changes?") },
            confirmButton = { TextButton(onClick = { confirmDiscard = false; onDone(null) }) { Text("Discard") } },
            dismissButton = { TextButton(onClick = { confirmDiscard = false }) { Text("Keep editing") } },
        )
    }
}
