package com.djaunt.comictracker

import android.app.Application
import com.djaunt.comictracker.data.BuiltInLists
import com.djaunt.comictracker.data.Repository
import com.djaunt.comictracker.sync.SyncManager
import com.djaunt.comictracker.update.ReleaseSource
import com.djaunt.comictracker.update.Updater

class ComicTrackerApp : Application() {
    val repository: Repository by lazy { Repository(this) }

    val sync: SyncManager by lazy {
        SyncManager(
            repo = repository,
            dir = filesDir,
            bundledText = { id -> runCatching { BuiltInLists.read(this, id) }.getOrNull() },
        ).also { it.start() }
    }

    val updater: Updater by lazy {
        Updater(this, ReleaseSource(token = { sync.config.value.token }))
    }
}
