package com.djaunt.comictracker

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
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
import androidx.compose.ui.test.performScrollToNode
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
    private val DAY = 86_400_000L

    @get:Rule
    val compose = createComposeRule()

    private lateinit var repo: Repository

    @Before
    fun setUp() {
        val app = ApplicationProvider.getApplicationContext<ComicTrackerApp>()
        File(app.filesDir, "state.json").delete()
        repo = Repository(app)
        // Picked from the library: DC Prime Continuity brings its eras.
        repo.addFromLibrary("prime")
        repo.addFromLibrary("absolute")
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
    fun readingOnDc() = shot("15-reading-on-dc") { com.djaunt.comictracker.ui.ReadingSettingsScreen {} }

    /** Someone who finished Flashpoint and has been reading the New 52 a few weeks a day for a month. */
    private fun simulateReading() {
        val now = System.currentTimeMillis()
        val fp = repo.parsed(repo.find("flashpoint")!!).items
        val n52 = repo.parsed(repo.find("new-52")!!).items
        repo.replaceState { s ->
            s.copy(
                progress = s.progress +
                    ("flashpoint" to fp.withIndex().associate { (i, it) -> it.key to now - 60 * DAY + i * 3_600_000L }) +
                    ("new-52" to n52.take(130).withIndex().associate { (i, it) -> it.key to now - 33 * DAY + i * (DAY / 4) }),
            )
        }
    }

    @Test
    fun progress() {
        simulateReading()
        shot("14-progress") { com.djaunt.comictracker.ui.ProgressScreen(repo, {}, {}) }
    }

    @Test
    fun progressBadges() {
        simulateReading()
        compose.setContent { ComicTrackerTheme(dark = true) { com.djaunt.comictracker.ui.ProgressScreen(repo, {}, {}) } }
        compose.waitForIdle()
        compose.onNode(androidx.compose.ui.test.hasScrollAction()).performScrollToNode(androidx.compose.ui.test.hasText("MILESTONES"))
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/screenshots/15-badges-dark.png")
    }

    @Test
    fun homeWithPace() {
        simulateReading()
        // Two issues of this week ticked off on the home screen.
        val list = repo.parsed(repo.find("new-52")!!)
        val next = list.items.first { it.key !in repo.state.value.progress["new-52"].orEmpty() }
        val issues = com.djaunt.comictracker.model.Issues.of(next)
        repo.setRead("absolute", repo.parsed(repo.find("absolute")!!).items.take(3).map { it.key }, true)
        Thread.sleep(5)
        repo.markIssues("new-52", issues.take(2).map { next to it }, true)
        shot("16-home-pace") { HomeScreen(repo, {}, {}, {}) }
        compose.onNode(androidx.compose.ui.test.hasScrollAction()).performScrollToNode(androidx.compose.ui.test.hasText("BADGES"))
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/screenshots/22-home-below.png")
    }

    @Test
    fun lists() {
        simulateReading()
        shot("23-lists") { com.djaunt.comictracker.ui.ListsScreen(repo, {}, {}, {}, {}, {}) }
    }

    @Test
    fun homeTicksIssues() {
        simulateReading()
        compose.setContent { ComicTrackerTheme { HomeScreen(repo, {}, {}, {}) } }
        compose.waitForIdle()
        val list = repo.parsed(repo.find("new-52")!!)
        val next = list.items.first { it.key !in repo.state.value.progress["new-52"].orEmpty() }
        val issues = com.djaunt.comictracker.model.Issues.of(next)
        org.junit.Assert.assertTrue(issues.size > 1)
        // Tick each issue on the home screen: once they all are, the week is read. A ticked
        // issue stays on the card, crossed out, rather than vanishing.
        for (issue in issues) {
            compose.onNode(androidx.compose.ui.test.hasText(issue))
                .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
            compose.waitForIdle()
            if (issue != issues.last()) compose.onNode(androidx.compose.ui.test.hasText(issue)).assertExists()
        }
        org.junit.Assert.assertTrue(next.key in repo.state.value.progress["new-52"].orEmpty())
        // The finished week stays a moment, then the next one takes its place.
        compose.onNodeWithText(next.title).assertExists()
        compose.mainClock.advanceTimeBy(5_000)
        compose.waitForIdle()
        compose.onNodeWithText(list.items[list.items.indexOf(next) + 1].title).assertExists()
    }

    @Test
    fun search() = shot("17-search") {
        com.djaunt.comictracker.ui.SearchScreen(repo, {}, { _, _ -> }, initialQuery = "nightwing 8")
    }

    @Test
    fun searchOpensListThere() {
        val item = repo.parsed(repo.find("dc-rebirth")!!).items.first { it.title == "Week of July 27, 2016" }
        shot("18-list-focus") { ListScreen(repo, "dc-rebirth", {}, {}, focusKey = item.key) }
    }

    @Test
    fun follow() {
        val list = repo.parsed(repo.find("dc-rebirth")!!)
        val weeks = list.items.filter { it.title.startsWith("Week of ") }
        repo.setRead("dc-rebirth", weeks.take(12).map { it.key }, true)
        shot("19-follow") { com.djaunt.comictracker.ui.FollowScreen(repo, "dc-rebirth", listOf("Nightwing"), "Nightwing", {}) }
    }

    @Test
    fun seriesPicker() = shot("20-series-picker") {
        com.djaunt.comictracker.ui.SeriesPickerScreen(repo, "dc-rebirth", {}, { _, _ -> }, initialText = "batman")
    }

    @Test
    fun widget() {
        simulateReading()
        val app = ApplicationProvider.getApplicationContext<ComicTrackerApp>()
        val content = com.djaunt.comictracker.widget.UpNextWidget.content(repo, repo.state.value)!!
        org.junit.Assert.assertEquals("new-52", content.listId)
        org.junit.Assert.assertNotNull(content.eta)
        val views = com.djaunt.comictracker.widget.UpNextWidget.render(app, repo)
        val parent = android.widget.FrameLayout(app)
        val view = views.apply(app, parent)
        val w = (360 * app.resources.displayMetrics.density).toInt()
        val h = (150 * app.resources.displayMetrics.density).toInt()
        view.measure(android.view.View.MeasureSpec.makeMeasureSpec(w, android.view.View.MeasureSpec.EXACTLY), android.view.View.MeasureSpec.makeMeasureSpec(h, android.view.View.MeasureSpec.EXACTLY))
        view.layout(0, 0, w, h)
        val bitmap = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bitmap)
        canvas.drawColor(0xFF5A6B80.toInt()) // a wallpaper-ish grey behind the rounded card
        view.draw(canvas)
        File("build/screenshots").mkdirs()
        File("build/screenshots/21-widget.png").outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun syncSetup() = shot("6-sync-setup") { SyncContent(SyncConfig(), SyncStatus.Off, { null }, {}, {}, {}) }

    @Test
    fun syncSetupDrive() = shot("6b-sync-setup-drive") {
        SyncContent(SyncConfig(), SyncStatus.Off, { null }, {}, {}, {}, onConnectDrive = {})
    }

    @Test
    fun syncConnectedDrive() {
        val at = System.currentTimeMillis() - 3 * 60_000
        val config = SyncConfig(provider = com.djaunt.comictracker.sync.SyncProvider.Drive, driveConnected = true, login = "reader@gmail.com", remoteId = "f1", remoteUrl = "", lastSync = at)
        shot("7b-sync-connected-drive") { SyncContent(config, SyncStatus.Synced(at), { null }, {}, {}, {}, onConnectDrive = {}) }
    }

    @Test
    fun syncConnected() {
        val at = System.currentTimeMillis() - 3 * 60_000
        val config = SyncConfig(token = "t", login = "reader", remoteId = "abc", remoteUrl = "https://gist.github.com/reader/abc", lastSync = at)
        shot("7-sync-connected") { SyncContent(config, SyncStatus.Synced(at), { null }, {}, {}, {}) }
    }

    @Test
    fun pullWarning() {
        val at = System.currentTimeMillis() - 3 * 60_000
        val config = SyncConfig(token = "t", login = "reader", remoteId = "abc", remoteUrl = "https://gist.github.com/reader/abc", lastSync = at)
        val comparison = SyncComparison(
            remoteExists = true,
            same = false,
            phoneChangedAt = at + 60_000,
            remoteUpdatedAt = at - 2 * 86_400_000L,
            phoneAhead = true,
            remoteAhead = false,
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

    @Test
    fun library() = shot("30-library") { com.djaunt.comictracker.ui.LibraryScreen(repo, welcome = false, {}, {}, {}) }

    @Test
    fun welcome() {
        repo.replaceState { it.copy(lists = emptyList(), progress = emptyMap()) }
        shot("31-welcome") { com.djaunt.comictracker.ui.LibraryScreen(repo, welcome = true, {}, {}, {}) }
    }

    @Test
    fun superList() = shot("32-super-list") { com.djaunt.comictracker.ui.SuperListScreen(repo, "prime", {}, {}, { _, _ -> }, {}) }

    @Test
    fun builder() {
        val id = repo.saveList(null, "# My Batman\n> Scott Snyder's run.\n## Court of Owls\nBatman (2011) #1-3\nNight of the Owls:\n  Batman (2011) #8\n  > The owls attack.\n  Nightwing (2011) #9\n")
        shot("33-builder") { EditScreen(repo, id) {} }
    }

    @Test
    fun superBuilder() = shot("34-super-builder") { EditScreen(repo, "prime") {} }
}
