package com.djaunt.comictracker.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.djaunt.comictracker.data.BuiltInLists
import com.djaunt.comictracker.data.Repository
import com.djaunt.comictracker.model.Insights
import com.djaunt.comictracker.ui.theme.Comic
import com.djaunt.comictracker.ui.theme.ComicBadge
import com.djaunt.comictracker.ui.theme.ComicPanel
import com.djaunt.comictracker.ui.theme.ComicProgressBar
import com.djaunt.comictracker.ui.theme.ComicTag
import com.djaunt.comictracker.ui.theme.ComicTitle
import com.djaunt.comictracker.ui.theme.ComicTopBar
import com.djaunt.comictracker.ui.theme.comicPage
import java.text.DateFormat
import java.text.NumberFormat
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Date
import java.util.Locale

/** "March 2027", for a finish date that's only a guess. */
fun monthYear(time: Long): String =
    DateTimeFormatter.ofPattern("MMMM yyyy", Locale.getDefault()).format(Instant.ofEpochMilli(time).atZone(ZoneId.systemDefault()))

private fun day(time: Long): String = DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(time))

private fun count(n: Int): String = NumberFormat.getIntegerInstance().format(n)

/** One line saying where an era stands: finished, or when it should be at the current pace. */
fun eraStatus(era: Insights.Era): String = when {
    era.done -> if (era.ongoing) "Caught up" else "Finished ${day(era.finishedAt!!)}"
    era.eta != null -> (if (era.ongoing) "Caught up around " else "Done around ") + monthYear(era.eta)
    era.read == 0 -> "Not started"
    else -> "${(era.fraction * 100).toInt()}% read"
}

/** Your reading pace, the eras on a timeline with when you'll finish each, and badges. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProgressScreen(repo: Repository, onBack: () -> Unit, onOpen: (String) -> Unit, now: Long = System.currentTimeMillis()) {
    val state by repo.state.collectAsStateWithLifecycle()
    val lists = remember(state) { repo.progressOf(state) }
    val timeline = remember(lists) { Insights.timeline(lists, BuiltInLists.ids, now) }
    val badges = remember(lists) { Insights.badges(lists, BuiltInLists.ids) }

    Scaffold(
        modifier = Modifier.comicPage(),
        containerColor = Color.Transparent,
        topBar = {
            ComicTopBar(
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                title = { ComicTitle("Your progress", style = MaterialTheme.typography.headlineSmall) },
            )
        },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 14.dp, end = 12.dp, top = 16.dp, bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(key = "pace") { PacePanel(timeline) }
            if (timeline.eras.isNotEmpty()) {
                item(key = "timeline-title") { SectionTitle("Timeline") }
                item(key = "strip") { TimelineStrip(timeline) }
                timeline.eras.forEachIndexed { i, era ->
                    item(key = "era:${era.listId}") { EraRow(era, current = i == timeline.current) { onOpen(era.listId) } }
                }
            }
            item(key = "badges-title") {
                SectionTitle("Badges", "${badges.count { it.earned }} of ${badges.size} earned")
            }
            for (kind in Insights.Kind.entries) {
                val ofKind = badges.filter { it.kind == kind }
                if (ofKind.isEmpty()) continue
                item(key = "kind:$kind") { BadgeGroup(kind, ofKind) }
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String, detail: String? = null) {
    Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.Bottom) {
        Text(text.uppercase(), style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
        if (detail != null) {
            Text(detail, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun PacePanel(t: Insights.Timeline) {
    val c = Comic.colors
    ComicPanel(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Row {
                Stat(t.pace?.let { if (it >= 10) "%.0f".format(it) else "%.1f".format(it) } ?: "–", "issues a week", Modifier.weight(1f), c.accent)
                Stat(count(t.issuesRead), "issues read", Modifier.weight(1f))
                Stat(count(t.issuesLeft), "to go", Modifier.weight(1f))
                Stat("${t.streak}", if (t.streak == 1) "week in a row" else "weeks in a row", Modifier.weight(1f))
            }
            Spacer(Modifier.height(10.dp))
            val last = t.eras.lastOrNull { !it.ongoing && !it.done }
            val currentEra = t.eras.getOrNull(t.current)
            Text(
                when {
                    t.current < 0 -> "Every era is read. Nothing left but what DC puts out next."
                    t.pace == null -> "Mark some comics read and your pace shows here, with when you'll finish each era."
                    currentEra != null && currentEra.eta != null -> buildString {
                        append(if (currentEra.ongoing) "At this pace you'll catch up with " else "At this pace you'll finish ")
                        append(currentEra.title)
                        append(" around ")
                        append(monthYear(currentEra.eta))
                        if (last != null && last != currentEra && last.eta != null) {
                            append(", and ${last.title} around ${monthYear(last.eta)}")
                        }
                        append(".")
                    }
                    else -> ""
                },
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                "Pace is the issues you marked read over the last four weeks. Marking lots at once to catch up doesn't count.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
    }
}

@Composable
private fun Stat(value: String, label: String, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.onSurface) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, style = MaterialTheme.typography.headlineMedium, color = color, maxLines = 1)
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
    }
}

/** Every era on one strip, each as wide as it has issues, filled as far as it's read, with a marker where you are. */
@Composable
private fun TimelineStrip(t: Insights.Timeline) {
    val c = Comic.colors
    val ink = MaterialTheme.colorScheme.onSurface
    val total = t.eras.sumOf { it.issues }.coerceAtLeast(1)
    // Small eras (Flashpoint) still get enough room to see.
    val widths = t.eras.map { maxOf(it.issues.toFloat() / total, 0.05f) }
    val sum = widths.sum()
    ComicPanel(Modifier.fillMaxWidth(), shadow = 2.dp) {
        Column(Modifier.padding(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 12.dp)) {
            Text(
                "YOU ARE HERE",
                style = MaterialTheme.typography.labelMedium,
                color = c.accent,
                modifier = Modifier.padding(bottom = 2.dp),
            )
            Canvas(Modifier.fillMaxWidth().height(34.dp)) {
                val gap = 3.dp.toPx()
                val barTop = 12.dp.toPx()
                val barH = size.height - barTop
                var x = 0f
                var marker: Float? = null
                t.eras.forEachIndexed { i, era ->
                    val w = size.width * widths[i] / sum
                    val color = Comic.eraColor(era.builtIn) ?: c.accent
                    drawRect(color.copy(alpha = 0.22f), Offset(x, barTop), Size(w - gap, barH))
                    drawRect(color, Offset(x, barTop), Size((w - gap) * era.fraction, barH))
                    if (i == t.current) marker = x + (w - gap) * era.fraction
                    x += w
                }
                marker?.let { m ->
                    val s = 7.dp.toPx()
                    val path = Path().apply {
                        moveTo(m - s, 0f); lineTo(m + s, 0f); lineTo(m, barTop - 1.dp.toPx()); close()
                    }
                    drawPath(path, ink)
                    drawRect(ink, Offset(m - 1.dp.toPx(), barTop), Size(2.dp.toPx(), barH))
                }
            }
            Spacer(Modifier.height(6.dp))
            Row(Modifier.fillMaxWidth()) {
                t.eras.forEachIndexed { i, era ->
                    Text(
                        shortName(era.builtIn),
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Clip,
                        modifier = Modifier.weight(widths[i] / sum),
                    )
                }
            }
        }
    }
}

private fun shortName(builtIn: String): String = when (builtIn) {
    "flashpoint" -> "FP"
    "new-52" -> "N52"
    "dc-rebirth" -> "REBIRTH"
    "infinite-frontier" -> "INF. FRONT."
    "dawn-of-dc" -> "DAWN"
    "all-in" -> "ALL IN"
    "absolute" -> "ABS."
    else -> builtIn.uppercase()
}

@Composable
private fun EraRow(era: Insights.Era, current: Boolean, onClick: () -> Unit) {
    val c = Comic.colors
    val color = Comic.eraColor(era.builtIn) ?: c.accent
    ComicPanel(Modifier.fillMaxWidth(), stripe = color, onClick = onClick, shadow = 2.dp) {
        Column(Modifier.padding(start = 19.dp, end = 14.dp, top = 10.dp, bottom = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(era.title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                when {
                    era.done -> ComicTag("✓ DONE", color = c.green, contentColor = Color.White)
                    current -> ComicTag("READING NOW", color = c.accent, contentColor = c.onAccent)
                    era.ongoing -> ComicTag("STILL COMING OUT")
                }
            }
            ComicProgressBar(era.fraction, Modifier.padding(top = 6.dp, bottom = 6.dp), height = 6.dp, fill = color)
            Row {
                Text(
                    "${count(era.read)} of ${count(era.issues)} issues",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    eraStatus(era),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = if (era.done) c.green else MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}

private fun kindColor(kind: Insights.Kind, c: com.djaunt.comictracker.ui.theme.ComicColors): Color = when (kind) {
    Insights.Kind.Era -> c.accent
    Insights.Kind.Milestone -> c.accent
    Insights.Kind.Streak -> c.red
    Insights.Kind.Week -> c.gold
    Insights.Kind.Extra -> Color(0xFF7C4DFF)
    Insights.Kind.Crossover -> c.group
}

/** What's written on a badge: a number for counts, the era's initials for eras, a star for crossovers. */
private fun badgeMark(b: Insights.Badge): String = when (b.kind) {
    Insights.Kind.Era -> when (b.id.removePrefix("era:")) {
        "flashpoint" -> "FP"
        "new-52" -> "52"
        "dc-rebirth" -> "R"
        "infinite-frontier" -> "IF"
        "dawn-of-dc" -> "DD"
        "all-in" -> "AI"
        "absolute" -> "A"
        else -> "∞"
    }
    Insights.Kind.Milestone, Insights.Kind.Week, Insights.Kind.Extra ->
        if (b.need >= 1000) "${b.need / 1000}${if (b.need % 1000 != 0) ".${b.need % 1000 / 100}" else ""}K" else "${b.need}"
    Insights.Kind.Streak -> "${b.need}W"
    Insights.Kind.Crossover -> "★"
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BadgeGroup(kind: Insights.Kind, badges: List<Insights.Badge>) {
    var showAll by rememberSaveable { mutableStateOf(false) }
    // Crossovers are many: show the ones earned or started, and the rest on request.
    val many = kind == Insights.Kind.Crossover
    val shown = if (many && !showAll) badges.filter { it.have > 0 } else badges
    val sorted = if (many) shown.sortedByDescending { it.earned } else shown
    ComicPanel(Modifier.fillMaxWidth(), shadow = 2.dp) {
        Column(Modifier.padding(horizontal = 10.dp, vertical = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 4.dp, bottom = 6.dp)) {
                Text(kind.label.uppercase(), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                Text(
                    "${badges.count { it.earned }}/${badges.size}",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                sorted.forEach { BadgeTile(it) }
            }
            if (many && badges.size > shown.size || many && showAll) {
                TextButton(onClick = { showAll = !showAll }, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                    Text(if (showAll) "Show only the ones started" else "Show all ${badges.size} crossovers")
                }
            }
        }
    }
}

@Composable
private fun BadgeTile(b: Insights.Badge) {
    val c = Comic.colors
    val color = if (b.kind == Insights.Kind.Era) Comic.eraColor(b.id.removePrefix("era:")) ?: c.accent else kindColor(b.kind, c)
    Column(
        Modifier.width(100.dp).padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(contentAlignment = Alignment.Center) {
            ComicBadge(Modifier.size(58.dp), color = if (b.earned) color else c.ink) {
                Text(
                    badgeMark(b),
                    style = MaterialTheme.typography.titleLarge.copy(fontSize = if (badgeMark(b).length > 3) 17.sp else 22.sp),
                    color = if (b.earned) (if (color == c.gold) c.masthead else Color.White) else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            b.title,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            color = if (b.earned) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            b.detail,
            style = MaterialTheme.typography.labelSmall,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
        )
        Text(
            if (b.earned) day(b.earnedAt!!) else "${count(b.have)}/${count(b.need)}",
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = if (b.earned) c.green else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 2.dp),
        )
    }
}
