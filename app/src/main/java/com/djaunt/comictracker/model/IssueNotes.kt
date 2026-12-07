package com.djaunt.comictracker.model

/**
 * Finds the single issues a line's notes say to read, so each one can be
 * looked up on a reading app.
 *
 * An issue note lists issues separated by ";" (or "→" after "In order:"), e.g.
 * "Batman #26–27, #29–33; Batman Annual #1" or
 * "In order: Flashpoint #1 → Flashpoint: The Outsider #1–2". Notes that are
 * sentences, such as "Already read in Batman Vol. 2: Batman #13" or
 * "Read later, in …", are skipped.
 */
object IssueNotes {

    private const val NUM = """(?:[0-9][0-9A-Za-z.]*|½)"""
    private const val DASH = """\s*[–—-]\s*#?"""
    private const val RANGE = """#$NUM(?:$DASH$NUM)?"""
    private val segmentRegex = Regex("""^([^#]+?)\s+($RANGE(?:,\s*$RANGE)*)$""")
    private val partRegex = Regex("""^#($NUM)(?:$DASH($NUM))?$""")
    private const val MAX_RANGE = 200

    /** Lower-case words that can be part of a series name. Any other one means the note is a sentence. */
    private val smallWords = setOf(
        "a", "an", "and", "at", "by", "de", "for", "from", "in", "into", "is", "no", "of", "off", "on",
        "or", "out", "over", "the", "to", "up", "vs", "who", "with", "featuring", "al", "el", "la", "le",
        "von", "van",
    )

    /** The issues to read for [item], in order, without repeats. Empty if its notes list none. */
    fun issues(item: Item): List<String> =
        item.notes.flatMap { parseLine(it).orEmpty() }.distinct()

    /** The issues one note lists, or null if the note isn't a list of issues. */
    fun parseLine(note: String): List<String>? {
        var t = note.trim()
        if (t.startsWith("In order:")) t = t.removePrefix("In order:").trim()
        if ('#' !in t) return null
        val segments = (if ('→' in t) t.split('→') else t.split(';')).map { it.trim() }
        val out = mutableListOf<String>()
        for (segment in segments) {
            val m = segmentRegex.find(segment) ?: return null
            val series = m.groupValues[1].trim()
            if (!looksLikeSeries(series)) return null
            for (part in m.groupValues[2].split(',')) {
                val p = partRegex.find(part.trim()) ?: return null
                val from = p.groupValues[1]
                val to = p.groupValues[2]
                if (to.isEmpty()) {
                    out += "$series #$from"
                    continue
                }
                val a = from.toIntOrNull() ?: return null
                val b = to.toIntOrNull() ?: return null
                if (b <= a || b - a > MAX_RANGE) return null
                for (n in a..b) out += "$series #$n"
            }
        }
        return out
    }

    private fun looksLikeSeries(name: String): Boolean =
        name.split(' ', '/', ':').all { raw ->
            val w = raw.trim('(', ')', '!', '?', ',', '.', '\'', '’', '"', '-')
            w.isEmpty() || !w.first().isLowerCase() || w != w.lowercase() || w in smallWords
        }
}
