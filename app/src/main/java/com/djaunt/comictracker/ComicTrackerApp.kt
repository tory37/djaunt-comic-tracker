package com.djaunt.comictracker

import android.app.Application
import com.djaunt.comictracker.data.Repository

class ComicTrackerApp : Application() {
    val repository: Repository by lazy { Repository(this) }
}
