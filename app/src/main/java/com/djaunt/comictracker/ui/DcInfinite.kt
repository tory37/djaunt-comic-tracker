package com.djaunt.comictracker.ui

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.widget.Toast
import com.djaunt.comictracker.model.DcLinks

/** Opening comics on DC Universe Infinite. */
object DcInfinite {
    /** The DC Universe Infinite Android app, as named in dcuniverseinfinite.com/.well-known/assetlinks.json. */
    const val PACKAGE = "com.wb.goog.dcuniverse"

    /** A book's page. The DC app takes these links and opens the book in its reader. */
    fun bookUri(book: DcLinks.Book): Uri =
        Uri.parse("https://www.dcuniverseinfinite.com/comics/book/${book.slug}/${book.uuid}/$BOOK_PAGE")

    /** The last part of a book link: "c" is the book's own page, "reader" opens it in the reader. */
    private const val BOOK_PAGE = "reader"

    /**
     * Opens [issue] on DC Universe Infinite: straight to [book] when it's known (in the DC app if
     * it's installed, else the website), otherwise by searching for it (see [search]).
     */
    fun open(context: Context, book: DcLinks.Book?, issue: String) {
        if (book == null) return search(context, issue)
        val view = Intent(Intent.ACTION_VIEW, bookUri(book)).addCategory(Intent.CATEGORY_BROWSABLE)
        if (launchIntent(context) != null) {
            try {
                context.startActivity(Intent(view).setPackage(PACKAGE))
                return
            } catch (_: ActivityNotFoundException) {
                // Uninstalled since, or it stopped taking links: the website, then.
            }
        }
        try {
            context.startActivity(view)
        } catch (_: ActivityNotFoundException) {
            search(context, issue)
        }
    }

    fun searchUri(query: String): Uri =
        Uri.parse("https://www.dcuniverseinfinite.com/search").buildUpon()
            .appendQueryParameter("q", query)
            .build()

    /**
     * Finds [query] on DC Universe Infinite. The query is copied first. If the
     * DC app is installed it opens at its own start screen, ready for the query
     * to be pasted into its search: the app takes dcuniverseinfinite.com links
     * but shows a black screen for search links. Without the DC app, the
     * website's search opens in the browser.
     */
    fun search(context: Context, query: String) {
        copy(context, query)
        launchIntent(context)?.let { app ->
            try {
                context.startActivity(app)
                return
            } catch (_: ActivityNotFoundException) {
                // Uninstalled since; fall back to the website.
            }
        }
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, searchUri(query)).addCategory(Intent.CATEGORY_BROWSABLE))
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(context, "No app here can open web links.", Toast.LENGTH_SHORT).show()
        }
    }

    /** The DC app's own launch screen, or null if it isn't installed. */
    fun launchIntent(context: Context): Intent? =
        context.packageManager.getLaunchIntentForPackage(PACKAGE)

    private fun copy(context: Context, text: String) {
        val clipboard = context.getSystemService(ClipboardManager::class.java) ?: return
        clipboard.setPrimaryClip(ClipData.newPlainText(text, text))
        // Android 13 and later show their own notice when something is copied.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            Toast.makeText(context, "Copied “$text”", Toast.LENGTH_SHORT).show()
        }
    }
}

/** Remembers which issue of each line was last opened, on this phone only. */
class OpenedIssues(context: Context) {
    private val prefs = context.getSharedPreferences("opened_issues", Context.MODE_PRIVATE)

    private fun key(listId: String, itemKey: String) = "$listId\u0000$itemKey"

    fun get(listId: String, itemKey: String): String? = prefs.getString(key(listId, itemKey), null)

    fun set(listId: String, itemKey: String, issue: String) {
        prefs.edit().putString(key(listId, itemKey), issue).apply()
    }
}
