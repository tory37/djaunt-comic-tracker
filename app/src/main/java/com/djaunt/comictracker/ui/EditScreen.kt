package com.djaunt.comictracker.ui

import androidx.activity.compose.BackHandler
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

private const val STARTER = """## Part 1
> Notes start with >
Comic Title #1
Comic Title #2-5

Event Reading Order:
  Tie-in #1
  Comic Title #6
"""

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditScreen(repo: Repository, listId: String?, onDone: (String?) -> Unit) {
    val original = remember(listId) { listId?.let { repo.find(it)?.text } }
    val (origTitle, origBody) = remember(original) {
        original?.let { ListFormat.splitTitle(it) } ?: ("" to STARTER)
    }
    var title by rememberSaveable { mutableStateOf(origTitle) }
    var body by rememberSaveable { mutableStateOf(origBody) }
    var showHelp by remember { mutableStateOf(false) }
    var confirmDiscard by remember { mutableStateOf(false) }

    // Live summary of what the text parses to (parsing is fast, even for long lists).
    val summary = remember(body) {
        val parsed = ListFormat.parse(body)
        val sections = parsed.entries.count { it is Heading }
        val groups = parsed.entries.count { it is Group }
        buildString {
            append("${parsed.items.size} comics")
            append(" · $sections headings")
            if (groups > 0) append(" · $groups groups")
        }
    }

    val dirty = title != origTitle || body != origBody
    fun save() {
        val id = repo.saveList(listId, ListFormat.joinTitle(title, body))
        onDone(id)
    }
    fun close() = if (dirty) confirmDiscard = true else onDone(null)

    BackHandler(onBack = ::close)

    val c = Comic.colors
    Scaffold(
        modifier = Modifier.comicPage(),
        containerColor = Color.Transparent,
        topBar = {
            ComicTopBar(
                navigationIcon = { IconButton(onClick = ::close) { Icon(Icons.Default.Close, "Cancel") } },
                title = { ComicTitle(if (listId == null) "New list" else "Edit list", style = MaterialTheme.typography.headlineSmall) },
                actions = {
                    IconButton(onClick = { showHelp = true }) {
                        Icon(Icons.AutoMirrored.Filled.HelpOutline, "Format help")
                    }
                    ComicButton(
                        onClick = ::save,
                        enabled = title.isNotBlank(),
                        color = c.yellow,
                        contentColor = c.onCaption,
                        shadow = 3.dp,
                        modifier = Modifier.padding(start = 4.dp, end = 8.dp, top = 3.dp),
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
                .padding(top = 12.dp)
        ) {
            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                label = { Text("List name") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                textStyle = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold),
                colors = comicFieldColors(),
                modifier = Modifier.fillMaxWidth(),
            )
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
                label = { Text("Comics, one per line") },
                textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                colors = comicFieldColors(),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(bottom = 12.dp),
            )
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
