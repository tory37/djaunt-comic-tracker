package com.djaunt.comictracker.sync

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.time.Instant
import java.util.concurrent.TimeUnit

/** Access tokens for Google Drive, from Google sign-in on the phone (see GoogleDriveAuth). */
interface DriveAuth {
    /** A current access token for the drive.appdata scope. Throws [SyncException] if the user must sign in again. */
    suspend fun token(): String

    /** Forgets [token], e.g. after Google said it has expired, so the next [token] is a fresh one. */
    suspend fun invalidate(token: String)
}

/**
 * Keeps the sync files in Google Drive's app data folder: a hidden folder in the user's own Drive
 * that only this app can see. It costs the developer nothing, whatever the number of users, and
 * users can delete it in Drive's settings (Manage apps).
 *
 * All the files go in one JSON file, [FILE_NAME], so each sync reads and writes it in one request.
 * [update] reads it again just before writing and changes only the files it was given, so two
 * phones writing different lists at the same moment don't undo each other: the same as a gist.
 */
class DriveClient(
    private val auth: DriveAuth,
    baseUrl: String = "https://www.googleapis.com",
    private val http: OkHttpClient = defaultHttp,
    private val now: () -> Long = System::currentTimeMillis,
) : SyncStore {
    private val base = baseUrl.trimEnd('/').toHttpUrl()

    override suspend fun account(): String {
        val about = call(url("drive/v3/about") { addQueryParameter("fields", "user(emailAddress)") }).asJson()
        return ((about["user"] as? JsonObject)?.get("emailAddress") as? JsonPrimitive)?.contentOrNull
            ?: throw SyncException("Unexpected reply from Google Drive (no account).")
    }

    override suspend fun find(): String? {
        val list = call(url("drive/v3/files") {
            addQueryParameter("spaces", "appDataFolder")
            addQueryParameter("q", "name = '$FILE_NAME' and trashed = false")
            addQueryParameter("fields", "files(id)")
            addQueryParameter("orderBy", "modifiedTime desc")
            addQueryParameter("pageSize", "10")
        }).asJson()
        return ((list["files"] as? JsonArray)?.firstOrNull() as? JsonObject)
            ?.let { (it["id"] as? JsonPrimitive)?.contentOrNull }
    }

    override suspend fun get(id: String): Snapshot? {
        val text = try {
            call(url("drive/v3/files/$id") { addQueryParameter("alt", "media") })
        } catch (e: DriveException) {
            if (e.code == 404) return null else throw e
        }
        return read(id, text)
    }

    override suspend fun create(files: Map<String, String>): Snapshot {
        val updatedAt = stamp()
        val metadata = buildJsonObject {
            put("name", FILE_NAME)
            put("mimeType", "application/json")
            putJsonArray("parents") { add(JsonPrimitive("appDataFolder")) }
        }
        val body = MultipartBody.Builder()
            .setType("multipart/related".toMediaType())
            .addPart(metadata.toString().toRequestBody(JSON))
            .addPart(write(files, updatedAt).toRequestBody(JSON))
            .build()
        val made = call(
            url("upload/drive/v3/files") { addQueryParameter("uploadType", "multipart"); addQueryParameter("fields", "id") },
            "POST",
            body,
        ).asJson()
        val id = (made["id"] as? JsonPrimitive)?.contentOrNull ?: throw SyncException("Unexpected reply from Google Drive (no file id).")
        return Snapshot(id, "", files, updatedAt)
    }

    override suspend fun update(id: String, files: Map<String, String?>): Snapshot {
        val current = get(id) ?: throw SyncException("The sync file in Google Drive was deleted. Sync again to make a new one.")
        val next = LinkedHashMap(current.files)
        for ((name, content) in files) if (content == null) next.remove(name) else next[name] = content
        val updatedAt = stamp()
        call(
            url("upload/drive/v3/files/$id") { addQueryParameter("uploadType", "media"); addQueryParameter("fields", "id") },
            "PATCH",
            write(next, updatedAt).toRequestBody(JSON),
        )
        return Snapshot(id, "", next, updatedAt)
    }

    /** A new [Snapshot.updatedAt], always later than the one before, even within a millisecond. */
    private var lastStamp = 0L
    private fun stamp(): String = synchronized(this) {
        lastStamp = maxOf(now(), lastStamp + 1)
        Instant.ofEpochMilli(lastStamp).toString()
    }

    private fun write(files: Map<String, String>, updatedAt: String): String = buildJsonObject {
        put("format", FORMAT)
        put("version", 1)
        put("updatedAt", updatedAt)
        putJsonObject("files") { for ((name, content) in files) put(name, content) }
    }.toString()

    private fun read(id: String, text: String): Snapshot {
        val o = runCatching { Json.parseToJsonElement(text).jsonObject }.getOrNull()
            ?: throw SyncException("The sync file in Google Drive couldn't be read. Push from a phone to replace it.")
        val files = (o["files"] as? JsonObject).orEmpty()
            .mapNotNull { (name, v) -> (v as? JsonPrimitive)?.contentOrNull?.let { name to it } }
            .toMap(LinkedHashMap())
        return Snapshot(id, "", files, (o["updatedAt"] as? JsonPrimitive)?.contentOrNull)
    }

    private fun url(path: String, query: HttpUrl.Builder.() -> Unit = {}): HttpUrl =
        base.newBuilder().addPathSegments(path).apply(query).build()

    private fun String.asJson(): JsonObject =
        runCatching { Json.parseToJsonElement(this).jsonObject }.getOrNull() ?: throw SyncException("Unexpected reply from Google Drive.")

    /** Makes a request with a token, getting a fresh token and trying again once if Google says it has expired. */
    private suspend fun call(url: HttpUrl, method: String = "GET", body: RequestBody? = null): String {
        val token = auth.token()
        try {
            return execute(url, method, body, token)
        } catch (e: DriveException) {
            if (e.code != 401) throw e
        }
        auth.invalidate(token)
        return execute(url, method, body, auth.token())
    }

    private suspend fun execute(url: HttpUrl, method: String, body: RequestBody?, token: String): String = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $token")
            .method(method, body)
            .build()
        val response = try {
            http.newCall(request).execute()
        } catch (e: IOException) {
            throw DriveException(0, "Couldn't reach Google Drive. Check your internet connection.", e)
        }
        response.use {
            val text = it.body?.string().orEmpty()
            if (it.isSuccessful) return@withContext text
            throw DriveException(it.code, describe(it.code, text))
        }
    }

    private fun describe(code: Int, body: String): String {
        val error = runCatching { Json.parseToJsonElement(body).jsonObject["error"]?.jsonObject }.getOrNull()
        val reason = ((error?.get("errors") as? JsonArray)?.firstOrNull() as? JsonObject)
            ?.let { (it["reason"] as? JsonPrimitive)?.contentOrNull }
        val message = (error?.get("message") as? JsonPrimitive)?.contentOrNull
        return when {
            code == 401 -> "Google Drive needs you to sign in again: open Sync and tap Connect Google Drive."
            reason == "storageQuotaExceeded" -> "Your Google Drive is full, so there's no room for the sync file."
            reason in setOf("rateLimitExceeded", "userRateLimitExceeded") || code == 429 ->
                "Google Drive is busy. Sync will try again later."
            reason == "accessNotConfigured" || reason == "insufficientPermissions" || code == 403 ->
                "Google Drive didn't allow this app (${message ?: "error $code"})."
            code >= 500 -> "Google Drive is having trouble (error $code). Sync will try again later."
            else -> "Google Drive said: ${message ?: "error $code"}"
        }
    }

    companion object {
        /** The scope: only the app's own hidden folder, nothing else in the user's Drive. */
        const val SCOPE = "https://www.googleapis.com/auth/drive.appdata"
        const val FILE_NAME = "comic-tracker-sync.json"
        const val FORMAT = "djaunt-comic-tracker-sync"
        private val JSON = "application/json; charset=utf-8".toMediaType()
        private val defaultHttp: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .connectTimeout(20, TimeUnit.SECONDS)
                .readTimeout(30, TimeUnit.SECONDS)
                .build()
        }
    }
}

class DriveException(val code: Int, message: String, cause: Throwable? = null) : Exception(message, cause)
