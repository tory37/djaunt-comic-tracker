package com.djaunt.comictracker.model

/** One issue of one line of a list. */
data class IssueRef(val item: Item, val issue: String) {
    /** Where the issue sits in its line: 1-based position and how many issues the line has. */
    val place: Pair<Int, Int> get() = Issues.of(item).let { (it.indexOf(issue) + 1) to it.size }
}

/**
 * The single issues of a list in reading order, for "read the next one": a release-order line is
 * a whole week of issues, so stepping one issue at a time walks through each week's issues and
 * then on to the next week.
 */
object NextIssue {

    /** The first unread issue of the list's main story, or null once it's all read. */
    fun first(list: ReadingList, read: Map<String, Long>): IssueRef? =
        Optional.mainItems(list).firstNotNullOfOrNull { item ->
            Issues.of(item).firstOrNull { !Issues.isRead(item, it, read) }?.let { IssueRef(item, it) }
        }

    /**
     * The first unread issue after [issue] of the line [itemKey], in the same part of the list
     * (the main story or the optional books at the end), going round to that part's start if
     * everything after it is read. Null once that part is all read, or if [itemKey] isn't in the
     * list any more, in which case [first] is the place to pick up.
     */
    fun after(list: ReadingList, read: Map<String, Long>, itemKey: String, issue: String): IssueRef? {
        val main = Optional.mainItems(list)
        val part = if (main.any { it.key == itemKey }) main else Optional.extraItems(list)
        val issues = part.flatMap { item -> Issues.of(item).map { IssueRef(item, it) } }
        val at = issues.indexOfFirst { it.item.key == itemKey && it.issue == issue }
            .takeIf { it >= 0 }
            ?: issues.indexOfFirst { it.item.key == itemKey }.takeIf { it >= 0 }
            ?: return null
        val unread = { ref: IssueRef -> !Issues.isRead(ref.item, ref.issue, read) }
        return issues.subList(at + 1, issues.size).firstOrNull(unread)
            ?: issues.subList(0, at + 1).firstOrNull(unread)
    }

    /** Up to [n] unread issues after [issue] of the line [itemKey], in order, as if it were read: what comes next. */
    fun upcoming(list: ReadingList, read: Map<String, Long>, itemKey: String, issue: String, n: Int): List<IssueRef> {
        val main = Optional.mainItems(list)
        val part = if (main.any { it.key == itemKey }) main else Optional.extraItems(list)
        val issues = part.flatMap { item -> Issues.of(item).map { IssueRef(item, it) } }
        val at = issues.indexOfFirst { it.item.key == itemKey && it.issue == issue }.takeIf { it >= 0 } ?: return emptyList()
        return issues.subList(at + 1, issues.size).asSequence()
            .filter { !Issues.isRead(it.item, it.issue, read) }
            .take(n)
            .toList()
    }

    /** The issue just before [issue] of the line [itemKey], read or not, in the same part of the list. Null at the start. */
    fun before(list: ReadingList, itemKey: String, issue: String): IssueRef? {
        val main = Optional.mainItems(list)
        val part = if (main.any { it.key == itemKey }) main else Optional.extraItems(list)
        val issues = part.flatMap { item -> Issues.of(item).map { IssueRef(item, it) } }
        val at = issues.indexOfFirst { it.item.key == itemKey && it.issue == issue }
        return if (at > 0) issues[at - 1] else null
    }
}
