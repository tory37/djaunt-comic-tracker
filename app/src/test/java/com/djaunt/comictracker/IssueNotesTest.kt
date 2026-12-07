package com.djaunt.comictracker

import com.djaunt.comictracker.data.BuiltInLists
import com.djaunt.comictracker.model.IssueNotes
import com.djaunt.comictracker.model.ListFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class IssueNotesTest {

    @Test
    fun expandsRangesAndListsInOrder() {
        assertEquals(
            listOf("Batman #26", "Batman #27", "Batman #29", "Batman #30", "Batman Annual #1"),
            IssueNotes.parseLine("Batman #26–27, #29–30; Batman Annual #1"),
        )
        assertEquals(
            listOf("Flashpoint #1", "Flashpoint: The Outsider #1", "Flashpoint: The Outsider #2", "Booster Gold (2007) #44"),
            IssueNotes.parseLine("In order: Flashpoint #1 → Flashpoint: The Outsider #1–2 → Booster Gold (2007) #44"),
        )
        assertEquals(listOf("Justice League #23.1", "Action Comics #0"), IssueNotes.parseLine("Justice League #23.1; Action Comics #0"))
        assertEquals(
            listOf("Batman: Prelude to the Wedding: Robin vs. Ra's al Ghul #1"),
            IssueNotes.parseLine("Batman: Prelude to the Wedding: Robin vs. Ra's al Ghul #1"),
        )
        assertEquals(3, IssueNotes.parseLine("The Demon: Hell is Earth #1–3")?.size)
    }

    @Test
    fun skipsSentences() {
        assertNull(IssueNotes.parseLine("Already read in DC Comics: Zero Year: Batman #25"))
        assertNull(IssueNotes.parseLine("Read later, in Rotworld: Swamp Thing Annual #1"))
        assertNull(IssueNotes.parseLine("Booster Gold (2007) #44–47 also lead in. They are in the checklist parts below."))
        assertNull(IssueNotes.parseLine("Still coming out: #1–7 are out as of December 2026."))
        assertNull(IssueNotes.parseLine("Outside continuity: a graphic novel, read as one book."))
        assertNull(IssueNotes.parseLine("In order. The special leads in; the book collects only Dream Girls #1–4."))
    }

    @Test
    fun builtInListsNameTheirIssues() {
        val dir = File("src/main/assets/lists")
        for (id in BuiltInLists.ids) {
            val list = ListFormat.parse(File(dir, "$id.txt").readText())
            val without = list.items.filter { IssueNotes.issues(it).isEmpty() }
            // Graphic novels have no issues, and a few lines only finish a book read earlier.
            assertTrue("$id: ${without.map { it.title }}", without.size <= 5)
            for (item in without) {
                assertTrue(
                    "$id: ${item.title} lists no issues",
                    item.notes.any { "graphic novel" in it || "Earth One" in item.title || "Finishes" in it || "backup stories" in it },
                )
            }
            for (item in list.items) for (issue in IssueNotes.issues(item)) {
                assertTrue("$id: $issue", Regex(""".+ #\S+$""").matches(issue))
            }
        }
    }
}
