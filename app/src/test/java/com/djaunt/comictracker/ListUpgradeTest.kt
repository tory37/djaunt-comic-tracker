package com.djaunt.comictracker

import com.djaunt.comictracker.data.AppState
import com.djaunt.comictracker.data.ListUpgrade
import com.djaunt.comictracker.data.ListUpgradeInfo
import com.djaunt.comictracker.data.ProgressRule
import com.djaunt.comictracker.data.StoredList
import com.djaunt.comictracker.model.ListFormat
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ListUpgradeTest {

    private val assets = File("src/main/assets/lists")
    private fun bundled(id: String) = File(assets, "$id.txt").readText()
    private fun info(id: String) =
        Json.decodeFromString(ListUpgradeInfo.serializer(), File(assets, "$id.upgrade.json").readText())
    /** The lists as they shipped in 0.1.6. */
    private fun old(id: String) = javaClass.getResource("/lists-0.1.6/$id.txt")!!.readText()
    private val ids = listOf("flashpoint", "new-52")
    /** Flashpoint as it shipped in 0.1.26, the last version in Comic Book Herald's four parts. */
    private fun fp0126() = javaClass.getResource("/lists-0.1.26/flashpoint.txt")!!.readText()
    private fun weeks(text: String) = ListFormat.parse(text).items.filter { it.title.startsWith("Week of ") }
    /** The New 52 as it shipped in 0.1.28, the last version in Comic Book Herald's order. */
    private fun n520128() = javaClass.getResource("/lists-0.1.28/new-52.txt")!!.readText()
    /** DC Rebirth as it shipped in 0.1.30, the last version in Comic Book Treasury's order. */
    private fun rb0130() = javaClass.getResource("/lists-0.1.30/dc-rebirth.txt")!!.readText()
    /** Infinite Frontier as it shipped in 0.1.32, the last version in Comic Book Treasury's order. */
    private fun if0132() = javaClass.getResource("/lists-0.1.32/infinite-frontier.txt")!!.readText()
    /** Dawn of DC as it shipped in 0.1.34, the last version in Comic Book Treasury's order. */
    private fun dd0134() = javaClass.getResource("/lists-0.1.34/dawn-of-dc.txt")!!.readText()
    /** A list as it shipped in 0.1.34; DC All In and the Absolute Universe were last in reading-guide order then. */
    private fun v0134(id: String) = javaClass.getResource("/lists-0.1.34/$id.txt")!!.readText()
    private fun issuesIn(text: String) = ListFormat.parse(text).items.flatMap { com.djaunt.comictracker.model.IssueNotes.issues(it) }
    /** The issues of [now]'s weeks and of the books [old] had: everything but the books added since (outside.tsv). */
    private fun issuesExceptAdded(now: String, old: String): List<String> {
        val had = ListFormat.parse(old).items.map { it.title }.toSet()
        return ListFormat.parse(now).items.filter { it.title.startsWith("Week of ") || it.title in had }
            .flatMap { com.djaunt.comictracker.model.IssueNotes.issues(it) }
    }

    /** Lines of [now] that [old] didn't have and that aren't weeks: the Black Label and Elseworlds books added since. */
    private fun addedBooks(now: String, old: String): List<String> {
        val had = ListFormat.parse(old).items.map { it.title }.toSet()
        return ListFormat.parse(now).items.map { it.title }.filter { !it.startsWith("Week of ") && it !in had }
    }

    /** Issues of [old]'s books that were left out of [id] for having nothing to do with the DC Universe. */
    private fun leftOut(id: String, old: String): List<String> {
        val titles = File("../tools/release-order/unrelated.tsv").readLines()
            .filter { it.isNotBlank() && !it.startsWith("#") }.map { it.split('\t') }
            .filter { it[0] == id }.map { it[1] }.toSet()
        return ListFormat.parse(old).items.filter { it.title in titles }.flatMap { com.djaunt.comictracker.model.IssueNotes.issues(it) }
    }

    private fun issuesIn(list: com.djaunt.comictracker.model.ReadingList, title: String) =
        com.djaunt.comictracker.model.IssueNotes.issues(list.items.single { it.title == title })

    /**
     * Checks a list that moved from books to release weeks: its rules connect the two versions,
     * reading only [book] marks only [week] read, an outside-continuity book keeps its progress,
     * and reading everything in [text] (or in 0.1.18's version) leaves nothing (or not everything) unread.
     */
    private fun becomesWeeks(id: String, text: String, book: String, week: String) {
        val parsed = ListFormat.parse(text)
        val key = { title: String -> parsed.items.single { it.title == title }.key }
        val now = ListFormat.parse(bundled(id))
        val info = info(id)
        assertTrue(id, ListUpgrade.fingerprint(text) in info.previous)
        assertFalse(id, ListUpgrade.fingerprint(bundled(id)) in info.previous)
        for (rule in info.rules) {
            assertTrue(rule.key, rule.key in now.keys)
            for (set in rule.any) for (k in set) assertTrue("${rule.key} needs $k", k in parsed.keys)
        }
        val s = upgrade(stateWith(id, text, listOf(key(book))))
        assertEquals(bundled(id), s.lists.single().text)
        val progress = s.progress.getValue(id)
        assertEquals(listOf(week), now.items.filter { it.key in progress }.map { it.title })
        val last = now.items.last { o -> parsed.items.any { it.title == o.title } }.title
        val kept = upgrade(stateWith(id, text, listOf(key(last)))).progress.getValue(id)
        assertEquals(listOf(last), now.items.filter { it.key in kept }.map { it.title })
        for (old in listOf(text, javaClass.getResource("/lists-0.1.18/$id.txt")!!.readText())) {
            val all = upgrade(stateWith(id, old, ListFormat.parse(old).items.map { it.key })).progress.getValue(id)
            val unread = now.items.filter { it.key !in all }.map { it.title }
            // Reading everything leaves only weeks whose issues that version didn't have (in a list still coming out).
            val oldIssues = issuesIn(old).toSet()
            if (old == text) assertEquals(id, emptyList<String>(), unread.filter { week -> issuesIn(now, week).any { it in oldIssues } })
            else assertTrue(id, unread.size < now.items.size)
        }
    }

    @Test
    fun carryOverNeedsAWholeSet() {
        val rules = listOf(ProgressRule("event", listOf(listOf("a", "b"), listOf("trade"))))
        assertEquals(mapOf("a" to 1L), ListUpgrade.carryOver(mapOf("a" to 1L), emptyMap(), rules))
        assertEquals(
            mapOf("a" to 1L, "b" to 5L, "event" to 5L),
            ListUpgrade.carryOver(mapOf("a" to 1L, "b" to 5L), emptyMap(), rules),
        )
        assertEquals(mapOf("trade" to 3L, "event" to 3L), ListUpgrade.carryOver(mapOf("trade" to 3L), emptyMap(), rules))
    }

    @Test
    fun carryOverKeepsExistingMarksAndLaterUnreads() {
        val rules = listOf(ProgressRule("new", listOf(listOf("old"))))
        // Already read: date kept.
        assertEquals(mapOf("old" to 1L, "new" to 9L), ListUpgrade.carryOver(mapOf("old" to 1L, "new" to 9L), emptyMap(), rules))
        // Marked unread after the old item was read: stays unread.
        assertEquals(mapOf("old" to 1L), ListUpgrade.carryOver(mapOf("old" to 1L), mapOf("new" to 2L), rules))
        // Marked unread before: the read wins.
        assertEquals(mapOf("old" to 3L, "new" to 3L), ListUpgrade.carryOver(mapOf("old" to 3L), mapOf("new" to 2L), rules))
    }

    @Test
    fun rulesMatchTheListsTheyConnect() {
        for (id in ids) {
            val oldKeys = ListFormat.parse(old(id)).keys
            val newKeys = ListFormat.parse(bundled(id)).keys
            val upgrade = info(id)
            assertTrue(id, ListUpgrade.fingerprint(old(id)) in upgrade.previous)
            assertFalse(id, ListUpgrade.fingerprint(bundled(id)) in upgrade.previous)
            // Flashpoint's rules also read the four parts that 0.1.8 to 0.1.26 had, and the New 52's
            // the lines 0.1.28 had, which earlier rules bring older versions up to.
            val laterKeys = ListFormat.parse(if (id == "flashpoint") fp0126() else n520128()).keys
            for (rule in upgrade.rules) {
                assertTrue("$id: ${rule.key} isn't in the list", rule.key in newKeys || (id == "new-52" && rule.key in laterKeys))
                for (set in rule.any) for (k in set) assertTrue("$id: ${rule.key} needs $k, which no earlier version had", k in oldKeys || k in laterKeys)
            }
        }
    }

    private fun stateWith(id: String, text: String, read: Collection<String>) = AppState(
        lists = listOf(StoredList(id, text, builtIn = id)),
        progress = mapOf(id to read.withIndex().associate { (i, k) -> k to 1000L + i }),
    )

    private fun upgrade(s: AppState) = ListUpgrade.upgrade(s, ::bundled, ::info)

    @Test
    fun upgradesAnUneditedOldList() {
        val oldN52 = ListFormat.parse(old("new-52"))
        val rotworld = oldN52.entries.filterIsInstance<com.djaunt.comictracker.model.Group>().single { it.label == "Rotworld Reading Order" }
        val read = rotworld.items.map { it.key } + ListFormat.keyFor("Dial H for Hero Vol. 1") + ListFormat.keyFor("Batman Vol. 1")
        val s = upgrade(stateWith("new-52", old("new-52"), read))

        assertEquals(bundled("new-52"), s.lists.single().text)
        val progress = s.progress.getValue("new-52")
        assertEquals(1000L + rotworld.items.size - 1, progress[ListFormat.keyFor("Rotworld")])
        assertTrue(ListFormat.keyFor("Dial H Vol. 1") in progress)
        assertTrue(ListFormat.keyFor("Batman Vol. 1") in progress)
        assertFalse(ListFormat.keyFor("Batman: The Night of the Owls") in progress)
        // Old marks stay, so nothing is lost if the list is ever edited back.
        assertTrue(read.all { it in progress })
        // Upgrading again changes nothing.
        assertSame(s, upgrade(s))
    }

    @Test
    fun flashpointWeeksNeedEveryIssue() {
        val oldItems = ListFormat.parse(old("flashpoint")).items.map { it.key }
        val all = upgrade(stateWith("flashpoint", old("flashpoint"), oldItems)).progress.getValue("flashpoint")
        val weeks = weeks(bundled("flashpoint"))
        assertEquals(16, weeks.size)
        assertTrue(weeks.all { it.key in all })

        // 0.1.6's first ten lines are lead-ins and early tie-ins: no whole week is read.
        val some = upgrade(stateWith("flashpoint", old("flashpoint"), oldItems.take(10))).progress.getValue("flashpoint")
        assertTrue(weeks.none { it.key in some })
    }

    @Test
    fun flashpointPartsBecomeReleaseWeeks() {
        val text = fp0126()
        val parsed = ListFormat.parse(text)
        val part = { n: Int -> parsed.items.single { it.title.startsWith("Flashpoint Part $n:") }.key }
        val leadIns = parsed.items.filterNot { it.title.startsWith("Flashpoint Part") }.map { it.key }

        // Lead-ins read, the parts not: no week is read, the lead-ins stay read.
        val s = upgrade(stateWith("flashpoint", text, leadIns))
        assertEquals(bundled("flashpoint"), s.lists.single().text)
        val progress = s.progress.getValue("flashpoint")
        assertTrue(leadIns.all { it in progress })
        assertTrue(weeks(bundled("flashpoint")).none { it.key in progress })

        // Parts 1 and 2 read: only the weeks whose every issue is in those parts.
        val early = upgrade(stateWith("flashpoint", text, leadIns + part(1) + part(2))).progress.getValue("flashpoint")
        val readWeeks = weeks(bundled("flashpoint")).filter { it.key in early }.map { it.title }
        assertEquals(
            listOf("Week of May 11, 2011", "Week of June 15, 2011", "Week of June 29, 2011", "Week of July 20, 2011"),
            readWeeks,
        )

        // Every part read: every week is read.
        val done = upgrade(stateWith("flashpoint", text, parsed.items.map { it.key })).progress.getValue("flashpoint")
        assertTrue(ListFormat.parse(bundled("flashpoint")).keys.all { it in done })
    }

    @Test
    fun flashpointWeeksHoldTheSameIssuesAsTheParts() {
        fun issues(text: String) = ListFormat.parse(text).items
            .filter { it.title.startsWith("Flashpoint Part") || it.title.startsWith("Week of ") }
            .flatMap { com.djaunt.comictracker.model.IssueNotes.issues(it) }
        val before = issues(fp0126())
        val after = issues(bundled("flashpoint"))
        assertEquals(61, after.size)
        assertEquals(before.sorted(), after.sorted())
        // The main series is in order, and #1 comes first.
        assertEquals((1..5).map { "Flashpoint #$it" }, after.filter { Regex("""Flashpoint #\d""").matches(it) })
        assertEquals("Flashpoint #1", after.first())
        assertEquals("Flashpoint #5", after.last())
    }

    @Test
    fun upgradesFlashpointFrom018() {
        val text = javaClass.getResource("/lists-0.1.8/flashpoint.txt")!!.readText()
        val read = ListFormat.parse(text).items.map { it.key }
        val s = upgrade(stateWith("flashpoint", text, read))
        assertEquals(bundled("flashpoint"), s.lists.single().text)
        val now = ListFormat.parse(bundled("flashpoint")).keys
        assertTrue(now.all { it in s.progress.getValue("flashpoint") })
    }

    @Test
    fun theEpilogueMovesFromFlashpointToTheRebirthAndInfiniteFrontierLists() {
        val epilogue = listOf("DC Universe: Rebirth #1", "Flash/Batman: The Button", "Batman (2016) #50", "Flashpoint Beyond")

        val fp = javaClass.getResource("/lists-0.1.14/flashpoint.txt")!!.readText()
        val fpRead = ListFormat.parse(fp).items.map { it.key }
        val fpNow = upgrade(stateWith("flashpoint", fp, fpRead))
        assertEquals(bundled("flashpoint"), fpNow.lists.single().text)
        val fpItems = ListFormat.parse(bundled("flashpoint")).items
        assertTrue(fpItems.none { it.title in epilogue })
        assertTrue(fpItems.all { it.key in fpNow.progress.getValue("flashpoint") })

        // 0.1.8 had no epilogue in the New 52 list, 0.1.16 had it at the end: both upgrade to the list without it.
        for (version in listOf("0.1.8", "0.1.16")) {
            val n52 = javaClass.getResource("/lists-$version/new-52.txt")!!.readText()
            val n52Read = ListFormat.parse(n52).items.map { it.key }
            val n52Now = upgrade(stateWith("new-52", n52, n52Read))
            assertEquals(version, bundled("new-52"), n52Now.lists.single().text)
            val items = ListFormat.parse(bundled("new-52")).items
            assertTrue(version, items.none { it.title in epilogue })
            // Every line 0.1.18 had counts as read; lines added in 0.1.19 are new stories, so they stay unread.
            val in018 = ListFormat.parse(javaClass.getResource("/lists-0.1.18/new-52.txt")!!.readText()).keys
            assertTrue(version, items.filter { it.key in in018 }.all { it.key in n52Now.progress.getValue("new-52") })
        }
    }

    @Test
    fun newBuiltInListsAreAddedOnceAfterTheOtherBuiltIns() {
        val mine = StoredList("abc", "# Mine\nSaga #1\n")
        // Saved by an app that didn't record which built-in lists it had: only the first two.
        val before = AppState(lists = listOf(StoredList("flashpoint", "fp", "flashpoint"), StoredList("new-52", "n52", "new-52"), mine))
        val ids = listOf("flashpoint", "new-52", "dc-rebirth", "absolute")
        val texts = mapOf("dc-rebirth" to "# DC Rebirth\n", "absolute" to "# Absolute Universe\n")
        val s = ListUpgrade.addNewBuiltIns(before, ids, texts::get)
        assertEquals(listOf("flashpoint", "new-52", "dc-rebirth", "absolute", "abc"), s.lists.map { it.id })
        assertEquals("absolute", s.lists[3].builtIn)
        assertEquals("# Absolute Universe\n", s.lists[3].text)
        assertEquals(ids, s.seenBuiltIns)
        assertSame(s, ListUpgrade.addNewBuiltIns(s, ids, texts::get))

        // Deleted once added: stays deleted.
        val deleted = s.copy(lists = s.lists.filterNot { it.id == "dc-rebirth" })
        assertSame(deleted, ListUpgrade.addNewBuiltIns(deleted, ids, texts::get))

        // One of the first two lists, deleted under the older app, isn't added back either.
        val noN52 = before.copy(lists = listOf(mine))
        assertEquals(listOf("abc", "dc-rebirth", "absolute"), ListUpgrade.addNewBuiltIns(noN52, ids, texts::get).lists.map { it.id })
    }

    @Test
    fun upgradesFlashpointFrom0110() {
        val text = javaClass.getResource("/lists-0.1.10/flashpoint.txt")!!.readText()
        val read = ListFormat.parse(text).items.map { it.key }
        val s = upgrade(stateWith("flashpoint", text, read))
        assertEquals(bundled("flashpoint"), s.lists.single().text)
        // Everything read stays read, the release weeks included; The Flash Vol. 1, back in the list, is unread.
        val progress = s.progress.getValue("flashpoint")
        val unread = ListFormat.parse(bundled("flashpoint")).items.filter { it.key !in progress }
        assertEquals(listOf("The Flash Vol. 1: The Dastardly Death of the Rogues"), unread.map { it.title })
    }

    @Test
    fun leavesEditedAndCurrentListsAlone() {
        val edited = stateWith("new-52", old("new-52") + "Extra Comic #1\n", emptyList())
        assertSame(edited, upgrade(edited))
        val current = stateWith("new-52", bundled("new-52"), emptyList())
        assertSame(current, upgrade(current))
        val custom = AppState(lists = listOf(StoredList("x", old("new-52"))))
        assertSame(custom, upgrade(custom))
    }

    @Test
    fun newFiftyTwoBecomesReleaseWeeks() {
        val text = n520128()
        val parsed = ListFormat.parse(text)
        val key = { title: String -> parsed.items.single { it.title == title }.key }
        val now = ListFormat.parse(bundled("new-52"))

        // Only Justice League Vol. 1 read: only the week of Justice League #1, which had nothing else.
        val s = upgrade(stateWith("new-52", text, listOf(key("Justice League Vol. 1"))))
        assertEquals(bundled("new-52"), s.lists.single().text)
        val progress = s.progress.getValue("new-52")
        assertEquals(listOf("Week of August 31, 2011"), now.items.filter { it.key in progress }.map { it.title })

        // A stand-alone book keeps its line, and its progress.
        val alien = upgrade(stateWith("new-52", text, listOf(key("Superman: American Alien")))).progress.getValue("new-52")
        assertEquals(listOf("Superman: American Alien"), now.items.filter { it.key in alien }.map { it.title })

        // Everything read, in 0.1.28 or any earlier version: every week is read.
        for (version in listOf("0.1.8", "0.1.16", "0.1.18", "0.1.28")) {
            val old = javaClass.getResource("/lists-$version/new-52.txt")!!.readText()
            val all = upgrade(stateWith("new-52", old, ListFormat.parse(old).items.map { it.key })).progress.getValue("new-52")
            val in018 = ListFormat.parse(javaClass.getResource("/lists-0.1.18/new-52.txt")!!.readText()).keys
            // Lines added in 0.1.19 are new stories, so a list from before then has them unread.
            val unread = now.items.filter { it.key !in all }
            if (version == "0.1.28") assertEquals(version, emptyList<String>(), unread.map { it.title })
            else assertTrue(version, unread.isNotEmpty() && now.items.filter { it.key in in018 }.all { it.key in all })
        }
    }

    @Test
    fun newFiftyTwoWeeksHoldTheSameIssues() {
        fun issues(text: String) = ListFormat.parse(text).items.flatMap { com.djaunt.comictracker.model.IssueNotes.issues(it) }
        val before = issues(n520128())
        val after = issues(bundled("new-52"))
        // Justice League Vol. 8's "Justice League: Darkseid War #1" is the Darkseid War Special, already listed.
        val gone = leftOut("new-52", n520128()) + "Justice League: Darkseid War #1"
        assertEquals(before.filterNot { it in gone }.sorted(), after.sorted())
        assertEquals(3311, after.size)
        assertEquals(after.size, after.distinct().size)
        // In release order: Batman #0 came out in September 2012, between #12 and #13.
        val weeks = weeks(bundled("new-52")).flatMap { com.djaunt.comictracker.model.IssueNotes.issues(it) }
        val batman = weeks.filter { Regex("""Batman #\d+""").matches(it) }
        assertEquals(((1..12) + 0 + (13..52)).map { "Batman #$it" }, batman)
    }

    @Test
    fun rebirthBecomesReleaseWeeks() {
        val text = rb0130()
        val parsed = ListFormat.parse(text)
        val key = { title: String -> parsed.items.single { it.title == title }.key }
        val now = ListFormat.parse(bundled("dc-rebirth"))
        val info = info("dc-rebirth")
        assertTrue(ListUpgrade.fingerprint(text) in info.previous)
        assertFalse(ListUpgrade.fingerprint(bundled("dc-rebirth")) in info.previous)
        for (rule in info.rules) {
            assertTrue(rule.key, rule.key in now.keys)
            for (set in rule.any) for (k in set) assertTrue("${rule.key} needs $k", k in parsed.keys)
        }

        // Only DC Universe: Rebirth read: only its week, which had nothing else.
        val s = upgrade(stateWith("dc-rebirth", text, listOf(key("DC Universe: Rebirth"))))
        assertEquals(bundled("dc-rebirth"), s.lists.single().text)
        val progress = s.progress.getValue("dc-rebirth")
        assertEquals(listOf("Week of May 25, 2016"), now.items.filter { it.key in progress }.map { it.title })

        // A book outside continuity keeps its line and its progress.
        val book = now.items.last { o -> parsed.items.any { it.title == o.title } }.title
        val kept = upgrade(stateWith("dc-rebirth", text, listOf(key(book)))).progress.getValue("dc-rebirth")
        assertEquals(listOf(book), now.items.filter { it.key in kept }.map { it.title })

        // Everything read in 0.1.30: every week is read. From 0.1.18, the lines it had stay read.
        for (version in listOf("0.1.18", "0.1.30")) {
            val old = javaClass.getResource("/lists-$version/dc-rebirth.txt")!!.readText()
            val all = upgrade(stateWith("dc-rebirth", old, ListFormat.parse(old).items.map { it.key })).progress.getValue("dc-rebirth")
            val unread = now.items.filter { it.key !in all }.map { it.title }
            // The Black Label books added since start unread.
            if (version == "0.1.30") assertEquals(version, addedBooks(bundled("dc-rebirth"), old), unread)
            else assertTrue(version, unread.size < now.items.size)
        }
    }

    @Test
    fun rebirthWeeksHoldTheSameIssues() {
        fun issues(text: String) = ListFormat.parse(text).items.flatMap { com.djaunt.comictracker.model.IssueNotes.issues(it) }
        val before = issues(rb0130())
        val after = issuesExceptAdded(bundled("dc-rebirth"), rb0130())
        // There is no Shade #13 (its book ends with the Milk Wars special, already listed). The old list
        // used "Teen Titans (2016) Annual #1" for the Lazarus Contract Special; now both are there.
        // The Sandman Universe line (but for John Constantine: Hellblazer, now a book) and the Hanna-Barbera books are left out.
        val gone = leftOut("dc-rebirth", rb0130()).toSet()
        assertEquals(120, gone.size)
        val expected = before.filterNot { it == "Shade, The Changing Girl #13" || it in gone } + "Titans: The Lazarus Contract Special #1"
        assertEquals(expected.sorted(), after.sorted())
        assertEquals(after.size, after.distinct().size)
        val weeks = weeks(bundled("dc-rebirth"))
        val lazarus = weeks.single { "Titans: The Lazarus Contract Special #1" in it.notes.first() }
        assertEquals("Week of May 31, 2017", lazarus.title)
        val annual = weeks.single { "Teen Titans (2016) Annual #1" in it.notes.first() }
        assertEquals("Week of January 30, 2019", annual.title)
        assertTrue(weeks.none { w -> w.notes.any { "The Dreaming #" in it || "Lucifer #" in it || "John Constantine: Hellblazer #" in it } })
        // Jack Kirby's Sandman, of the DC Universe, stays.
        assertTrue(weeks.any { w -> "The Sandman Special #1" in w.notes.first() })
    }

    @Test
    fun infiniteFrontierBecomesReleaseWeeks() {
        // Every week has issues from more than one book; Tim Drake: Robin Vol. 2 alone finishes one.
        becomesWeeks("infinite-frontier", if0132(), "Tim Drake: Robin Vol. 2: A Case of Chaos", "Week of May 24, 2023")
    }

    @Test
    fun infiniteFrontierWeeksHoldTheSameIssues() {
        fun issues(text: String) = ListFormat.parse(text).items.flatMap { com.djaunt.comictracker.model.IssueNotes.issues(it) }
        val before = issues(if0132())
        val after = issuesExceptAdded(bundled("infinite-frontier"), if0132())
        // Peacekeeper-01 was listed twice, the second time as "Peacekeeper", and Justice League Incarnate has five issues.
        val gone = listOf("Batman Secret Files: Peacekeeper #1", "Justice League Incarnate #6") + leftOut("infinite-frontier", if0132())
        assertEquals(before.filterNot { it in gone }.sorted(), after.sorted())
        assertEquals(after.size, after.distinct().size)
    }

    @Test
    fun dawnOfDcBecomesReleaseWeeks() {
        // The Stargirl special of 2021 is the only issue in its week.
        becomesWeeks("dawn-of-dc", dd0134(), "Stargirl: The Lost Children", "Week of May 26, 2021")
    }

    @Test
    fun dawnOfDcWeeksHoldTheSameIssues() {
        fun issues(text: String) = ListFormat.parse(text).items.flatMap { com.djaunt.comictracker.model.IssueNotes.issues(it) }
        val after = issuesExceptAdded(bundled("dawn-of-dc"), dd0134())
        assertEquals(issues(dd0134()).sorted(), after.sorted())
        assertEquals(after.size, after.distinct().size)
    }

    @Test
    fun allInBecomesReleaseWeeks() {
        // The Supergirl special of 2023 is the only issue in its week.
        becomesWeeks("all-in", v0134("all-in"), "Supergirl: Universe End", "Week of November 1, 2023")
    }

    @Test
    fun allInWeeksHoldTheIssuesOutSoFar() {
        val before = issuesIn(v0134("all-in"))
        val after = issuesExceptAdded(bundled("all-in"), v0134("all-in"))
        // Left out: the Legion of Darkseid Special (it came out as the Omega Act Special, already listed), a note
        // the old list wrote like an issue, and issues not out yet (36 in all in December 2026; fewer as they come out).
        val gone = before.filter { it !in after }
        assertTrue(gone.toString(), "Justice League: Legion of Darkseid Special #1" in gone && "Leads into Justice League Unlimited #23." in gone)
        assertTrue(gone.size <= 36)
        // New issues and series come from ongoing.tsv as they come out.
        assertTrue(after.size >= 860)
        assertEquals(after.size, after.distinct().size)
    }

    @Test
    fun absoluteBecomesReleaseWeeks() {
        val id = "absolute"
        val text = v0134(id)
        val parsed = ListFormat.parse(text)
        val now = ListFormat.parse(bundled(id))
        val info = info(id)
        assertTrue(ListUpgrade.fingerprint(text) in info.previous)
        for (rule in info.rules) {
            assertTrue(rule.key, rule.key in now.keys)
            for (set in rule.any) for (k in set) assertTrue("${rule.key} needs $k", k in parsed.keys)
        }
        val fcbd = parsed.items.single { it.title.startsWith("FCBD 2025") }.key
        val s = upgrade(stateWith(id, text, listOf(fcbd)))
        assertEquals(bundled(id), s.lists.single().text)
        assertEquals(listOf("Week of May 3, 2025"), now.items.filter { it.key in s.progress.getValue(id) }.map { it.title })
        // Everything read: every week is read but those holding only issues the old list didn't have.
        val all = upgrade(stateWith(id, text, parsed.items.map { it.key })).progress.getValue(id)
        val before = issuesIn(text).toSet()
        val unread = now.items.filter { it.key !in all }
        assertTrue(unread.map { it.title }.toString(), unread.all { week -> issuesIn(now, week.title).none { it in before } })
        assertTrue("Week of November 25, 2026" in unread.map { it.title })
    }

    @Test
    fun absoluteWeeksHoldTheIssuesOutSoFar() {
        val before = issuesIn(v0134("absolute"))
        val after = issuesIn(bundled("absolute"))
        // Only issues not out yet are left out; issues out but not in the old list come from ongoing.tsv.
        val gone = before.filter { it !in after }
        assertTrue(gone.toString(), gone.all { it in listOf("Absolute Catwoman #5", "Absolute Catwoman #6") })
        assertTrue(after.containsAll(listOf("Absolute Wonder Woman #26", "Absolute Superman #26")))
        assertEquals(after.size, after.distinct().size)
    }
}
