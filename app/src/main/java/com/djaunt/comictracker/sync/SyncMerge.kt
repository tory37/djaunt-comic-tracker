package com.djaunt.comictracker.sync

import com.djaunt.comictracker.data.AppState
import com.djaunt.comictracker.data.BuiltInLists
import com.djaunt.comictracker.data.ListUpgrade
import com.djaunt.comictracker.data.StoredList
import com.djaunt.comictracker.model.ListFormat
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * How the app's data is laid out in the gist:
 *
 * - one `.txt` file per list, in the normal list format, so lists can be read
 *   and edited on gist.github.com (any `.txt` added there becomes a new list);
 * - `comic-tracker.json` ([Manifest]): list order, ids and read progress.
 */
const val MANIFEST_FILE = "comic-tracker.json"

@Serializable
data class ManifestList(val id: String, val file: String, val builtIn: String? = null)

@Serializable
data class Manifest(
    val format: Int = 1,
    val note: String = "Synced by the Comic Tracker app. Each .txt file is a reading list: edit them here, " +
        "or add a new .txt file to add a list. This file holds the list order and what you've read.",
    val lists: List<ManifestList> = emptyList(),
    /** listId → item key → time it was marked read. */
    val read: Map<String, Map<String, Long>> = emptyMap(),
    /** listId → item key → time it was un-marked. */
    val unread: Map<String, Map<String, Long>> = emptyMap(),
    /**
     * The built-in lists the app that wrote this file had. A built-in list
     * that's missing from the gist but not named here is new in a later app,
     * not deleted. Null when written by an app that didn't record this.
     */
    val builtIns: List<String>? = null,
)

/** One list as it was in the gist after the last successful sync. */
@Serializable
data class BaseList(val id: String, val file: String, val builtIn: String? = null, val text: String)

/** What the gist held after the last successful sync: lets us tell "changed here" from "changed there". */
@Serializable
data class SyncBase(val lists: List<BaseList> = emptyList())

class SyncException(message: String, cause: Throwable? = null) : Exception(message, cause)

object SyncMerge {

    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true; encodeDefaults = true }

    data class RemoteList(val id: String, val file: String, val builtIn: String?, val text: String)

    data class Remote(
        val lists: List<RemoteList>,
        val read: Map<String, Map<String, Long>>,
        val unread: Map<String, Map<String, Long>>,
        /** Files that belong to us, so may be deleted when their list is. */
        val managedFiles: Set<String>,
        /** The built-in lists the app that wrote the gist had; see [Manifest.builtIns]. */
        val builtIns: List<String> = BuiltInLists.first,
    )

    data class Result(
        /** The new local state. */
        val local: AppState,
        /** Gist files to write (null = delete). Empty when the gist is already up to date. */
        val push: Map<String, String?>,
        /** What the gist holds once [push] is applied. */
        val base: SyncBase,
    )

    fun readRemote(files: Map<String, String>): Remote {
        val manifest = files[MANIFEST_FILE]?.let { text ->
            runCatching { json.decodeFromString(Manifest.serializer(), text) }.getOrElse {
                throw SyncException(
                    "$MANIFEST_FILE in the synced data couldn't be read. Push from a phone to replace it (a gist also keeps earlier revisions on gist.github.com).", it,
                )
            }
        } ?: Manifest()

        val lists = mutableListOf<RemoteList>()
        val usedFiles = mutableSetOf<String>()
        val usedIds = mutableSetOf<String>()
        for (m in manifest.lists) {
            // A list whose file was deleted on gist.github.com counts as deleted.
            val text = files[m.file] ?: continue
            if (m.file in usedFiles || m.id in usedIds) continue
            lists += RemoteList(m.id, m.file, m.builtIn, text)
            usedFiles += m.file
            usedIds += m.id
        }
        // A .txt file added by hand on gist.github.com is a new list. Its id comes
        // from the file name so it's the same on every phone.
        for (name in files.keys.sorted()) {
            if (!name.endsWith(".txt") || name in usedFiles) continue
            val id = "gist-" + name.removeSuffix(".txt")
            if (id in usedIds) continue
            lists += RemoteList(id, name, null, files.getValue(name))
            usedIds += id
        }
        return Remote(
            lists = lists,
            read = manifest.read,
            unread = manifest.unread,
            managedFiles = manifest.lists.map { it.file }.toSet() + files.keys.filter { it.endsWith(".txt") },
            builtIns = manifest.builtIns ?: BuiltInLists.first,
        )
    }

    /**
     * Three-way merge of this phone's state with the gist.
     *
     * - [remoteFiles] is null when there is no gist yet: everything is uploaded.
     * - [base] is null the first time this phone syncs with an existing gist.
     * - [bundledText] gives the text a built-in list ships with, to recognise
     *   untouched built-in lists on a newly set-up phone.
     *
     * Lists: a change on one side wins over no change on the other. If both
     * sides changed a list, this phone's version wins; the gist keeps the other
     * in its revision history. Deleting a list wins unless the other side
     * edited it since.
     *
     * Progress: for each comic, the latest "read" or "unread" wins.
     */
    fun merge(
        local: AppState,
        remoteFiles: Map<String, String>?,
        base: SyncBase?,
        bundledText: (String) -> String?,
    ): Result {
        val remote = remoteFiles?.let(::readRemote) ?: Remote(emptyList(), emptyMap(), emptyMap(), emptySet())
        val b = when {
            remoteFiles == null -> SyncBase()
            base != null -> base
            else -> firstSyncBase(local, remote, bundledText)
        }

        val localById = local.lists.associateBy { it.id }
        val remoteById = remote.lists.associateBy { it.id }
        val baseById = b.lists.associateBy { it.id }

        class Merged(val text: String, val builtIn: String?, var file: String?)

        val merged = HashMap<String, Merged>()
        for (id in (localById.keys + remoteById.keys)) {
            val l = localById[id]
            val r = remoteById[id]
            val was = baseById[id]
            val text: String? = when {
                l != null && r != null -> when {
                    l.text == r.text -> l.text
                    was == null -> l.text
                    l.text == was.text -> r.text // only changed in the gist
                    else -> l.text // changed here (or both: this phone wins)
                }
                // In the gist before but not now: deleted there, unless edited here since.
                l != null -> if (was != null && l.text == was.text) null else l.text
                // Same the other way round.
                r != null -> if (was != null && r.text == was.text) null else r.text
                else -> null
            }
            if (text != null) {
                merged[id] = Merged(text, l?.builtIn ?: r?.builtIn ?: was?.builtIn, r?.file ?: was?.file)
            }
        }

        // Order: if the lists were rearranged on this phone, use this phone's order;
        // otherwise follow the gist (which may have been rearranged elsewhere).
        val localOrder = local.lists.map { it.id }
        val remoteOrder = remote.lists.map { it.id }
        val movedHere = localOrder.filter { it in baseById } != b.lists.map { it.id }.filter { it in localById }
        val order = (if (movedHere) localOrder + remoteOrder else remoteOrder + localOrder)
            .distinct()
            .filter { it in merged }

        // Give new lists a file name in the gist.
        val taken = (remoteFiles?.keys.orEmpty() + MANIFEST_FILE + merged.values.mapNotNull { it.file }).toMutableSet()
        for (id in order) {
            val m = merged.getValue(id)
            if (m.file == null) {
                m.file = uniqueFileName(m.builtIn ?: ListFormat.splitTitle(m.text).first, taken)
                taken += m.file!!
            }
        }

        // Progress.
        val read = sortedMapOf<String, Map<String, Long>>()
        val unread = sortedMapOf<String, Map<String, Long>>()
        for (id in order) {
            val (r, u) = mergeProgress(
                listOf(local.progress[id].orEmpty(), remote.read[id].orEmpty()),
                listOf(local.unread[id].orEmpty(), remote.unread[id].orEmpty()),
            )
            if (r.isNotEmpty()) read[id] = r
            if (u.isNotEmpty()) unread[id] = u
        }

        val newLists = order.map { id -> merged.getValue(id).let { StoredList(id, it.text, it.builtIn) } }
        val newLocal = local.copy(lists = newLists, progress = read, unread = unread)
            // Keep the very same object when nothing changed, so nothing is re-saved.
            .let { if (it == local) local else it }
        val (push, newBase) = write(newLocal, order.associateWith { merged.getValue(it).file!! }, remoteFiles, remote)
        return Result(newLocal, push, newBase)
    }

    /**
     * Push: makes the gist hold exactly this phone's lists and progress.
     * Lists keep their file names; lists only in the gist are deleted from it.
     */
    fun overwriteGist(local: AppState, remoteFiles: Map<String, String>?): Result {
        val remote = remoteFiles?.let(::readRemote) ?: Remote(emptyList(), emptyMap(), emptyMap(), emptySet())
        val ids = local.lists.map { it.id }.toSet()
        val fileOf = remote.lists.filter { it.id in ids }.associate { it.id to it.file }.toMutableMap()
        val taken = (remoteFiles?.keys.orEmpty() + MANIFEST_FILE).toMutableSet()
        for (l in local.lists) if (l.id !in fileOf) {
            val name = uniqueFileName(l.builtIn ?: ListFormat.splitTitle(l.text).first, taken)
            fileOf[l.id] = name
            taken += name
        }
        val (push, base) = write(local, fileOf, remoteFiles, remote)
        return Result(local, push, base)
    }

    /**
     * Pull: makes this phone hold exactly the gist's lists and progress, except
     * that built-in lists newer than the app that wrote the gist are kept.
     */
    fun overwritePhone(local: AppState, remoteFiles: Map<String, String>): Result {
        val remote = readRemote(remoteFiles)
        val ids = remote.lists.map { it.id }.toSet()
        val kept = local.lists.filter { it.builtIn != null && it.builtIn !in remote.builtIns && it.id !in ids }
        val keptIds = kept.map { it.id }.toSet()
        val pulled = local.copy(
            lists = ListUpgrade.insertAfterBuiltIns(remote.lists.map { StoredList(it.id, it.text, it.builtIn) }, kept),
            progress = remote.read.filterKeys { it in ids } + local.progress.filterKeys { it in keptIds },
            unread = remote.unread.filterKeys { it in ids } + local.unread.filterKeys { it in keptIds },
        ).let { if (it == local) local else it }
        val fileOf = remote.lists.associate { it.id to it.file }.toMutableMap()
        val taken = (remoteFiles.keys + MANIFEST_FILE).toMutableSet()
        for (l in kept) {
            val name = uniqueFileName(l.builtIn ?: ListFormat.splitTitle(l.text).first, taken)
            fileOf[l.id] = name
            taken += name
        }
        // Normally nothing to push but kept lists; it also tidies up, e.g. listing hand-added files in the manifest.
        val (push, base) = write(pulled, fileOf, remoteFiles, remote)
        return Result(pulled, push, base)
    }

    /**
     * The gist files that hold [state], each list in the file [fileOf] names:
     * returns what to write to get there from [remoteFiles], and the resulting base.
     */
    private fun write(
        state: AppState,
        fileOf: Map<String, String>,
        remoteFiles: Map<String, String>?,
        remote: Remote,
    ): Pair<Map<String, String?>, SyncBase> {
        val ids = state.lists.map { it.id }.toSet()
        fun sorted(m: Map<String, Map<String, Long>>) =
            m.filter { (id, marks) -> id in ids && marks.isNotEmpty() }.mapValues { it.value.toSortedMap() }.toSortedMap()
        val files = linkedMapOf<String, String>()
        files[MANIFEST_FILE] = json.encodeToString(
            Manifest.serializer(),
            Manifest(
                lists = state.lists.map { ManifestList(it.id, fileOf.getValue(it.id), it.builtIn) },
                read = sorted(state.progress),
                unread = sorted(state.unread),
                builtIns = state.seenBuiltIns,
            ),
        ) + "\n"
        for (l in state.lists) {
            // The gist refuses empty files.
            files[fileOf.getValue(l.id)] = l.text.ifBlank { "# Untitled list\n" }
        }
        val push = linkedMapOf<String, String?>()
        // Ignore trailing-whitespace differences, in case GitHub normalises them.
        for ((name, content) in files) if (remoteFiles?.get(name)?.trimEnd() != content.trimEnd()) push[name] = content
        for (name in remote.managedFiles) if (name !in files && remoteFiles?.containsKey(name) == true) push[name] = null
        val base = SyncBase(state.lists.map { BaseList(it.id, fileOf.getValue(it.id), it.builtIn, files.getValue(fileOf.getValue(it.id))) })
        return push to base
    }

    /**
     * The first time a phone syncs with an existing gist there is no record of
     * the last sync. Pretend one, so that:
     * - built-in lists this phone never touched take the gist's version, or are
     *   removed if they were deleted from the gist (but kept if the app that
     *   wrote the gist didn't have them yet);
     * - anything else on this phone is kept (and uploaded).
     */
    private fun firstSyncBase(local: AppState, remote: Remote, bundledText: (String) -> String?): SyncBase {
        val remoteFiles = remote.lists.associate { it.id to it.file }
        return SyncBase(local.lists.mapNotNull { l ->
            val untouched = l.builtIn != null && bundledText(l.builtIn) == l.text
            when {
                !untouched -> null
                l.id in remoteFiles -> BaseList(l.id, remoteFiles.getValue(l.id), l.builtIn, l.text)
                l.builtIn !in remote.builtIns -> null
                local.progress[l.id].isNullOrEmpty() -> BaseList(l.id, "", l.builtIn, l.text)
                else -> null
            }
        })
    }

    /** For each comic the newest event wins; a tie counts as read. */
    private fun mergeProgress(
        reads: List<Map<String, Long>>,
        unreads: List<Map<String, Long>>,
    ): Pair<Map<String, Long>, Map<String, Long>> {
        val lastRead = HashMap<String, Long>()
        val lastUnread = HashMap<String, Long>()
        for (m in reads) for ((k, t) in m) lastRead.merge(k, t, ::maxOf)
        for (m in unreads) for ((k, t) in m) lastUnread.merge(k, t, ::maxOf)
        val read = sortedMapOf<String, Long>()
        val unread = sortedMapOf<String, Long>()
        for (k in lastRead.keys + lastUnread.keys) {
            val r = lastRead[k]
            val u = lastUnread[k]
            if (r != null && (u == null || r >= u)) read[k] = r else unread[k] = u!!
        }
        return read to unread
    }

    private fun uniqueFileName(title: String, taken: Set<String>): String {
        val slug = title.lowercase()
            .replace(Regex("[^a-z0-9]+"), "-")
            .trim('-')
            .take(50)
            .trimEnd('-')
            .ifEmpty { "list" }
        var name = "$slug.txt"
        var n = 2
        while (name in taken) name = "$slug-${n++}.txt"
        return name
    }
}
