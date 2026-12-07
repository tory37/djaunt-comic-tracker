package com.djaunt.comictracker.update

import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import androidx.core.content.IntentCompat
import com.djaunt.comictracker.ComicTrackerApp

/** Hears back from Android's package installer about an update. */
class InstallResultReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val updater = (context.applicationContext as ComicTrackerApp).updater
        when (val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                // Android's own "Update this app?" screen.
                val confirm = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java)
                try {
                    context.startActivity(confirm!!.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                } catch (e: Exception) {
                    if (e !is ActivityNotFoundException && e !is NullPointerException && e !is SecurityException) throw e
                    updater.onInstallFailed(PackageInstaller.STATUS_FAILURE, "couldn't show the confirmation")
                }
            }
            PackageInstaller.STATUS_SUCCESS -> Unit // Android restarts the app as the new version.
            else -> updater.onInstallFailed(status, intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE))
        }
    }
}
