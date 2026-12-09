package com.djaunt.comictracker.update

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.pm.PackageInfoCompat
import com.djaunt.comictracker.sync.GitHubException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File

sealed interface InstallStatus {
    data object Idle : InstallStatus
    data class Downloading(val fraction: Float?) : InstallStatus
    /** Handed to Android, which installs it, asking you first unless it may update without asking. */
    data object Installing : InstallStatus
    /** Android needs "Install unknown apps" turned on for this app first. */
    data object NeedsPermission : InstallStatus
    data class Failed(val message: String) : InstallStatus
}

data class UpdateState(
    val installedName: String,
    val available: UpdateInfo? = null,
    /** Show the "new version" popup. */
    val prompt: Boolean = false,
    /** A check the user asked for is running. */
    val checking: Boolean = false,
    /** What a check the user asked for found, when there's nothing to install. Shown until closed. */
    val result: String? = null,
    val install: InstallStatus = InstallStatus.Idle,
)

/**
 * Checks for a newer build when the app opens (at most every half hour) and
 * when asked, offers it in a popup, and installs it with Android's package
 * installer.
 */
class Updater(
    private val context: Context,
    private val source: ReleaseSource,
    private val installedCode: Long = installedVersionCode(context),
    installedName: String = installedVersionName(context),
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val prefs = context.getSharedPreferences("updates", Context.MODE_PRIVATE)
    private val mutex = Mutex()
    private var lastCheck = 0L

    private val _state = MutableStateFlow(UpdateState(installedName))
    val state: StateFlow<UpdateState> = _state.asStateFlow()

    /** Checks in the background when the app comes to the front, and picks up an install waiting on permission. */
    fun onAppOpened() {
        if (_state.value.install == InstallStatus.NeedsPermission && canInstall()) {
            install()
            return
        }
        if (now() - lastCheck > CHECK_EVERY) scope.launch { check(manual = false) }
    }

    /** Checks now and shows the answer, even if it's "nothing new". */
    fun checkNow() {
        _state.update { it.copy(checking = true, result = null) }
        scope.launch { check(manual = true) }
    }

    /** Shows the popup again, for an update already found. */
    fun showPrompt() = _state.update { it.copy(prompt = it.available != null) }

    /** Not now: the popup stays away for a day, unless an even newer build turns up. */
    fun later() {
        val info = _state.value.available
        if (info != null) prefs.edit().putLong(KEY_DISMISSED, info.versionCode).putLong(KEY_DISMISSED_AT, now()).apply()
        _state.update { it.copy(prompt = false) }
    }

    fun closeResult() = _state.update { it.copy(result = null) }

    fun closeInstall() = _state.update { it.copy(install = InstallStatus.Idle) }

    private suspend fun check(manual: Boolean) = mutex.withLock {
        try {
            val found = source.newerThan(installedCode)
            lastCheck = now()
            _state.update { s ->
                s.copy(
                    available = found,
                    prompt = found != null && (manual || s.prompt || !recentlyDismissed(found)),
                    checking = false,
                    result = if (manual && found == null) "You have the newest version (${s.installedName})." else null,
                )
            }
        } catch (e: GitHubException) {
            // A check nobody asked for fails quietly: there's always next time.
            _state.update { it.copy(checking = false, result = if (manual) e.message else it.result) }
        }
    }

    private fun recentlyDismissed(info: UpdateInfo): Boolean =
        prefs.getLong(KEY_DISMISSED, -1) == info.versionCode && now() - prefs.getLong(KEY_DISMISSED_AT, 0) < REMIND_AFTER

    // ---- Installing ----

    fun canInstall(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.O || context.packageManager.canRequestPackageInstalls()

    /** Android's "Install unknown apps" switch for this app. */
    fun permissionSettings(): Intent =
        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))

    fun install() {
        val info = _state.value.available ?: return
        _state.update { it.copy(prompt = false) }
        if (!canInstall()) {
            _state.update { it.copy(install = InstallStatus.NeedsPermission) }
            return
        }
        _state.update { it.copy(install = InstallStatus.Downloading(null)) }
        scope.launch {
            try {
                val dir = File(context.cacheDir, "updates").apply { deleteRecursively(); mkdirs() }
                val apk = File(dir, "comic-tracker-${info.versionName}.apk")
                source.download(apk) { f -> _state.update { it.copy(install = InstallStatus.Downloading(f)) } }
                verify(apk)
                _state.update { it.copy(install = InstallStatus.Installing) }
                commit(apk)
            } catch (e: Exception) {
                val message = (e as? GitHubException)?.message ?: e.message ?: e.toString()
                _state.update { it.copy(install = InstallStatus.Failed(message)) }
            }
        }
    }

    /** Makes sure the download is a newer Comic Tracker before handing it to Android. */
    private fun verify(apk: File) {
        val info = context.packageManager.getPackageArchiveInfo(apk.path, 0)
            ?: throw IllegalStateException("The download isn't an app Android can read. Try again.")
        if (info.packageName != context.packageName || PackageInfoCompat.getLongVersionCode(info) <= installedCode) {
            throw IllegalStateException("The download isn't a newer Djaunt Comic Tracker. Try again later.")
        }
    }

    private fun commit(apk: File) {
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(context.packageName)
            setSize(apk.length())
            // Lets Android 12+ skip the "Update this app?" question once this app installed itself.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
            }
        }
        val id = installer.createSession(params)
        installer.openSession(id).use { session ->
            session.openWrite("comic-tracker.apk", 0, apk.length()).use { out ->
                apk.inputStream().use { it.copyTo(out) }
                session.fsync(out)
            }
            val intent = Intent(context, InstallResultReceiver::class.java)
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0)
            session.commit(PendingIntent.getBroadcast(context, id, intent, flags).intentSender)
        }
    }

    /** From [InstallResultReceiver]. On success Android restarts the app as the new version. */
    internal fun onInstallFailed(status: Int, message: String?) {
        val text = when (status) {
            PackageInstaller.STATUS_FAILURE_ABORTED -> null // You said no.
            PackageInstaller.STATUS_FAILURE_CONFLICT, PackageInstaller.STATUS_FAILURE_INCOMPATIBLE ->
                "Android wouldn't install it over this copy of the app${message?.let { " ($it)" }.orEmpty()}."
            PackageInstaller.STATUS_FAILURE_STORAGE -> "There isn't enough free space on this phone."
            else -> "Android couldn't install it${message?.let { " ($it)" }.orEmpty()}."
        }
        _state.update { it.copy(install = text?.let(InstallStatus::Failed) ?: InstallStatus.Idle) }
    }

    companion object {
        private const val CHECK_EVERY = 30 * 60 * 1000L
        private const val REMIND_AFTER = 24 * 60 * 60 * 1000L
        private const val KEY_DISMISSED = "dismissed_version"
        private const val KEY_DISMISSED_AT = "dismissed_at"

        fun installedVersionCode(context: Context): Long =
            PackageInfoCompat.getLongVersionCode(context.packageManager.getPackageInfo(context.packageName, 0))

        fun installedVersionName(context: Context): String =
            context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "?"
    }
}
