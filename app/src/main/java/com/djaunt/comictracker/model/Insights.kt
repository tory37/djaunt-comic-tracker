package com.djaunt.comictracker.model

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters

/** One list, with its read marks, as the insights see it. */
data class ListProgress(val id: String, val builtIn: String?, val list: ReadingList, val read: Map<String, Long>)

/**
 * Reading pace, the timeline of eras with when each should be finished, and badges. All worked
 * out from the read marks the app keeps anyway (each mark has the time it was made), so there's
 * nothing extra to store or sync.
 */
object Insights {
    const val DAY = 86_400_000L
    const val WEEK = 7 * DAY

    /**
     * More issues than this marked read at the very same moment ("Mark read up to here", a whole
     * section) is catching the app up, not reading, so pace, streaks and weeks leave them out.
     */
    const val CATCH_UP = 40

    /** Pace is the issues read in this many days, per week. */
    const val PACE_DAYS = 28

    /** Built-in lists that are still coming out: they're caught up with, not finished. */
    val ONGOING = setOf("all-in", "absolute")

    /** When each issue was read, oldest first: across all lists, an issue in two lists counted once. */
    fun issueReads(lists: List<ListProgress>): List<Long> {
        val first = HashMap<String, Long>()
        for (l in lists) {
            for (item in l.list.items.distinctBy { it.key }) {
                for (issue in Issues.of(item)) {
                    val t = Issues.readAt(item, issue, l.read) ?: continue
                    first.merge(ListFormat.keyFor(issue), t, ::minOf)
                }
            }
        }
        return first.values.sorted()
    }

    /** [times] without the catch-up marks (see [CATCH_UP]). */
    fun reading(times: List<Long>): List<Long> {
        val counts = times.groupingBy { it }.eachCount()
        return times.filter { counts.getValue(it) <= CATCH_UP }
    }

    /**
     * Issues read per week over the last [PACE_DAYS] days (or since the first read, if that's more
     * recent, but over at least a week). Null if nothing was read in that time.
     */
    fun pace(reading: List<Long>, now: Long): Double? {
        val start = now - PACE_DAYS * DAY
        val recent = reading.count { it in (start + 1)..now }
        if (recent == 0) return null
        val since = maxOf(start, reading.min())
        val span = (now - since).coerceAtLeast(WEEK)
        return recent * WEEK.toDouble() / span
    }

    // ---- Timeline ----

    data class Era(
        val listId: String,
        val builtIn: String,
        val title: String,
        /** Issues in its main story (not counting the optional books at the end). */
        val issues: Int,
        val read: Int,
        /** When its last issue was read, once it's all read. */
        val finishedAt: Long?,
        /** Still coming out: [eta] is when you'd catch up with what's out so far. */
        val ongoing: Boolean,
        /** At the current pace, when it'll be finished (or caught up with). Null without a pace, or once done. */
        val eta: Long?,
    ) {
        val done: Boolean get() = finishedAt != null
        val fraction: Float get() = if (issues == 0) 0f else read.toFloat() / issues
    }

    data class Timeline(
        /** The built-in lists, in reading order. */
        val eras: List<Era>,
        /** Issues a week, or null if nothing was read lately. */
        val pace: Double?,
        /** Index in [eras] of the first one that isn't finished, or -1. */
        val current: Int,
        val issuesRead: Int,
        val issuesLeft: Int,
        /** Weeks in a row, up to this one, with something read. */
        val streak: Int,
    )

    fun timeline(lists: List<ListProgress>, order: List<String>, now: Long, zone: ZoneId = ZoneId.systemDefault()): Timeline {
        val reads = issueReads(lists)
        val reading = reading(reads)
        val pace = pace(reading, now)
        var left = 0
        val eras = order.mapNotNull { b -> lists.firstOrNull { it.builtIn == b } }.map { l ->
            var issues = 0
            var read = 0
            var last = 0L
            for (item in Optional.mainItems(l.list)) {
                for (issue in Issues.of(item)) {
                    issues++
                    Issues.readAt(item, issue, l.read)?.let { read++; last = maxOf(last, it) }
                }
            }
            val done = issues > 0 && read == issues
            left += issues - read
            Era(
                listId = l.id,
                builtIn = l.builtIn!!,
                title = l.list.title,
                issues = issues,
                read = read,
                finishedAt = if (done) last else null,
                ongoing = l.builtIn in ONGOING,
                eta = if (done || pace == null) null else now + (left / pace * WEEK).toLong(),
            )
        }
        return Timeline(
            eras = eras,
            pace = pace,
            current = eras.indexOfFirst { !it.done },
            issuesRead = reads.size,
            issuesLeft = left,
            streak = currentStreak(reading, now, zone),
        )
    }

    // ---- Badges ----

    enum class Kind(val label: String) {
        Era("Eras"), Milestone("Milestones"), Streak("Streaks"), Week("Big weeks"), Extra("Outside continuity"), Crossover("Crossovers"),
    }

    data class Badge(
        val id: String,
        val kind: Kind,
        val title: String,
        val detail: String,
        /** When it was earned, or null if it hasn't been. */
        val earnedAt: Long?,
        /** Progress towards it, e.g. 312 of 500 issues. */
        val have: Int,
        val need: Int,
    ) {
        val earned: Boolean get() = earnedAt != null
    }

    private val eraBadges = mapOf(
        "flashpoint" to ("Timeline Reset" to "Finish Flashpoint"),
        "new-52" to ("All 52" to "Finish the New 52"),
        "dc-rebirth" to ("Reborn" to "Finish DC Rebirth"),
        "infinite-frontier" to ("Frontier Crossed" to "Finish Infinite Frontier"),
        "dawn-of-dc" to ("New Dawn" to "Finish Dawn of DC"),
        "all-in" to ("All Caught Up" to "Catch up on DC All In"),
        "absolute" to ("Absolutely Current" to "Catch up on the Absolute Universe"),
    )

    private val milestones = listOf(
        1 to "First Appearance", 100 to "Issue #100", 250 to "Issue #250", 500 to "Issue #500",
        1000 to "Issue #1000", 2500 to "Issue #2500", 5000 to "Issue #5000",
    )
    private val streaks = listOf(4 to "Pull List", 12 to "Regular", 26 to "Subscriber", 52 to "Long Box")
    private val bigWeeks = listOf(25 to "Big Week", 50 to "Event-Sized", 100 to "Giant-Size")
    private val extras = listOf(1 to "Elseworld", 10 to "Imaginary Stories", 25 to "Multiverse Tourist")

    fun badges(lists: List<ListProgress>, order: List<String>, zone: ZoneId = ZoneId.systemDefault()): List<Badge> {
        val out = mutableListOf<Badge>()
        val eras = order.mapNotNull { b -> lists.firstOrNull { it.builtIn == b } }

        // Eras.
        val finished = mutableListOf<Long?>()
        for (l in eras) {
            val (title, detail) = eraBadges[l.builtIn] ?: continue
            val b = lineBadge("era:${l.builtIn}", Kind.Era, title, detail, Optional.mainItems(l.list), l.read)
            out += b
            if (l.builtIn !in ONGOING) finished += b.earnedAt
        }
        if (finished.size > 1) {
            val have = finished.count { it != null }
            out += Badge(
                "era:all", Kind.Era, "Multiversal", "Finish every era from Flashpoint to Dawn of DC",
                if (have == finished.size) finished.maxOf { it!! } else null, have, finished.size,
            )
        }

        // Issues read.
        val reads = issueReads(lists)
        for ((n, title) in milestones) {
            out += Badge(
                "issues:$n", Kind.Milestone, title, if (n == 1) "Read your first issue" else "Read $n issues",
                reads.getOrNull(n - 1), minOf(reads.size, n), n,
            )
        }

        // Weeks in a row.
        val reading = reading(reads)
        val weeks = reading.groupBy { weekOf(it, zone) }.toSortedMap()
        val reached = HashMap<Int, Long>()
        var run = 0
        var prev: LocalDate? = null
        var longest = 0
        for ((week, times) in weeks) {
            run = if (prev != null && week == prev.plusWeeks(1)) run + 1 else 1
            prev = week
            longest = maxOf(longest, run)
            reached.putIfAbsent(run, times.min())
        }
        for ((n, title) in streaks) {
            out += Badge("streak:$n", Kind.Streak, title, "Read something $n weeks in a row", reached[n], minOf(longest, n), n)
        }

        // Most in one week.
        var most = 0
        for ((n, title) in bigWeeks) {
            var at: Long? = null
            for ((_, times) in weeks) {
                most = maxOf(most, times.size)
                if (at == null && times.size >= n) at = times.sorted()[n - 1]
            }
            out += Badge("week:$n", Kind.Week, title, "Read $n issues in one week", at, minOf(most, n), n)
        }

        // Books outside continuity.
        val extraReads = eras.flatMap { l -> Optional.extraItems(l.list).mapNotNull { Issues.lineReadAt(it, l.read) } }.sorted()
        if (eras.any { Optional.extraItems(it.list).isNotEmpty() }) {
            for ((n, title) in extras) {
                out += Badge(
                    "extra:$n", Kind.Extra, title,
                    if (n == 1) "Read a story outside continuity" else "Read $n stories outside continuity",
                    extraReads.getOrNull(n - 1), minOf(extraReads.size, n), n,
                )
            }
        }

        // Crossovers.
        for (l in eras) {
            for (span in Crossovers.spans(l.list)) {
                out += lineBadge("crossover:${l.builtIn}:${span.name}", Kind.Crossover, span.name, "Read it from start to end", span.items, l.read)
            }
        }
        return out
    }

    /** The badges you're closest to earning: started, not earned, nearest done first. */
    fun closest(badges: List<Badge>, n: Int): List<Badge> =
        badges.filter { !it.earned && it.have > 0 && it.need > 0 }
            .sortedWith(compareByDescending<Badge> { it.have.toDouble() / it.need }.thenBy { it.need - it.have })
            .take(n)

    /** The badge earned most recently, if any. */
    fun latest(badges: List<Badge>): Badge? = badges.filter { it.earned }.maxByOrNull { it.earnedAt!! }

    /** A badge for reading every one of [items]. */
    private fun lineBadge(id: String, kind: Kind, title: String, detail: String, items: List<Item>, read: Map<String, Long>): Badge {
        val times = items.map { Issues.lineReadAt(it, read) }
        val have = times.count { it != null }
        val earned = if (items.isNotEmpty() && have == items.size) times.maxOf { it!! } else null
        return Badge(id, kind, title, detail, earned, have, items.size)
    }

    // ---- Weeks ----

    /** The Monday that starts the week [time] is in. */
    fun weekOf(time: Long, zone: ZoneId): LocalDate =
        Instant.ofEpochMilli(time).atZone(zone).toLocalDate().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))

    /** Weeks in a row with something read, ending this week (or last week, if nothing's read yet this week). */
    fun currentStreak(reading: List<Long>, now: Long, zone: ZoneId): Int {
        val weeks = reading.map { weekOf(it, zone) }.toSet()
        var week = weekOf(now, zone)
        if (week !in weeks) week = week.minusWeeks(1)
        var n = 0
        while (week in weeks) { n++; week = week.minusWeeks(1) }
        return n
    }
}
