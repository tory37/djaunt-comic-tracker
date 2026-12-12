package com.djaunt.comictracker.model

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put

/**
 * Reading lists as JSON, for sharing with other tools and editing in the app's JSON mode. The text
 * format ([ListFormat]) stays the one that's stored and synced; JSON converts to and from it.
 *
 * Written as:
 * ```
 * {
 *   "format": "djaunt-reading-list", "version": 1,
 *   "title": "My list", "notes": ["…"],
 *   "entries": [
 *     {"type": "section", "title": "2016", "level": 2, "notes": []},
 *     {"type": "comic", "title": "Batman #1", "notes": ["In order: Batman #1 → Nightwing #1"]},
 *     {"type": "group", "title": "Night of the Owls", "comics": [{"title": "Batman #7"}]}
 *   ],
 *   "lists": [{"ref": "flashpoint", "notes": []}]
 * }
 * ```
 * Reading is lenient, so lists made elsewhere come in too: a bare array of titles, or an object
 * whose comics are under "entries", "comics", "issues" or "items", each a title or an object with
 * a "title" or "name". Types "heading", "issue", "item", "event" and "list" are understood too.
 */
object ListJson {
    const val FORMAT = "djaunt-reading-list"

    private val pretty = Json { prettyPrint = true; prettyPrintIndent = "  " }
    private val lenient = Json { isLenient = true; allowTrailingComma = true }

    fun write(list: ReadingList): String = pretty.encodeToString(JsonElement.serializer(), toJson(list))

    /** The list in the text format. Throws [IllegalArgumentException] with a readable message if it isn't a list. */
    fun toText(json: String, fallbackTitle: String = "Imported list"): String =
        ListFormat.write(read(json, fallbackTitle))

    fun read(json: String, fallbackTitle: String = "Imported list"): ReadingList {
        val root = try {
            lenient.parseToJsonElement(json)
        } catch (e: Exception) {
            throw IllegalArgumentException("Not valid JSON: ${e.message?.lineSequence()?.firstOrNull().orEmpty()}")
        }
        return when (root) {
            is JsonArray -> ReadingList(fallbackTitle, emptyList(), entries(root))
            is JsonObject -> {
                val title = root.str("title") ?: root.str("name") ?: fallbackTitle
                val notes = notes(root["notes"] ?: root["description"])
                val raw = root.arr("entries") ?: root.arr("comics") ?: root.arr("issues") ?: root.arr("items")
                val all = raw?.let(::entries).orEmpty()
                val links = root.arr("lists").orEmpty().mapNotNull(::link) + linksIn(raw)
                ReadingList(title, notes, all, links)
            }
            else -> throw IllegalArgumentException("Expected a list: an object with a title and entries, or an array of comics")
        }
    }

    private fun toJson(list: ReadingList): JsonObject = buildJsonObject {
        put("format", FORMAT)
        put("version", 1)
        put("title", list.title)
        if (list.notes.isNotEmpty()) put("notes", strings(list.notes))
        if (list.links.isNotEmpty()) put("lists", buildJsonArray {
            for (l in list.links) add(buildJsonObject {
                put("ref", l.ref)
                if (l.notes.isNotEmpty()) put("notes", strings(l.notes))
            })
        })
        if (list.entries.isNotEmpty() || list.links.isEmpty()) put("entries", buildJsonArray {
            for (e in list.entries) add(
                when (e) {
                    is Heading -> buildJsonObject {
                        put("type", "section")
                        put("title", e.text)
                        if (e.level != 2) put("level", e.level)
                        if (e.notes.isNotEmpty()) put("notes", strings(e.notes))
                    }
                    is Item -> comic(e)
                    is Group -> buildJsonObject {
                        put("type", "group")
                        put("title", e.label)
                        if (e.notes.isNotEmpty()) put("notes", strings(e.notes))
                        put("comics", buildJsonArray { e.items.forEach { add(comic(it, typed = false)) } })
                    }
                }
            )
        })
    }

    private fun comic(i: Item, typed: Boolean = true) = buildJsonObject {
        if (typed) put("type", "comic")
        put("title", i.title)
        if (i.notes.isNotEmpty()) put("notes", strings(i.notes))
    }

    private fun strings(s: List<String>) = buildJsonArray { s.forEach { add(JsonPrimitive(it)) } }

    private fun entries(arr: JsonArray): List<Entry> = arr.mapNotNull { e ->
        when (e) {
            is JsonPrimitive -> e.contentOrNull?.takeIf { it.isNotBlank() }?.let { comics(it, emptyList()) }
            is JsonObject -> when (e.str("type")?.lowercase()) {
                "section", "heading", "header" -> {
                    val text = e.str("title") ?: e.str("name") ?: e.str("text") ?: return@mapNotNull null
                    listOf(Heading((e.int("level") ?: 2).coerceIn(2, 6), text, notes(e["notes"])))
                }
                "group", "event" -> {
                    val label = e.str("title") ?: e.str("name") ?: "Group"
                    val inner = (e.arr("comics") ?: e.arr("issues") ?: e.arr("items") ?: e.arr("entries"))
                        ?.let(::entries).orEmpty()
                    listOf(Group(label, notes(e["notes"]), inner.flatMap { if (it is Group) it.items else listOfNotNull(it as? Item) }))
                }
                "list", "link" -> null
                else -> {
                    val title = e.str("title") ?: e.str("name") ?: return@mapNotNull null
                    comics(title, notes(e["notes"] ?: e["note"]))
                }
            }
            else -> null
        }
    }.flatten()

    /** "Batman #1-3" expands as it would in the text format, so ranges work in JSON too. */
    private fun comics(title: String, notes: List<String>): List<Item> {
        val all = ListFormat.expand(ListFormat.safeTitle(title))
        return all.mapIndexed { i, t -> Item(ListFormat.keyFor(t), t, if (i == all.lastIndex) notes else emptyList()) }
    }

    private fun linksIn(raw: JsonArray?): List<Link> = raw.orEmpty().mapNotNull { e ->
        (e as? JsonObject)?.takeIf { it.str("type")?.lowercase() in setOf("list", "link") }?.let(::link)
    }

    private fun link(e: JsonElement): Link? = when (e) {
        is JsonPrimitive -> e.contentOrNull?.trim()?.takeIf { it.isNotEmpty() && ' ' !in it }?.let { Link(it, emptyList()) }
        is JsonObject -> (e.str("ref") ?: e.str("id"))?.trim()?.takeIf { it.isNotEmpty() && ' ' !in it }
            ?.let { Link(it, notes(e["notes"])) }
        else -> null
    }

    private fun notes(e: JsonElement?): List<String> = when (e) {
        null, JsonNull -> emptyList()
        is JsonPrimitive -> listOfNotNull(e.contentOrNull?.takeIf { it.isNotBlank() })
        is JsonArray -> e.mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.takeIf { s -> s.isNotBlank() } }
        else -> emptyList()
    }.flatMap { it.lines() }.map { it.trim() }.filter { it.isNotEmpty() }

    private fun JsonObject.str(name: String): String? =
        (this[name] as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }

    private fun JsonObject.int(name: String): Int? = (this[name] as? JsonPrimitive)?.contentOrNull?.toIntOrNull()

    private fun JsonObject.arr(name: String): JsonArray? = this[name] as? JsonArray
}
