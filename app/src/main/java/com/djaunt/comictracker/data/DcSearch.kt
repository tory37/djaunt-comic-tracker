package com.djaunt.comictracker.data

import com.djaunt.comictracker.model.DcLinks
import com.djaunt.comictracker.model.Item
import com.djaunt.comictracker.model.ReadingList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.time.LocalDate
import java.util.concurrent.TimeUnit

/**
 * Finds issues on DC Universe Infinite the way its website's search box does, one issue at a time
 * as you read, and remembers what it found on this phone (dc_links.json) so each issue is looked
 * up once. Requests go one at a time, at most one a second.
 */
class DcSearch(
    private val dir: File,
    baseUrl: String = "https://www.dcuniverseinfinite.com",
    private val http: OkHttpClient = defaultHttp,
    private val now: () -> Long = System::currentTimeMillis,
    private val gapMillis: Long = 1_000,
) {
    private val base = baseUrl.trimEnd('/')
    private val file = File(dir, "dc_links.json")
    private val lock = Any()
    private var cache: Cache = load()
    private val network = Mutex()
    private var secret: String? = null
    private var lastRequest = 0L
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Serializable
    private data class Cache(
        val found: Map<String, DcLinks.Book> = emptyMap(),
        /** Issues DC's search didn't find, and when: they're tried again after [RETRY_MILLIS]. */
        val missed: Map<String, Long> = emptyMap(),
        /** The [MATCHING] these misses were found with. Better matching tries them all again. */
        val matching: Int = 0,
    )

    private fun key(listKey: String, issue: String) = "$listKey|$issue"

    /** [issue]'s book if it's been found before. */
    fun cached(listKey: String, issue: String): DcLinks.Book? = synchronized(lock) { cache.found[key(listKey, issue)] }

    /**
     * [issue] of [item]'s book: found before, or looked up now. Null if DC's search doesn't have
     * it (or the phone is offline), so the caller falls back to a search.
     */
    suspend fun find(listKey: String, list: ReadingList, item: Item, issue: String): DcLinks.Book? {
        val k = key(listKey, issue)
        synchronized(lock) {
            cache.found[k]?.let { return it }
            cache.missed[k]?.let { if (now() - it < RETRY_MILLIS) return null }
        }
        val book = network.withLock {
            // Another lookup may have found it while this one waited.
            cached(listKey, issue)?.let { return it }
            lookUp(issue, DcLinks.whenOf(list, item))
        } ?: return null
        remember(k, book.getOrNull())
        return book.getOrNull()
    }

    /**
     * What DC's search finds for [query], for adding comics to a list: books only, as the website
     * lists them. Empty if nothing matches or DC can't be asked (offline). Shares the one-request-
     * a-second limit with the lookups.
     */
    suspend fun suggest(query: String): List<DcLinks.Candidate> {
        if (query.isBlank()) return emptyList()
        return network.withLock {
            runCatching { withContext(Dispatchers.IO) { search(query.trim()) } }.getOrDefault(emptyList())
        }
    }

    /** Looks up [issues] in the background, one by one, so they open at once when their turn comes. */
    fun prefetch(listKey: String, list: ReadingList, issues: List<Pair<Item, String>>) {
        scope.launch {
            for ((item, issue) in issues) runCatching { find(listKey, list, item, issue) }
        }
    }

    /** The book, Result(null) if DC hasn't got it, or null if DC couldn't be asked. */
    private suspend fun lookUp(issue: String, around: DcLinks.When?): Result<DcLinks.Book?>? = withContext(Dispatchers.IO) {
        try {
            val name = DcLinks.query(issue)
            // The year helps the right era's book rank high enough to be among the results.
            val queries = listOfNotNull(around?.let { "$name ${it.date.year}" }, name)
            for (q in queries) {
                DcLinks.best(issue, around, search(q))?.let { return@withContext Result.success(it.book) }
            }
            Result.success(null)
        } catch (e: Exception) {
            null
        }
    }

    private suspend fun search(query: String): List<DcLinks.Candidate> {
        val body = buildJsonObject {
            put("q", query)
            put("page", 1)
            put("per_page", PER_PAGE)
        }.toString()
        val request = Request.Builder()
            .url("$base/api/search_proxy/1/search")
            .header("X-Consumer-Key", secret())
            .post(body.toRequestBody("application/json;charset=UTF-8".toMediaType()))
            .build()
        val json = call(request) as? JsonObject ?: return emptyList()
        val root = (json["body"] as? JsonObject) ?: json
        val books = ((root["records"] as? JsonObject)?.get("book") as? JsonArray).orEmpty()
        return books.mapNotNull { (it as? JsonObject)?.let(::candidate) }
    }

    private fun candidate(o: JsonObject): DcLinks.Candidate? {
        val slug = o.str("slug") ?: return null
        val uuid = o.str("uuid") ?: return null
        return DcLinks.Candidate(
            title = o.str("title") ?: return null,
            seriesTitle = o.str("series_title"),
            issueNumber = o.str("issue_number"),
            printed = (o.str("first_print_release") ?: o.str("first_released"))
                ?.take(10)?.let { runCatching { LocalDate.parse(it) }.getOrNull() },
            book = DcLinks.Book(slug, uuid),
        )
    }

    /** The key DC's website uses for its search, which it gives to every visitor. */
    private suspend fun secret(): String {
        secret?.let { return it }
        val json = call(Request.Builder().url("$base/api/5/consumer/www").build()) as? JsonObject
        return json?.str("consumer_secret")?.also { secret = it } ?: throw IllegalStateException("no search key")
    }

    private suspend fun call(request: Request): JsonElement {
        val wait = lastRequest + gapMillis - now()
        if (wait > 0) delay(wait)
        lastRequest = now()
        http.newCall(request).execute().use { response ->
            if (response.code == 401 || response.code == 403) secret = null
            check(response.isSuccessful) { "DC search: HTTP ${response.code}" }
            return json.parseToJsonElement(response.body?.string().orEmpty())
        }
    }

    private fun remember(key: String, book: DcLinks.Book?) = synchronized(lock) {
        cache = if (book != null) cache.copy(found = cache.found + (key to book), missed = cache.missed - key)
        else cache.copy(missed = cache.missed + (key to now()))
        runCatching {
            val tmp = File(dir, "dc_links.json.tmp")
            tmp.writeText(json.encodeToString(Cache.serializer(), cache))
            tmp.renameTo(file)
        }
    }

    private fun load(): Cache = runCatching {
        json.decodeFromString(Cache.serializer(), file.readText())
    }.getOrDefault(Cache(matching = MATCHING)).let {
        if (it.matching < MATCHING) Cache(found = it.found, matching = MATCHING) else it
    }

    private fun JsonObject.str(name: String): String? =
        (this[name] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() && it != "null" }

    companion object {
        private const val PER_PAGE = 25

        /**
         * How issues are matched. Raise it when matching gets better, so issues DC's search
         * didn't find before are looked up again. 1: full stops ignored (O.M.A.C. is OMAC).
         */
        private const val MATCHING = 1
        private const val RETRY_MILLIS = 7L * 24 * 60 * 60 * 1000
        private val json = Json { ignoreUnknownKeys = true }
        private val defaultHttp = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()
    }
}
