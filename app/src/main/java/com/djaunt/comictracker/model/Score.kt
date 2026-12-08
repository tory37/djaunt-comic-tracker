package com.djaunt.comictracker.model

import java.util.Locale

/**
 * A critic score for a line, read from one of its notes, e.g.
 * "Critic score: 9.1/10 from 25 reviews on Comic Book Roundup." The list shows it as a badge.
 */
data class Score(val value: Double, val reviews: Int?) {

    /** "9.1" */
    val label: String get() = String.format(Locale.US, "%.1f", value)

    companion object {
        private val regex = Regex(
            """^Critic score:\s*(\d{1,2}(?:\.\d+)?)\s*/\s*10\b(?:.*?\bfrom\s+(\d+)\s+(?:critic|review))?""",
            RegexOption.IGNORE_CASE,
        )

        /** The score [note] gives, or null if it isn't a score note. */
        fun parse(note: String): Score? {
            val m = regex.find(note.trim()) ?: return null
            val value = m.groupValues[1].toDoubleOrNull()?.takeIf { it in 0.0..10.0 } ?: return null
            return Score(value, m.groupValues[2].toIntOrNull())
        }

        /** True for a note about the score, given or not ("Critic score: none yet."). */
        fun isScoreNote(note: String): Boolean = note.trim().startsWith("Critic score:", ignoreCase = true)

        fun of(item: Item): Score? = item.notes.firstNotNullOfOrNull { parse(it) }
    }
}
