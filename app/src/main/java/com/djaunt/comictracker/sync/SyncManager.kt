package com.djaunt.comictracker.sync

import com.djaunt.comictracker.data.AppState
import com.djaunt.comictracker.data.Repository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.time.Instant

/**
 * Sync settings, kept in sync.json, which Android's own backup skips (see
 * res/xml/backup_rules.xml) so the token never leaves the phone.
 */
@Serializable
data class SyncConfig(
    /** Where this phone syncs to. Null in settings saved before Google Drive came: GitHub. */
    val provider: SyncProvider? = null,
    /** The GitHub token, when syncing to a gist. */
    val token: String? = null,
    /** Whether this phone is signed in to Google Drive for syncing (Google keeps the sign-in itself). */
    val driveConnected: Boolean = false,
    /** The account: a GitHub username, or a Google account's email. */
    val login: String? = null,
    /** The gist's id, or the Drive file's. */
    @SerialName("gistId") val remoteId: String? = null,
    /** Where to see it in a browser: the gist's page; none for Drive. */
    @SerialName("gistUrl") val remoteUrl: String? = null,
    val lastSync: Long? = null,
    /** What the store held after the last sync. Kept on disconnect, so reconnecting resumes cleanly. */
    val base: SyncBase? = null,
    /** The store's updated time after the last sync: if it differs now, it was changed elsewhere since. */
    @SerialName("gistUpdatedAt") val remoteUpdatedAt: String? = null,
    /** [SyncManager.fingerprint] of this phone's data after the last sync. */
    val syncedFingerprint: Int? = null,
) {
    /** Where this phone syncs (or last synced) to. */
    val store: SyncProvider get() = provider ?: SyncProvider.GitHub

    val connected: Boolean get() = when (store) {
        SyncProvider.GitHub -> token != null
        SyncProvider.Drive -> driveConnected
    }
}

sealed interface SyncStatus {
    data object Off : SyncStatus
    data object Syncing : SyncStatus
    data class Synced(val at: Long) : SyncStatus
    data class Failed(val message: String) : SyncStatus
}

/** How this phone and the store compare, before a push or pull. */
data class SyncComparison(
    val remoteExists: Boolean,
    /** Both hold the same lists and progress: nothing to push or pull. */
    val same: Boolean,
    /** When something was last changed on this phone, if known. */
    val phoneChangedAt: Long?,
    /** When the store was last updated, if it exists. */
    val remoteUpdatedAt: Long?,
    /** This phone has changes the store doesn't have yet. */
    val phoneAhead: Boolean,
    /** The store was changed (by another phone, or on github.com) since this phone last synced. */
    val remoteAhead: Boolean,
)

/**
 * Keeps this phone's lists and progress in step with a [SyncStore]: a hidden folder in Google
 * Drive, or a secret GitHub gist. Syncs after changes (once things settle for a few seconds),
 * when the app opens, and when it's put in the background.
 */
class SyncManager(
    private val repo: Repository,
    dir: File,
    private val bundledText: (String) -> String?,
    private val github: (token: String) -> SyncStore = { GistClient(it) },
    private val drive: () -> SyncStore = { throw SyncException("Google Drive isn't available on this phone.") },
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val file = File(dir, "sync.json")
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true }
    private val mutex = Mutex()

    private val _config = MutableStateFlow(load())
    val config: StateFlow<SyncConfig> = _config.asStateFlow()

    private val _status = MutableStateFlow<SyncStatus>(
        _config.value.let { c -> if (!c.connected) SyncStatus.Off else c.lastSync?.let { SyncStatus.Synced(it) } ?: SyncStatus.Off }
    )
    val status: StateFlow<SyncStatus> = _status.asStateFlow()

    /** The local state as of the last successful sync; nothing to upload while it's unchanged. */
    @Volatile private var syncedState: AppState? = null
    private var auto: Job? = null

    /** Starts syncing automatically after local changes. */
    @OptIn(FlowPreview::class)
    fun start(debounceMillis: Long = 4_000) {
        if (auto != null) return
        auto = scope.launch {
            repo.state.drop(1).debounce(debounceMillis).collect { state ->
                if (_config.value.connected && state != syncedState) sync()
            }
        }
    }

    /** Syncs when the app comes to the front, unless it synced moments ago. */
    fun onAppOpened() {
        val last = (_status.value as? SyncStatus.Synced)?.at ?: 0
        if (now() - last > 30_000) requestSync()
    }

    /** Syncs in the background, if connected. */
    fun requestSync(onlyIfChanged: Boolean = false) {
        if (!_config.value.connected) return
        if (onlyIfChanged && repo.state.value == syncedState) return
        scope.launch { sync() }
    }

    /**
     * Checks the GitHub token, finds your existing Comic Tracker gist (or makes
     * one on first sync) and syncs. Returns an error message, or null on success.
     */
    suspend fun connect(token: String): String? {
        val t = token.trim()
        if (t.isEmpty()) return "Paste a token first."
        return connectTo(SyncProvider.GitHub, github(t), token = t)
    }

    /**
     * Connects to Google Drive, once Google sign-in has given access: finds the sync file other
     * phones made (or makes one on first sync) and syncs. Returns an error message, or null.
     */
    suspend fun connectDrive(): String? = connectTo(SyncProvider.Drive, drive(), token = null)

    private suspend fun connectTo(provider: SyncProvider, store: SyncStore, token: String?): String? = mutex.withLock {
        try {
            val login = store.account()
            val found = store.find()
            val old = _config.value
            // Same place as before: keep the record of the last sync so nothing is mistaken for a conflict.
            val keepHistory = found != null && found == old.remoteId && old.store == provider
            update(
                SyncConfig(
                    provider = provider,
                    token = token,
                    driveConnected = provider == SyncProvider.Drive,
                    login = login,
                    remoteId = found,
                    remoteUrl = if (keepHistory) old.remoteUrl else null,
                    lastSync = if (keepHistory) old.lastSync else null,
                    base = if (keepHistory) old.base else null,
                    remoteUpdatedAt = if (keepHistory) old.remoteUpdatedAt else null,
                    syncedFingerprint = if (keepHistory) old.syncedFingerprint else null,
                )
            )
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            return@withLock e.message ?: "Couldn't connect."
        }
        syncLocked()
        (_status.value as? SyncStatus.Failed)?.message
    }

    /** Stops syncing this phone: the token is forgotten. What's in the gist or Drive is left alone. */
    suspend fun disconnect() = mutex.withLock {
        update(_config.value.copy(token = null, driveConnected = false))
        _status.value = SyncStatus.Off
    }

    /** The store this phone syncs to, or null if it isn't connected. */
    private fun storeFor(cfg: SyncConfig): SyncStore? = when {
        !cfg.connected -> null
        cfg.store == SyncProvider.GitHub -> github(cfg.token!!)
        else -> drive()
    }

    /** Syncs now. Returns true on success. */
    suspend fun sync(): Boolean = mutex.withLock { syncLocked() }

    private suspend fun syncLocked(): Boolean {
        val cfg = _config.value
        if (!cfg.connected) return false
        _status.value = SyncStatus.Syncing
        return try {
            val gist = storeFor(cfg)!!
            val remote = cfg.remoteId?.let { gist.get(it) } // null: never made, or deleted

            var result: SyncMerge.Result? = null
            repo.replaceState { local ->
                SyncMerge.merge(local, remote?.files, cfg.base.takeIf { remote != null }, bundledText)
                    .also { result = it }
                    .local
            }
            val merged = result!!

            val saved = when {
                remote == null -> gist.create(merged.push.filterValues { it != null }.mapValues { it.value!! })
                merged.push.isNotEmpty() -> gist.update(remote.id, merged.push)
                else -> remote
            }
            recordSync(cfg, saved, merged)
            // The gist may hold a built-in list from an older version of the app:
            // update it here, then upload the update.
            if (repo.upgradeBuiltIns()) syncLocked() else true
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            failed(e)
            false
        }
    }

    /**
     * Fetches the gist and compares it with this phone, so the Push and Pull
     * buttons can warn before overwriting newer changes.
     */
    suspend fun compare(): Result<SyncComparison> = mutex.withLock {
        val cfg = _config.value
        val store = storeFor(cfg) ?: return@withLock Result.failure(SyncException("Not connected."))
        try {
            val remote = cfg.remoteId?.let { store.get(it) }
            val local = repo.state.value
            Result.success(
                SyncComparison(
                    remoteExists = remote != null,
                    same = remote != null && SyncMerge.overwriteGist(local, remote.files).push.isEmpty(),
                    phoneChangedAt = local.changedAt,
                    remoteUpdatedAt = remote?.updatedAt?.let { runCatching { Instant.parse(it).toEpochMilli() }.getOrNull() },
                    phoneAhead = fingerprint(local) != cfg.syncedFingerprint,
                    // No record to compare with (synced by an older version of the app): assume it might be.
                    remoteAhead = remote != null && (remote.updatedAt == null || remote.updatedAt != cfg.remoteUpdatedAt),
                )
            )
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Result.failure(e)
        }
    }

    /**
     * Push: makes the gist hold exactly what this phone has, replacing whatever
     * is there (earlier versions stay in the gist's revision history).
     * Returns an error message, or null on success.
     */
    suspend fun push(): String? = mutex.withLock {
        val cfg = _config.value
        val gist = storeFor(cfg) ?: return@withLock "Not connected."
        _status.value = SyncStatus.Syncing
        try {
            val remote = cfg.remoteId?.let { gist.get(it) }
            val result = SyncMerge.overwriteGist(repo.state.value, remote?.files)
            val saved = when {
                remote == null -> gist.create(result.push.filterValues { it != null }.mapValues { it.value!! })
                result.push.isNotEmpty() -> gist.update(remote.id, result.push)
                else -> remote
            }
            recordSync(cfg, saved, result)
            null
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            failed(e)
        }
    }

    /**
     * Pull: makes this phone hold exactly what the gist has, replacing this
     * phone's lists and progress. Returns an error message, or null on success.
     */
    suspend fun pull(): String? = mutex.withLock {
        val cfg = _config.value
        val gist = storeFor(cfg) ?: return@withLock "Not connected."
        val before = _status.value
        _status.value = SyncStatus.Syncing
        try {
            val remote = cfg.remoteId?.let { gist.get(it) }
            if (remote == null) {
                _status.value = before
                return@withLock if (cfg.store == SyncProvider.GitHub) "There's no gist to pull from yet." else "There's nothing in Google Drive to pull yet."
            }
            var out: SyncMerge.Result? = null
            repo.replaceState { local -> SyncMerge.overwritePhone(local, remote.files).also { out = it }.local }
            val result = out!!
            // Normally nothing to write; this only tidies the gist up (e.g. lists added by hand on github.com).
            val saved = if (result.push.isNotEmpty()) gist.update(remote.id, result.push) else remote
            recordSync(cfg, saved, result)
            if (repo.upgradeBuiltIns()) syncLocked()
            (_status.value as? SyncStatus.Failed)?.message
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            failed(e)
        }
    }

    /** Notes that the store ([saved]) and this phone ([result]'s local state) now match. */
    private fun recordSync(cfg: SyncConfig, saved: Snapshot, result: SyncMerge.Result) {
        val at = now()
        update(
            cfg.copy(
                remoteId = saved.id,
                remoteUrl = saved.url,
                lastSync = at,
                base = result.base,
                remoteUpdatedAt = saved.updatedAt,
                syncedFingerprint = fingerprint(result.local),
            )
        )
        syncedState = result.local
        _status.value = SyncStatus.Synced(at)
    }

    private fun failed(e: Exception): String {
        val message = e.message ?: e.javaClass.simpleName
        _status.value = SyncStatus.Failed(message)
        return message
    }

    private fun update(config: SyncConfig) {
        _config.value = config
        val tmp = File(file.parentFile, "sync.json.tmp")
        tmp.writeText(json.encodeToString(SyncConfig.serializer(), config))
        if (!tmp.renameTo(file)) {
            file.delete()
            tmp.renameTo(file)
        }
    }

    private fun load(): SyncConfig =
        runCatching { json.decodeFromString(SyncConfig.serializer(), file.readText()) }.getOrDefault(SyncConfig())

    companion object {
        /**
         * Identifies the lists and progress on a phone (not when they were last
         * changed), to tell whether anything changed since the last sync.
         */
        fun fingerprint(state: AppState): Int = listOf(state.lists, state.progress, state.unread).hashCode()

        const val DESCRIPTION = "Comic Tracker: reading lists and progress (synced by the app)"
        const val TOKEN_URL = "https://github.com/settings/tokens/new?scopes=gist&description=Comic%20Tracker"
    }
}
