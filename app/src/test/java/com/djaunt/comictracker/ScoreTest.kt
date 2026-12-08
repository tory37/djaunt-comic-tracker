package com.djaunt.comictracker

import com.djaunt.comictracker.data.BuiltInLists
import com.djaunt.comictracker.model.Heading
import com.djaunt.comictracker.model.IssueNotes
import com.djaunt.comictracker.model.Item
import com.djaunt.comictracker.model.ListFormat
import com.djaunt.comictracker.model.Score
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ScoreTest {

    @Test
    fun readsScoreNotes() {
        assertEquals(Score(9.1, 25), Score.parse("Critic score: 9.1/10 from 25 reviews on Comic Book Roundup."))
        assertEquals(Score(7.0, null), Score.parse("critic score: 7 / 10"))
        assertEquals("7.0", Score(7.0, null).label)
        assertNull(Score.parse("Critic score: none yet."))
        assertNull(Score.parse("Very well reviewed (9.2 average from 31 critics)."))
        assertNull(Score.parse("Critic score: 12/10"))
        assertTrue(Score.isScoreNote("Critic score: none yet."))
    }

    @Test
    fun scoreNotesAreNotIssueNotes() {
        val item = ListFormat.parse(
            "# L\nBatman: White Knight\n> Batman: White Knight #1–8\n> Critic score: 8.4/10 from 70 reviews on Comic Book Roundup.\n"
        ).items.single()
        assertEquals(Score(8.4, 70), Score.of(item))
        assertEquals(8, IssueNotes.issues(item).size)
    }

    /** Every book outside continuity has a score note (given, or "none yet"); nothing else does. */
    @Test
    fun outsideBooksAreScored() {
        val outside = setOf("Outside Continuity", "Injustice: Gods Among Us", "Injustice 2")
        var scored = 0
        var books = 0
        for (id in BuiltInLists.ids) {
            val list = ListFormat.parse(File("src/main/assets/lists/$id.txt").readText())
            var section = ""
            for (e in list.entries) {
                if (e is Heading && e.level == 2) section = e.text
                if (e !is Item) continue
                val notes = e.notes.filter { Score.isScoreNote(it) }
                if (section in outside) {
                    assertEquals("$id: ${e.title}", 1, notes.size)
                    books++
                    if (Score.of(e) != null) scored++
                } else {
                    assertEquals("$id: ${e.title}", 0, notes.size)
                }
            }
        }
        assertTrue("$books books", books >= 200)
        assertTrue("only $scored of $books books have a score", scored >= books * 9 / 10)
    }
}
