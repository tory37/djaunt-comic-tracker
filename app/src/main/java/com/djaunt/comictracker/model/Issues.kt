package com.djaunt.comictracker.model

import java.util.concurrent.ConcurrentHashMap

/**
 * Single issues, as opposed to lines. A line of a release-order list is a whole week, so its
 * read mark covers all of that week's issues. Following one series marks issues one at a time:
 * each is stored in the list's progress under its own key, [key], next to the lines' keys.
 * Such keys aren't line keys, so they never count towards a list's line progress, and sync
 * merges them like any other mark.
 */
object Issues {
    /** Starts the progress key of an issue read on its own. Line keys never start with it. */
    const val PREFIX = "~"

    fun key(issue: String): String = cached(keys, issue) { PREFIX + ListFormat.keyFor(it) }

    /** The issues a line stands for: the ones its notes list, or the line itself (a book listing none). */
    fun of(item: Item): List<String> = cached(issues, item) { IssueNotes.issues(it).ifEmpty { listOf(it.title) } }

    // Pace, the timeline and badges look at every issue of every list each time something is
    // marked read: these are worked out once per issue and line, not every time.
    private val keys = ConcurrentHashMap<String, String>()
    private val issues = ConcurrentHashMap<Item, List<String>>()

    private fun <K : Any, V : Any> cached(map: ConcurrentHashMap<K, V>, key: K, make: (K) -> V): V {
        map[key]?.let { return it }
        if (map.size > MAX_CACHED) map.clear() // lists edited many times over: start afresh
        return make(key).also { map[key] = it }
    }

    private const val MAX_CACHED = 100_000

    /**
     * "Batman (2016) #12" → "Batman (2016)". A DC Rebirth one-shot that starts a run belongs to it:
     * "Nightwing: Rebirth #1" → "Nightwing".
     */
    fun series(issue: String): String = issue.substringBeforeLast(" #", issue).trim().removeSuffix(": Rebirth")

    /** When [issue] of [item] was read: its own mark, or the line's, whichever came first. */
    fun readAt(item: Item, issue: String, read: Map<String, Long>): Long? {
        val line = read[item.key]
        val own = read[key(issue)]
        return if (line == null) own else if (own == null) line else minOf(line, own)
    }

    fun isRead(item: Item, issue: String, read: Map<String, Long>): Boolean =
        item.key in read || key(issue) in read

    /**
     * When the line [item] was read: its own mark, or else when the last of its issues was read
     * one at a time. Null if it isn't read.
     */
    fun lineReadAt(item: Item, read: Map<String, Long>): Long? {
        read[item.key]?.let { return it }
        val issues = of(item)
        if (issues.isEmpty() || issues.any { key(it) !in read }) return null
        return issues.maxOf { read.getValue(key(it)) }
    }

    /** What to mark read and unread so that [issue] of [item] becomes [mark]ed. */
    data class Change(val read: Map<String, Long>, val unread: Set<String>)

    /**
     * Marks one issue read or unread, keeping the line's own mark in step: the line becomes read
     * once all its issues are, and unmarking one issue of a read line keeps its other issues
     * read, from when the line was read.
     */
    fun mark(item: Item, issue: String, mark: Boolean, read: Map<String, Long>, now: Long): Change {
        val issues = of(item)
        return if (mark) {
            val add = mutableMapOf(key(issue) to now)
            if (item.key !in read && issues.all { it == issue || isRead(item, it, read) }) add[item.key] = now
            Change(add, emptySet())
        } else {
            val lineAt = read[item.key]
            val keep = if (lineAt == null) emptyMap() else issues
                .filter { it != issue && key(it) !in read }
                .associate { key(it) to lineAt }
            Change(keep, setOfNotNull(key(issue), item.key.takeIf { lineAt != null }))
        }
    }
}

/** Whether a line is one of a list's optional extras, read at any time or skipped. */
object Optional {
    /** Level-2 headings that start the optional part of a built-in list. */
    fun isOptionalSection(heading: Heading): Boolean =
        heading.level == 2 && (heading.text == "Outside Continuity" || heading.text.startsWith("Injustice"))

    /** The list's main story: every line before its first optional section. */
    fun mainItems(list: ReadingList): List<Item> = split(list).first

    /** The lines in its optional sections. */
    fun extraItems(list: ReadingList): List<Item> = split(list).second

    private fun split(list: ReadingList): Pair<List<Item>, List<Item>> {
        val main = mutableListOf<Item>()
        val extra = mutableListOf<Item>()
        var optional = false
        for (e in list.entries) {
            when (e) {
                is Heading -> if (isOptionalSection(e)) optional = true
                is Item -> (if (optional) extra else main) += e
                is Group -> (if (optional) extra else main) += e.items
            }
        }
        return main.distinctBy { it.key } to extra.distinctBy { it.key }
    }
}
