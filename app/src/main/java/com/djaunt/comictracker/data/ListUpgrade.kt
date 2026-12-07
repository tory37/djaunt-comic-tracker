package com.djaunt.comictracker.data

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
}
