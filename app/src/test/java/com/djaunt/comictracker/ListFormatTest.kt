package com.djaunt.comictracker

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
        // 3 prelude trades + 61 checklist issues + 2 epilogue entries.
        assertEquals(66, flashpoint.items.size)
        assertEquals("Flashpoint: Reverse Flash #1", flashpoint.items[3].title)
        assertEquals("Flashpoint #5", flashpoint.items[63].title)

        val n52 = ListFormat.parse(File(dir, "new-52.txt").readText())
        assertEquals("The New 52", n52.title)
        assertEquals(639, n52.items.size)
        // Every comic is distinct (e.g. the two different Teen Titans #15s are disambiguated).
        assertEquals(n52.items.size, n52.keys.size)
        assertEquals(flashpoint.items.size, flashpoint.keys.size)
        val groups = n52.entries.filterIsInstance<Group>()
        assertEquals(20, groups.size)
        assertTrue(groups.all { it.items.isNotEmpty() })
        assertEquals(39, n52.entries.filterIsInstance<Heading>().count { it.level == 2 })
    }
}
