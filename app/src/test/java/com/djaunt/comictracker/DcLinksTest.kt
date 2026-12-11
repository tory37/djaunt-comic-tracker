package com.djaunt.comictracker

import com.djaunt.comictracker.data.DcSearch
import com.djaunt.comictracker.model.DcLinks
import com.djaunt.comictracker.model.DcLinks.Candidate
import com.djaunt.comictracker.model.Issues
import com.djaunt.comictracker.model.ListFormat
import com.djaunt.comictracker.model.NextIssue
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.time.LocalDate

class DcLinksTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private fun c(title: String, series: String?, number: String, printed: String, slug: String) =
        Candidate(title, series, number, LocalDate.parse(printed), DcLinks.Book(slug, "$slug-id"))

    /** What DC's search gives for "Flashpoint #1" (trimmed). */
    private val flashpoint = listOf(
        c("Flashpoint #1", "Flashpoint", "1", "2011-05-11", "flashpoint-2011-1"),
        c("Flashpoint: The World of Flashpoint #1", "Flashpoint", "1", "2011-06-01", "flashpoint-the-world-of-flashpoint-2011-1"),
        c("Tales from the Dark Multiverse: Flashpoint #1", "Tales from the Dark Multiverse", "1", "2020-12-08", "tales-2020-1"),
        c("Flashpoint Beyond #1", "Flashpoint Beyond", "1", "2022-05-03", "flashpoint-beyond-2022-1"),
        c("Flashpoint Companion #1", "Flashpoint", "1", "2012-02-01", "flashpoint-companion-2012-1"),
    )

    private fun week(date: String) = DcLinks.When(LocalDate.parse(date), exact = true)

    @Test
    fun picksTheSameTitleNotATieInFiledUnderTheEvent() {
        assertEquals("flashpoint-2011-1", DcLinks.best("Flashpoint #1", week("2011-05-11"), flashpoint)?.book?.slug)
    }

    @Test
    fun matchesATieInByTheEndOfItsTitleInItsOwnWeek() {
        assertEquals(
            "flashpoint-the-world-of-flashpoint-2011-1",
            DcLinks.best("The World of Flashpoint #1", week("2011-06-01"), flashpoint)?.book?.slug,
        )
        // Not when the date is only a guess from a nearby line.
        assertNull(DcLinks.best("The World of Flashpoint #1", DcLinks.When(LocalDate.parse("2011-06-01"), exact = false), flashpoint))
    }

    @Test
    fun tellsSameNamedSeriesApartByDate() {
        val batman = listOf(
            c("Batman #1", "Batman (2016-)", "1", "2016-06-15", "batman-2016-1"),
            c("Batman #1", "Batman (2011-2016)", "1", "2011-09-21", "batman-2011-1"),
            c("Batman #1", "Batman (1940-2011)", "1", "1940-04-25", "batman-1940-1"),
        )
        assertEquals("batman-2011-1", DcLinks.best("Batman #1", week("2011-09-21"), batman)?.book?.slug)
        assertEquals("batman-2016-1", DcLinks.best("Batman #1", week("2016-06-15"), batman)?.book?.slug)
        // A year in the list's name: "Teen Titans (2011)" is "Teen Titans" on DC.
        val titans = listOf(c("Teen Titans #15", "Teen Titans (2011-2014)", "15", "2013-01-02", "teen-titans-2011-15"))
        assertEquals("teen-titans-2011-15", DcLinks.best("Teen Titans (2011) #15", week("2013-01-02"), titans)?.book?.slug)
        // Nothing printed near the line's week: not this book.
        assertNull(DcLinks.best("Batman #1", week("2005-01-01"), batman))
        assertNull(DcLinks.best("Batman #2", week("2011-09-21"), batman))
    }

    @Test
    fun normalisesNames() {
        assertEquals("flash", DcLinks.norm("The Flash (2010)"))
        assertEquals("batman and robin", DcLinks.norm("Batman & Robin"))
        assertEquals("Teen Titans #15", DcLinks.query("Teen Titans (2011) #15"))
        // DC's search finds nothing from 2011 for "O.M.A.C.", but does for "OMAC".
        assertEquals("OMAC #1", DcLinks.query("O.M.A.C. #1"))
        assertEquals(DcLinks.norm("OMAC"), DcLinks.norm("O.M.A.C."))
        val omac = listOf(c("OMAC #1", "OMAC (2011-2012)", "1", "2011-09-07", "omac-2011-1"))
        assertEquals("omac-2011-1", DcLinks.best("O.M.A.C. #1", week("2011-09-07"), omac)?.book?.slug)
    }

    @Test
    fun missesFromOlderMatchingAreTriedAgain() = runBlocking {
        // What 0.1.69 saved: one issue found, one not, and no record of how they were matched.
        java.io.File(tmp.root, "dc_links.json").writeText(
            """{"found": {"test|Flashpoint #1": {"slug": "flashpoint-2011-1", "uuid": "u-fp1"}}, "missed": {"test|Flashpoint #2": 1000}}""",
        )
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setBody("""{"consumer_secret": "web-key"}"""))
            server.enqueue(MockResponse().setBody("""{"records": {"book": [{"title": "Flashpoint #2", "issue_number": "2",
                "first_print_release": "2011-06-01T04:00:00Z", "slug": "flashpoint-2011-2", "uuid": "u-fp2"}]}}"""))
            val dc = DcSearch(tmp.root, server.url("/").toString(), now = { 2000L }, gapMillis = 0)
            assertEquals("flashpoint-2011-1", dc.cached("test", "Flashpoint #1")?.slug)
            assertEquals("flashpoint-2011-2", dc.find("test", list, list.items[2], "Flashpoint #2")?.slug)
        }
    }

    private val list = ListFormat.parse(
        """
        # Test
        ## Lead-in
        A Book
        > Lead #1–2
        ## Weeks
        Week of May 11, 2011
        > In order: Flashpoint #1 → Booster Gold (2007) #44
        Week of May 18, 2011
        > In order: Flashpoint #2
        ## Outside Continuity
        Extra
        > Extra #1
        """.trimIndent(),
    )

    @Test
    fun datesLinesByTheirWeekOrTheNearestOne() {
        val (lead, may11) = list.items
        assertEquals(DcLinks.When(LocalDate.of(2011, 5, 11), exact = true), DcLinks.whenOf(list, may11))
        assertEquals(DcLinks.When(LocalDate.of(2011, 5, 11), exact = false), DcLinks.whenOf(list, lead))
    }

    @Test
    fun stepsThroughIssuesOneAtATime() {
        val (lead, may11, may18) = list.items
        val read = mutableMapOf<String, Long>()
        assertEquals("Lead #1", NextIssue.first(list, read)?.issue)
        assertEquals("Lead #2", NextIssue.after(list, read, lead.key, "Lead #1")?.issue)
        assertEquals("Flashpoint #1", NextIssue.after(list, read, lead.key, "Lead #2")?.issue)
        read[Issues.key("Booster Gold (2007) #44")] = 1
        assertEquals("Flashpoint #2", NextIssue.after(list, read, may11.key, "Flashpoint #1")?.issue)
        // The end of the main story goes back round to what's still unread, not on to the extras.
        assertEquals("Lead #1", NextIssue.after(list, read, may18.key, "Flashpoint #2")?.issue)
        read[lead.key] = 1; read[may11.key] = 1; read[may18.key] = 1
        assertNull(NextIssue.after(list, read, may18.key, "Flashpoint #2"))
        assertEquals(listOf("Booster Gold (2007) #44", "Flashpoint #2"), NextIssue.upcoming(list, emptyMap(), may11.key, "Flashpoint #1", 3).map { it.issue })
        // Back an issue: across lines too, and nothing before the first.
        assertEquals("Flashpoint #1", NextIssue.before(list, may11.key, "Booster Gold (2007) #44")?.issue)
        assertEquals("Lead #2", NextIssue.before(list, may11.key, "Flashpoint #1")?.issue)
        assertNull(NextIssue.before(list, lead.key, "Lead #1"))
    }

    private val searchJson = """
        {"record_count": 2, "records": {
          "article": [{"title": "Flashpoint news"}],
          "book": [
            {"title": "Flashpoint: The World of Flashpoint #1", "series_title": "Flashpoint", "issue_number": "1",
             "first_print_release": "2011-06-01T04:00:00Z", "slug": "flashpoint-the-world-of-flashpoint-2011-1", "uuid": "u-world"},
            {"title": "Flashpoint #1", "series_title": "Flashpoint", "issue_number": 1,
             "first_print_release": "2011-05-11T04:00:00Z", "slug": "flashpoint-2011-1", "uuid": "u-fp1"}
          ]}}
    """.trimIndent()

    @Test
    fun looksUpOnceAndRemembers() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setBody("""{"consumer_secret": "web-key"}"""))
            server.enqueue(MockResponse().setBody(searchJson))
            val dc = DcSearch(tmp.root, server.url("/").toString(), gapMillis = 0)
            val may11 = list.items[1]
            assertEquals(DcLinks.Book("flashpoint-2011-1", "u-fp1"), dc.find("test", list, may11, "Flashpoint #1"))
            assertEquals("/api/5/consumer/www", server.takeRequest().path)
            val search = server.takeRequest()
            assertEquals("/api/search_proxy/1/search", search.path)
            assertEquals("web-key", search.getHeader("X-Consumer-Key"))
            assertEquals(true, search.body.readUtf8().contains("\"q\":\"Flashpoint #1 2011\""))
            // Found again without asking DC, even after the app restarts.
            val again = DcSearch(tmp.root, server.url("/").toString(), gapMillis = 0)
            assertEquals(DcLinks.Book("flashpoint-2011-1", "u-fp1"), again.find("test", list, may11, "Flashpoint #1"))
            assertEquals(2, server.requestCount)
        }
    }

    @Test
    fun offlineGivesNoBookAndTriesAgainLater() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setResponseCode(503))
            server.enqueue(MockResponse().setBody("""{"consumer_secret": "web-key"}"""))
            server.enqueue(MockResponse().setBody(searchJson))
            val dc = DcSearch(tmp.root, server.url("/").toString(), gapMillis = 0)
            val may11 = list.items[1]
            assertNull(dc.find("test", list, may11, "Flashpoint #1"))
            assertEquals("flashpoint-2011-1", dc.find("test", list, may11, "Flashpoint #1")?.slug)
        }
    }

    @Test
    fun notOnDcIsRememberedForAWhile() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setBody("""{"consumer_secret": "web-key"}"""))
            server.enqueue(MockResponse().setBody("""{"records": {"book": []}}"""))
            server.enqueue(MockResponse().setBody("""{"records": {"book": []}}"""))
            var now = 1_000L
            val dc = DcSearch(tmp.root, server.url("/").toString(), now = { now }, gapMillis = 0)
            val may18 = list.items[2]
            assertNull(dc.find("test", list, may18, "Flashpoint #2"))
            assertEquals(3, server.requestCount) // the key, then with the year and without
            assertNull(dc.find("test", list, may18, "Flashpoint #2"))
            assertEquals(3, server.requestCount)
            now += 8L * 24 * 60 * 60 * 1000
            server.enqueue(MockResponse().setBody("""{"records": {"book": []}}"""))
            server.enqueue(MockResponse().setBody("""{"records": {"book": []}}"""))
            assertNull(dc.find("test", list, may18, "Flashpoint #2"))
            assertEquals(5, server.requestCount)
        }
    }
}
