package com.djaunt.comictracker

import com.djaunt.comictracker.data.AppState
import com.djaunt.comictracker.data.StoredList
import com.djaunt.comictracker.sync.MANIFEST_FILE
import com.djaunt.comictracker.sync.SyncBase
import com.djaunt.comictracker.sync.SyncException
import com.djaunt.comictracker.sync.SyncMerge
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncMergeTest {

    private val fp = "# Flashpoint\nFlashpoint #1\nFlashpoint #2\n"
    private val n52 = "# New 52\nJustice League #1\n"
    private val rebirth = "# DC Rebirth\nBatman #1\n"
    private val bundled = mapOf("flashpoint" to fp, "new-52" to n52, "dc-rebirth" to rebirth)

    private fun builtIns(progress: Map<String, Map<String, Long>> = emptyMap()) = AppState(
        lists = listOf(StoredList("flashpoint", fp, "flashpoint"), StoredList("new-52", n52, "new-52")),
        progress = progress,
    )

    private fun merge(local: AppState, remote: Map<String, String>?, base: SyncBase?) =
        SyncMerge.merge(local, remote, base, bundled::get)

    /** The gist after applying a merge's push to [before]. */
    private fun apply(before: Map<String, String>?, push: Map<String, String?>): Map<String, String> {
        val files = before.orEmpty().toMutableMap()
        for ((k, v) in push) if (v == null) files.remove(k) else files[k] = v
        return files
    }

    /** Simulates one phone's first sync, making a new gist. */
    private fun firstPush(local: AppState): Triple<AppState, Map<String, String>, SyncBase> {
        val r = merge(local, null, null)
        return Triple(r.local, apply(null, r.push), r.base)
    }

    @Test
    fun firstSyncUploadsEverythingAndIsThenStable() {
        val custom = StoredList("abc", "# My Pull List!\nSaga #1\n")
        val local = builtIns(mapOf("flashpoint" to mapOf("flashpoint #1" to 5L))).let { it.copy(lists = it.lists + custom) }
        val (after, gist, base) = firstPush(local)

        assertEquals(setOf(MANIFEST_FILE, "flashpoint.txt", "new-52.txt", "my-pull-list.txt"), gist.keys)
        assertEquals(custom.text, gist["my-pull-list.txt"])
        assertTrue(gist.getValue(MANIFEST_FILE).contains("\"flashpoint #1\": 5"))
        assertEquals(local, after)

        val again = merge(after, gist, base)
        assertEquals(emptyMap<String, String?>(), again.push)
        assertEquals(after, again.local)
    }

    @Test
    fun oneSidedListChangesFlowBothWays() {
        val (local, gist, base) = firstPush(builtIns())

        // Edited on gist.github.com → taken.
        val edited = gist + ("new-52.txt" to "$n52 Aquaman #1\n")
        val pulled = merge(local, edited, base)
        assertEquals("$n52 Aquaman #1\n", pulled.local.lists[1].text)
        assertEquals(emptyMap<String, String?>(), pulled.push)

        // Edited on this phone → uploaded.
        val changed = local.copy(lists = listOf(local.lists[0].copy(text = "$fp Flashpoint #3\n"), local.lists[1]))
        val pushed = merge(changed, gist, base)
        assertEquals("$fp Flashpoint #3\n", pushed.push["flashpoint.txt"])
        assertEquals(changed.lists, pushed.local.lists)
    }

    @Test
    fun whenBothSidesEditAListThisPhoneWins() {
        val (local, gist, base) = firstPush(builtIns())
        val mine = local.copy(lists = listOf(local.lists[0].copy(text = "# Mine\n"), local.lists[1]))
        val r = merge(mine, gist + ("flashpoint.txt" to "# Theirs\n"), base)
        assertEquals("# Mine\n", r.local.lists[0].text)
        assertEquals("# Mine\n", r.push["flashpoint.txt"])
    }

    @Test
    fun deletionsPropagateUnlessTheOtherSideEdited() {
        val (local, gist, base) = firstPush(builtIns())

        // Deleted here → deleted in the gist.
        val r1 = merge(local.copy(lists = local.lists.take(1)), gist, base)
        assertEquals(mapOf("new-52.txt" to null), r1.push.filterKeys { it != MANIFEST_FILE })

        // Deleted in the gist → deleted here.
        val r2 = merge(local, gist - "new-52.txt", base)
        assertEquals(listOf("flashpoint"), r2.local.lists.map { it.id })

        // Deleted in the gist but edited here → kept and re-uploaded.
        val edited = local.copy(lists = listOf(local.lists[0], local.lists[1].copy(text = "$n52 Batman #1\n")))
        val r3 = merge(edited, gist - "new-52.txt", base)
        assertEquals(listOf("flashpoint", "new-52"), r3.local.lists.map { it.id })
        assertEquals("$n52 Batman #1\n", r3.push["new-52.txt"])
    }

    @Test
    fun textFilesAddedInTheBrowserBecomeLists() {
        val (local, gist, base) = firstPush(builtIns())
        val r = merge(local, gist + ("Hellblazer.txt" to "# Hellblazer\nHellblazer #1\n"), base)
        val added = r.local.lists.last()
        assertEquals("gist-Hellblazer", added.id)
        assertEquals("# Hellblazer\nHellblazer #1\n", added.text)
        // Recorded in the manifest, file left as it is.
        assertEquals(setOf(MANIFEST_FILE), r.push.keys)
        assertTrue(r.push.getValue(MANIFEST_FILE)!!.contains("\"Hellblazer.txt\""))
    }

    @Test
    fun progressMergesComicByComicNewestWins() {
        val (local, gist, base) = firstPush(
            builtIns(mapOf("flashpoint" to mapOf("a" to 10L, "b" to 10L, "c" to 10L))),
        )
        val here = local.copy(
            progress = mapOf("flashpoint" to mapOf("a" to 10L, "c" to 10L, "d" to 30L)),
            unread = mapOf("flashpoint" to mapOf("b" to 20L)), // b un-marked here at 20
        )
        // Meanwhile on another phone: c un-marked at 25, b read again at 15 (older than our unread), e read.
        val otherManifest = gist.getValue(MANIFEST_FILE)
            .replace("\"c\": 10", "\"e\": 12")
            .replace("\"unread\": {}", "\"unread\": {\"flashpoint\": {\"c\": 25}}")
            .replace("\"b\": 10", "\"b\": 15")
        val r = merge(here, gist + (MANIFEST_FILE to otherManifest), base)
        assertEquals(mapOf("a" to 10L, "d" to 30L, "e" to 12L), r.local.progress["flashpoint"])
        assertEquals(mapOf("b" to 20L, "c" to 25L), r.local.unread["flashpoint"])
    }

    @Test
    fun newPhoneAdoptsTheGist() {
        // Phone A: edited Flashpoint, deleted New 52, added a list, read something.
        val a = AppState(
            lists = listOf(StoredList("flashpoint", "$fp Flashpoint #3\n", "flashpoint"), StoredList("x", "# X\nX #1\n")),
            progress = mapOf("x" to mapOf("x #1" to 1L)),
        )
        val (_, gist, _) = firstPush(a)

        // Phone B: fresh install, plus one list of its own made before connecting.
        val b = builtIns().let { it.copy(lists = it.lists + StoredList("y", "# Y\n")) }
        val r = merge(b, gist, null)
        assertEquals(listOf("flashpoint", "x", "y"), r.local.lists.map { it.id })
        assertEquals("$fp Flashpoint #3\n", r.local.lists[0].text) // untouched built-in takes the gist's version
        assertEquals(mapOf("x #1" to 1L), r.local.progress["x"])
        assertEquals(setOf(MANIFEST_FILE, "y.txt"), r.push.keys) // B's own list is uploaded
    }

    @Test
    fun reorderingFollowsWhoeverMoved() {
        val (local, gist, base) = firstPush(builtIns())
        val swapped = local.copy(lists = local.lists.reversed())
        val r = merge(swapped, gist, base)
        assertEquals(listOf("new-52", "flashpoint"), r.local.lists.map { it.id })

        // The other phone pulls the new order.
        val gist2 = apply(gist, r.push)
        assertEquals(listOf("new-52", "flashpoint"), merge(local, gist2, base).local.lists.map { it.id })
    }

    @Test
    fun overwriteGistMakesTheGistACopyOfThisPhone() {
        val (_, gist, _) = firstPush(builtIns(mapOf("flashpoint" to mapOf("a" to 1L))))
        // Another list, an edit and a reading mark the phone doesn't have, all added in the gist.
        val other = apply(gist, mapOf("hellblazer.txt" to "# Hellblazer\n", "new-52.txt" to "$n52 Batman #1\n"))
        val here = AppState(
            lists = listOf(StoredList("new-52", n52, "new-52"), StoredList("y", "# Y\nY #1\n")),
            progress = mapOf("new-52" to mapOf("justice league #1" to 2L)),
        )
        val r = SyncMerge.overwriteGist(here, other)
        assertEquals(here, r.local)
        val after = apply(other, r.push)
        assertEquals(setOf(MANIFEST_FILE, "new-52.txt", "y.txt"), after.keys)
        assertEquals(n52, after["new-52.txt"])
        // A sync from here now finds nothing to do, and so does another push.
        val again = merge(here, after, r.base)
        assertEquals(emptyMap<String, String?>(), again.push)
        assertEquals(here, again.local)
        assertEquals(emptyMap<String, String?>(), SyncMerge.overwriteGist(here, after).push)
    }

    @Test
    fun overwritePhoneMakesThisPhoneACopyOfTheGist() {
        val there = AppState(
            lists = listOf(StoredList("x", "# X\nX #1\n"), StoredList("flashpoint", fp, "flashpoint")),
            progress = mapOf("x" to mapOf("x #1" to 1L)),
            unread = mapOf("flashpoint" to mapOf("flashpoint #1" to 3L)),
        )
        val (_, gist, _) = firstPush(there)
        val here = builtIns(mapOf("flashpoint" to mapOf("flashpoint #2" to 9L))).copy(changedAt = 9L)
        val r = SyncMerge.overwritePhone(here, gist + ("Hellblazer.txt" to "# Hellblazer\n"))
        assertEquals(listOf("x", "flashpoint", "gist-Hellblazer"), r.local.lists.map { it.id })
        assertEquals(there.progress, r.local.progress)
        assertEquals(there.unread, r.local.unread)
        assertEquals(9L, r.local.changedAt) // pulling isn't a change made on this phone
        // Only tidies the gist: the hand-added file is recorded in the manifest.
        assertEquals(setOf(MANIFEST_FILE), r.push.keys)
        val after = apply(gist + ("Hellblazer.txt" to "# Hellblazer\n"), r.push)
        assertEquals(emptyMap<String, String?>(), merge(r.local, after, r.base).push)
    }

    /** A phone with an app that added the DC Rebirth list. */
    private fun withRebirth(progress: Map<String, Map<String, Long>> = emptyMap()) = builtIns(progress).let {
        it.copy(lists = it.lists + StoredList("dc-rebirth", rebirth, "dc-rebirth"), seenBuiltIns = listOf("flashpoint", "new-52", "dc-rebirth"))
    }

    @Test
    fun firstSyncKeepsBuiltInListsTheGistsAppDidntHave() {
        // A gist from an app with only the first two lists, which doesn't say which built-in lists it had.
        val (_, oldGist, _) = firstPush(builtIns())
        val r = merge(withRebirth(), oldGist, null)
        assertEquals(listOf("flashpoint", "new-52", "dc-rebirth"), r.local.lists.map { it.id })
        assertEquals(rebirth, r.push["dc-rebirth.txt"])
        val gist = apply(oldGist, r.push)
        assertTrue(gist.getValue(MANIFEST_FILE).contains("\"dc-rebirth\""))

        // Deleted there since: a newly set-up phone doesn't bring it back.
        val deleted = merge(r.local.copy(lists = r.local.lists.dropLast(1)), gist, r.base)
        val after = apply(gist, deleted.push)
        assertTrue("dc-rebirth.txt" !in after)
        assertEquals(listOf("flashpoint", "new-52"), merge(withRebirth(), after, null).local.lists.map { it.id })
    }

    @Test
    fun pullKeepsBuiltInListsTheGistsAppDidntHave() {
        val (_, oldGist, _) = firstPush(builtIns())
        val here = withRebirth(mapOf("dc-rebirth" to mapOf("batman #1" to 4L)))
        val r = SyncMerge.overwritePhone(here, oldGist)
        assertEquals(listOf("flashpoint", "new-52", "dc-rebirth"), r.local.lists.map { it.id })
        assertEquals(mapOf("batman #1" to 4L), r.local.progress["dc-rebirth"])
        assertEquals(rebirth, r.push["dc-rebirth.txt"])

        // From a gist whose app had the list, and where it was deleted: pulling removes it.
        val gist = apply(oldGist, r.push).minus("dc-rebirth.txt")
        assertEquals(listOf("flashpoint", "new-52"), SyncMerge.overwritePhone(here, gist).local.lists.map { it.id })
    }

    @Test
    fun brokenManifestStopsSyncInsteadOfLosingData() {
        val (local, gist, base) = firstPush(builtIns())
        val e = runCatching { merge(local, gist + (MANIFEST_FILE to "{oops"), base) }.exceptionOrNull()
        assertTrue(e is SyncException)
    }
}
