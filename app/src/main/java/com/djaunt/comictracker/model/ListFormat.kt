package com.djaunt.comictracker.model

/**
 * A reading list parsed from the plain-text list format.
 *
 * The text format (see [ListFormat]) is the single source of truth for a list:
 * editing a list in the app edits this text, and read progress is stored
 * separately, keyed by [Item.key], so it survives edits and reordering.
 */
data class ReadingList(
    val title: String,
    val notes: List<String>,
    val entries: List<Entry>,
    /**
     * Other lists this one is made of, in reading order (`@list <id>` lines). A list with links is
     * a super list: it has no comics of its own and shows its members' progress.
     */
    val links: List<Link> = emptyList(),
) {
    /** Whether this is a super list, made of other lists. */
    val isSuperList: Boolean get() = links.isNotEmpty()

    /** Every trackable item in reading order, including those inside groups. */
    val items: List<Item> by lazy {
        entries.flatMap {
            when (it) {
                is Item -> listOf(it)
                is Group -> it.items
                is Heading -> emptyList()
            }
        }
    }

    /** Distinct item keys; an item that appears twice is the same comic. */
    val keys: Set<String> by lazy { items.mapTo(LinkedHashSet()) { it.key } }
}

sealed interface Entry

/** `@list flashpoint`: another list, by its id (a built-in list's own id, or a list's id). */
data class Link(val ref: String, val notes: List<String>)

/** `## Section` (level 2) or `### Subsection` (level 3+). */
data class Heading(val level: Int, val text: String, val notes: List<String>) : Entry

/** One comic (issue or collected edition) to track. */
data class Item(val key: String, val title: String, val notes: List<String>) : Entry

/** A labelled run of items, e.g. an event's issue-by-issue reading order. */
data class Group(val label: String, val notes: List<String>, val items: List<Item>) : Entry

object ListFormat {

    const val HELP = """# List title
> A note. Notes attach to the line above them
> (or describe the whole list when they come first).

## Section
### Subsection
Flashpoint #1
Flashpoint: Kid Flash Lost #1-3    ← expands to #1, #2, #3
Batman Vol. 1
> Collects Batman #1-7

Night of the Owls Reading Order:   ← a line ending in ":" starts a group
  Batman #7                        ← indented lines belong to the group
  Nightwing #8

@list new-52                       ← a super list links other lists
                                     (by id), read in order

// Lines starting with // are ignored. Blank lines are ignored.
// Read status is matched by title, so reordering keeps your progress;
// renaming an item resets it."""

    private val headingRegex = Regex("""^(#{1,6})\s+(.+)$""")
    private val bulletRegex = Regex("""^[-*•]\s+""")
    private val rangeRegex = Regex("""^(.*#)\s*(\d+)\s*(?:-|–|—|to)\s*#?(\d+)$""")
    private const val MAX_RANGE = 500
    private val linkRegex = Regex("""^@list\s+(\S+)\s*$""")

    fun parse(text: String, fallbackTitle: String = "Untitled list"): ReadingList {
        var title: String? = null
        val listNotes = mutableListOf<String>()
        val entries = mutableListOf<Builder>()
        val links = mutableListOf<Builder.L>()
        var group: Builder.G? = null
        var noteTarget: MutableList<String> = listNotes

        fun addItems(raw: String, into: MutableList<Builder.I>) {
            for (t in expand(raw.replace(bulletRegex, "").trim())) {
                val item = Builder.I(t)
                into += item
                noteTarget = item.notes
            }
        }

        for (rawLine in text.lines()) {
            val line = rawLine.trimEnd()
            val t = line.trim()
            if (t.isEmpty() || t.startsWith("//")) continue
            val indented = line.first().isWhitespace()

            if (t.startsWith(">")) {
                val note = t.removePrefix(">").trim()
                if (note.isNotEmpty()) noteTarget += note
                continue
            }

            val link = linkRegex.find(t)
            if (link != null) {
                val l = Builder.L(link.groupValues[1])
                links += l
                group = null
                noteTarget = l.notes
                continue
            }

            val heading = headingRegex.find(t)
            if (heading != null) {
                val hashes = heading.groupValues[1].length
                val headingText = heading.groupValues[2].trim()
                group = null
                if (hashes == 1 && title == null && entries.isEmpty()) {
                    title = headingText
                    noteTarget = listNotes
                } else {
                    val h = Builder.H(hashes.coerceAtLeast(2), headingText)
                    entries += h
                    noteTarget = h.notes
                }
                continue
            }

            val currentGroup = group
            if (indented && currentGroup != null) {
                val items = mutableListOf<Builder.I>()
                addItems(t, items)
                currentGroup.items += items
                continue
            }

            if (t.length > 1 && t.endsWith(":")) {
                val g = Builder.G(t.dropLast(1).trim())
                entries += g
                group = g
                noteTarget = g.notes
                continue
            }

            group = null
            val items = mutableListOf<Builder.I>()
            addItems(t, items)
            entries += items
        }

        return ReadingList(
            title = title ?: fallbackTitle,
            notes = listNotes.toList(),
            entries = entries.map { it.build() },
            links = links.map { Link(it.ref, it.notes.toList()) },
        )
    }

    /**
     * The list as text, the inverse of [parse]: parsing the result gives the same list. Runs of
     * three or more numbered issues without notes are written as a range ("Batman #1-12").
     */
    fun write(list: ReadingList): String = buildString {
        fun notes(notes: List<String>, indent: String = "") {
            for (n in notes) n.lines().map { it.trim() }.filter { it.isNotEmpty() }.forEach { append(indent).append("> ").append(it).append('\n') }
        }
        fun items(items: List<Item>, indent: String) {
            var i = 0
            while (i < items.size) {
                val run = rangeRun(items, i)
                if (run != null) {
                    append(indent).append(run.first).append('\n')
                    i += run.second
                    continue
                }
                append(indent).append(safeTitle(items[i].title)).append('\n')
                notes(items[i].notes, indent)
                i++
            }
        }
        append("# ").append(list.title.trim().ifEmpty { "Untitled list" }).append('\n')
        notes(list.notes)
        if (list.links.isNotEmpty()) append('\n')
        for (l in list.links) {
            append("@list ").append(l.ref).append('\n')
            notes(l.notes)
        }
        var i = 0
        val entries = list.entries
        while (i < entries.size) {
            when (val e = entries[i]) {
                is Heading -> {
                    append('\n').append("#".repeat(e.level.coerceIn(2, 6))).append(' ').append(e.text.trim()).append('\n')
                    notes(e.notes)
                    i++
                }
                is Group -> {
                    append(e.label.trim().removeSuffix(":").ifEmpty { "Group" }).append(":\n")
                    notes(e.notes)
                    items(e.items, "  ")
                    i++
                }
                is Item -> {
                    // A plain item straight after a group would be read back as part of it if indented; it isn't.
                    var j = i
                    while (j < entries.size && entries[j] is Item) j++
                    items(entries.subList(i, j).map { it as Item }, "")
                    i = j
                }
            }
        }
    }

    private val headingStart = Regex("""^#{1,6}\s+""")
    private val numbered = Regex("""^(.*#)(\d+)$""")

    /** A range covering items from [start] on ("Batman #1-5" and how many items), or null. */
    private fun rangeRun(items: List<Item>, start: Int): Pair<String, Int>? {
        val first = numbered.find(items[start].title) ?: return null
        if (items[start].notes.isNotEmpty()) return null
        val prefix = first.groupValues[1]
        val from = first.groupValues[2]
        if (from.length > 1 && from.startsWith('0')) return null
        val n0 = from.toIntOrNull() ?: return null
        var count = 1
        while (start + count < items.size) {
            val next = items[start + count]
            val m = numbered.find(next.title) ?: break
            if (next.notes.isNotEmpty() || m.groupValues[1] != prefix || m.groupValues[2] != (n0 + count).toString()) break
            count++
        }
        if (count < 3 || count > MAX_RANGE) return null
        val text = "$prefix$n0-${n0 + count - 1}"
        // Only when it reads back as exactly these issues.
        return if (expand(text) == items.subList(start, start + count).map { it.title }) text to count else null
    }

    /**
     * [title] cleaned up so it reads back as one comic, not a heading, note, comment, group or link:
     * on one line, without a trailing ":" or a leading "#", ">", "//", "@" or bullet.
     */
    fun safeTitle(title: String): String {
        var t = title.lines().joinToString(" ") { it.trim() }.trim()
        while (true) {
            val before = t
            t = t.trimEnd(':').trimEnd()
            t = t.replace(headingStart, "").removePrefix(">").removePrefix("//").removePrefix("@").replace(bulletRegex, "").trim()
            if (t == before) break
        }
        return t.ifEmpty { "Untitled" }
    }

    /** Splits stored text into the title line and the body, for the editor. */
    fun splitTitle(text: String): Pair<String, String> {
        val lines = text.lines()
        val idx = lines.indexOfFirst { it.isNotBlank() }
        if (idx >= 0) {
            val m = headingRegex.find(lines[idx].trim())
            if (m != null && m.groupValues[1].length == 1) {
                val body = lines.drop(idx + 1).dropWhile { it.isBlank() }.joinToString("\n").trimEnd()
                return m.groupValues[2].trim() to body
            }
        }
        return "" to text
    }

    fun joinTitle(title: String, body: String): String =
        "# ${title.trim().ifEmpty { "Untitled list" }}\n${body.trimEnd()}\n"

    /** "Batman #1-3" → ["Batman #1", "Batman #2", "Batman #3"]. Anything else is returned as-is. */
    fun expand(title: String): List<String> {
        val m = rangeRegex.find(title) ?: return listOf(title)
        val prefix = m.groupValues[1]
        val start = m.groupValues[2].toIntOrNull() ?: return listOf(title)
        val end = m.groupValues[3].toIntOrNull() ?: return listOf(title)
        if (end <= start || end - start > MAX_RANGE) return listOf(title)
        return (start..end).map { "$prefix$it" }
    }

    private val apostrophes = Regex("[’'`]")
    private val punctuation = Regex("[^a-z0-9#.]+")
    private val strayDots = Regex("""(?<![0-9])\.|\.(?![0-9])""")
    private val hashSpace = Regex("""#\s+""")

    /**
     * Normalises a title into the key used to store read status, so small
     * edits (punctuation, "&" vs "and", "Vol." vs "Volume", "The") keep progress.
     */
    fun keyFor(title: String): String {
        var s = title.lowercase()
            .replace("&", " and ")
            .replace(apostrophes, "")
            .replace(punctuation, " ")
            .replace(strayDots, " ")
            .replace(hashSpace, "#")
        // Join runs of single letters: "s h a d e" → "shade", "g i combat" → "gi combat".
        val tokens = s.split(' ').filter { it.isNotEmpty() && it != "the" }
        val out = mutableListOf<String>()
        var letters = StringBuilder()
        for (tok in tokens) {
            if (tok.length == 1 && tok[0].isLetter()) {
                letters.append(tok)
            } else {
                if (letters.isNotEmpty()) { out += letters.toString(); letters = StringBuilder() }
                out += if (tok == "volume") "vol" else tok
            }
        }
        if (letters.isNotEmpty()) out += letters.toString()
        s = out.joinToString(" ")
        return s
    }

    private sealed interface Builder {
        fun build(): Entry

        class H(val level: Int, val text: String) : Builder {
            val notes = mutableListOf<String>()
            override fun build() = Heading(level, text, notes.toList())
        }

        class I(val title: String) : Builder {
            val notes = mutableListOf<String>()
            override fun build() = Item(keyFor(title), title, notes.toList())
        }

        class L(val ref: String) {
            val notes = mutableListOf<String>()
        }

        class G(val label: String) : Builder {
            val notes = mutableListOf<String>()
            val items = mutableListOf<I>()
            override fun build() = Group(label, notes.toList(), items.map { it.build() })
        }
    }
}
