package com.djaunt.comictracker

import androidx.test.core.app.ApplicationProvider
import com.djaunt.comictracker.data.BuiltInLists
import com.djaunt.comictracker.data.Repository
import com.djaunt.comictracker.data.StoredList
import com.djaunt.comictracker.sync.DriveAuth
import com.djaunt.comictracker.sync.DriveClient
import com.djaunt.comictracker.sync.MANIFEST_FILE
import com.djaunt.comictracker.sync.SyncManager
import com.djaunt.comictracker.sync.SyncProvider
import com.djaunt.comictracker.sync.SyncStatus
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.net.Proxy

/** Two "phones" syncing through a fake Google Drive, with the real HTTP client. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class DriveSyncTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val drive = FakeDrive()
    private val server = MockWebServer()
    private val app get() = ApplicationProvider.getApplicationContext<ComicTrackerApp>()
    private val http = OkHttpClient.Builder().proxy(Proxy.NO_PROXY).build()

    /** Tokens as Google sign-in would give them: a new one after the last was invalidated. */
    inner class Auth : DriveAuth {
        var n = 0
        var current: String? = null
        override suspend fun token(): String = current ?: "token-${++n}".also { current = it; drive.valid += it }
        override suspend fun invalidate(token: String) { if (current == token) current = null }
    }

    inner class Phone(name: String) {
        val auth = Auth()
        val repo = Repository(app, tmp.newFolder(name)).apply {
            replaceState { s -> s.copy(lists = BuiltInLists.ids.map { StoredList(it, BuiltInLists.read(app, it), builtIn = it) }) }
        }
        val sync = SyncManager(
            repo = repo,
            dir = tmp.root.resolve(name),
            bundledText = { BuiltInLists.read(app, it) },
            drive = { DriveClient(auth, server.url("/").toString(), http) },
        )
        fun items(id: String) = repo.parsed(repo.find(id)!!).items
        fun read(id: String) = repo.state.value.progress[id].orEmpty().keys
        fun connect() = runBlocking { sync.connectDrive() }
        fun sync() = assertTrue((sync.status.value as? SyncStatus.Failed)?.message ?: "", runBlocking { sync.sync() })
    }

    @Before
    fun setUp() {
        server.dispatcher = drive
        server.start()
    }

    @After
    fun tearDown() = server.shutdown()

    @Test
    fun twoPhonesStayInStepThroughDrive() {
        val a = Phone("a")
        a.repo.setRead("flashpoint", a.items("flashpoint").take(5).map { it.key }, true)

        // A connects: one sync file is made in the app's folder, holding the lists and progress.
        assertNull(a.connect())
        assertEquals(1, drive.files.size)
        val config = a.sync.config.value
        assertEquals(SyncProvider.Drive, config.store)
        assertEquals("reader@gmail.com", config.login)
        assertTrue(config.connected)
        val files = drive.bundle().keys
        assertTrue(files.toString(), MANIFEST_FILE in files && "flashpoint.txt" in files && "prime.txt" in files)

        // B connects with the same account: it finds that file and gets A's progress.
        val b = Phone("b")
        assertNull(b.connect())
        assertEquals(1, drive.files.size)
        assertEquals(a.read("flashpoint"), b.read("flashpoint"))

        // B reads more and edits a list; A gets both.
        b.repo.setRead("new-52", b.items("new-52").take(3).map { it.key }, true)
        b.repo.saveList(null, "# Mine\nSaga #1\n")
        b.sync()
        a.sync()
        assertEquals(b.read("new-52"), a.read("new-52"))
        assertTrue(a.repo.state.value.lists.any { a.repo.parsed(it).title == "Mine" })

        // Google's token runs out: a new one is got and the sync goes through.
        drive.valid.clear()
        a.repo.setRead("new-52", a.items("new-52").drop(3).take(2).map { it.key }, true)
        a.sync()
        assertEquals(2, a.auth.n)
        b.sync()
        assertEquals(a.read("new-52"), b.read("new-52"))
    }

    @Test
    fun disconnectingKeepsTheDataAndReconnectingResumes() {
        val a = Phone("a")
        assertNull(a.connect())
        runBlocking { a.sync.disconnect() }
        assertEquals(false, a.sync.config.value.connected)
        assertEquals(1, drive.files.size)

        a.repo.setRead("flashpoint", a.items("flashpoint").take(2).map { it.key }, true)
        assertNull(a.connect())
        assertEquals(1, drive.files.size)
        val progress = Json.parseToJsonElement(drive.bundle().getValue(MANIFEST_FILE)).toString()
        assertTrue(progress, a.items("flashpoint").first().key in progress)
    }

    @Test
    fun aPushAfterAnotherPhoneWroteKeepsOnlyWhatsPushed() {
        val a = Phone("a")
        assertNull(a.connect())
        val b = Phone("b")
        assertNull(b.connect())
        b.repo.setRead("flashpoint", b.items("flashpoint").take(4).map { it.key }, true)
        b.sync()

        val comparison = runBlocking { a.sync.compare() }.getOrThrow()
        assertTrue(comparison.remoteExists)
        assertTrue(comparison.remoteAhead)
        assertNull(runBlocking { a.sync.push() })
        // Drive is now a copy of A, without B's marks; pulling makes B a copy of it too.
        assertTrue(drive.bundle().getValue(MANIFEST_FILE).let { m -> b.items("flashpoint").first().key !in m })
        assertNull(runBlocking { b.sync.pull() })
        assertTrue(b.read("flashpoint").isEmpty())
    }
}

/** Just enough of the Google Drive v3 API: about, listing the app folder, downloading, uploading. */
class FakeDrive : Dispatcher() {
    /** id → (name, content) */
    val files = LinkedHashMap<String, Pair<String, String>>()
    val valid = mutableSetOf<String>()
    private var next = 1

    /** The files inside the one sync file. */
    fun bundle(): Map<String, String> =
        Json.parseToJsonElement(files.values.single().second).jsonObject["files"]!!.jsonObject.mapValues { it.value.jsonPrimitive.content }

    override fun dispatch(request: RecordedRequest): MockResponse {
        val token = request.getHeader("Authorization")?.removePrefix("Bearer ")
        if (token == null || token !in valid) return error(401, "Invalid Credentials", "authError")
        val url = request.requestUrl!!
        val path = url.encodedPath
        return when {
            path == "/drive/v3/about" -> json(buildJsonObject { put("user", buildJsonObject { put("emailAddress", "reader@gmail.com") }) })
            path == "/drive/v3/files" && request.method == "GET" -> {
                check(url.queryParameter("spaces") == "appDataFolder")
                val name = Regex("name = '([^']+)'").find(url.queryParameter("q").orEmpty())?.groupValues?.get(1)
                json(buildJsonObject {
                    put("files", buildJsonArray {
                        files.filter { it.value.first == name }.keys.reversed().forEach { add(buildJsonObject { put("id", it) }) }
                    })
                })
            }
            path.startsWith("/drive/v3/files/") && url.queryParameter("alt") == "media" -> {
                val f = files[path.removePrefix("/drive/v3/files/")] ?: return error(404, "File not found", "notFound")
                MockResponse().setBody(f.second)
            }
            path == "/upload/drive/v3/files" && request.method == "POST" -> {
                val type = request.getHeader("Content-Type").orEmpty()
                check(type.startsWith("multipart/related")) { type }
                val boundary = type.substringAfter("boundary=")
                val parts = request.body.readUtf8().split("--$boundary").map { it.trim() }
                    .filter { it.isNotEmpty() && it != "--" }
                    .map { it.substringAfter("\r\n\r\n").trim() }
                val meta = Json.parseToJsonElement(parts[0]).jsonObject
                check(meta["parents"].toString().contains("appDataFolder"))
                val id = "f${next++}"
                files[id] = meta["name"]!!.jsonPrimitive.content to parts[1]
                json(buildJsonObject { put("id", id) })
            }
            path.startsWith("/upload/drive/v3/files/") && request.method == "PATCH" -> {
                val id = path.removePrefix("/upload/drive/v3/files/")
                val f = files[id] ?: return error(404, "File not found", "notFound")
                files[id] = f.first to request.body.readUtf8()
                json(buildJsonObject { put("id", id) })
            }
            else -> error(400, "Unexpected ${request.method} $path", "badRequest")
        }
    }

    private fun json(o: JsonObject) = MockResponse().setHeader("Content-Type", "application/json").setBody(o.toString())

    private fun error(code: Int, message: String, reason: String) = MockResponse().setResponseCode(code).setBody(
        buildJsonObject {
            put("error", buildJsonObject {
                put("code", code)
                put("message", message)
                put("errors", buildJsonArray { add(buildJsonObject { put("reason", reason) }) })
            })
        }.toString()
    )
}
