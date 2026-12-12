package com.djaunt.comictracker.data

import android.content.Context
import com.djaunt.comictracker.model.Issues
import com.djaunt.comictracker.model.Item
import com.djaunt.comictracker.model.ListFormat
import com.djaunt.comictracker.model.ListProgress
import com.djaunt.comictracker.model.ReadingList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

@Serializable
data class StoredList(
    val id: String,
    /** The list in the plain-text list format; see [ListFormat]. */
    val text: String,
    /** Set for lists that ship with the app, so they can be reset to the original. */
    val builtIn: String? = null,
)

@Serializable
data class AppState(
    val version: Int = 1,
    val lists: List<StoredList> = emptyList(),
    /** listId → item key → time it was marked read (epoch millis). */
    val progress: Map<String, Map<String, Long>> = emptyMap(),
    /**
     * listId → item key → time it was un-marked. Only needed for sync: it lets
     * "unread on one phone" beat an older "read" from another.
     */
    val unread: Map<String, Map<String, Long>> = emptyMap(),
    /** When something was last changed on this phone (not counting syncs), in epoch millis. */
    val changedAt: Long? = null,
    /**
     * The built-in lists this phone has been given, so a list that's new in an
     * app update is added once, and one the user deleted stays deleted. Null in
     * data saved before this was recorded: see [BuiltInLists.first].
     */
    val seenBuiltIns: List<String>? = null,
)

/**
 * Lists bundled in assets/lists: the library. Nothing is added until it's picked from the library
 * (phones that had the app before the library came keep the lists they had).
 */
object BuiltInLists {
    /** The eras, in reading order: the timeline, pace and badges follow them. */
    val eras = listOf("flashpoint", "new-52", "dc-rebirth", "infinite-frontier", "dawn-of-dc", "all-in", "absolute")

    /** Super lists, made of other built-in lists (see [com.djaunt.comictracker.model.ReadingList.links]). */
    val superLists = listOf("prime")

    /** Every built-in list. */
    val ids = superLists + eras

    /** A shelf of the library: lists that belong together, from one publisher. */
    data class Shelf(val title: String, val blurb: String, val publisher: String, val ids: List<String>)

    val shelves = listOf(
        Shelf(
            "DC Prime Continuity",
            "The main DC Universe from Flashpoint to today. Take it whole, or just the eras you want.",
            "DC",
            listOf("prime", "flashpoint", "new-52", "dc-rebirth", "infinite-frontier", "dawn-of-dc", "all-in"),
        ),
        Shelf(
            "Absolute Universe",
            "DC's separate Absolute line, read alongside DC All In.",
            "DC",
            listOf("absolute"),
        ),
    )

    /** The built-in lists of the app versions that didn't record [AppState.seenBuiltIns]. */
    val first = listOf("flashpoint", "new-52")
    private val json = Json { ignoreUnknownKeys = true }

    fun read(context: Context, id: String): String =
        context.assets.open("lists/$id.txt").bufferedReader().use { it.readText() }

    /** How to upgrade copies of earlier versions of the list, if it has changed since the first release. */
    fun upgradeInfo(context: Context, id: String): ListUpgradeInfo? = runCatching {
        context.assets.open("lists/$id.upgrade.json").bufferedReader().use { it.readText() }
    }.getOrNull()?.let { json.decodeFromString(ListUpgradeInfo.serializer(), it) }
}

/** Finding the lists a super list is made of. */
object SuperLists {
    /** The list [ref] names: the list with that id, else the one made from that built-in list. */
    fun resolve(lists: List<StoredList>, ref: String): StoredList? =
        lists.firstOrNull { it.id == ref } ?: lists.firstOrNull { it.builtIn == ref }
}

class Repository(
    private val context: Context,
    private val dir: File = context.filesDir,
) {

    private val file = File(dir, "state.json")
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true; encodeDefaults = true }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val loaded = load()
    private val _state = MutableStateFlow(loaded.upgraded())
    val state: StateFlow<AppState> = _state.asStateFlow()

    private val parseCache = HashMap<String, Pair<String, ReadingList>>()

    init {
        // StateFlow is conflated, so rapid taps coalesce into a few sequential writes.
        scope.launch {
            if (_state.value !== loaded) save(_state.value)
            _state.drop(1).collect { save(it) }
        }
    }

    // ---- Reading ----

    fun parsed(list: StoredList): ReadingList = synchronized(parseCache) {
        val cached = parseCache[list.id]
        if (cached != null && cached.first == list.text) return cached.second
        val parsed = ListFormat.parse(list.text)
        parseCache[list.id] = list.text to parsed
        parsed
    }

    fun find(id: String): StoredList? = _state.value.lists.firstOrNull { it.id == id }

    /** Every list with its read marks, for search and the insights. */
    fun progressOf(state: AppState): List<ListProgress> =
        state.lists.map { ListProgress(it.id, it.builtIn, parsed(it), state.progress[it.id].orEmpty()) }

    // ---- Progress ----

    fun toggle(listId: String, key: String) = _state.update { s ->
        mark(s, listId, listOf(key), read = key !in s.progress[listId].orEmpty())
    }

    fun setRead(listId: String, keys: Collection<String>, read: Boolean) = _state.update { s ->
        mark(s, listId, keys, read)
    }

    /**
     * Marks single issues of lines read or unread, e.g. while following a series, keeping each
     * line's own mark in step (see [Issues.mark]). All at the same moment, like [setRead].
     */
    fun markIssues(listId: String, issues: List<Pair<Item, String>>, read: Boolean) = _state.update { s ->
        val now = System.currentTimeMillis()
        val readNow = s.progress[listId].orEmpty()
        val unreadNow = s.unread[listId].orEmpty()
        val nextRead = readNow.toMutableMap()
        val nextUnread = unreadNow.toMutableMap()
        for ((item, issue) in issues) {
            val change = Issues.mark(item, issue, read, nextRead, now)
            for (k in change.unread) if (nextRead.remove(k) != null) nextUnread[k] = now
            for ((k, t) in change.read) if (k !in nextRead) { nextRead[k] = t; nextUnread.remove(k) }
        }
        if (nextRead == readNow && nextUnread == unreadNow) return@update s
        s.copy(progress = s.progress + (listId to nextRead), unread = s.unread + (listId to nextUnread), changedAt = now)
    }

    private fun mark(s: AppState, listId: String, keys: Collection<String>, read: Boolean): AppState {
        val now = System.currentTimeMillis()
        val readNow = s.progress[listId].orEmpty()
        val unreadNow = s.unread[listId].orEmpty()
        val (nextRead, nextUnread) = if (read) {
            // Keep the original date for anything already read.
            readNow + keys.filter { it !in readNow }.associateWith { now } to unreadNow - keys.toSet()
        } else {
            val changed = keys.filter { it in readNow }
            readNow - changed.toSet() to unreadNow + changed.associateWith { now }
        }
        if (nextRead == readNow && nextUnread == unreadNow) return s
        return s.copy(progress = s.progress + (listId to nextRead), unread = s.unread + (listId to nextUnread), changedAt = now)
    }

    // ---- Editing lists ----

    fun saveList(id: String?, text: String): String {
        val newId = id ?: UUID.randomUUID().toString()
        _state.update { s ->
            if (s.lists.any { it.id == newId && it.text == text }) {
                s
            } else if (s.lists.any { it.id == newId }) {
                s.copy(lists = s.lists.map { if (it.id == newId) it.copy(text = text) else it }, changedAt = now())
            } else {
                s.copy(lists = s.lists + StoredList(newId, text), changedAt = now())
            }
        }
        return newId
    }

    fun duplicate(id: String): String? {
        val src = find(id) ?: return null
        val (title, body) = ListFormat.splitTitle(src.text)
        return saveList(null, ListFormat.joinTitle("$title (copy)", body))
    }

    fun delete(id: String) = _state.update { s ->
        s.copy(lists = s.lists.filterNot { it.id == id }, progress = s.progress - id, unread = s.unread - id, changedAt = now())
    }

    fun move(id: String, delta: Int) = _state.update { s ->
        val i = s.lists.indexOfFirst { it.id == id }
        val j = i + delta
        if (i < 0 || j !in s.lists.indices) return@update s
        val l = s.lists.toMutableList()
        l.add(j, l.removeAt(i))
        s.copy(lists = l, changedAt = now())
    }

    /**
     * Replaces a built-in list's text with the version shipped in the app.
     * Progress is kept, and carried over to items that replaced older ones.
     */
    fun resetToBuiltIn(id: String) {
        val builtIn = find(id)?.builtIn ?: return
        val text = BuiltInLists.read(context, builtIn)
        val info = BuiltInLists.upgradeInfo(context, builtIn)
        _state.update { s -> ListUpgrade.replace(s, id, text, info).copy(changedAt = now()) }
    }

    /**
     * Brings built-in lists that hold an earlier bundled version up to date,
     * e.g. one a sync just brought in from a phone with an older app.
     * Returns whether anything changed.
     */
    fun upgradeBuiltIns(): Boolean {
        var changed = false
        _state.update { s -> s.upgraded().also { changed = it !== s } }
        return changed
    }

    /**
     * Adds a list from the library, unless it's already here. A super list brings the lists it's
     * made of. Returns the id of the list.
     */
    fun addFromLibrary(builtIn: String): String {
        var id = builtIn
        _state.update { s ->
            val have = s.lists.firstOrNull { it.builtIn == builtIn }
            val text = have?.text ?: BuiltInLists.read(context, builtIn)
            val missing = (ListFormat.parse(text).links.map { it.ref } + builtIn).distinct().filter { ref ->
                if (ref == builtIn) have == null else ref in BuiltInLists.ids && SuperLists.resolve(s.lists, ref) == null
            }
            id = have?.id ?: builtIn.takeIf { b -> s.lists.none { it.id == b } } ?: UUID.randomUUID().toString()
            if (missing.isEmpty()) return@update s
            val added = missing.map { ref ->
                if (ref == builtIn) StoredList(id, text, builtIn = builtIn) else StoredList(ref, BuiltInLists.read(context, ref), builtIn = ref)
            }
            // The super list goes first, its eras after it.
            val ordered = added.sortedBy { if (it.builtIn in BuiltInLists.superLists) 0 else 1 }
            s.copy(lists = s.lists + ordered, seenBuiltIns = ((s.seenBuiltIns ?: emptyList()) + missing).distinct(), changedAt = now())
        }
        return id
    }

    /** Re-adds any bundled list that was deleted. Returns how many were added. */
    fun restoreBuiltIns(): Int {
        var added = 0
        _state.update { s ->
            val missing = BuiltInLists.ids.filter { b -> s.lists.none { it.builtIn == b } }
            added = missing.size
            if (missing.isEmpty()) return@update s
            s.copy(lists = s.lists + missing.map { StoredList(it, BuiltInLists.read(context, it), builtIn = it) }, changedAt = now())
        }
        return added
    }

    // ---- Sync ----

    /**
     * Atomically replaces the state with [transform] applied to it. [transform]
     * may run more than once if the state changes meanwhile, so it must be pure.
     */
    fun replaceState(transform: (AppState) -> AppState) = _state.update(transform)

    // ---- Backup ----

    fun exportBackup(): String = json.encodeToString(AppState.serializer(), _state.value)

    /** Replaces everything with a backup. Throws if the text isn't a valid backup. */
    fun importBackup(text: String) {
        val restored = json.decodeFromString(AppState.serializer(), text)
        require(restored.lists.isNotEmpty() || restored.progress.isNotEmpty()) { "Backup is empty" }
        _state.value = restored.upgraded().copy(changedAt = now())
    }

    private fun now() = System.currentTimeMillis()

    // ---- Storage ----

    private fun load(): AppState {
        if (file.exists()) {
            runCatching { return json.decodeFromString(AppState.serializer(), file.readText()) }
            // Keep the unreadable file around rather than silently overwriting it.
            file.copyTo(File(dir, "state.corrupt.${System.currentTimeMillis()}.json"), overwrite = true)
        }
        // A new phone starts empty, with the library to pick from.
        return AppState(seenBuiltIns = BuiltInLists.ids)
    }

    /**
     * Built-in lists saved by an earlier version of the app, brought up to date,
     * plus any built-in lists that are new in this version.
     */
    private fun AppState.upgraded(): AppState = runCatching {
        val bundled = { id: String -> runCatching { BuiltInLists.read(context, id) }.getOrNull() }
        val upgraded = ListUpgrade.upgrade(this, bundled, info = { id -> BuiltInLists.upgradeInfo(context, id) })
        ListUpgrade.addNewBuiltIns(upgraded, BuiltInLists.ids, bundled)
    }.getOrDefault(this)

    /** Writes the state to disk now, e.g. before a widget's broadcast receiver returns. */
    fun saveNow() = synchronized(this) { save(_state.value) }

    private fun save(state: AppState) = synchronized(this) {
        val tmp = File(file.parentFile, "state.json.tmp")
        tmp.writeText(json.encodeToString(AppState.serializer(), state))
        if (!tmp.renameTo(file)) {
            file.delete()
            tmp.renameTo(file)
        }
    }
}
