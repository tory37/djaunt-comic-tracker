package com.djaunt.comictracker

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.core.app.ApplicationProvider
import com.djaunt.comictracker.data.Repository
import com.djaunt.comictracker.ui.EditScreen
import com.djaunt.comictracker.ui.HomeScreen
import com.djaunt.comictracker.sync.SyncComparison
import com.djaunt.comictracker.sync.SyncConfig
import com.djaunt.comictracker.sync.SyncStatus
import com.djaunt.comictracker.ui.ListScreen
import com.djaunt.comictracker.ui.ReadOnDcDialog
import com.djaunt.comictracker.ui.NewVersionDialog
import com.djaunt.comictracker.update.UpdateInfo
import com.djaunt.comictracker.model.IssueNotes
import com.djaunt.comictracker.ui.Overwrite
import com.djaunt.comictracker.ui.OverwriteDialog
import com.djaunt.comictracker.ui.SyncContent
import com.djaunt.comictracker.ui.theme.ComicTrackerTheme
import com.github.takahirom.roborazzi.captureRoboImage
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.djaunt.comictracker.ui.FormatHelpDialog
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Renders the main screens on the JVM (no emulator needed) and writes PNGs to
 * app/build/screenshots. Also acts as a smoke test that each screen composes.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xxhdpi")
class ScreenshotTest {

    @get:Rule
    val compose = createComposeRule()

    private lateinit var repo: Repository

    @Before
    fun setUp() {
        val app = ApplicationProvider.getApplicationContext<ComicTrackerApp>()
        File(app.filesDir, "state.json").delete()
        repo = Repository(app)
        // Simulate someone partway through both lists.
        repo.setRead("flashpoint", repo.parsed(repo.find("flashpoint")!!).items.take(22).map { it.key }, true)
        repo.setRead("new-52", repo.parsed(repo.find("new-52")!!).items.take(100).map { it.key }, true)
    }

    private fun shot(name: String, dark: Boolean = false, content: @androidx.compose.runtime.Composable () -> Unit) {
        compose.setContent { ComicTrackerTheme(dark = dark) { content() } }
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/screenshots/$name.png")
    }

    @Test
    fun home() = shot("1-home") { HomeScreen(repo, {}, {}, {}, syncStatus = SyncStatus.Synced(0)) }

    @Test
    fun flashpointList() = shot("2-flashpoint") { ListScreen(repo, "flashpoint", {}, {}) }

    @Test
    fun new52List() = shot("3-new52") { ListScreen(repo, "new-52", {}, {}) }

    @Test
    fun new52Dark() = shot("4-new52-dark", dark = true) { ListScreen(repo, "new-52", {}, {}) }

    @Test
    fun editor() = shot("5-editor") { EditScreen(repo, "flashpoint") {} }

    @Test
    fun homeAllRead() {
        repo.setRead("flashpoint", repo.parsed(repo.find("flashpoint")!!).items.map { it.key }, true)
        shot("8-home-all-read", dark = true) { HomeScreen(repo, {}, {}, {}) }
    }

    @Test
    fun dialog() {
        compose.setContent {
            ComicTrackerTheme {
                ListScreen(repo, "flashpoint", {}, {})
                FormatHelpDialog {}
            }
        }
        compose.waitForIdle()
        captureScreenRoboImage("build/screenshots/9-dialog.png")
    }

    @Test
    fun readOnDc() {
        val item = repo.parsed(repo.find("new-52")!!).items.first { it.title == "Week of January 22, 2014" }
        compose.setContent {
            ComicTrackerTheme {
                ListScreen(repo, "new-52", {}, {})
                ReadOnDcDialog(item.title, IssueNotes.issues(item), "Wonder Woman #27", null, {}, {})
            }
        }
        compose.waitForIdle()
        captureScreenRoboImage("build/screenshots/10-read-on-dc.png")
    }

    @Test
    fun newVersion() {
        val info = UpdateInfo(25, "0.1.25", listOf("0.1.25" to "Adds an update button.", "0.1.23" to "", "0.1.22" to "Adds the Read on DC Universe Infinite buttons."))
        compose.setContent {
            ComicTrackerTheme {
                HomeScreen(repo, {}, {}, {})
                NewVersionDialog(info, "0.1.21", {}, {})
            }
        }
        compose.waitForIdle()
        captureScreenRoboImage("build/screenshots/11-new-version.png")
    }

    @Test
    fun scoreBadges() {
        // Every week read, so the list opens at the books outside continuity and their critic scores.
        val weeks = repo.parsed(repo.find("dc-rebirth")!!).items.filter { it.title.startsWith("Week of ") }
        repo.setRead("dc-rebirth", weeks.map { it.key }, true)
        shot("12-score-badges") { ListScreen(repo, "dc-rebirth", {}, {}) }
    }

    @Test
    fun sources() = shot("13-sources") { com.djaunt.comictracker.ui.SourcesScreen {} }

    @Test
    fun syncSetup() = shot("6-sync-setup") { SyncContent(SyncConfig(), SyncStatus.Off, { null }, {}, {}, {}) }

    @Test
    fun syncConnected() {
        val at = System.currentTimeMillis() - 3 * 60_000
        val config = SyncConfig(token = "t", login = "reader", gistId = "abc", gistUrl = "https://gist.github.com/reader/abc", lastSync = at)
        shot("7-sync-connected") { SyncContent(config, SyncStatus.Synced(at), { null }, {}, {}, {}) }
    }

    @Test
    fun pullWarning() {
        val at = System.currentTimeMillis() - 3 * 60_000
        val config = SyncConfig(token = "t", login = "reader", gistId = "abc", gistUrl = "https://gist.github.com/reader/abc", lastSync = at)
        val comparison = SyncComparison(
            gistExists = true,
            same = false,
            phoneChangedAt = at + 60_000,
            gistUpdatedAt = at - 2 * 86_400_000L,
            phoneAhead = true,
            gistAhead = false,
        )
        compose.setContent {
            ComicTrackerTheme {
                SyncContent(config, SyncStatus.Synced(at), { null }, {}, {}, {})
                OverwriteDialog(Overwrite.Pull, comparison, {}, {})
            }
        }
        compose.waitForIdle()
        captureScreenRoboImage("build/screenshots/10-pull-warning.png")
    }
}
