package com.djaunt.comictracker

import com.djaunt.comictracker.data.AppState
import com.djaunt.comictracker.data.BuiltInLists
import com.djaunt.comictracker.data.ListUpgrade
import com.djaunt.comictracker.data.StoredList
import com.djaunt.comictracker.model.ListFormat
import com.djaunt.comictracker.model.ListJson
import com.djaunt.comictracker.ui.BuilderRows
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Writing lists back out as text and JSON, super lists, and which built-in lists a phone gets. */
class ListWriteTest {
    private val dir = File("src/main/assets/lists")
    private fun bundled(id: String) = File(dir, "$id.txt").takeIf { it.exists() }?.readText()

    @Test
    fun everyBuiltInListWritesBackAsTheSameList() {
        for (id in BuiltInLists.ids) {
            val list = ListFormat.parse(bundled(id)!!)
            assertEquals(id, list, ListFormat.parse(ListFormat.write(list)))
            assertEquals(id, list, ListJson.read(ListJson.write(list)))
            assertEquals(id, list, BuilderRows.toList(list.title, list.notes, BuilderRows.from(list)))
        }
    }

    @Test
    fun writesRunsAsRanges() {
        val list = ListFormat.parse("# L\nBatman #1-12\nBatman #14\nRobin #1\nRobin #2\n> note\nRobin #3\n")
        val text = ListFormat.write(list)
        assertTrue(text, "Batman #1-12\n" in text)
        // Two in a row, or one with a note, stay one per line.
        assertTrue(text, "Robin #1\nRobin #2\n> note\nRobin #3\n" in text)
        assertEquals(list, ListFormat.parse(text))
    }

    @Test
    fun titlesThatWouldReadAsSomethingElseAreCleanedUp() {
        assertEquals("Crisis", ListFormat.safeTitle("Crisis:"))
        assertEquals("Heading", ListFormat.safeTitle("## Heading"))
        assertEquals("list flashpoint", ListFormat.safeTitle("@list flashpoint"))
        assertEquals("Two lines", ListFormat.safeTitle("Two\nlines"))
    }

    @Test
    fun superListsLinkOtherLists() {
        val prime = ListFormat.parse(bundled("prime")!!)
        assertTrue(prime.isSuperList)
        assertEquals(listOf("flashpoint", "new-52", "dc-rebirth", "infinite-frontier", "dawn-of-dc", "all-in"), prime.links.map { it.ref })
        assertTrue(prime.items.isEmpty())
        assertEquals(1, prime.links.first().notes.size)
        // Every link is a list in the library, on one of its shelves.
        assertTrue(prime.links.all { it.ref in BuiltInLists.ids })
        assertTrue(BuiltInLists.ids.all { id -> BuiltInLists.shelves.any { id in it.ids } })
    }

    @Test
    fun readsJsonFromElsewhere() {
        val bare = ListJson.read("""["Batman #1-3", "Robin #1"]""", "Mine")
        assertEquals("Mine", bare.title)
        assertEquals(listOf("Batman #1", "Batman #2", "Batman #3", "Robin #1"), bare.items.map { it.title })

        val other = ListJson.read(
            """{"name": "Crisis", "description": "The big one", "issues": [{"name": "Crisis on Infinite Earths #1", "note": "Start"},
               {"type": "event", "name": "Tie-ins", "items": ["Infinity Inc #18"]}, {"type": "heading", "text": "After"}],}"""
        )
        assertEquals("Crisis", other.title)
        assertEquals(listOf("The big one"), other.notes)
        assertEquals(listOf("Start"), other.items.first().notes)
        assertEquals(listOf("Crisis on Infinite Earths #1", "Infinity Inc #18"), other.items.map { it.title })

        val links = ListJson.read("""{"title": "Mine", "lists": ["flashpoint", {"ref": "new-52", "notes": ["Then"]}]}""")
        assertEquals(listOf("flashpoint", "new-52"), links.links.map { it.ref })
        assertEquals(listOf("Then"), links.links[1].notes)

        val bad = runCatching { ListJson.read("{nope") }
        assertTrue(bad.exceptionOrNull() is IllegalArgumentException)
    }

    private val eras = BuiltInLists.eras

    @Test
    fun aPhoneWithTheErasGetsDcPrimeContinuity() {
        val lists = eras.map { StoredList(it, bundled(it)!!, it) }
        val before = AppState(lists = lists, seenBuiltIns = eras)
        val s = ListUpgrade.addNewBuiltIns(before, BuiltInLists.ids, ::bundled)
        // At the head of its eras.
        assertEquals(listOf("prime") + eras, s.lists.map { it.id })
        assertEquals(BuiltInLists.ids.toSet(), s.seenBuiltIns!!.toSet())
        assertSame(s, ListUpgrade.addNewBuiltIns(s, BuiltInLists.ids, ::bundled))
    }

    @Test
    fun aPhoneMissingAnEraDoesNotGetIt() {
        val lists = listOf(StoredList("absolute", bundled("absolute")!!, "absolute"))
        val s = ListUpgrade.addNewBuiltIns(AppState(lists = lists, seenBuiltIns = eras), BuiltInLists.ids, ::bundled)
        assertEquals(listOf("absolute"), s.lists.map { it.id })
        assertTrue("prime" in s.seenBuiltIns!!)
    }

    @Test
    fun aNewEraComesWithTheSuperListThatLinksIt() {
        val texts = mapOf(
            "sl" to "# SL\n@list a\n@list b\n",
            "a" to "# A\nX #1\n",
            "b" to "# B\nY #1\n",
            "c" to "# C\nZ #1\n",
        )
        val before = AppState(
            lists = listOf(StoredList("sl", texts.getValue("sl"), "sl"), StoredList("a", texts.getValue("a"), "a")),
            seenBuiltIns = listOf("sl", "a"),
        )
        val s = ListUpgrade.addNewBuiltIns(before, listOf("sl", "a", "b", "c"), texts::get)
        // b is linked from a super list here, so it comes; c waits in the library.
        assertEquals(listOf("sl", "a", "b"), s.lists.map { it.id })
        assertFalse(s.lists.any { it.id == "c" })
    }
}
