package com.djaunt.comictracker.ui

import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.djaunt.comictracker.reading.EdgeButtons
import com.djaunt.comictracker.reading.Reading
import com.djaunt.comictracker.ui.theme.Comic
import com.djaunt.comictracker.ui.theme.ComicButton
import com.djaunt.comictracker.ui.theme.ComicPanel
import com.djaunt.comictracker.ui.theme.ComicTitle
import com.djaunt.comictracker.ui.theme.ComicTopBar
import com.djaunt.comictracker.ui.theme.comicPage

/** How reading on DC Universe Infinite works, the side buttons' switches, and the Android settings they need. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReadingSettingsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    // Android's settings are changed outside the app: look again each time you come back.
    var checks by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        checks++
        EdgeButtons.sync(context)
        onPauseOrDispose { }
    }
    val state = remember(checks) { SetupState.of(context) }
    Scaffold(
        modifier = Modifier.comicPage(),
        containerColor = Color.Transparent,
        topBar = {
            ComicTopBar(
                title = { ComicTitle("Reading on DC", style = MaterialTheme.typography.headlineSmall) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            )
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            ComicPanel(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Heading("How it works")
                    Body(
                        "Tap the open button on any issue and it opens straight in the DC Universe Infinite app. " +
                            "An Up next notification shows the issue you're on. When you finish it, pull down your " +
                            "notifications and tap Done, next: it's ticked off and the next issue opens in the DC app.",
                    )
                    Body(
                        "Or turn on the side buttons below: a tab on the right edge of the screen does the same as " +
                            "Done, next, and one on the left goes back an issue, unticking it, for a tap too many.",
                    )
                }
            }

            ComicPanel(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Heading("Side buttons")
                    Toggle("Next issue, on the right", "Ticks off the issue and opens the next one.", state.next) {
                        EdgeButtons.setOn(context, EdgeButtons.Side.NEXT, it); checks++
                    }
                    Toggle("Back an issue, on the left", "Unticks the issue before and opens it again.", state.back) {
                        EdgeButtons.setOn(context, EdgeButtons.Side.BACK, it); checks++
                    }
                    Body("Drag a button up or down to move it. It stays where you leave it.")
                    Spacer(Modifier.height(6.dp))
                    Text("Color", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Bold)
                    Text(
                        "Era matches the list you're reading.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                    SwatchRow(state.color) { EdgeButtons.setColor(context, it); checks++ }
                    if ((state.next || state.back) && !state.overlay) {
                        Body("They need Display over other apps, step 2 below, before they can show.", warn = true)
                    }
                }
            }

            ComicPanel(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Heading("Setup")
                    Body("Each is a switch in Android's settings, turned on once. Come back here afterwards and it's ticked.")
                    Step(
                        1, "Notifications", state.notify,
                        "For the Up next notification and its Done, next button.",
                    ) { context.startActivity(notificationSettings(context)) }
                    Step(
                        2, "Display over other apps", state.overlay,
                        "For the side buttons: lets them sit on top of the DC app. Find this app in the list and turn it on.",
                    ) { context.startActivity(EdgeButtons.overlaySettings(context)) }
                    Step(
                        3, "Usage access", state.usage,
                        "Optional: lets the app see when DC Universe Infinite is on screen, so the side buttons show " +
                            "only there. Without it they show over every app while you're reading. Find this app in " +
                            "the list and turn it on.",
                    ) { context.startActivity(EdgeButtons.usageAccessSettings(context)) }
                    Spacer(Modifier.height(8.dp))
                    Body(
                        "If Android greys out a switch or says it's a restricted setting: open this app's App info " +
                            "(button below), tap the ⋮ menu at the top, choose Allow restricted settings, then try again.",
                    )
                    Spacer(Modifier.height(8.dp))
                    ComicButton(onClick = { context.startActivity(EdgeButtons.appSettings(context)) }) { Text("App info") }
                }
            }
        }
    }
}

/** Which of the reading features are switched on, as Android has them now. */
private data class SetupState(
    val notify: Boolean,
    val overlay: Boolean,
    val usage: Boolean,
    val next: Boolean,
    val back: Boolean,
    val color: Int?,
) {
    companion object {
        fun of(context: Context) = SetupState(
            notify = Reading.canNotify(context),
            overlay = EdgeButtons.canDrawOverlays(context),
            usage = EdgeButtons.hasUsageAccess(context),
            next = EdgeButtons.isOn(context, EdgeButtons.Side.NEXT),
            back = EdgeButtons.isOn(context, EdgeButtons.Side.BACK),
            color = EdgeButtons.color(context),
        )
    }
}

private fun notificationSettings(context: Context): Intent =
    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)

/** "Era" and a round swatch per colour; the chosen one is ringed. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SwatchRow(chosen: Int?, onPick: (Int?) -> Unit) {
    val ring = MaterialTheme.colorScheme.onSurface
    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        val eraBrush = Brush.sweepGradient(listOf(Color(0xFFF5B700), Color(0xFFE4002B), Color(0xFF0476F2), Color(0xFF7C4DFF), Color(0xFF00B3A4), Color(0xFFF5B700)))
        Swatch("Era", chosen == null, ring, Modifier.background(eraBrush, CircleShape)) { onPick(null) }
        for (s in EdgeButtons.swatches) {
            Swatch(s.name, chosen == s.argb, ring, Modifier.background(Color(s.argb), CircleShape)) { onPick(s.argb) }
        }
    }
}

@Composable
private fun Swatch(name: String, chosen: Boolean, ring: Color, fill: Modifier, onClick: () -> Unit) {
    Box(
        Modifier
            .size(40.dp)
            .border(if (chosen) 3.dp else 1.dp, if (chosen) ring else ring.copy(alpha = .25f), CircleShape)
            .padding(if (chosen) 5.dp else 3.dp)
            .clip(CircleShape)
            .then(fill)
            .semantics { contentDescription = name + if (chosen) ", chosen" else ""; role = Role.RadioButton }
            .clickable(onClick = onClick),
    )
}

@Composable
private fun Heading(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
    Spacer(Modifier.height(6.dp))
}

@Composable
private fun Body(text: String, warn: Boolean = false) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = if (warn) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.padding(vertical = 4.dp),
    )
}

@Composable
private fun Toggle(title: String, detail: String, on: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Bold)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = on, onCheckedChange = onChange)
    }
}

@Composable
private fun Step(n: Int, title: String, done: Boolean, detail: String, onOpen: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(
                "$n. $title" + if (done) "  ✓" else "",
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Bold,
                color = if (done) Comic.colors.accent else MaterialTheme.colorScheme.onSurface,
            )
            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(12.dp))
        ComicButton(onClick = onOpen) { Text(if (done) "Change" else "Turn on") }
    }
}
