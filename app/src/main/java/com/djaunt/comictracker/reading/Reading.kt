package com.djaunt.comictracker.reading

import android.Manifest
import android.app.Activity
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.djaunt.comictracker.ComicTrackerApp
import com.djaunt.comictracker.MainActivity
import com.djaunt.comictracker.R
import com.djaunt.comictracker.data.StoredList
import com.djaunt.comictracker.model.IssueRef
import com.djaunt.comictracker.model.Issues
import com.djaunt.comictracker.model.Item
import com.djaunt.comictracker.model.NextIssue
import com.djaunt.comictracker.model.ReadingList
import com.djaunt.comictracker.ui.DcInfinite
import com.djaunt.comictracker.ui.OpenedIssues
import com.djaunt.comictracker.ui.theme.Comic
import com.djaunt.comictracker.widget.UpNextWidget
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Reading on DC Universe Infinite, one issue after another. Opening an issue from a list starts an
 * "Up next" notification for it, with a "Done, next" button: tapping it after finishing the issue
 * in the DC app marks it read and opens the next one there, without coming back to this app.
 */
object Reading {

    /** The issue the notification is on. */
    data class Current(val listId: String, val itemKey: String, val issue: String)

    /** What the notification shows: [ref] of [list]. */
    data class Shown(val stored: StoredList, val list: ReadingList, val ref: IssueRef)

    private const val PREFS = "reading_now"
    private const val CHANNEL = "reading"
    private const val NOTIFICATION = 1
    private const val ASKED = "asked_notifications"

    /** Issues looked up ahead of the one being read, so "Done, next" opens at once. */
    private const val AHEAD = 3

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun current(context: Context): Current? {
        val p = prefs(context)
        return Current(
            p.getString("list", null) ?: return null,
            p.getString("item", null) ?: return null,
            p.getString("issue", null) ?: return null,
        )
    }

    private fun save(context: Context, c: Current?) {
        val edit = prefs(context).edit()
        if (c == null) edit.remove("list").remove("item").remove("issue")
        else edit.putString("list", c.listId).putString("item", c.itemKey).putString("issue", c.issue)
        edit.apply()
    }

    private fun app(context: Context) = context.applicationContext as ComicTrackerApp

    /** The list's key for DC lookups: a copy of a built-in list shares the built-in list's. */
    private fun lookupKey(stored: StoredList) = stored.builtIn ?: stored.id

    /** [c] if it's still unread, else the next unread issue after it. Null once there's nothing left. */
    fun resolve(context: Context, c: Current): Shown? {
        val repo = app(context).repository
        val stored = repo.find(c.listId) ?: return null
        val list = repo.parsed(stored)
        val read = repo.state.value.progress[c.listId].orEmpty()
        val item = list.items.firstOrNull { it.key == c.itemKey }
        val ref = if (item != null && c.issue in Issues.of(item) && !Issues.isRead(item, c.issue, read)) {
            IssueRef(item, c.issue)
        } else {
            NextIssue.after(list, read, c.itemKey, c.issue) ?: if (item == null) NextIssue.first(list, read) else null
        }
        return ref?.let { Shown(stored, list, it) }
    }

    /**
     * Opens [issue] of [item] on DC Universe Infinite, straight to the book once it's been found
     * (searching for it the first time), and puts it in the "Up next" notification.
     */
    suspend fun open(context: Context, listId: String, item: Item, issue: String) {
        val app = app(context)
        OpenedIssues(context).set(listId, item.key, issue)
        save(context, Current(listId, item.key, issue))
        refresh(context)
        val stored = app.repository.find(listId)
        if (stored == null) {
            DcInfinite.open(context, null, issue)
            return
        }
        val list = app.repository.parsed(stored)
        val key = lookupKey(stored)
        val book = app.dcSearch.cached(key, issue) ?: run {
            Toast.makeText(context, "Finding $issue on DC Universe Infinite…", Toast.LENGTH_SHORT).show()
            withTimeoutOrNull(LOOKUP_MILLIS) { app.dcSearch.find(key, list, item, issue) }
        }
        DcInfinite.open(context, book, issue)
        val read = app.repository.state.value.progress[listId].orEmpty()
        app.dcSearch.prefetch(key, list, NextIssue.upcoming(list, read, item.key, issue, AHEAD).map { it.item to it.issue })
    }

    private const val LOOKUP_MILLIS = 10_000L

    /** Marks [c] read and opens the next issue. */
    suspend fun done(context: Context, c: Current) {
        val app = app(context)
        val repo = app.repository
        val stored = repo.find(c.listId)
        val item = stored?.let { repo.parsed(it) }?.items?.firstOrNull { it.key == c.itemKey }
        if (item != null) {
            repo.markIssues(c.listId, listOf(item to c.issue), true)
            repo.saveNow()
            UpNextWidget.updateAll(context)
            app.sync.requestSync(onlyIfChanged = true)
        }
        val next = resolve(context, c)
        if (next == null) {
            stop(context)
            val title = stored?.let { repo.parsed(it).title } ?: "this list"
            Toast.makeText(context, "That's everything in $title read! 🎉", Toast.LENGTH_LONG).show()
            return
        }
        open(context, next.stored.id, next.ref.item, next.ref.issue)
    }

    /** Goes back an issue: the one before [c] is marked unread again and opened, undoing a "next" too many. */
    suspend fun back(context: Context, c: Current) {
        val repo = app(context).repository
        val stored = repo.find(c.listId) ?: return
        val list = repo.parsed(stored)
        val prev = NextIssue.before(list, c.itemKey, c.issue)
        if (prev == null) {
            Toast.makeText(context, "That's the first issue of ${list.title}.", Toast.LENGTH_SHORT).show()
            return
        }
        repo.markIssues(c.listId, listOf(prev.item to prev.issue), false)
        repo.saveNow()
        UpNextWidget.updateAll(context)
        app(context).sync.requestSync(onlyIfChanged = true)
        open(context, c.listId, prev.item, prev.issue)
    }

    /** Brings the notification up to date: if its issue has been read since, it moves on to the next one. */
    fun refresh(context: Context) {
        val c = current(context) ?: return
        val shown = resolve(context, c)
        if (shown == null) {
            stop(context)
            return
        }
        save(context, Current(shown.stored.id, shown.ref.item.key, shown.ref.issue))
        post(context, shown)
        EdgeButtons.sync(context)
    }

    /** Ends it: the notification goes and doesn't come back until an issue is opened again. */
    fun stop(context: Context) {
        save(context, null)
        NotificationManagerCompat.from(context).cancel(NOTIFICATION)
        EdgeButtons.sync(context)
    }

    fun canNotify(context: Context): Boolean =
        NotificationManagerCompat.from(context).areNotificationsEnabled() &&
            (Build.VERSION.SDK_INT < 33 ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED)

    /** Whether to ask for leave to show notifications: Android 13 and later, once. */
    fun shouldAsk(context: Context): Boolean =
        Build.VERSION.SDK_INT >= 33 && !canNotify(context) && !prefs(context).getBoolean(ASKED, false)

    private fun markAsked(context: Context) = prefs(context).edit().putBoolean(ASKED, true).apply()

    private fun post(context: Context, shown: Shown) {
        if (!canNotify(context)) return
        try {
            NotificationManagerCompat.from(context).notify(NOTIFICATION, notification(context, shown))
        } catch (_: SecurityException) {
            // Leave to notify was taken away since the check.
        }
    }

    /** The notification for what's being read now, or null if nothing is. */
    fun notification(context: Context): android.app.Notification? =
        current(context)?.let { resolve(context, it) }?.let { notification(context, it) }

    const val NOTIFICATION_ID = NOTIFICATION

    /** A bare notification, for the moment the side buttons' service takes to stop when nothing's being read. */
    fun placeholder(context: Context): android.app.Notification {
        ensureChannel(context)
        return NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentTitle("Up next")
            .setSilent(true)
            .build()
    }

    private fun notification(context: Context, shown: Shown): android.app.Notification {
        ensureChannel(context)
        return build(context, shown)
    }

    private fun ensureChannel(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && manager.getNotificationChannel(CHANNEL) == null) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL, "Up next", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "The issue you're reading, with a button to mark it done and open the next one."
                    setShowBadge(false)
                },
            )
        }
    }

    private fun build(context: Context, shown: Shown): android.app.Notification {
        val ref = shown.ref
        val (at, of) = ref.place
        val where = listOfNotNull(
            shown.list.title,
            ref.item.title.takeIf { it != ref.issue },
            "$at of $of".takeIf { of > 1 },
        ).joinToString(" · ")
        val c = Current(shown.stored.id, ref.item.key, ref.issue)
        val openList = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .putExtra(UpNextWidget.EXTRA_LIST, shown.stored.id)
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentTitle(ref.issue)
            .setContentText(where)
            .setSubText("Up next")
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setShowWhen(false)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .apply { Comic.eraColor(shown.stored.builtIn)?.let { color = it.toArgb() } }
            .setContentIntent(PendingIntent.getActivity(context, 0, openList, FLAGS))
            .setDeleteIntent(PendingIntent.getBroadcast(context, 0, Intent(context, Dismissed::class.java), FLAGS))
            .addAction(0, "Done, next", ReadingActivity.intent(context, ReadingActivity.DONE, c, 1))
            .addAction(0, "Open in DC", ReadingActivity.intent(context, ReadingActivity.OPEN, c, 2))
            .build()
        return notification
    }

    private const val FLAGS = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT

    /** Swiping the notification away ends it. */
    class Dismissed : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            save(context, null)
            EdgeButtons.sync(context)
        }
    }

    /**
     * Opening issues from a screen: asks once (Android 13+) for leave to show the "Up next"
     * notification, then opens the issue.
     */
    @Composable
    fun rememberOpener(): (listId: String, item: Item, issue: String) -> Unit {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        var pending by remember { mutableStateOf<(() -> Unit)?>(null) }
        val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
            pending?.invoke()
            pending = null
        }
        return remember(context, scope) {
            { listId, item, issue ->
                val go = { scope.launch { open(context, listId, item, issue) }; Unit }
                if (shouldAsk(context)) {
                    markAsked(context)
                    pending = go
                    ask.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    go()
                }
            }
        }
    }
}

/**
 * The notification's buttons. Android doesn't let a notification button start another app from
 * the background, so each button opens this invisible screen, which does the work, opens the DC
 * app and closes.
 */
class ReadingActivity : Activity() {
    private val scope: CoroutineScope = MainScope()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val c = Reading.Current(
            intent.getStringExtra(EXTRA_LIST) ?: return finish(),
            intent.getStringExtra(EXTRA_ITEM) ?: return finish(),
            intent.getStringExtra(EXTRA_ISSUE) ?: return finish(),
        )
        scope.launch {
            try {
                when (intent.action) {
                    DONE -> Reading.done(this@ReadingActivity, c)
                    BACK -> Reading.back(this@ReadingActivity, c)
                    OPEN -> {
                        val shown = Reading.resolve(this@ReadingActivity, c)
                        if (shown != null) Reading.open(this@ReadingActivity, shown.stored.id, shown.ref.item, shown.ref.issue)
                        else Reading.stop(this@ReadingActivity)
                    }
                }
            } finally {
                finish()
            }
        }
    }

    companion object {
        const val DONE = "com.djaunt.comictracker.action.DONE_NEXT"
        const val OPEN = "com.djaunt.comictracker.action.OPEN_ISSUE"
        const val BACK = "com.djaunt.comictracker.action.BACK_ISSUE"
        private const val EXTRA_LIST = "list"
        private const val EXTRA_ITEM = "item"
        private const val EXTRA_ISSUE = "issue"

        fun intent(context: Context, action: String, c: Reading.Current, code: Int): PendingIntent =
            PendingIntent.getActivity(context, code, start(context, action, c), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

        /** Starts [action] on [c] directly, e.g. from the side buttons. */
        fun start(context: Context, action: String, c: Reading.Current): Intent =
            Intent(context, ReadingActivity::class.java)
                .setAction(action)
                .putExtra(EXTRA_LIST, c.listId)
                .putExtra(EXTRA_ITEM, c.itemKey)
                .putExtra(EXTRA_ISSUE, c.issue)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
    }
}
