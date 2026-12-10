package com.djaunt.comictracker.model

/** Finding comics by name in every list, down to the single issues in each line's notes. */
object Search {

    /** One comic found: [issue] is the single issue that matched, or null when the line's own title did. */
    data class Hit(val listId: String, val item: Item, val issue: String?, val exact: Boolean)

    private val yearRegex = Regex("""\s*\(\d{4}[^)]*\)""")
    private val brackets = Regex("[().]")

    /** "Batman (2016) #50" → "batman 2016 50", so the query needn't have the "#" or brackets. */
    fun normalize(text: String): String =
        ListFormat.keyFor(text).replace("#", " ").replace(brackets, " ").split(' ').filter { it.isNotEmpty() }.joinToString(" ")

    /**
     * Whether [text] (normalized) contains [query] (normalized) starting at a word. A query that ends
     * in a number must match the whole number: "batman 5" finds Batman #5 but not Batman #50.
     */
    fun matches(text: String, query: String): Boolean {
        if (query.isEmpty()) return false
        var from = 0
        while (true) {
            val at = text.indexOf(query, from)
            if (at < 0) return false
            val startOk = at == 0 || text[at - 1] == ' '
            val end = at + query.length
            val endOk = !query.last().isDigit() || end == text.length || !text[end].isDigit()
            if (startOk && endOk) return true
            from = at + 1
        }
    }

    /**
     * Every line in [lists] (id → list, in the order to show them) whose title or one of whose
     * issues matches [query], at most [limit]. Exact issue matches come first; the rest are in
     * list order, then reading order.
     */
    fun find(lists: List<Pair<String, ReadingList>>, query: String, limit: Int = 300): List<Hit> =
        Index(lists).find(query, limit)

    /** The names of every line and issue in some lists, normalized once, to search as you type. */
    class Index(lists: List<Pair<String, ReadingList>>) {
        private class Line(val listId: String, val item: Item, val title: String, val issues: List<Pair<String, Set<String>>>)

        private val lines: List<Line> = lists.flatMap { (id, list) ->
            list.items.distinctBy { it.key }.map { item ->
                Line(
                    id, item, normalize(item.title),
                    // "Superman (2016) #1" is found by "superman 1" too.
                    IssueNotes.issues(item).map { it to setOf(normalize(it), normalize(it.replace(yearRegex, ""))) },
                )
            }
        }

        fun find(query: String, limit: Int = 300): List<Hit> {
            val q = normalize(query)
            if (q.length < 2) return emptyList()
            val hits = mutableListOf<Hit>()
            for (line in lines) {
                var found = false
                for ((issue, names) in line.issues) {
                    if (names.any { matches(it, q) }) {
                        hits += Hit(line.listId, line.item, issue, exact = q in names)
                        found = true
                    }
                }
                if (!found && matches(line.title, q)) hits += Hit(line.listId, line.item, null, exact = false)
            }
            return hits.sortedByDescending { it.exact }.take(limit)
        }
    }
}

/** The series in a list, for following one through it. */
object Series {

    data class Info(val name: String, val issues: Int)

    /** Every series with issues in [list], most issues first. */
    fun index(list: ReadingList): List<Info> {
        val counts = LinkedHashMap<String, MutableSet<String>>()
        for (item in list.items) {
            for (issue in IssueNotes.issues(item)) counts.getOrPut(Issues.series(issue)) { HashSet() } += issue
        }
        return counts.map { (name, issues) -> Info(name, issues.size) }
            .sortedWith(compareByDescending<Info> { it.issues }.thenBy { it.name.lowercase() })
    }

    /** The series in [index] whose name has [text] in it, ignoring case and punctuation. */
    fun matching(index: List<Info>, text: String): List<Info> {
        val q = Search.normalize(text)
        if (q.isEmpty()) return index
        return index.filter { Search.normalize(it.name).contains(q) }
    }
}

/**
 * Crossovers, from the "Starting: …" and "Ending: …" notes under a list's month headings: each
 * runs from the month it starts to the month it ends.
 */
object Crossovers {

    data class Span(
        /** Short name, e.g. "Dark Nights: Metal". */
        val name: String,
        /** The lines from its first month to its last, in order. */
        val items: List<Item>,
    )

    private const val STARTING = "Starting:"
    private const val ENDING = "Ending:"

    /** "Dark Nights: Metal, with its Dark Days lead-ins and tie-ins." → "Dark Nights: Metal". */
    fun shortName(note: String): String =
        note.trim().removeSuffix(".").substringBefore(" (").substringBefore(", ").trim()

    /**
     * The crossovers a heading's notes say start (or end) there, by [shortName]. One note can
     * name several: "Ending: The Night of the Owls (Batman titles); The Culling (Teen Titans)."
     */
    private fun named(notes: List<String>, prefix: String): List<String> =
        notes.filter { it.startsWith(prefix) }
            .flatMap { it.removePrefix(prefix).split(';') }
            .map(::shortName)
            .filter { it.isNotEmpty() }

    /** Every crossover in [list] that has ended. */
    fun spans(list: ReadingList): List<Span> {
        val open = LinkedHashMap<String, MutableList<Item>>()
        val done = mutableListOf<Span>()
        var endingHere = emptyList<String>()
        fun closeEnded() {
            for (name in endingHere) open.remove(name)?.let { done += Span(name, it.distinctBy { i -> i.key }) }
            endingHere = emptyList()
        }
        for (e in list.entries) {
            when (e) {
                is Heading -> {
                    closeEnded()
                    for (name in named(e.notes, STARTING)) open.getOrPut(name) { mutableListOf() }
                    endingHere = named(e.notes, ENDING).filter { it in open }
                }
                is Item -> open.values.forEach { it += e }
                is Group -> open.values.forEach { it += e.items }
            }
        }
        closeEnded()
        return done.filter { it.items.isNotEmpty() }
    }

    /** For each line key, the crossovers running in its month (started and not yet over). */
    fun running(list: ReadingList): Map<String, List<String>> {
        val open = LinkedHashSet<String>()
        var endingHere = emptyList<String>()
        val out = HashMap<String, List<String>>()
        for (e in list.entries) {
            when (e) {
                is Heading -> {
                    open.removeAll(endingHere.toSet())
                    open += named(e.notes, STARTING)
                    endingHere = named(e.notes, ENDING)
                    if (Optional.isOptionalSection(e)) open.clear()
                }
                is Item -> if (open.isNotEmpty()) out[e.key] = open.toList()
                is Group -> if (open.isNotEmpty()) e.items.forEach { out[it.key] = open.toList() }
            }
        }
        return out
    }
}
