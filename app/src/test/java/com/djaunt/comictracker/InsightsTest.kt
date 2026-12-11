package com.djaunt.comictracker

import com.djaunt.comictracker.model.Crossovers
import com.djaunt.comictracker.model.Insights
import com.djaunt.comictracker.model.Issues
import com.djaunt.comictracker.model.ListFormat
import com.djaunt.comictracker.model.ListProgress
import com.djaunt.comictracker.model.Optional
import com.djaunt.comictracker.model.Search
import com.djaunt.comictracker.model.Series
import com.djaunt.comictracker.ui.followRows
import com.djaunt.comictracker.ui.FollowRow
import com.djaunt.comictracker.ui.Progress
import com.djaunt.comictracker.ui.optionalLine
import com.djaunt.comictracker.ui.optionalProgress
import com.djaunt.comictracker.ui.progress
import com.djaunt.comictracker.ui.upNext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

class InsightsTest {

    private val text = """
        # Era
        ## 2016
        ### June 2016
        Week of June 1, 2016
        > In order: Batman #1 → Nightwing #1 → Superman (2016) #1
        ### July 2016
        > Starting: The Button (Batman, The Flash).
        Week of July 6, 2016
        > In order: Batman #2 → The Flash #1
        Week of July 13, 2016
        > In order: Batman #3 → Nightwing #2
        ### August 2016
        > Ending: The Button (Batman, The Flash).
        Week of August 3, 2016
        > In order: Batman #4 → Batman Annual #1 → All-Star Batman #1
        ## Outside Continuity
        A Black Label Book
        > A Black Label Book #1–3
    """.trimIndent()

    private val list = ListFormat.parse(text)
    private val weeks = list.items.filter { it.title.startsWith("Week") }
    private val zone = ZoneOffset.UTC
    private fun at(date: String, hour: Int = 12) = LocalDate.parse(date).atTime(hour, 0).toInstant(zone).toEpochMilli()

    // ---- Issues ----

    @Test
    fun issueMarksKeepTheLineInStep() {
        val week = weeks[0]
        var read = emptyMap<String, Long>()
        fun apply(issue: String, mark: Boolean, now: Long) {
            val c = Issues.mark(week, issue, mark, read, now)
            read = read - c.unread + c.read.filterKeys { it !in read }
        }
        apply("Batman #1", true, 1)
        apply("Nightwing #1", true, 2)
        assertFalse(week.key in read)
        apply("Superman (2016) #1", true, 3)
        assertEquals(3L, read[week.key]) // all three read: the week is too
        assertEquals(3L, Issues.lineReadAt(week, read))

        // Unmarking one issue of a read week keeps the others read.
        read = mapOf(week.key to 10L)
        apply("Nightwing #1", false, 20)
        assertFalse(week.key in read)
        assertTrue(Issues.isRead(week, "Batman #1", read))
        assertEquals(10L, Issues.readAt(week, "Superman (2016) #1", read))
        assertFalse(Issues.isRead(week, "Nightwing #1", read))
    }

    @Test
    fun optionalSectionsAreSetApart() {
        assertEquals(4, Optional.mainItems(list).size)
        assertEquals(listOf("A Black Label Book"), Optional.extraItems(list).map { it.title })
    }

    // ---- Search and series ----

    @Test
    fun searchFindsSingleIssues() {
        val lists = listOf("era" to list)
        val hits = Search.find(lists, "batman 2")
        assertEquals(listOf("Batman #2"), hits.map { it.issue })
        assertTrue(hits.single().exact)
        assertEquals("Week of July 6, 2016", hits.single().item.title)
        // Exact matches are marked, so they can come first.
        assertEquals(listOf("Batman #1"), Search.find(lists, "Batman #1").filter { it.exact }.map { it.issue })
        // The year in brackets can be left out.
        assertEquals(listOf("Superman (2016) #1"), Search.find(lists, "superman 1").map { it.issue })
        // Words: "batman" finds All-Star Batman too, exact matches first.
        assertTrue(Search.find(lists, "batman").any { it.issue == "All-Star Batman #1" })
        // Lines are found by title when no issue matches.
        assertEquals(listOf("A Black Label Book"), Search.find(lists, "black label").map { it.item.title }.distinct())
        assertTrue(Search.find(lists, "b").isEmpty())
    }

    @Test
    fun seriesIndexAndMatching() {
        val index = Series.index(list)
        assertEquals("Batman", index.first().name)
        assertEquals(4, index.first().issues)
        assertEquals(
            setOf("Batman", "Batman Annual", "All-Star Batman"),
            Series.matching(index, "batman").map { it.name }.toSet(),
        )
    }

    @Test
    fun rebirthOneShotsBelongToTheirSeries() {
        assertEquals("Nightwing", Issues.series("Nightwing: Rebirth #1"))
        assertEquals("Batman (2016)", Issues.series("Batman (2016) #12"))
        assertEquals("Superman: Lois and Clark", Issues.series("Superman: Lois and Clark #3"))
    }

    @Test
    fun crossoversRunFromStartToEnd() {
        val spans = Crossovers.spans(list)
        assertEquals(listOf("The Button"), spans.map { it.name })
        assertEquals(weeks.drop(1).map { it.key }, spans.single().items.map { it.key })
        val running = Crossovers.running(list)
        assertNull(running[weeks[0].key])
        assertEquals(listOf("The Button"), running[weeks[1].key])
        assertEquals(listOf("The Button"), running[weeks[3].key])
        assertNull(running[list.items.last().key])
    }

    @Test
    fun crossoversEndingTogether() {
        // One note can start or end several crossovers.
        val l = ListFormat.parse(
            """
            # Era
            ### May 2012
            > Starting: The Night of the Owls (Batman titles).
            Week of May 2, 2012
            ### June 2012
            > Starting: The Culling (Teen Titans, Superboy).
            Week of June 6, 2012
            ### July 2012
            > Ending: The Night of the Owls (Batman titles); The Culling (Teen Titans, Superboy).
            Week of July 4, 2012
            ### August 2012
            Week of August 1, 2012
            """.trimIndent()
        )
        assertEquals(listOf("The Night of the Owls", "The Culling"), Crossovers.spans(l).map { it.name })
        val running = Crossovers.running(l)
        assertEquals(listOf("The Night of the Owls", "The Culling"), running[l.items[2].key])
        assertNull(running[l.items[3].key])
    }

    @Test
    fun followingASeries() {
        val read = mapOf(weeks[0].key to 1L, Issues.key("Nightwing #2") to 2L)
        val f = followRows(list, setOf("Nightwing"), read, hideRead = false)
        assertEquals(listOf("Nightwing #1", "Nightwing #2"), f.issues.map { it.issue })
        assertEquals(2, f.read)
        assertTrue(f.issues.none { it.upNext })
        // Headings only where the series has issues.
        assertEquals(listOf("2016", "June 2016", "July 2016"), f.rows.filterIsInstance<FollowRow.Header>().map { it.heading.text })
        assertEquals(listOf("The Button"), f.issues[1].during)

        val batman = followRows(list, setOf("Batman"), read, hideRead = true)
        assertEquals("Batman #2", batman.issues.first { it.upNext }.issue)
        assertEquals(listOf("Batman #2", "Batman #3", "Batman #4"), batman.rows.filterIsInstance<FollowRow.Issue>().map { it.issue })
    }

    // ---- Pace, timeline, badges ----

    private fun progress(read: Map<String, Long>) = listOf(ListProgress("era", "dc-rebirth", list, read))

    @Test
    fun paceLeavesOutCatchingUp() {
        val now = at("2026-12-09")
        // 3 issues a week ago, and a catch-up mark of 50 issues at one moment.
        val times = listOf(now - 7 * Insights.DAY, now - 7 * Insights.DAY, now - 7 * Insights.DAY) + List(50) { now - Insights.DAY }
        val reading = Insights.reading(times)
        assertEquals(3, reading.size)
        // Read for a week only: 3 issues over a week.
        assertEquals(3.0, Insights.pace(reading, now)!!, 0.01)
        assertNull(Insights.pace(reading, now + 60 * Insights.DAY))
    }

    @Test
    fun timelineEstimatesFinish() {
        val now = at("2026-12-09")
        // Two weeks of comics read in the last fortnight: 5 issues over two weeks.
        val read = mapOf(weeks[0].key to now - 14 * Insights.DAY, weeks[1].key to now - 7 * Insights.DAY)
        val t = Insights.timeline(progress(read), listOf("dc-rebirth"), now, zone)
        val era = t.eras.single()
        assertEquals(10, era.issues) // the book outside continuity doesn't count
        assertEquals(5, era.read)
        assertEquals(5, t.issuesRead)
        assertEquals(5, t.issuesLeft)
        assertEquals(2.5, t.pace!!, 0.01)
        // 5 issues left at 2.5 a week: two weeks.
        assertEquals(now + 2 * Insights.WEEK, era.eta)
        assertEquals(0, t.current)
        // Read two weeks ago and last week, nothing yet this week: still a streak of two.
        assertEquals(2, t.streak)
    }

    @Test
    fun badgesAreEarnedWhenTheirLastPieceIsRead() {
        val read = weeks.mapIndexed { i, w -> w.key to at("2026-11-0${2 + i}") }.toMap() // Mon–Thu of one week
        val badges = Insights.badges(progress(read), listOf("dc-rebirth"), zone).associateBy { it.id }
        assertEquals(at("2026-11-05"), badges.getValue("era:dc-rebirth").earnedAt)
        assertEquals(at("2026-11-05"), badges.getValue("crossover:dc-rebirth:The Button").earnedAt)
        assertEquals(at("2026-11-02"), badges.getValue("issues:1").earnedAt)
        assertNull(badges.getValue("issues:100").earnedAt)
        assertEquals(10, badges.getValue("issues:100").have)
        assertNull(badges.getValue("streak:4").earnedAt)
        assertEquals(1, badges.getValue("streak:4").have)
        assertNull(badges.getValue("week:25").earnedAt)
        assertEquals(10, badges.getValue("week:25").have)
        assertNull(badges.getValue("extra:1").earnedAt)
        assertNotNull(badges["extra:10"])
    }

    @Test
    fun streaksCountWeeksInARow() {
        val reading = listOf(at("2026-11-16"), at("2026-11-24"), at("2026-12-01"), at("2026-12-09"))
        assertEquals(4, Insights.currentStreak(reading, at("2026-12-10"), zone))
        // Nothing yet this week: the streak still stands until the week is over.
        assertEquals(3, Insights.currentStreak(reading.dropLast(1), at("2026-12-10"), zone))
        assertEquals(0, Insights.currentStreak(reading.take(2), at("2026-12-10"), zone))
        val badges = Insights.badges(
            progress(weeks.zip(reading).associate { (w, t) -> w.key to t }), listOf("dc-rebirth"), zone,
        ).associateBy { it.id }
        assertEquals(at("2026-12-09"), badges.getValue("streak:4").earnedAt)
    }

    // ---- List progress ----

    @Test
    fun listProgressLeavesOutOptionalBooks() {
        val book = list.items.single { it.title == "A Black Label Book" }
        val allWeeks = weeks.associate { it.key to 1L }
        assertEquals(Progress(0, 4), list.progress(emptyMap()))
        assertEquals(Progress(4, 4), list.progress(allWeeks))
        assertEquals(Progress(4, 4), list.progress(allWeeks + (book.key to 1L)))
        assertNull("the main story is read, so nothing is up next", list.upNext(allWeeks))
        assertEquals(Progress(0, 1), list.optionalProgress(allWeeks))
        assertEquals(Progress(1, 1), list.optionalProgress(mapOf(book.key to 1L)))
        assertEquals("+ 1 optional book at the end", optionalLine(Progress(0, 1)))
        assertEquals("+ 3 of 12 optional books read", optionalLine(Progress(3, 12)))
        assertNull(optionalLine(Progress(0, 0)))
    }
}
