package com.djaunt.comictracker.ui

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.widget.Toast

/** Opening comics on DC Universe Infinite. */
object DcInfinite {
    /** The DC Universe Infinite Android app, as named in dcuniverseinfinite.com/.well-known/assetlinks.json. */
    const val PACKAGE = "com.wb.goog.dcuniverse"

    fun searchUri(query: String): Uri =
        Uri.parse("https://www.dcuniverseinfinite.com/search").buildUpon()
            .appendQueryParameter("q", query)
            .build()

    /**
     * Searches DC Universe Infinite for [query]: in the DC app if it takes the
     * link, otherwise in the browser. The query is also copied, so it can be
     * pasted into the app's search if the browser opened instead.
     */
    fun search(context: Context, query: String) {
        copy(context, query)
        val view = Intent(Intent.ACTION_VIEW, searchUri(query)).addCategory(Intent.CATEGORY_BROWSABLE)
        try {
            context.startActivity(Intent(view).setPackage(PACKAGE))
            return
        } catch (_: ActivityNotFoundException) {
            // The DC app isn't installed or doesn't take search links.
        }
        try {
            context.startActivity(view)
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
