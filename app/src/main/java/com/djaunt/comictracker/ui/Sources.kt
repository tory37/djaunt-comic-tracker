package com.djaunt.comictracker.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.djaunt.comictracker.ui.theme.ComicPanel
import com.djaunt.comictracker.ui.theme.ComicTitle
import com.djaunt.comictracker.ui.theme.ComicTopBar
import com.djaunt.comictracker.ui.theme.comicPage

/**
 * Where the built-in lists come from, in one place, so the lists themselves don't credit their
 * sources line by line. The text is `assets/sources.txt`, which the website shows too: paragraphs,
 * "## " headings and "- " bullets.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SourcesScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val text = remember {
        runCatching { context.assets.open("sources.txt").bufferedReader().use { it.readText() } }.getOrDefault("")
    }
    Scaffold(
        modifier = Modifier.comicPage(),
        containerColor = Color.Transparent,
        topBar = {
            ComicTopBar(
                title = { ComicTitle("Sources", style = MaterialTheme.typography.headlineSmall) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp)
        ) {
            ComicPanel(Modifier.fillMaxWidth()) {
                SourcesText(text, Modifier.padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 16.dp))
            }
        }
    }
}

@Composable
fun SourcesText(text: String, modifier: Modifier = Modifier) {
    val body = MaterialTheme.typography.bodyMedium
    val ink = MaterialTheme.colorScheme.onSurface
    Column(modifier) {
        text.lines().map { it.trimEnd() }.filter { it.isNotEmpty() }.forEach { line ->
            when {
                line.startsWith("## ") -> {
                    Spacer(Modifier.height(10.dp))
                    Text(line.removePrefix("## "), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                }
                line.startsWith("- ") -> Row(Modifier.padding(top = 4.dp)) {
                    Text("•", style = body, color = ink)
                    Spacer(Modifier.width(8.dp))
                    LinkifiedText(line.removePrefix("- "), style = body, color = ink)
                }
                else -> LinkifiedText(line, style = body, color = ink, modifier = Modifier.padding(top = 6.dp))
            }
        }
    }
}
