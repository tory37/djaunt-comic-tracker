package com.djaunt.comictracker

import androidx.test.core.app.ApplicationProvider
import com.djaunt.comictracker.sync.GitHubException
import com.djaunt.comictracker.update.ReleaseSource
import com.djaunt.comictracker.update.UpdateState
import com.djaunt.comictracker.update.Updater
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.net.Proxy

/** Update checks against a fake GitHub that serves releases/VERSION, the APK and commit messages. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class UpdaterTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val server = MockWebServer()
    private val http = OkHttpClient.Builder().proxy(Proxy.NO_PROXY).build()
    private var version = "0.1.25"
    private val apk = ByteArray(300_000) { (it % 251).toByte() }
    /** Null: the repo is public. Otherwise only this token can read it. */
    private var requiredToken: String? = null
    private val auth = mutableListOf<String?>()

    private val commits = """[
        {"commit": {"message": "Update APK to 0.1.25\n\nAdds an update button.\n\nCo-Authored-By: Someone <x@example.com>\nClaude-Session: https://example.com/s"}},
        {"commit": {"message": "Update APK to 0.1.23"}},
        {"commit": {"message": "Update APK to 0.1.22\n\nAdds the Read on DC Universe Infinite buttons."}}
    ]"""

    @Before
    fun setUp() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val token = request.getHeader("Authorization")?.removePrefix("Bearer ")
                auth += token
                if (requiredToken != null && token != requiredToken) return MockResponse().setResponseCode(404)
                val path = request.path.orEmpty()
                return when {
                    path.endsWith("/contents/releases/VERSION") -> MockResponse().setBody("$version\n")
                    path.endsWith("/contents/releases/comic-tracker.apk") -> MockResponse().setBody(Buffer().write(apk))
                    path.contains("/commits?path=releases/VERSION") -> MockResponse().setBody(commits)
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }
        server.start()
    }

    @After
    fun tearDown() = server.shutdown()

    private fun source(token: String? = null) =
        ReleaseSource(token = { token }, baseUrl = server.url("/").toString(), http = http)

    @Test
    fun findsANewerBuildWithWhatsNew() {
        val info = runBlocking { source().newerThan(22) }!!
        assertEquals(25L, info.versionCode)
        assertEquals("0.1.25", info.versionName)
        // Only builds newer than the installed one, newest first, without trailers.
        assertEquals(listOf("0.1.25" to "Adds an update button.", "0.1.23" to ""), info.notes)
        assertTrue(auth.all { it == null })
    }

    @Test
    fun nothingWhenUpToDate() {
        assertNull(runBlocking { source().newerThan(25) })
        assertNull(runBlocking { source().newerThan(30) })
    }

    @Test
    fun triesTheSyncTokenIfTheRepoIsPrivate() {
        requiredToken = "sync-token"
        assertNotNull(runBlocking { source("sync-token").newerThan(22) })
        assertEquals(listOf(null, "sync-token"), auth.take(2))

        requiredToken = "another"
        try {
            runBlocking { source("sync-token").newerThan(22) }
            fail()
        } catch (e: GitHubException) {
            assertTrue(e.message!!, "public" in e.message!!)
        }
    }

    @Test
    fun downloadsTheApk() {
        val dest = tmp.newFile("update.apk")
        var last: Float? = null
        runBlocking { source().download(dest) { last = it } }
        assertArrayEquals(apk, dest.readBytes())
        assertEquals(1f, last)
    }

    @Test
    fun popupShowsOnceThenWaitsADayAfterLater() {
        var now = 1_000_000_000L
        val context = ApplicationProvider.getApplicationContext<ComicTrackerApp>()
        context.getSharedPreferences("updates", 0).edit().clear().commit()
        val updater = Updater(context, source(), installedCode = 22, installedName = "0.1.22", now = { now })

        updater.onAppOpened()
        var state = await(updater) { it.available != null }
        assertTrue(state.prompt)

        updater.later()
        assertFalse(updater.state.value.prompt)

        // Back in the app an hour later: found again, but no popup.
        now += 60 * 60 * 1000L
        updater.onAppOpened()
        Thread.sleep(500)
        assertFalse(updater.state.value.prompt)

        // A day later it asks again.
        now += 24 * 60 * 60 * 1000L
        updater.onAppOpened()
        state = await(updater) { it.prompt }
        assertEquals("0.1.25", state.available!!.versionName)

        // Asking by hand always answers.
        updater.later()
        version = "0.1.22"
        updater.checkNow()
        state = await(updater) { !it.checking }
        assertEquals("You have the newest version (0.1.22).", state.result)
    }

    private fun await(updater: Updater, condition: (UpdateState) -> Boolean): UpdateState {
        repeat(100) {
            val s = updater.state.value
            if (condition(s)) return s
            Thread.sleep(50)
        }
        fail("timed out: ${updater.state.value}")
        throw AssertionError()
    }
}
