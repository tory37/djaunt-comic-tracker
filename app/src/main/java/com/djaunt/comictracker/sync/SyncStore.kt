package com.djaunt.comictracker.sync

import kotlinx.serialization.Serializable

/** Where lists and progress are synced to. Each keeps the same files: see [SyncMerge]. */
@Serializable
enum class SyncProvider(val label: String, val place: String) {
    /** A hidden app folder in your own Google Drive. */
    Drive("Google Drive", "Google Drive"),
    /** A secret GitHub gist, editable in a browser. */
    GitHub("GitHub gist", "the gist"),
}

/**
 * What a store holds: a set of named text files (one per list, plus comic-tracker.json).
 * [url] is where to see it in a browser, or empty. [updatedAt] changes whenever it's written.
 */
data class Snapshot(val id: String, val url: String, val files: Map<String, String>, val updatedAt: String? = null)

/** A place to sync to, from the app's side: one set of files per account. */
interface SyncStore {
    /** Who is signed in: a GitHub username, a Google account's email. Also checks access works. */
    suspend fun account(): String

    /** The store's id if this account has synced before, so a new phone picks up where others are. */
    suspend fun find(): String?

    /** What's in it, or null if it no longer exists. */
    suspend fun get(id: String): Snapshot?

    suspend fun create(files: Map<String, String>): Snapshot

    /** Writes files on top of what's there; a null content deletes that file. */
    suspend fun update(id: String, files: Map<String, String?>): Snapshot
}
