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
) {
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

// Lines starting with // are ignored. Blank lines are ignored.
// Read status is matched by title, so reordering keeps your progress;
// renaming an item resets it."""

    private val headingRegex = Regex("""^(#{1,6})\s+(.+)$""")
    private val bulletRegex = Regex("""^[-*•]\s+""")
    private val rangeRegex = Regex("""^(.*#)\s*(\d+)\s*(?:-|–|—|to)\s*#?(\d+)$""")
    private const val MAX_RANGE = 500

    fun parse(text: String, fallbackTitle: String = "Untitled list"): ReadingList {
        var title: String? = null
        val listNotes = mutableListOf<String>()
        val entries = mutableListOf<Builder>()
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
        )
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

        class G(val label: String) : Builder {
            val notes = mutableListOf<String>()
            val items = mutableListOf<I>()
            override fun build() = Group(label, notes.toList(), items.map { it.build() })
        }
    }
}
