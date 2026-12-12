package com.djaunt.comictracker.sync

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Talks to the GitHub gist API with a personal access token. A gist's [Snapshot.updatedAt] is
 * GitHub's ISO 8601 time.
 */
class GistClient(
    private val token: String,
    baseUrl: String = "https://api.github.com",
    private val http: OkHttpClient = defaultHttp,
) : SyncStore {
    private val base = baseUrl.trimEnd('/')

    /** The token owner's GitHub username; also checks the token works and can use gists. */
    suspend fun login(): String {
        var scopes: String? = null
        val user = call("GET", "/user") { scopes = it.header("X-OAuth-Scopes") }
        // Classic tokens list their scopes; fine-grained ones don't (a missing
        // Gists permission shows up as a 403 later instead).
        if (scopes != null && scopes!!.split(",").none { it.trim() == "gist" }) {
            throw GitHubException(403, NO_GIST_ACCESS)
        }
        return user.jsonObject.string("login")
    }

    override suspend fun account(): String = login()

    override suspend fun find(): String? = findSyncGist()

    override suspend fun create(files: Map<String, String>): Snapshot = create(SyncManager.DESCRIPTION, files)

    /** The newest of your gists that holds Comic Tracker data, if any. */
    suspend fun findSyncGist(): String? {
        var best: Pair<String, String>? = null // updated_at to id
        for (page in 1..30) {
            val gists = call("GET", "/gists?per_page=100&page=$page").jsonArray
            for (g in gists) {
                val o = g.jsonObject
                if (o["files"]?.jsonObject?.containsKey(MANIFEST_FILE) != true) continue
                val updated = o.string("updated_at")
                if (best == null || updated > best.first) best = updated to o.string("id")
            }
            if (gists.size < 100) break
        }
        return best?.second
    }

    /** The gist, or null if it no longer exists. */
    override suspend fun get(id: String): Snapshot? = try {
        toGist(call("GET", "/gists/$id"))
    } catch (e: GitHubException) {
        if (e.code == 404) null else throw e
    }

    suspend fun create(description: String, files: Map<String, String>): Snapshot = toGist(
        call("POST", "/gists", body = buildJsonObject {
            put("description", description)
            put("public", false)
            putJsonObject("files") {
                for ((name, content) in files) putJsonObject(name) { put("content", content) }
            }
        })
    )

    /** Writes files; a null content deletes that file. */
    override suspend fun update(id: String, files: Map<String, String?>): Snapshot = toGist(
        call("PATCH", "/gists/$id", body = buildJsonObject {
            putJsonObject("files") {
                for ((name, content) in files) {
                    if (content == null) put(name, JsonNull) else putJsonObject(name) { put("content", content) }
                }
            }
        })
    )

    private suspend fun toGist(json: JsonElement): Snapshot {
        val o = json.jsonObject
        val files = LinkedHashMap<String, String>()
        for ((name, f) in o["files"]?.jsonObject.orEmpty()) {
            val file = f.jsonObject
            // Big files come back cut short; fetch those in full.
            val truncated = file["truncated"]?.jsonPrimitive?.booleanOrNull == true
            files[name] = if (truncated) raw(file.string("raw_url")) else file["content"]?.jsonPrimitive?.content.orEmpty()
        }
        return Snapshot(
            o.string("id"),
            o["html_url"]?.jsonPrimitive?.content.orEmpty(),
            files,
            o["updated_at"]?.jsonPrimitive?.contentOrNull,
        )
    }

    private suspend fun raw(url: String): String = withContext(Dispatchers.IO) {
        val request = Request.Builder().url(url).header("User-Agent", USER_AGENT).build()
        execute(request) { it }
    }

    private suspend fun call(
        method: String,
        path: String,
        body: JsonObject? = null,
        onResponse: (Response) -> Unit = {},
    ): JsonElement =
        withContext(Dispatchers.IO) {
            val request = Request.Builder()
                .url(base + path)
                .header("Authorization", "Bearer $token")
                .header("Accept", "application/vnd.github+json")
                .header("X-GitHub-Api-Version", "2022-11-28")
                .header("User-Agent", USER_AGENT)
                .method(method, body?.toString()?.toRequestBody(JSON))
                .build()
            execute(request, onResponse) { Json.parseToJsonElement(it) }
        }

    private fun <T> execute(request: Request, onResponse: (Response) -> Unit = {}, parse: (String) -> T): T {
        val response = try {
            http.newCall(request).execute()
        } catch (e: IOException) {
            throw GitHubException(0, "Couldn't reach GitHub. Check your internet connection.", e)
        }
        response.use {
            val text = it.body?.string().orEmpty()
            if (it.isSuccessful) {
                onResponse(it)
                return parse(text)
            }
            val message = runCatching { Json.parseToJsonElement(text).jsonObject.string("message") }.getOrNull()
            throw GitHubException(it.code, describe(it.code, message, it.header("X-RateLimit-Remaining"), request.method))
        }
    }

    private fun describe(code: Int, message: String?, rateRemaining: String?, method: String): String = when {
        code == 401 -> "GitHub didn't accept the token. It may have expired or been deleted: make a new one and reconnect."
        rateRemaining == "0" -> "GitHub's rate limit was reached. Sync will work again within the hour."
        code == 403 -> NO_GIST_ACCESS
        // Writing without permission can also show up as "Not Found".
        code == 404 && method == "POST" -> NO_GIST_ACCESS
        code >= 500 -> "GitHub is having trouble (error $code). Sync will try again later."
        else -> "GitHub said: ${message ?: "error $code"}"
    }

    private companion object {
        const val USER_AGENT = "ComicTracker-Android"
        val JSON = "application/json; charset=utf-8".toMediaType()
        val defaultHttp: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .connectTimeout(20, TimeUnit.SECONDS)
                .readTimeout(30, TimeUnit.SECONDS)
                .build()
        }
        const val NO_GIST_ACCESS =
            "This token can't use gists. Give it the “gist” scope (or, for a fine-grained token, Gists: read and write)."

        fun JsonObject.string(key: String): String =
            this[key]?.jsonPrimitive?.content ?: throw GitHubException(0, "Unexpected reply from GitHub (no $key).")
    }
}

class GitHubException(val code: Int, message: String, cause: Throwable? = null) : Exception(message, cause)
