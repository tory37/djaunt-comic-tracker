package com.djaunt.comictracker.data

import com.djaunt.comictracker.model.ListFormat
import kotlinx.serialization.Serializable
import java.security.MessageDigest

/**
 * Shipped next to a built-in list as `lists/<id>.upgrade.json`: how to bring
 * a copy of an earlier version of the list up to date.
 */
@Serializable
data class ListUpgradeInfo(
    /** [ListUpgrade.fingerprint]s of every earlier version of the list that shipped in the app. */
    val previous: List<String> = emptyList(),
    /** Carries reading progress over to items that are new or renamed in this version. */
    val rules: List<ProgressRule> = emptyList(),
)

/**
 * Marks [key] as read if every key in at least one of the sets in [any] is
 * read, e.g. a whole event's issues for the event's single line.
 */
@Serializable
data class ProgressRule(val key: String, val any: List<List<String>>)

object ListUpgrade {

    /** Identifies a version of a list's text, ignoring trailing whitespace. */
    fun fingerprint(text: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(text.trimEnd().toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    /**
     * Returns [read] plus the items [rules] mark as read, each dated by the
     * latest of the reads it's based on. An item the user marked unread after
     * that stays unread. Existing marks are never changed.
     */
    fun carryOver(read: Map<String, Long>, unread: Map<String, Long>, rules: List<ProgressRule>): Map<String, Long> {
        val out = read.toMutableMap()
        for (rule in rules) {
            if (rule.key in out) continue
            val time = rule.any
                .filter { set -> set.isNotEmpty() && set.all { it in out } }
                .maxOfOrNull { set -> set.maxOf { out.getValue(it) } }
                ?: continue
            val unmarked = unread[rule.key]
            if (unmarked == null || unmarked < time) out[rule.key] = time
        }
        return out
    }

    /** [state] with [listId]'s text replaced by [text], carrying its progress over with [info]'s rules. */
    fun replace(state: AppState, listId: String, text: String, info: ListUpgradeInfo?): AppState {
        val lists = state.lists.map { if (it.id == listId) it.copy(text = text) else it }
        val read = state.progress[listId].orEmpty()
        val carried = if (info == null) read else carryOver(read, state.unread[listId].orEmpty(), info.rules)
        val progress = if (carried == read) state.progress else state.progress + (listId to carried)
        return state.copy(lists = lists, progress = progress)
    }

    /**
     * Brings every built-in list that still holds an earlier bundled version,
     * unedited, up to the version in [bundled]. Lists the user has edited are
     * left alone; they can still be reset by hand. Returns [state] itself if
     * nothing needed upgrading.
     */
    fun upgrade(state: AppState, bundled: (String) -> String?, info: (String) -> ListUpgradeInfo?): AppState {
        var s = state
        for (list in state.lists) {
            val builtIn = list.builtIn ?: continue
            val text = bundled(builtIn) ?: continue
            if (list.text.trimEnd() == text.trimEnd()) continue
            val upgrade = info(builtIn) ?: continue
            if (fingerprint(list.text) !in upgrade.previous) continue
            s = replace(s, list.id, text, upgrade)
        }
        return s
    }

    /**
     * Adds the built-in lists in [ids] that are new since this phone last looked, e.g. ones that
     * are new in an app update. A list a super list here links to is added; so is a new super list
     * whose lists are all here already. Others wait in the library. Data saved before the app
     * recorded which lists it had gets every new list, as it did then. Lists the user deleted
     * aren't added again. Returns [state] itself if nothing changed.
     */
    fun addNewBuiltIns(state: AppState, ids: List<String>, bundled: (String) -> String?): AppState {
        val legacy = state.seenBuiltIns == null
        val seen = state.seenBuiltIns ?: BuiltInLists.first
        val unseen = ids.filter { id -> id !in seen && state.lists.none { it.builtIn == id || it.id == id } }
        val nowSeen = (seen + ids).distinct()
        if (unseen.isEmpty()) return if (nowSeen == state.seenBuiltIns) state else state.copy(seenBuiltIns = nowSeen)
        val linked = state.lists.flatMap { l -> ListFormat.parse(l.text).links.map { it.ref } }.toSet()
        val have = state.lists.flatMap { listOfNotNull(it.id, it.builtIn) }.toSet()
        val new = unseen.mapNotNull { id -> bundled(id)?.let { StoredList(id, it, builtIn = id) } }.filter { l ->
            val links = ListFormat.parse(l.text).links
            legacy || l.id in linked || (links.isNotEmpty() && links.all { it.ref in have })
        }
        val (superLists, plain) = new.partition { ListFormat.parse(it.text).isSuperList }
        var lists = insertAfterBuiltIns(state.lists, plain)
        for (sl in superLists) {
            // Before the first of its lists, so it heads them.
            val refs = ListFormat.parse(sl.text).links.map { it.ref }.toSet()
            val at = lists.indexOfFirst { it.id in refs || it.builtIn in refs }
            lists = if (at < 0) insertAfterBuiltIns(lists, listOf(sl)) else lists.toMutableList().apply { add(at, sl) }
        }
        return state.copy(lists = lists, seenBuiltIns = nowSeen)
    }

    /** [lists] with [new] inserted after the last built-in list, or at the end if there's none. */
    fun insertAfterBuiltIns(lists: List<StoredList>, new: List<StoredList>): List<StoredList> {
        if (new.isEmpty()) return lists
        val last = lists.indexOfLast { it.builtIn != null }
        val at = if (last < 0) lists.size else last + 1
        return lists.toMutableList().apply { addAll(at, new) }
    }
}
