package com.djaunt.comictracker.ui

import com.djaunt.comictracker.data.AppState
import com.djaunt.comictracker.data.Repository
import com.djaunt.comictracker.data.StoredList

/**
 * The lists with something left to read, for "now reading": the ones you've started, the one
 * read most recently first, then the ones not started yet, in the home screen's order.
 */
fun readingOrder(repo: Repository, state: AppState): List<StoredList> {
    val unfinished = state.lists.filter { repo.parsed(it).upNext(state.progress[it.id].orEmpty()) != null }
    val (started, notStarted) = unfinished.partition { !state.progress[it.id].isNullOrEmpty() }
    return started.sortedByDescending { state.progress[it.id]!!.values.max() } + notStarted
}
