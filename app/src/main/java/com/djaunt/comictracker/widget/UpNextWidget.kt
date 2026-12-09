package com.djaunt.comictracker.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.os.Build
import android.view.View
import android.widget.RemoteViews
import androidx.compose.ui.graphics.toArgb
import com.djaunt.comictracker.ComicTrackerApp
import com.djaunt.comictracker.MainActivity
import com.djaunt.comictracker.R
import com.djaunt.comictracker.data.AppState
import com.djaunt.comictracker.data.BuiltInLists
import com.djaunt.comictracker.data.Repository
import com.djaunt.comictracker.model.Insights
import com.djaunt.comictracker.model.Issues
import com.djaunt.comictracker.model.Item
import com.djaunt.comictracker.ui.eraStatus
import com.djaunt.comictracker.ui.progress
import com.djaunt.comictracker.ui.theme.Comic
import com.djaunt.comictracker.ui.upNext

/**
 * The home-screen widget: the list you're reading, how far along it you are, what's up next, and
 * a button that marks it read without opening the app. Tapping anywhere else opens the list.
 */
class UpNextWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        manager.updateAppWidget(ids, views(context))
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == ACTION_MARK_READ) {
            val listId = intent.getStringExtra(EXTRA_LIST) ?: return
            val key = intent.getStringExtra(EXTRA_ITEM) ?: return
            val repo = (context.applicationContext as ComicTrackerApp).repository
            repo.setRead(listId, listOf(key), true)
            // This process may be gone soon after the broadcast: don't leave the mark unsaved.
            repo.saveNow()
            updateAll(context)
            return
        }
        super.onReceive(context, intent)
    }

    /** What the widget shows. */
    data class Content(
        val listId: String,
        val builtIn: String?,
        val title: String,
        val next: Item?,
        val read: Int,
        val total: Int,
        val eta: String?,
    ) {
        val fraction: Float get() = if (total == 0) 0f else read.toFloat() / total
    }

    companion object {
        const val EXTRA_LIST = "com.djaunt.comictracker.extra.LIST"
        const val EXTRA_ITEM = "com.djaunt.comictracker.extra.ITEM"
        const val ACTION_MARK_READ = "com.djaunt.comictracker.action.MARK_READ"

        /** Redraws every copy of the widget on the home screen. */
        fun updateAll(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, UpNextWidget::class.java))
            if (ids.isNotEmpty()) manager.updateAppWidget(ids, views(context))
        }

        /**
         * The list being read: the one with the latest read mark that still has something unread,
         * or else the first with something unread. Null if there's nothing left to read.
         */
        fun content(repo: Repository, state: AppState, now: Long = System.currentTimeMillis()): Content? {
            val unfinished = state.lists.filter { repo.parsed(it).upNext(state.progress[it.id].orEmpty()) != null }
            val stored = unfinished.maxByOrNull { state.progress[it.id]?.values?.maxOrNull() ?: Long.MIN_VALUE }
                ?.takeIf { !state.progress[it.id].isNullOrEmpty() }
                ?: unfinished.firstOrNull()
                ?: return null
            val list = repo.parsed(stored)
            val read = state.progress[stored.id].orEmpty()
            val progress = list.progress(read)
            val era = Insights.timeline(repo.progressOf(state), BuiltInLists.ids, now).eras.firstOrNull { it.listId == stored.id }
            return Content(
                listId = stored.id,
                builtIn = stored.builtIn,
                title = list.title,
                next = list.upNext(read),
                read = progress.read,
                total = progress.total,
                eta = era?.takeIf { it.eta != null }?.let { "${eraStatus(it)} at your pace" },
            )
        }

        private fun views(context: Context): RemoteViews =
            render(context, (context.applicationContext as ComicTrackerApp).repository)

        /** The widget's views for [repo]'s lists. */
        fun render(context: Context, repo: Repository): RemoteViews {
            val content = content(repo, repo.state.value)
            val views = RemoteViews(context.packageName, R.layout.widget_up_next)
            val open = Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            if (content == null) {
                views.setTextViewText(R.id.widget_list, "DJAUNT COMIC TRACKER")
                views.setTextViewText(R.id.widget_percent, "")
                views.setTextViewText(R.id.widget_label, "ALL READ")
                views.setTextViewText(R.id.widget_next, "Nothing left to read. 🎉")
                views.setViewVisibility(R.id.widget_issues, View.GONE)
                views.setViewVisibility(R.id.widget_eta, View.GONE)
                views.setViewVisibility(R.id.widget_mark, View.GONE)
                views.setProgressBar(R.id.widget_progress, 1000, 1000, false)
                views.setOnClickPendingIntent(R.id.widget_root, PendingIntent.getActivity(context, 0, open, FLAGS))
                return views
            }
            val next = content.next
            views.setTextViewText(R.id.widget_list, content.title.uppercase())
            views.setTextViewText(R.id.widget_percent, "${(content.fraction * 100).toInt()}%")
            views.setProgressBar(R.id.widget_progress, 1000, (content.fraction * 1000).toInt(), false)
            val era = Comic.eraColor(content.builtIn)
            if (era != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                views.setColorStateList(R.id.widget_progress, "setProgressTintList", ColorStateList.valueOf(era.toArgb()))
            }
            views.setTextViewText(R.id.widget_label, "UP NEXT")
            views.setTextViewText(R.id.widget_next, next?.title.orEmpty())
            val issues = next?.let { Issues.of(it) }.orEmpty().filter { it != next?.title }
            views.setTextViewText(R.id.widget_issues, issues.joinToString(" · "))
            views.setViewVisibility(R.id.widget_issues, if (issues.isEmpty()) View.GONE else View.VISIBLE)
            views.setTextViewText(R.id.widget_eta, content.eta.orEmpty())
            views.setViewVisibility(R.id.widget_eta, if (content.eta == null) View.GONE else View.VISIBLE)
            views.setViewVisibility(R.id.widget_mark, if (next == null) View.GONE else View.VISIBLE)

            open.putExtra(EXTRA_LIST, content.listId)
            views.setOnClickPendingIntent(R.id.widget_root, PendingIntent.getActivity(context, 0, open, FLAGS))
            if (next != null) {
                val mark = Intent(context, UpNextWidget::class.java)
                    .setAction(ACTION_MARK_READ)
                    .putExtra(EXTRA_LIST, content.listId)
                    .putExtra(EXTRA_ITEM, next.key)
                views.setOnClickPendingIntent(R.id.widget_mark, PendingIntent.getBroadcast(context, 1, mark, FLAGS))
            }
            return views
        }

        private const val FLAGS = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    }
}
