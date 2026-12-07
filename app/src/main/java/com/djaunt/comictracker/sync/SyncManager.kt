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
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

/**
 * Sync settings, kept in sync.json, which Android's own backup skips (see
 * res/xml/backup_rules.xml) so the token never leaves the phone.
 */
@Serializable
data class SyncConfig(
    val token: String? = null,
    val login: String? = null,
    val gistId: String? = null,
    val gistUrl: String? = null,
    val lastSync: Long? = null,
    /** What the gist held after the last sync. Kept on disconnect, so reconnecting resumes cleanly. */
    val base: SyncBase? = null,
) {
    val connected: Boolean get() = token != null
}

sealed interface SyncStatus {
    data object Off : SyncStatus
    data object Syncing : SyncStatus
    data class Synced(val at: Long) : SyncStatus
    data class Failed(val message: String) : SyncStatus
}

/**
 * Keeps this phone's lists and progress in step with a secret GitHub gist.
 * Syncs after changes (once things settle for a few seconds), when the app
 * opens, and when it's put in the background.
 */
class SyncManager(
    private val repo: Repository,
    dir: File,
    private val bundledText: (String) -> String?,
    private val client: (token: String) -> GistClient = { GistClient(it) },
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
     * Checks the token, finds your existing Comic Tracker gist (or makes one on
     * first sync) and syncs. Returns an error message, or null on success.
     */
    suspend fun connect(token: String): String? = mutex.withLock {
        val t = token.trim()
        if (t.isEmpty()) return@withLock "Paste a token first."
        try {
            val gist = client(t)
            val login = gist.login()
            val found = gist.findSyncGist()
            val old = _config.value
            // Same gist as before: keep the record of the last sync so nothing is mistaken for a conflict.
            val keepHistory = found != null && found == old.gistId
            update(
                SyncConfig(
                    token = t,
                    login = login,
                    gistId = found,
                    gistUrl = if (keepHistory) old.gistUrl else null,
                    lastSync = if (keepHistory) old.lastSync else null,
                    base = if (keepHistory) old.base else null,
                )
            )
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            return@withLock e.message ?: "Couldn't connect."
        }
        syncLocked()
        (_status.value as? SyncStatus.Failed)?.message
    }

    /** Forgets the token on this phone. The gist itself is left alone. */
    suspend fun disconnect() = mutex.withLock {
        update(_config.value.copy(token = null))
        _status.value = SyncStatus.Off
    }

    /** Syncs now. Returns true on success. */
    suspend fun sync(): Boolean = mutex.withLock { syncLocked() }

    private suspend fun syncLocked(): Boolean {
        val cfg = _config.value
        val token = cfg.token ?: return false
        _status.value = SyncStatus.Syncing
        return try {
            val gist = client(token)
            val remote = cfg.gistId?.let { gist.get(it) } // null: never made, or deleted on github.com

            var result: SyncMerge.Result? = null
            repo.replaceState { local ->
                SyncMerge.merge(local, remote?.files, cfg.base.takeIf { remote != null }, bundledText)
                    .also { result = it }
                    .local
            }
            val merged = result!!

            val saved = when {
                remote == null -> gist.create(DESCRIPTION, merged.push.filterValues { it != null }.mapValues { it.value!! })
                merged.push.isNotEmpty() -> gist.update(remote.id, merged.push)
                else -> remote
            }
            val at = now()
            update(cfg.copy(gistId = saved.id, gistUrl = saved.htmlUrl, lastSync = at, base = merged.base))
            syncedState = merged.local
            _status.value = SyncStatus.Synced(at)
            true
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            _status.value = SyncStatus.Failed(e.message ?: e.javaClass.simpleName)
            false
        }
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
        const val DESCRIPTION = "Comic Tracker: reading lists and progress (synced by the app)"
        const val TOKEN_URL = "https://github.com/settings/tokens/new?scopes=gist&description=Comic%20Tracker"
    }
}
