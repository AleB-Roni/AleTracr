package com.aleb.aletracr.data

import android.content.Context
import com.aleb.aletracr.remote.GitHubShareClient
import com.aleb.aletracr.remote.SharedDay
import com.aleb.aletracr.remote.SharedEntry
import com.aleb.aletracr.remote.SharedProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.time.LocalDate

/**
 * Partner-Tracking: uploads the own last 14 days to the shared GitHub repository
 * and downloads the partners' data. Partners are cached in a file for offline display.
 */
class PartnerRepository(private val context: Context, private val repo: Repository) {
    private val json = Json { ignoreUnknownKeys = true }
    private val cacheFile get() = File(context.filesDir, "partners.json")
    private val mutex = Mutex()

    private val _partners = MutableStateFlow(loadCache())
    val partners = _partners.asStateFlow()

    val syncing = MutableStateFlow(false)
    val lastError = MutableStateFlow<String?>(null)

    private fun client(s: UserSettings) = GitHubShareClient(s.partnerRepo, s.partnerToken)

    /** Verifies repo + token before saving them. */
    suspend fun checkAccess(repoName: String, token: String) = GitHubShareClient(repoName, token).check()

    /** Push own data and pull partners. Returns false if partner tracking is not set up. */
    suspend fun sync(): Boolean = mutex.withLock {
        val s = repo.settingsRepo.settings.first()
        if (!s.partnerConfigured) return false
        syncing.value = true
        try {
            val me = buildOwnProfile()
            val c = client(s)
            c.push(me)
            val others = c.pullAll().filter { it.userId != me.userId }.sortedBy { it.name.lowercase() }
            _partners.value = others
            saveCache(others)
            repo.settingsRepo.setLastSync(System.currentTimeMillis())
            lastError.value = null
            true
        } catch (e: Exception) {
            lastError.value = e.message ?: "Synchronisierung fehlgeschlagen"
            throw e
        } finally {
            syncing.value = false
        }
    }

    suspend fun leave() {
        repo.settingsRepo.clearPartner()
        _partners.value = emptyList()
        withContext(Dispatchers.IO) { cacheFile.delete() }
    }

    suspend fun buildOwnProfile(days: Int = 14): SharedProfile {
        val s = repo.settingsRepo.settings.first()
        val id = repo.settingsRepo.ensureUserId()
        val today = LocalDate.now()
        val from = today.minusDays(days - 1L)
        val entries = repo.diary.between(from.toString(), today.toString()).groupBy { it.date }
        val weight = repo.body.allWeights().lastOrNull()?.kg
        val shared = (0 until days).map { i ->
            val d = from.plusDays(i.toLong()).toString()
            val e = entries[d].orEmpty()
            SharedDay(
                date = d,
                kcal = e.sumOf { it.kcal }, protein = e.sumOf { it.protein },
                carbs = e.sumOf { it.carbs }, fat = e.sumOf { it.fat },
                sugar = e.sumOf { it.sugar }, fiber = e.sumOf { it.fiber },
                waterMl = repo.body.waterOn(d),
                entries = e.map {
                    SharedEntry(it.meal.name, it.name, it.amountGrams, it.kcal, it.protein, it.carbs, it.fat)
                },
            )
        }.filter { it.entries.isNotEmpty() || it.waterMl > 0 || it.date == today.toString() }
        return SharedProfile(
            userId = id,
            name = s.userName.ifBlank { "Ich" },
            updatedAt = System.currentTimeMillis(),
            kcalGoal = s.kcalGoal, proteinGoal = s.proteinGoalG, carbsGoal = s.carbsGoalG, fatGoal = s.fatGoalG,
            waterGoalMl = s.waterGoalMl, weightKg = weight, days = shared,
        )
    }

    private fun loadCache(): List<SharedProfile> = runCatching {
        json.decodeFromString<List<SharedProfile>>(cacheFile.readText())
    }.getOrDefault(emptyList())

    private suspend fun saveCache(list: List<SharedProfile>) = withContext(Dispatchers.IO) {
        runCatching { cacheFile.writeText(json.encodeToString(list)) }
    }
}
