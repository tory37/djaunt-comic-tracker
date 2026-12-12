package com.djaunt.comictracker.sync

import android.accounts.Account
import android.content.Context
import android.content.Intent
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.ClearTokenRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.common.api.Scope
import com.google.android.gms.tasks.Task
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Google sign-in for Drive sync, with Google Play services' authorization API. The first time,
 * Google shows its own screens (pick an account, allow access to the app's Drive folder); after
 * that, tokens come silently, for the account [email] gives.
 *
 * Nothing secret is in the app: Google recognises it by its package name and signing key, which
 * are registered as an Android OAuth client in the developer's Google Cloud project (see README).
 */
class GoogleDriveAuth(
    context: Context,
    /** The Google account sync is connected to, once known. */
    private val email: () -> String?,
) : DriveAuth {
    private val client = Identity.getAuthorizationClient(context.applicationContext)

    /** The last token and when it was got: Google's last an hour. */
    @Volatile private var cached: Pair<String, Long>? = null

    /** What [start] found: a token straight away, or Google's screens to show first. */
    sealed interface Start {
        data class Ready(val token: String) : Start
        data class NeedsUser(val result: AuthorizationResult) : Start
    }

    /** Begins connecting: [Start.NeedsUser] means show its pending intent, then pass the result to [finish]. */
    suspend fun start(): Start {
        val result = authorize(email = null)
        return if (result.hasResolution()) Start.NeedsUser(result) else Start.Ready(remember(result))
    }

    /** The result of Google's screens. Throws [SyncException] if access wasn't given. */
    fun finish(data: Intent?): String {
        val result = try {
            client.getAuthorizationResultFromIntent(data)
        } catch (e: ApiException) {
            throw SyncException(describe(e), e)
        }
        return remember(result)
    }

    override suspend fun token(): String {
        cached?.let { (token, at) -> if (System.currentTimeMillis() - at < FRESH_MILLIS) return token }
        val result = authorize(email())
        if (result.hasResolution()) throw SyncException(SIGN_IN_AGAIN)
        return remember(result)
    }

    override suspend fun invalidate(token: String) {
        cached = null
        runCatching { client.clearToken(ClearTokenRequest.builder().setToken(token).build()).await() }
    }

    /** Forgets the token on this phone. The data in Drive stays. */
    suspend fun signOut() {
        val token = cached?.first
        cached = null
        if (token != null) runCatching { client.clearToken(ClearTokenRequest.builder().setToken(token).build()).await() }
    }

    private fun remember(result: AuthorizationResult): String {
        val token = result.accessToken ?: throw SyncException("Google didn't give access to Drive. Try again.")
        cached = token to System.currentTimeMillis()
        return token
    }

    private suspend fun authorize(email: String?): AuthorizationResult {
        val request = AuthorizationRequest.builder()
            .setRequestedScopes(listOf(Scope(DriveClient.SCOPE)))
            .apply { if (email != null) setAccount(Account(email, "com.google")) }
            .build()
        return try {
            client.authorize(request).await()
        } catch (e: ApiException) {
            throw SyncException(describe(e), e)
        } catch (e: SyncException) {
            throw e
        } catch (e: Exception) {
            throw SyncException("Couldn't sign in to Google: ${e.message ?: e.javaClass.simpleName}", e)
        }
    }

    private fun describe(e: ApiException): String = when (e.statusCode) {
        CommonStatusCodes.CANCELED -> "Google sign-in was cancelled."
        CommonStatusCodes.NETWORK_ERROR -> "Couldn't reach Google. Check your internet connection."
        // The app's package and signing key aren't registered with Google for Drive access.
        CommonStatusCodes.DEVELOPER_ERROR -> "Google Drive sync isn't set up for this version of the app yet. Use GitHub for now."
        else -> "Couldn't sign in to Google (${CommonStatusCodes.getStatusCodeString(e.statusCode)})."
    }

    companion object {
        const val SIGN_IN_AGAIN = "Google Drive needs you to sign in again: open Sync and tap Connect Google Drive."
        private const val FRESH_MILLIS = 45L * 60 * 1000
    }
}

/** Waits for a Play services task. */
suspend fun <T> Task<T>.await(): T = suspendCancellableCoroutine { cont ->
    addOnSuccessListener { cont.resume(it) }
    addOnFailureListener { cont.resumeWithException(it) }
    addOnCanceledListener { cont.cancel() }
}
