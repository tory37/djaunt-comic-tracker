package com.djaunt.comictracker.data

import android.content.Context
import com.djaunt.comictracker.model.ListFormat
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
)

/** Lists bundled in assets/lists, in the order they're first shown. */
object BuiltInLists {
    val ids = listOf("flashpoint", "new-52")
    fun read(context: Context, id: String): String =
        context.assets.open("lists/$id.txt").bufferedReader().use { it.readText() }
}

class Repository(private val context: Context) {

    private val file = File(context.filesDir, "state.json")
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true; encodeDefaults = true }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _state = MutableStateFlow(load())
    val state: StateFlow<AppState> = _state.asStateFlow()

    private val parseCache = HashMap<String, Pair<String, ReadingList>>()

    init {
        // StateFlow is conflated, so rapid taps coalesce into a few sequential writes.
        scope.launch { _state.drop(1).collect { save(it) } }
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

    // ---- Progress ----

    fun toggle(listId: String, key: String) = _state.update { s ->
        val current = s.progress[listId].orEmpty()
        val next = if (key in current) current - key else current + (key to System.currentTimeMillis())
        s.copy(progress = s.progress + (listId to next))
    }

    fun setRead(listId: String, keys: Collection<String>, read: Boolean) = _state.update { s ->
        val current = s.progress[listId].orEmpty()
        val now = System.currentTimeMillis()
        val next = if (read) {
            current + keys.filter { it !in current }.associateWith { now }
        } else {
            current - keys.toSet()
        }
        s.copy(progress = s.progress + (listId to next))
    }

    // ---- Editing lists ----

    fun saveList(id: String?, text: String): String {
        val newId = id ?: UUID.randomUUID().toString()
        _state.update { s ->
            if (s.lists.any { it.id == newId }) {
                s.copy(lists = s.lists.map { if (it.id == newId) it.copy(text = text) else it })
            } else {
                s.copy(lists = s.lists + StoredList(newId, text))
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
        s.copy(lists = s.lists.filterNot { it.id == id }, progress = s.progress - id)
    }

    fun move(id: String, delta: Int) = _state.update { s ->
        val i = s.lists.indexOfFirst { it.id == id }
        val j = i + delta
        if (i < 0 || j !in s.lists.indices) return@update s
        val l = s.lists.toMutableList()
        l.add(j, l.removeAt(i))
        s.copy(lists = l)
    }

    /** Replaces a built-in list's text with the version shipped in the app. Progress is kept. */
    fun resetToBuiltIn(id: String) {
        val builtIn = find(id)?.builtIn ?: return
        val text = BuiltInLists.read(context, builtIn)
        _state.update { s -> s.copy(lists = s.lists.map { if (it.id == id) it.copy(text = text) else it }) }
    }

    /** Re-adds any bundled list that was deleted. Returns how many were added. */
    fun restoreBuiltIns(): Int {
        var added = 0
        _state.update { s ->
            val missing = BuiltInLists.ids.filter { b -> s.lists.none { it.builtIn == b } }
            added = missing.size
            s.copy(lists = s.lists + missing.map { StoredList(it, BuiltInLists.read(context, it), builtIn = it) })
        }
        return added
    }

    // ---- Backup ----

    fun exportBackup(): String = json.encodeToString(AppState.serializer(), _state.value)

    /** Replaces everything with a backup. Throws if the text isn't a valid backup. */
    fun importBackup(text: String) {
        val restored = json.decodeFromString(AppState.serializer(), text)
        require(restored.lists.isNotEmpty() || restored.progress.isNotEmpty()) { "Backup is empty" }
        _state.value = restored
    }

    // ---- Storage ----

    private fun load(): AppState {
        if (file.exists()) {
            runCatching { return json.decodeFromString(AppState.serializer(), file.readText()) }
            // Keep the unreadable file around rather than silently overwriting it.
            file.copyTo(File(context.filesDir, "state.corrupt.${System.currentTimeMillis()}.json"), overwrite = true)
        }
        return AppState(lists = BuiltInLists.ids.map { StoredList(it, BuiltInLists.read(context, it), builtIn = it) })
    }

    private fun save(state: AppState) {
        val tmp = File(file.parentFile, "state.json.tmp")
        tmp.writeText(json.encodeToString(AppState.serializer(), state))
        if (!tmp.renameTo(file)) {
            file.delete()
            tmp.renameTo(file)
        }
    }
}
