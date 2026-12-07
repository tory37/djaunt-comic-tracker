package com.djaunt.comictracker.update

import com.djaunt.comictracker.sync.GitHubException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

/** A newer build than the one installed. */
data class UpdateInfo(
    val versionCode: Long,
    val versionName: String,
    /** What changed, newest first: version name → description. May be empty. */
    val notes: List<Pair<String, String>>,
)

/**
 * Where new builds come from: the APK committed to releases/ on the repo's
 * default branch (see scripts/publish-release.sh --commit), read through the
 * GitHub API. The repo is public, so no token is needed; if that fails, the
 * sync token is tried, in case it can read the repo.
 */
class ReleaseSource(
    private val token: () -> String? = { null },
    private val repo: String = REPO,
    baseUrl: String = "https://api.github.com",
    private val http: OkHttpClient = defaultHttp,
) {
    private val base = baseUrl.trimEnd('/')

    /** The newest build, if it's newer than [installedCode]. */
    suspend fun newerThan(installedCode: Long): UpdateInfo? = withAccess { t ->
        val name = get("/repos/$repo/contents/releases/VERSION", t, RAW) { it.body!!.string().trim() }
        val code = versionCode(name) ?: throw GitHubException(0, "The newest version ($name) isn't one this app understands.")
        if (code <= installedCode) return@withAccess null
        val notes = runCatching { notes(t, installedCode) }.getOrDefault(emptyList())
        UpdateInfo(code, name, notes)
    }

    /** Downloads the newest APK to [dest], reporting progress from 0 to 1 when the size is known. */
    suspend fun download(dest: File, progress: (Float?) -> Unit) = withAccess { t ->
        get("/repos/$repo/contents/releases/comic-tracker.apk", t, RAW) { response ->
            val body = response.body!!
            val total = body.contentLength().takeIf { it > 0 }
            dest.outputStream().use { out ->
                body.byteStream().use { input ->
                    val buffer = ByteArray(64 * 1024)
                    var done = 0L
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        out.write(buffer, 0, n)
                        done += n
                        progress(total?.let { done.toFloat() / it })
                    }
                }
            }
        }
    }

    /** The descriptions of the builds since [installedCode], from the commits that added them. */
    private suspend fun notes(token: String?, installedCode: Long): List<Pair<String, String>> {
        val commits = get("/repos/$repo/commits?path=releases/VERSION&per_page=20", token, JSON) {
            Json.parseToJsonElement(it.body!!.string()).jsonArray
        }
        return commits.mapNotNull { c ->
            val message = c.jsonObject["commit"]?.jsonObject?.get("message")?.jsonPrimitive?.content ?: return@mapNotNull null
            val name = titleVersion.find(message.lineSequence().first())?.groupValues?.get(1) ?: return@mapNotNull null
            val code = versionCode(name) ?: return@mapNotNull null
            if (code <= installedCode) null else name to describe(message)
        }
    }

    /** Tries without a token first, then with the sync token, if GitHub says no to the first. */
    private suspend fun <T> withAccess(block: suspend (String?) -> T): T {
        val tokens = listOf(null, token()?.takeIf { it.isNotBlank() }).distinct()
        var refused: GitHubException? = null
        for (t in tokens) {
            try {
                return block(t)
            } catch (e: GitHubException) {
                if (e.code !in setOf(401, 403, 404)) throw e
                refused = refused ?: e
            }
        }
        throw refused!!
    }

    private suspend fun <T> get(path: String, token: String?, accept: String, read: (Response) -> T): T =
        withContext(Dispatchers.IO) {
            val request = Request.Builder()
                .url(base + path)
                .header("Accept", accept)
                .header("X-GitHub-Api-Version", "2022-11-28")
                .header("User-Agent", USER_AGENT)
                .apply { if (token != null) header("Authorization", "Bearer $token") }
                .build()
            val response = try {
                http.newCall(request).execute()
            } catch (e: IOException) {
                throw GitHubException(0, "Couldn't reach GitHub. Check your internet connection.", e)
            }
            response.use {
                if (it.isSuccessful) {
                    try {
                        return@withContext read(it)
                    } catch (e: IOException) {
                        throw GitHubException(0, "The download was cut off. Check your internet connection and try again.", e)
                    }
                }
                throw GitHubException(it.code, problem(it.code, it.header("X-RateLimit-Remaining")))
            }
        }

    companion object {
        const val REPO = "tory37/djaunt-comic-tracker"
        private const val RAW = "application/vnd.github.raw+json"
        private const val JSON = "application/vnd.github+json"
        private const val USER_AGENT = "ComicTracker-Android"
        private val titleVersion = Regex("""^Update APK to (\S+)""")
        private val trailer = Regex("""^[A-Za-z-]+: \S""")
        private val defaultHttp: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .connectTimeout(20, TimeUnit.SECONDS)
                .readTimeout(60, TimeUnit.SECONDS)
                .build()
        }

        /** "0.1.22" → 22: the build number, which is also the APK's version code. */
        fun versionCode(name: String): Long? = name.trim().substringAfterLast('.').toLongOrNull()

        /** A commit message without its title line and trailers such as Co-Authored-By. */
        fun describe(message: String): String =
            message.lines().drop(1)
                .filterNot { trailer.containsMatchIn(it) && (it.startsWith("Co-Authored-By") || it.startsWith("Claude-") || it.startsWith("Signed-off-by")) }
                .joinToString("\n").trim()

        fun problem(code: Int, rateRemaining: String?): String = when {
            rateRemaining == "0" -> "GitHub's limit on update checks was reached. Try again within the hour."
            code == 404 || code == 401 || code == 403 ->
                "The app's GitHub repo ($REPO) can't be read. It has to be public for the app to find updates."
            code >= 500 -> "GitHub is having trouble (error $code). Try again later."
            else -> "GitHub said no (error $code)."
        }
    }
}
