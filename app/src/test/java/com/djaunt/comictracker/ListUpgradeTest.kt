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
            for (rule in upgrade.rules) {
                assertTrue("$id: ${rule.key} isn't in the list", rule.key in newKeys)
                for (set in rule.any) for (k in set) assertTrue("$id: ${rule.key} needs $k, which 0.1.6 didn't have", k in oldKeys)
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
    fun flashpointPartsNeedEveryIssue() {
        val oldItems = ListFormat.parse(old("flashpoint")).items.map { it.key }
        val all = upgrade(stateWith("flashpoint", old("flashpoint"), oldItems)).progress.getValue("flashpoint")
        val parts = ListFormat.parse(bundled("flashpoint")).items.filter { it.title.startsWith("Flashpoint Part") }
        assertEquals(4, parts.size)
        assertTrue(parts.all { it.key in all })

        val some = upgrade(stateWith("flashpoint", old("flashpoint"), oldItems.take(10))).progress.getValue("flashpoint")
        assertTrue(parts.none { it.key in some })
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
        // Everything read stays read; The Flash Vol. 1, back in the list, is unread.
        val (added, kept) = ListFormat.parse(bundled("flashpoint")).items.partition { it.key !in read }
        assertEquals(listOf("The Flash Vol. 1: The Dastardly Death of the Rogues"), added.map { it.title })
        assertTrue(kept.all { it.key in s.progress.getValue("flashpoint") })
        assertTrue(added.single().key !in s.progress.getValue("flashpoint"))
    }

    @Test
    fun listsFrom0118KeepTheirProgressAndGainTheNewLines() {
        for (id in listOf("new-52", "dc-rebirth", "infinite-frontier", "dawn-of-dc", "all-in", "absolute")) {
            val text = javaClass.getResource("/lists-0.1.18/$id.txt")!!.readText()
            if (text.trimEnd() == bundled(id).trimEnd()) continue
            val oldKeys = ListFormat.parse(text).items.map { it.key }
            val s = upgrade(stateWith(id, text, oldKeys))
            assertEquals(id, bundled(id), s.lists.single().text)
            val now = ListFormat.parse(bundled(id))
            // No line was renamed or dropped, so no progress is orphaned.
            assertTrue(id, oldKeys.all { it in now.keys })
            assertTrue(id, oldKeys.all { it in s.progress.getValue(id) })
            assertTrue(id, now.items.size >= oldKeys.size)
        }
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
}
