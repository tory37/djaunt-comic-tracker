package com.djaunt.comictracker

import com.djaunt.comictracker.data.BuiltInLists
import com.djaunt.comictracker.model.Group
import com.djaunt.comictracker.model.Heading
import com.djaunt.comictracker.model.Item
import com.djaunt.comictracker.model.ListFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ListFormatTest {

    @Test
    fun parsesTitleNotesHeadingsItemsAndGroups() {
        val list = ListFormat.parse(
            """
            # My List
            > About this list

            ## Section A
            > Section note
            Batman #1
            > Item note
            ### Sub
            Robin #1-3
            Event Reading Order:
              Batman #2
              > Group item note
              Nightwing #1
            Batman Vol. 2
            // ignored
            """.trimIndent()
        )
        assertEquals("My List", list.title)
        assertEquals(listOf("About this list"), list.notes)

        val e = list.entries
        assertEquals(Heading(2, "Section A", listOf("Section note")), e[0])
        assertEquals("Batman #1", (e[1] as Item).title)
        assertEquals(listOf("Item note"), (e[1] as Item).notes)
        assertEquals(3, (e[2] as Heading).level)
        assertEquals(listOf("Robin #1", "Robin #2", "Robin #3"), e.subList(3, 6).map { (it as Item).title })

        val g = e[6] as Group
        assertEquals("Event Reading Order", g.label)
        assertEquals(listOf("Batman #2", "Nightwing #1"), g.items.map { it.title })
        assertEquals(listOf("Group item note"), g.items[0].notes)

        // A non-indented line closes the group.
        assertEquals("Batman Vol. 2", (e[7] as Item).title)
        assertEquals(8, e.size)
        assertEquals(7, list.items.size)
    }

    @Test
    fun expandsRangesOnlyWhenSensible() {
        assertEquals(listOf("X #1", "X #2"), ListFormat.expand("X #1-2"))
        assertEquals(listOf("X #8", "X #9", "X #10"), ListFormat.expand("X #8 to #10"))
        assertEquals(listOf("X #5-2"), ListFormat.expand("X #5-2"))
        assertEquals(listOf("Batman Vol. 1-3"), ListFormat.expand("Batman Vol. 1-3"))
        assertEquals(listOf("X #23.1"), ListFormat.expand("X #23.1"))
    }

    @Test
    fun keysTolerateSmallEdits() {
        fun same(a: String, b: String) = assertEquals(ListFormat.keyFor(a), ListFormat.keyFor(b))
        same("Red Hood & the Outlaws #8", "Red Hood and The Outlaws #8")
        same("Frankenstein, Agent of S.H.A.D.E. Vol. 1", "Frankenstein Agent of SHADE Vol 1")
        same("The Flash Vol. 1", "Flash Volume 1")
        same("H'el on Earth", "H’el on Earth")
        same("Batman # 7", "batman #7")
        assertTrue(ListFormat.keyFor("Batman #1") != ListFormat.keyFor("Batman #11"))
        assertTrue(ListFormat.keyFor("Superman #23.1") != ListFormat.keyFor("Superman #23"))
    }

    @Test
    fun titleRoundTripsThroughEditor() {
        val text = ListFormat.joinTitle("Hello", "## A\nB #1")
        assertEquals("Hello" to "## A\nB #1", ListFormat.splitTitle(text))
        assertEquals("Hello", ListFormat.parse(text).title)
    }

    @Test
    fun bundledListsParse() {
        val dir = File("src/main/assets/lists")
        val flashpoint = ListFormat.parse(File(dir, "flashpoint.txt").readText())
        assertEquals("Flashpoint", flashpoint.title)
        // 4 lead-in books + the event in 16 release weeks. The epilogue is in the DC Rebirth and Infinite Frontier lists.
        assertEquals(20, flashpoint.items.size)
        assertEquals("The Flash Vol. 1: The Dastardly Death of the Rogues", flashpoint.items[1].title)
        assertEquals("Week of May 11, 2011", flashpoint.items[4].title)
        assertEquals("In order: Flashpoint #1", flashpoint.items[4].notes.single())
        assertEquals("Week of August 31, 2011", flashpoint.items.last().title)
        assertEquals("In order: Flashpoint #5", flashpoint.items.last().notes.single())

        val n52 = ListFormat.parse(File(dir, "new-52.txt").readText())
        assertEquals("The New 52", n52.title)
        // 280 release weeks, then 10 stories outside continuity and 10 Injustice books.
        assertEquals(300, n52.items.size)
        assertEquals(n52.items.size, n52.keys.size)
        assertEquals(flashpoint.items.size, flashpoint.keys.size)
        assertEquals(0, n52.entries.filterIsInstance<Group>().size)
        // A section per year, 2011 to 2018, then Outside Continuity and Injustice.
        assertEquals(10, n52.entries.filterIsInstance<Heading>().count { it.level == 2 })
        assertEquals(70, n52.entries.filterIsInstance<Heading>().count { it.level == 3 })
        // Every line says which issues to read, in its note or (for a single issue) its title.
        val noIssues = n52.items.filter { item -> '#' !in item.title && item.notes.none { '#' in it } }
        assertEquals(emptyList<String>(), noIssues.map { it.title })
        assertEquals("Week of August 31, 2011", n52.items.first().title)
        assertEquals("In order: Justice League #1", n52.items.first().notes.single())
        assertEquals(280, n52.items.count { it.title.startsWith("Week of ") })
        assertEquals("Injustice: Gods Among Us: Year Five Vol. 3", n52.items.last().title)
    }

    @Test
    fun eraListsParse() {
        val dir = File("src/main/assets/lists")
        for (id in BuiltInLists.ids) assertTrue("$id.txt is missing", File(dir, "$id.txt").exists())
        val expected = listOf(
            Triple("dc-rebirth", "DC Rebirth", 283),
            Triple("infinite-frontier", "Infinite Frontier", 162),
            Triple("dawn-of-dc", "Dawn of DC", 120),
            // DC All In and the Absolute Universe grow as new weeks come out: at least this many lines.
            Triple("all-in", "DC All In", 126),
            Triple("absolute", "Absolute Universe", 94),
        )
        val ongoing = setOf("all-in", "absolute")
        for ((id, title, count) in expected) {
            val list = ListFormat.parse(File(dir, "$id.txt").readText())
            assertEquals(id, title, list.title)
            if (id in ongoing) assertTrue(id, list.items.size >= count) else assertEquals(id, count, list.items.size)
            // Titles are unique, so each line keeps its own progress, and no title was split into issues.
            assertEquals(id, list.items.size, list.keys.size)
            assertEquals(id, 0, list.entries.filterIsInstance<Group>().size)
            // A graphic novel has no issues: its note says so instead.
            val noIssues = list.items.filter { item ->
                '#' !in item.title && item.notes.none { '#' in it || "graphic novel, read as one book" in it }
            }
            assertEquals(id, emptyList<String>(), noIssues.map { it.title })
        }
        // DC Rebirth is in release weeks, 2016 to 2021 (and Red Hood: The Hill in 2024), then 24 books.
        val rebirthList = ListFormat.parse(File(dir, "dc-rebirth.txt").readText())
        val rebirth = rebirthList.items
        assertEquals(259, rebirth.count { it.title.startsWith("Week of ") })
        assertEquals(73, rebirthList.entries.filterIsInstance<Heading>().count { it.level == 3 })
        val rebirthWeek = rebirth.single { it.title == "Week of May 25, 2016" }
        assertEquals("In order: DC Universe: Rebirth #1", rebirthWeek.notes.single())
        // The Flashpoint epilogue, in reading order across four weeks.
        val issues = rebirth.flatMap { com.djaunt.comictracker.model.IssueNotes.issues(it) }
        val button = listOf("Batman #21", "The Flash #21", "Batman #22", "The Flash #22")
        assertEquals(button, issues.filter { it in button })
        // Infinite Frontier is in release weeks too, from Future State in January 2021, then 27 books.
        val frontierList = ListFormat.parse(File(dir, "infinite-frontier.txt").readText())
        val frontier = frontierList.items
        assertEquals(135, frontier.count { it.title.startsWith("Week of ") })
        assertEquals(34, frontierList.entries.filterIsInstance<Heading>().count { it.level == 3 })
        assertEquals("Week of January 6, 2021", frontier.first().title)
        // So is Dawn of DC, from the Stargirl special of 2021 that its Stargirl story follows.
        val dawnList = ListFormat.parse(File(dir, "dawn-of-dc.txt").readText())
        assertEquals(108, dawnList.items.count { it.title.startsWith("Week of ") })
        assertEquals(34, dawnList.entries.filterIsInstance<Heading>().count { it.level == 3 })
        assertEquals("Week of May 26, 2021", dawnList.items.first().title)
        // DC All In and the Absolute Universe too, from 2024 to the newest week, which their notes name.
        for ((id, first) in listOf("all-in" to "Week of August 31, 2022", "absolute" to "Week of October 9, 2024")) {
            val list = ListFormat.parse(File(dir, "$id.txt").readText())
            val weeks = list.items.filter { it.title.startsWith("Week of ") }
            assertEquals(id, first, weeks.first().title)
            val fmt = java.time.format.DateTimeFormatter.ofPattern("MMMM d, yyyy", java.util.Locale.US)
            val days = weeks.map { java.time.LocalDate.parse(it.title.removePrefix("Week of "), fmt) }
            assertEquals(id, days.sorted(), days)
            assertTrue(id, days.last() >= java.time.LocalDate.of(2026, 12, 2))
            val newest = days.last().format(fmt)
            assertTrue(id, list.notes.any { "every week up to $newest" in it })
            // A month section for each month with new comics.
            assertEquals(id, days.map { it.withDayOfMonth(1) }.distinct().size, list.entries.filterIsInstance<Heading>().count { it.level == 3 })
        }
        val beyond = frontier.flatMap { com.djaunt.comictracker.model.IssueNotes.issues(it) }.filter { it.startsWith("Flashpoint Beyond #") }
        assertEquals((0..6).map { "Flashpoint Beyond #$it" }, beyond)
    }
}
