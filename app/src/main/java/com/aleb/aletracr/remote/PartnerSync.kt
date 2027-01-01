package com.aleb.aletracr.remote

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.Base64
import java.util.concurrent.TimeUnit

// ---------------------------------------------------------------------------- shared data

/** One eaten food as the partner sees it. */
@Serializable
data class SharedEntry(
    val meal: String,
    val name: String,
    val grams: Double? = null,
    val kcal: Double,
    val protein: Double,
    val carbs: Double = 0.0,
    val fat: Double = 0.0,
)

@Serializable
data class SharedDay(
    val date: String,
    val kcal: Double,
    val protein: Double,
    val carbs: Double,
    val fat: Double,
    val sugar: Double = 0.0,
    val fiber: Double = 0.0,
    val waterMl: Int = 0,
    val entries: List<SharedEntry> = emptyList(),
)

/** Everything one person shares: profile, goals and the last days. */
@Serializable
data class SharedProfile(
    val userId: String,
    val name: String,
    val updatedAt: Long,
    val kcalGoal: Int,
    val proteinGoal: Double,
    val carbsGoal: Double,
    val fatGoal: Double,
    val waterGoalMl: Int,
    val weightKg: Double? = null,
    val days: List<SharedDay> = emptyList(),
    val appVersion: Int = 1,
)

/** What a friend needs to join: the share repository and an access token for it. */
@Serializable
data class PartnerInvite(val repo: String, val token: String) {
    fun encode(): String = PREFIX + Base64.getUrlEncoder().withoutPadding()
        .encodeToString(Json.encodeToString(this).toByteArray())

    companion object {
        private const val PREFIX = "ALETRACR-"

        /** Accepts the bare code, a text containing it, or an aletracr://join?c=… link. */
        fun decode(text: String): PartnerInvite? {
            val code = Regex("""ALETRACR-([A-Za-z0-9_-]+)""").find(text)?.groupValues?.get(1)
                ?: Regex("""[?&]c=([A-Za-z0-9_-]+)""").find(text)?.groupValues?.get(1)
                ?: return null
            return runCatching {
                Json.decodeFromString<PartnerInvite>(String(Base64.getUrlDecoder().decode(code)))
            }.getOrNull()?.takeIf { it.repo.contains('/') && it.token.isNotBlank() }
        }
    }
}

class SyncException(message: String, cause: Throwable? = null) : Exception(message, cause)

// ---------------------------------------------------------------------------- GitHub storage

/**
 * Stores each person's [SharedProfile] as `users/<userId>.json` in a private GitHub
 * repository through the GitHub REST API – free, reachable from anywhere, no own server.
 */
class GitHubShareClient(
    private val repo: String,
    private val token: String,
    private val http: OkHttpClient = defaultHttp,
) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val api = "https://api.github.com/repos/${repo.trim().trim('/')}"

    /** Checks that the repository exists and the token may write to it. */
    suspend fun check(): Unit = withContext(Dispatchers.IO) {
        val root = request(Request.Builder().url(api).get())?.let { json.parseToJsonElement(it).jsonObject }
            ?: throw SyncException("Repository $repo nicht gefunden.")
        val canPush = (root["permissions"] as? JsonObject)?.get("push")?.jsonPrimitive?.contentOrNull == "true"
        if (!canPush) throw SyncException("Der Token darf nicht in $repo schreiben (Berechtigung „Contents: Read and write“ fehlt).")
    }

    /** Uploads (creates or replaces) the own profile. */
    suspend fun push(profile: SharedProfile): Unit = withContext(Dispatchers.IO) {
        val path = "$api/contents/users/${profile.userId}.json"
        val content = Base64.getEncoder().encodeToString(json.encodeToString(profile).toByteArray())
        for (attempt in 0 until 2) {
            val sha = currentSha(path)
            val body = buildJsonObject {
                put("message", "Update ${profile.name}")
                put("content", content)
                if (sha != null) put("sha", sha)
            }
            try {
                request(Request.Builder().url(path).put(body.toString().toRequestBody(JSON)))
                return@withContext
            } catch (e: ConflictException) {
                if (attempt == 1) throw SyncException("Konflikt beim Speichern – bitte erneut versuchen.", e)
            }
        }
    }

    /** Downloads every shared profile in the repository (including the own one). */
    suspend fun pullAll(): List<SharedProfile> = withContext(Dispatchers.IO) {
        val listing = request(Request.Builder().url("$api/contents/users").get()) ?: return@withContext emptyList()
        val files = (json.parseToJsonElement(listing) as? JsonArray).orEmpty()
            .mapNotNull { it.jsonObject["name"]?.jsonPrimitive?.contentOrNull }
            .filter { it.endsWith(".json") }
        coroutineScope {
            files.map { name ->
                async {
                    runCatching {
                        request(
                            Request.Builder().url("$api/contents/users/$name").get()
                                .header("Accept", "application/vnd.github.raw+json")
                        )?.let { json.decodeFromString<SharedProfile>(it) }
                    }.getOrNull()
                }
            }.awaitAll().filterNotNull()
        }
    }

    private fun currentSha(path: String): String? =
        request(Request.Builder().url(path).get())?.let {
            json.parseToJsonElement(it).jsonObject["sha"]?.jsonPrimitive?.contentOrNull
        }

    private class ConflictException : IOException("conflict")

    /** Returns the body, or null for 404. */
    private fun request(builder: Request.Builder): String? {
        val req = builder
            .header("Authorization", "Bearer ${token.trim()}")
            .header("X-GitHub-Api-Version", "2022-11-28")
            .header("User-Agent", "AleTracr-Android")
            .apply { if (build().header("Accept") == null) header("Accept", "application/vnd.github+json") }
            .build()
        try {
            http.newCall(req).execute().use { resp ->
                val text = resp.body?.string().orEmpty()
                return when {
                    resp.isSuccessful -> text
                    resp.code == 404 -> null
                    resp.code == 409 || resp.code == 422 && text.contains("sha") -> throw ConflictException()
                    resp.code == 401 -> throw SyncException("GitHub-Token ungültig oder abgelaufen.")
                    resp.code == 403 && text.contains("rate limit", ignoreCase = true) ->
                        throw SyncException("GitHub-Limit erreicht – in ein paar Minuten erneut versuchen.")
                    resp.code == 403 -> throw SyncException("Kein Zugriff auf $repo – Token-Berechtigungen prüfen.")
                    else -> throw SyncException("GitHub-Fehler (HTTP ${resp.code}).")
                }
            }
        } catch (e: ConflictException) {
            throw e
        } catch (e: SyncException) {
            throw e
        } catch (e: IOException) {
            throw SyncException("Keine Verbindung zu GitHub.", e)
        }
    }

    companion object {
        private val JSON = "application/json".toMediaType()
        private val defaultHttp by lazy {
            OkHttpClient.Builder().connectTimeout(15, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS).build()
        }
    }
}
