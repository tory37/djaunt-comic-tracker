package com.djaunt.comictracker

import androidx.test.core.app.ApplicationProvider
import com.djaunt.comictracker.data.BuiltInLists
import com.djaunt.comictracker.data.StoredList
import com.djaunt.comictracker.data.Repository
import com.djaunt.comictracker.model.ListFormat
import com.djaunt.comictracker.sync.GistClient
import com.djaunt.comictracker.sync.MANIFEST_FILE
import com.djaunt.comictracker.sync.SyncManager
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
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

/**
 * Two "phones" (separate data folders) syncing through a fake GitHub gist API,
 * using the real HTTP client.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SyncIntegrationTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val github = FakeGitHub()
    private val server = MockWebServer()
    private val app get() = ApplicationProvider.getApplicationContext<ComicTrackerApp>()
    private val http = OkHttpClient.Builder().proxy(Proxy.NO_PROXY).build()

    inner class Phone(name: String) {
        val repo = Repository(app, tmp.newFolder(name)).apply {
            // A phone that had every built-in list before the library came, as upgraded (new phones start empty).
            replaceState { s -> s.copy(lists = BuiltInLists.ids.map { StoredList(it, BuiltInLists.read(app, it), builtIn = it) }) }
        }
        val sync = SyncManager(
            repo = repo,
            dir = tmp.root.resolve(name),
            bundledText = { BuiltInLists.read(app, it) },
            github = { GistClient(it, server.url("/").toString(), http) },
        )
        fun items(id: String) = repo.parsed(repo.find(id)!!).items
        fun read(id: String) = repo.state.value.progress[id].orEmpty().keys
        fun connect(token: String = FakeGitHub.TOKEN) = runBlocking { sync.connect(token) }
        fun sync() = assertTrue(runBlocking { sync.sync() })
        fun compare() = runBlocking { sync.compare() }.getOrThrow()
    }

    @Before
    fun setUp() {
        server.dispatcher = github
        server.start()
        github.base = server.url("/").toString().trimEnd('/')
    }

    @After
    fun tearDown() = server.shutdown()

    /** The gist files for the built-in lists, plus the manifest. */
    private val builtInFiles = setOf(MANIFEST_FILE) + BuiltInLists.ids.map { "$it.txt" }

    @Test
    fun twoPhonesStayInStep() {
        val a = Phone("a")
        a.repo.setRead("flashpoint", a.items("flashpoint").take(5).map { it.key }, true)

        // A connects: a gist is made holding the built-in lists and the progress.
        assertNull(a.connect())
        assertEquals(1, github.gists.size)
        val gist = github.gists.values.single()
        assertEquals(builtInFiles, gist.keys)
        assertEquals(BuiltInLists.read(app, "new-52"), gist["new-52.txt"])

        // Nothing changed → nothing written.
        github.writes = 0
        a.sync()
        assertEquals(0, github.writes)

        // B: fresh install. Finds A's gist and picks up A's progress without writing anything.
        val b = Phone("b")
        assertNull(b.connect())
        assertEquals(1, github.gists.size)
        assertEquals(a.read("flashpoint"), b.read("flashpoint"))
        assertEquals(0, github.writes)

        // B: un-mark one, read two more, rename Flashpoint.
        val fp = b.items("flashpoint")
        b.repo.toggle("flashpoint", fp[0].key)
        b.repo.setRead("flashpoint", listOf(fp[5].key, fp[6].key), true)
        val (_, body) = ListFormat.splitTitle(b.repo.find("flashpoint")!!.text)
        b.repo.saveList("flashpoint", ListFormat.joinTitle("Flashpoint (my order)", body))
        b.sync()

        a.sync()
        assertEquals(fp.subList(1, 7).map { it.key }.toSet(), a.read("flashpoint"))
        assertEquals("Flashpoint (my order)", a.repo.parsed(a.repo.find("flashpoint")!!).title)

        // Edited and added on gist.github.com: A picks both up.
        github.edit("new-52.txt") { it + "Batman Beyond #1\n" }
        github.edit("hellblazer.txt") { "# Hellblazer\nHellblazer #1\nHellblazer #2\n" }
        a.sync()
        assertEquals("Batman Beyond #1", a.items("new-52").last().title)
        assertEquals(BuiltInLists.ids + "gist-hellblazer", a.repo.state.value.lists.map { it.id })

        // B gets it too; then A deletes it, and it goes from B as well.
        b.sync()
        assertNotNull(b.repo.find("gist-hellblazer"))
        a.repo.delete("gist-hellblazer")
        a.sync()
        assertTrue("hellblazer.txt" !in github.gists.values.single())
        b.sync()
        assertNull(b.repo.find("gist-hellblazer"))

        // Reordering on one phone shows on the other.
        b.repo.move("new-52", -1)
        b.sync()
        a.sync()
        assertEquals(listOf("prime", "new-52", "flashpoint") + BuiltInLists.eras.drop(2), a.repo.state.value.lists.map { it.id })

        // And after all that, both phones agree and a sync writes nothing.
        github.writes = 0
        a.sync(); b.sync()
        assertEquals(0, github.writes)
        assertEquals(a.repo.state.value.lists, b.repo.state.value.lists)
        assertEquals(a.repo.state.value.progress, b.repo.state.value.progress)
    }

    @Test
    fun aListFromAnOlderAppIsUpgradedOnANewPhone() {
        val a = Phone("a")
        assertNull(a.connect())
        // A phone still on 0.1.6 has since synced: the gist holds its Flashpoint list, all read.
        val old = javaClass.getResource("/lists-0.1.6/flashpoint.txt")!!.readText()
        val oldRead = ListFormat.parse(old).items.associate { it.key to 1000L }
        github.edit("flashpoint.txt") { old }
        github.edit(MANIFEST_FILE) { text ->
            val m = Json.parseToJsonElement(text).jsonObject
            JsonObject(m + ("read" to Json.encodeToJsonElement(mapOf("flashpoint" to oldRead))))
                .toString()
        }

        // B: a fresh install of this version. It gets the current list, with the progress carried over...
        val b = Phone("b")
        assertNull(b.connect())
        val current = BuiltInLists.read(app, "flashpoint")
        assertEquals(current, b.repo.find("flashpoint")!!.text)
        val newSince016 = setOf("The Flash Vol. 1: The Dastardly Death of the Rogues")
        val (added, kept) = b.items("flashpoint").partition { it.title in newSince016 }
        assertEquals(newSince016, added.map { it.title }.toSet())
        assertTrue(kept.all { it.key in b.read("flashpoint") })
        assertTrue(added.none { it.key in b.read("flashpoint") })
        // ...and puts both in the gist, so every phone gets them.
        assertEquals(current, github.gists.values.single()["flashpoint.txt"])
        a.sync()
        assertEquals(current, a.repo.find("flashpoint")!!.text)
        assertEquals(b.read("flashpoint"), a.read("flashpoint"))
    }

    @Test
    fun pushAndPullMakeOneSideACopyOfTheOtherAndWarnFirst() {
        val a = Phone("a")
        val b = Phone("b")
        assertNull(a.connect())
        assertNull(b.connect())
        val fp = a.items("flashpoint")

        // In step: nothing to push or pull, and nothing to warn about.
        a.compare().let {
            assertTrue(it.remoteExists)
            assertTrue(it.same)
            assertFalse(it.phoneAhead)
            assertFalse(it.remoteAhead)
            assertNotNull(it.remoteUpdatedAt)
        }

        // B reads two comics, offline. A deletes a list and reads one, and syncs.
        b.repo.setRead("flashpoint", listOf(fp[0].key, fp[1].key), true)
        a.repo.delete("new-52")
        a.repo.setRead("flashpoint", listOf(fp[2].key), true)
        a.sync()

        // B sees both sides have changes.
        b.compare().let {
            assertFalse(it.same)
            assertTrue(it.phoneAhead)
            assertTrue(it.remoteAhead)
            assertNotNull(it.phoneChangedAt)
        }
        // A has just synced, so it matches the gist.
        assertTrue(a.compare().same)

        // B pulls: its own reads are thrown away and it becomes a copy of the gist.
        assertNull(runBlocking { b.sync.pull() })
        assertEquals(BuiltInLists.ids - "new-52", b.repo.state.value.lists.map { it.id })
        assertEquals(setOf(fp[2].key), b.read("flashpoint"))
        b.compare().let { assertTrue(it.same); assertFalse(it.phoneAhead); assertFalse(it.remoteAhead) }

        // B reads one more and brings New 52 back, then pushes.
        b.repo.setRead("flashpoint", listOf(fp[3].key), true)
        b.repo.restoreBuiltIns()
        assertNull(runBlocking { b.sync.push() })
        val gist = github.gists.values.single()
        assertEquals(builtInFiles, gist.keys)
        assertTrue(gist.getValue(MANIFEST_FILE).contains(fp[3].key))
        b.compare().let { assertTrue(it.same); assertFalse(it.phoneAhead); assertFalse(it.remoteAhead) }

        // A now sees the gist is newer than it, so a push would warn; a normal sync just takes it.
        a.compare().let { assertFalse(it.same); assertTrue(it.remoteAhead); assertFalse(it.phoneAhead) }
        a.sync()
        assertEquals(b.repo.state.value.lists, a.repo.state.value.lists)
        assertEquals(b.read("flashpoint"), a.read("flashpoint"))
    }

    @Test
    fun pullUpdatesAnOldBuiltInListFromTheGist() {
        val a = Phone("a")
        assertNull(a.connect())
        github.edit("flashpoint.txt") { javaClass.getResource("/lists-0.1.6/flashpoint.txt")!!.readText() }
        assertNull(runBlocking { a.sync.pull() })
        val current = BuiltInLists.read(app, "flashpoint")
        assertEquals(current, a.repo.find("flashpoint")!!.text)
        assertEquals(current, github.gists.values.single()["flashpoint.txt"])
    }

    @Test
    fun pushMakesAGistWhenThereIsNone() {
        val a = Phone("a")
        assertNull(a.connect())
        github.gists.clear()
        assertFalse(a.compare().remoteExists)
        assertEquals("There's no gist to pull from yet.", runBlocking { a.sync.pull() })
        assertNotNull(a.repo.find("new-52"))
        assertNull(runBlocking { a.sync.push() })
        assertEquals(builtInFiles, github.gists.values.single().keys)
    }

    @Test
    fun bigFilesThatGitHubTruncatesAreFetchedInFull() {
        github.truncateOver = 1_000
        val a = Phone("a")
        assertNull(a.connect())
        val b = Phone("b")
        assertNull(b.connect())
        // Had B used the cut-short copy, it would have replaced its own lists with it.
        assertTrue(github.rawFetches > 0)
        assertEquals(BuiltInLists.read(app, "flashpoint"), b.repo.find("flashpoint")!!.text)
        assertEquals(BuiltInLists.read(app, "new-52"), b.repo.find("new-52")!!.text)
    }

    @Test
    fun aDeletedGistIsMadeAgain() {
        val a = Phone("a")
        a.repo.setRead("new-52", a.items("new-52").take(3).map { it.key }, true)
        assertNull(a.connect())
        github.gists.clear()
        a.sync()
        assertEquals(1, github.gists.size)
        assertTrue(github.gists.values.single().getValue(MANIFEST_FILE).contains(a.items("new-52")[2].key))
    }

    @Test
    fun reconnectingResumesWithoutLosingOfflineChanges() {
        val a = Phone("a")
        assertNull(a.connect())
        runBlocking { a.sync.disconnect() }
        // Deleting is the case that needs the record of the last sync: without it
        // the list would look new in the gist and come back.
        a.repo.delete("new-52")
        assertNull(a.connect())
        assertEquals(builtInFiles - "new-52.txt", github.gists.values.single().keys)
        assertNull(a.repo.find("new-52"))
    }

    @Test
    fun tokenProblemsGetClearMessages() {
        val a = Phone("a")
        assertTrue(a.connect("wrong")!!.contains("didn't accept the token"))
        github.scopes = "repo"
        assertTrue(a.connect()!!.contains("can't use gists"))
        assertEquals(false, a.sync.config.value.connected)
    }
}

/** Just enough of GitHub's gist API, held in memory. */
class FakeGitHub : Dispatcher() {
    companion object {
        const val TOKEN = "ghp_test"
    }

    lateinit var base: String
    val gists = LinkedHashMap<String, MutableMap<String, String>>()
    var scopes: String? = "gist"
    var writes = 0
    var truncateOver = Int.MAX_VALUE
    var rawFetches = 0
    private var nextId = 1
    /** Bumped on every change, to give each gist version its own updated_at. */
    private var version = 0
    private val updatedAt = HashMap<String, String>()

    private fun touch(id: String) {
        version++
        updatedAt[id] = java.time.Instant.parse("2026-12-07T00:00:00Z").plusSeconds(version.toLong()).toString()
    }

    fun edit(file: String, change: (String) -> String) {
        val (id, g) = gists.entries.single()
        g[file] = change(g[file].orEmpty())
        touch(id)
    }

    @Synchronized
    override fun dispatch(request: RecordedRequest): MockResponse {
        val path = request.path!!.substringBefore('?')
        if (path.startsWith("/raw/")) {
            rawFetches++
            val (id, name) = path.removePrefix("/raw/").split("/", limit = 2)
            return MockResponse().setBody(gists.getValue(id).getValue(name))
        }
        if (request.getHeader("Authorization") != "Bearer $TOKEN") {
            return error(401, "Bad credentials")
        }
        val body = request.body.readUtf8().takeIf { it.isNotEmpty() }?.let { Json.parseToJsonElement(it).jsonObject }
        return when {
            request.method == "GET" && path == "/user" ->
                ok(buildJsonObject { put("login", "reader") }).apply { scopes?.let { setHeader("X-OAuth-Scopes", it) } }
            request.method == "GET" && path == "/gists" -> {
                val page = request.requestUrl!!.queryParameter("page")!!.toInt()
                ok(buildJsonArray {
                    if (page == 1) for ((id, files) in gists) add(gistJson(id, files, withContent = false))
                })
            }
            scopes?.contains("gist") == false -> error(404, "Not Found")
            request.method == "POST" && path == "/gists" -> {
                writes++
                val id = "g${nextId++}"
                gists[id] = body!!["files"]!!.jsonObject.mapValues { it.value.jsonObject["content"]!!.jsonPrimitive.content }.toMutableMap()
                touch(id)
                ok(gistJson(id, gists.getValue(id)))
            }
            path.startsWith("/gists/") -> {
                val id = path.removePrefix("/gists/")
                val files = gists[id] ?: return error(404, "Not Found")
                if (request.method == "PATCH") {
                    writes++
                    for ((name, f) in body!!["files"]!!.jsonObject) {
                        if (f is JsonNull) files.remove(name) else files[name] = f.jsonObject["content"]!!.jsonPrimitive.content
                    }
                    touch(id)
                }
                ok(gistJson(id, files))
            }
            else -> error(404, "Not Found")
        }
    }

    private fun gistJson(id: String, files: Map<String, String>, withContent: Boolean = true): JsonObject = buildJsonObject {
        put("id", id)
        put("html_url", "https://gist.github.com/reader/$id")
        put("updated_at", updatedAt.getValue(id))
        putJsonObject("files") {
            for ((name, content) in files) putJsonObject(name) {
                put("filename", name)
                put("raw_url", "$base/raw/$id/$name")
                if (withContent) {
                    val truncated = content.length > truncateOver
                    put("truncated", truncated)
                    put("content", if (truncated) content.take(truncateOver) else content)
                }
            }
        }
    }

    private fun ok(json: kotlinx.serialization.json.JsonElement) =
        MockResponse().setHeader("Content-Type", "application/json").setBody(json.toString())

    private fun error(code: Int, message: String) =
        MockResponse().setResponseCode(code).setBody(buildJsonObject { put("message", message) }.toString())
}
