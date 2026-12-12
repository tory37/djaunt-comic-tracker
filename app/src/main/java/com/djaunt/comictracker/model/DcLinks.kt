package com.djaunt.comictracker.model

import kotlinx.serialization.Serializable
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs

/**
 * Matching an issue of a list to its book on DC Universe Infinite, so it can be opened directly
 * instead of searched for. DC's search finds candidates; this picks the one that is the same
 * series and issue number, printed nearest to when the list says the issue came out. The same
 * name can be two different books (Batman #1 of 2011 and of 2016), and the week a release-order
 * line stands for tells them apart.
 */
object DcLinks {

    /** A book on DC Universe Infinite. */
    @Serializable
    data class Book(val slug: String, val uuid: String)

    /** A book DC's search found. */
    data class Candidate(
        val title: String,
        val seriesTitle: String?,
        val issueNumber: String?,
        val printed: LocalDate?,
        val book: Book,
    ) {
        /**
         * The book as a line of a list: "Batman (2016-) #1" → "Batman (2016) #1", the way lists
         * tell runs apart.
         */
        val listTitle: String get() = title.replace(runYears) { "(${it.groupValues[1]})" }.replace(Regex("""\s+"""), " ").trim()
    }

    private val runYears = Regex("""\((\d{4})\s*[-–]\s*\d{0,4}\)""")

    /** When [item] came out, if the list says: its week, else the nearest week before it (or after, at the start). */
    data class When(val date: LocalDate, val exact: Boolean)

    private val weekFormat = DateTimeFormatter.ofPattern("MMMM d, yyyy", Locale.US)

    /** "Week of May 11, 2011" → that date; null for other lines. */
    fun weekOf(title: String): LocalDate? =
        title.removePrefix("Week of ").takeIf { it != title }
            ?.let { runCatching { LocalDate.parse(it.trim(), weekFormat) }.getOrNull() }

    fun whenOf(list: ReadingList, item: Item): When? {
        weekOf(item.title)?.let { return When(it, exact = true) }
        val items = list.items
        val at = items.indexOfFirst { it.key == item.key }.takeIf { it >= 0 } ?: return null
        val near = (at - 1 downTo 0).firstNotNullOfOrNull { weekOf(items[it].title) }
            ?: (at + 1 until items.size).firstNotNullOfOrNull { weekOf(items[it].title) }
            ?: return null
        return When(near, exact = false)
    }

    /**
     * What to type into DC's search for [issue]: its name, without the year a list adds to tell
     * series apart, and without full stops, which DC's search trips over ("O.M.A.C." finds
     * nothing from 2011, "OMAC" does).
     */
    fun query(issue: String): String =
        issue.replace(yearTag, " ").replace(".", "").replace(Regex("""\s+"""), " ").trim()

    /**
     * The candidate that is [issue], or null if none is. A line's own week must be within a few
     * weeks of the book's print date; any other line's date only ranks the candidates.
     */
    fun best(issue: String, around: When?, candidates: List<Candidate>): Candidate? {
        val series = norm(issue.substringBeforeLast(" #", ""))
        val number = number(issue.substringAfterLast(" #", "")) ?: return null
        if (series.isEmpty()) return null
        val year = yearTag.find(issue)?.groupValues?.get(1)?.toIntOrNull()
        val numbered = candidates.filter { c ->
            (number(c.issueNumber ?: "") ?: number(c.title.substringAfterLast(" #", ""))) == number
        }
        fun own(c: Candidate) = norm(c.title.substringBeforeLast(" #", ""))
        // Best is the same title. DC files some tie-ins under the event's series ("Flashpoint:
        // The World of Flashpoint #1" is Flashpoint #1 there), so its series only counts when no
        // title matches, and a title that merely ends the same way only for a line's own week.
        val matches = numbered.filter { own(it) == series }.ifEmpty {
            numbered.filter { it.seriesTitle != null && norm(it.seriesTitle) == series }
        }.ifEmpty {
            if (around?.exact == true) numbered.filter { own(it).endsWith(" $series") } else emptyList()
        }
        if (matches.isEmpty()) return null
        if (around == null) {
            if (year == null) return matches.first()
            return matches.minByOrNull { c -> c.printed?.let { abs(it.year - year) } ?: Int.MAX_VALUE }
        }
        val tolerance = if (around.exact) EXACT_DAYS else LOOSE_DAYS
        return matches
            .mapNotNull { c -> c.printed?.let { c to abs(ChronoUnit.DAYS.between(around.date, it)) } }
            .filter { it.second <= tolerance }
            .minByOrNull { it.second }
            ?.first
    }

    /** A week's issues can ship a little early or late, and DC's dates are sometimes off by a week or two. */
    private const val EXACT_DAYS = 60L

    /** Collected editions and lead-ins can be from years before the list's first week. */
    private const val LOOSE_DAYS = 365L * 6

    private val yearTag = Regex("""\((\d{4})(?:\s*[-–]\s*\d{0,4})?\)""")

    /**
     * "The Flash (2010)" and "Flash" both → "flash"; "Batman & Robin" → "batman and robin";
     * "O.M.A.C." and "OMAC" both → "omac".
     */
    fun norm(name: String): String =
        name.lowercase(Locale.US)
            .replace(yearTag, " ")
            .replace(Regex("""[.'’]"""), "")
            .replace("&", " and ")
            .replace(Regex("""[^a-z0-9½]+"""), " ")
            .trim()
            .removePrefix("the ")
            .trim()

    private fun number(s: String): String? =
        s.trim().trimStart('#').trim().takeIf { it.isNotEmpty() }?.lowercase(Locale.US)?.trimStart('0')?.ifEmpty { "0" }
}
