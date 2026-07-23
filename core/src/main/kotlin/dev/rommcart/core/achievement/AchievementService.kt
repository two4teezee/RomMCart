package dev.rommcart.core.achievement

import dev.rommcart.core.api.RaGameProgression
import dev.rommcart.core.api.RomMConnection
import dev.rommcart.core.cache.ImageCache
import dev.rommcart.core.db.AchievementDao
import dev.rommcart.core.db.GameDao
import dev.rommcart.core.model.Achievement
import dev.rommcart.core.model.Game
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Display-only RetroAchievements support, mirroring Argosy: achievement
 * definitions come from RomM ROM metadata (ra_metadata) and earned state from the
 * user's ra_progression. Badges are cached locally.
 */
class AchievementService(
    private val connection: RomMConnection,
    private val gameDao: GameDao,
    private val achievementDao: AchievementDao,
    private val imageCache: ImageCache,
) {
    /**
     * Refreshes achievements for a batch of games, resolving the user's RA progression once up front
     * rather than per game. Used by "Sync Downloaded Games" so earned state (and the unlocked badge art)
     * refreshes without having to open each game's detail view.
     */
    suspend fun refreshForGames(games: List<Game>) {
        val api = connection.api ?: return
        val tracked = games.filter { it.rommId != null && it.raId != null }
        if (tracked.isEmpty()) return
        val user = runCatching { api.currentUser() }.getOrNull()
        val byRaId = user?.raProgression?.results.orEmpty().associateBy { it.romRaId }
        tracked.forEach { game ->
            // Pass the pre-resolved progression (Optional-style wrapper so "absent" is distinguishable
            // from "not looked up yet" — an absent entry means no achievements earned, not unknown).
            runCatching { fetchForGame(game, progression = listOfNotNull(byRaId[game.raId])) }
        }
    }

    /**
     * Fetches + caches achievements for a game from RomM ROM detail metadata. [progression] lets a batch
     * caller supply this game's already-resolved RA progression (empty list = none earned); null means
     * look it up here.
     */
    suspend fun fetchForGame(game: Game, progression: List<RaGameProgression>? = null): List<Achievement> {
        val api = connection.api ?: return achievementDao.getByGame(game.id)
        if (game.rommId == null) return achievementDao.getByGame(game.id)

        val rom = runCatching { api.getRom(game.rommId) }.getOrNull()
            ?: return achievementDao.getByGame(game.id)

        val meta = rom.achievementsMetadata?.let { runCatching { it.jsonObject }.getOrNull() } ?: return achievementDao.getByGame(game.id)
        val achievementsJson: JsonArray = meta["achievements"]?.let { runCatching { it.jsonArray }.getOrNull() } ?: return achievementDao.getByGame(game.id)

        // Earned set from user progression. RomM keys earned achievements by the
        // RA "badge name", which corresponds to each achievement's `badge_id`.
        // Map badge id -> earned date so we can persist when each was unlocked.
        val earnedDates = progression?.let { earnedDatesOf(it.firstOrNull()) } ?: fetchEarnedDates(game.raId)
        val earnedBadges = earnedDates.keys

        fun str(obj: kotlinx.serialization.json.JsonObject, key: String): String? =
            obj[key]?.let { runCatching { it.jsonPrimitive.content }.getOrNull() }?.takeIf { it.isNotBlank() && it != "null" }

        val parsed = achievementsJson.mapIndexedNotNull { index, el ->
            val obj = runCatching { el.jsonObject }.getOrNull() ?: return@mapIndexedNotNull null
            val raId = str(obj, "ra_id")?.toLongOrNull() ?: str(obj, "id")?.toLongOrNull() ?: return@mapIndexedNotNull null
            val badgeId = str(obj, "badge_id")
            val earned = badgeId != null && badgeId in earnedBadges
            // Unlocked badge if earned, otherwise the locked variant; prefer the
            // server-hosted path over the external RA CDN url.
            val badge = if (earned) {
                str(obj, "badge_path") ?: str(obj, "badge_url")
            } else {
                str(obj, "badge_path_lock") ?: str(obj, "badge_url_lock") ?: str(obj, "badge_path") ?: str(obj, "badge_url")
            }
            Achievement(
                gameId = game.id,
                raAchievementId = raId,
                title = str(obj, "title") ?: str(obj, "name") ?: "Achievement",
                description = str(obj, "description"),
                points = str(obj, "points")?.toIntOrNull() ?: 0,
                badgeUrl = badge,
                earned = earned,
                earnedDate = if (earned) earnedDates[badgeId] else null,
                displayOrder = str(obj, "display_order")?.toIntOrNull() ?: index,
                // RA categories: "progression", "missable", "win_condition"; absent for standard ones.
                type = str(obj, "type"),
            )
        }

        // Download badges in parallel and attach local paths before persisting, so
        // the returned list renders icons immediately (cached for later opens).
        val withBadges = withContext(Dispatchers.IO) {
            coroutineScope {
                parsed.map { a ->
                    async {
                        val local = a.badgeUrl?.takeIf { it.isNotBlank() }?.let { imageCache.cacheBadge(game.platformSlug, game.title, a.raAchievementId, it) }
                        if (local != null) a.copy(badgePath = local.absolutePath) else a
                    }
                }.awaitAll()
            }
        }

        achievementDao.replaceForGame(game.id, withBadges)
        gameDao.setAchievementCounts(
            game.id,
            total = withBadges.size,
            earned = withBadges.count { it.earned },
            fetchedAt = System.currentTimeMillis(),
        )
        return achievementDao.getByGame(game.id)
    }

    /** Earned achievements for a game keyed by RA badge id, mapped to the unlock date (hardcore preferred). */
    private suspend fun fetchEarnedDates(raGameId: Long?): Map<String, String?> {
        if (raGameId == null) return emptyMap()
        val api = connection.api ?: return emptyMap()
        val user = runCatching { api.currentUser() }.getOrNull() ?: return emptyMap()
        return earnedDatesOf(user.raProgression?.results?.firstOrNull { it.romRaId == raGameId })
    }

    private fun earnedDatesOf(progression: RaGameProgression?): Map<String, String?> =
        progression?.earnedAchievements
            ?.mapNotNull { e -> e.id?.let { it to (e.dateHardcore ?: e.date) } }
            ?.toMap()
            .orEmpty()

    /** The most recently earned achievement across the whole library (for the Home widget). */
    fun latestEarned(): Achievement? = achievementDao.latestEarned()

    /** Triggers server-side RA progression refresh (>= any version that supports it). */
    suspend fun refreshProgression() {
        val api = connection.api ?: return
        val user = runCatching { api.currentUser() }.getOrNull() ?: return
        runCatching { api.refreshRaProgression(user.id, incremental = true) }
    }
}
