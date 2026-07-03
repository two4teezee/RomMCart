package dev.argosy.core.achievement

import dev.argosy.core.api.RomMConnection
import dev.argosy.core.cache.ImageCache
import dev.argosy.core.db.AchievementDao
import dev.argosy.core.db.GameDao
import dev.argosy.core.model.Achievement
import dev.argosy.core.model.Game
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
    /** Fetches + caches achievements for a game from RomM ROM detail metadata. */
    suspend fun fetchForGame(game: Game): List<Achievement> {
        val api = connection.api ?: return achievementDao.getByGame(game.id)
        if (game.rommId == null) return achievementDao.getByGame(game.id)

        val rom = runCatching { api.getRom(game.rommId) }.getOrNull()
            ?: return achievementDao.getByGame(game.id)

        val meta = rom.achievementsMetadata?.let { runCatching { it.jsonObject }.getOrNull() } ?: return achievementDao.getByGame(game.id)
        val achievementsJson: JsonArray = meta["achievements"]?.let { runCatching { it.jsonArray }.getOrNull() } ?: return achievementDao.getByGame(game.id)

        // Earned set from user progression. RomM keys earned achievements by the
        // RA "badge name", which corresponds to each achievement's `badge_id`.
        val earnedBadges = fetchEarnedBadges(game.raId)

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
                displayOrder = str(obj, "display_order")?.toIntOrNull() ?: index,
            )
        }

        // Download badges in parallel and attach local paths before persisting, so
        // the returned list renders icons immediately (cached for later opens).
        val withBadges = withContext(Dispatchers.IO) {
            coroutineScope {
                parsed.map { a ->
                    async {
                        val local = a.badgeUrl?.takeIf { it.isNotBlank() }?.let { imageCache.cacheBadge(it) }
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

    private suspend fun fetchEarnedBadges(raGameId: Long?): Set<String> {
        if (raGameId == null) return emptySet()
        val api = connection.api ?: return emptySet()
        val user = runCatching { api.currentUser() }.getOrNull() ?: return emptySet()
        val progression = user.raProgression?.results?.firstOrNull { it.romRaId == raGameId } ?: return emptySet()
        return progression.earnedAchievements.mapNotNull { it.id }.toSet()
    }

    /** Triggers server-side RA progression refresh (>= any version that supports it). */
    suspend fun refreshProgression() {
        val api = connection.api ?: return
        val user = runCatching { api.currentUser() }.getOrNull() ?: return
        runCatching { api.refreshRaProgression(user.id, incremental = true) }
    }
}
