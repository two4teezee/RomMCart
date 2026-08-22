package dev.rommcart.core.db

import dev.rommcart.core.model.Achievement
import dev.rommcart.core.model.Collection
import dev.rommcart.core.model.CollectionType
import dev.rommcart.core.model.DownloadItem
import dev.rommcart.core.model.DownloadKind
import dev.rommcart.core.model.DownloadStatus
import dev.rommcart.core.model.Emulator
import dev.rommcart.core.model.EmulatorConfig
import dev.rommcart.core.model.EmulatorKind
import dev.rommcart.core.model.Firmware
import dev.rommcart.core.model.Game
import dev.rommcart.core.model.GameFile
import dev.rommcart.core.model.Platform
import dev.rommcart.core.model.PlaySession
import dev.rommcart.core.model.SaveKind
import dev.rommcart.core.model.SaveSyncRecord
import dev.rommcart.core.model.SaveSyncStatus
import java.sql.ResultSet

private fun ResultSet.longOrNull(col: String): Long? = getLong(col).let { if (wasNull()) null else it }
private fun ResultSet.intOrNull(col: String): Int? = getInt(col).let { if (wasNull()) null else it }
private fun ResultSet.doubleOrNull(col: String): Double? = getDouble(col).let { if (wasNull()) null else it }

// ---------------------------------------------------------------------------
// Platforms
// ---------------------------------------------------------------------------

class PlatformDao(private val db: Database) {
    private fun map(rs: ResultSet) = Platform(
        id = rs.getLong("id"),
        rommId = rs.getLong("rommId"),
        slug = rs.getString("slug"),
        fsSlug = rs.getString("fsSlug"),
        name = rs.getString("name"),
        displayName = rs.getString("displayName"),
        romCount = rs.getInt("romCount"),
        logoPath = rs.getString("logoPath"),
        urlLogo = rs.getString("urlLogo"),
        customRomPath = rs.getString("customRomPath"),
        customSavesPath = rs.getString("customSavesPath"),
        customStatesPath = rs.getString("customStatesPath"),
        preferredExtension = rs.getString("preferredExtension"),
        syncEnabled = rs.getInt("syncEnabled") == 1,
    )

    fun getAll(): List<Platform> = db.read { c ->
        c.prepareStatement("SELECT * FROM platforms ORDER BY displayName").use { ps ->
            ps.executeQuery().use { rs -> buildList { while (rs.next()) add(map(rs)) } }
        }
    }

    fun getById(id: Long): Platform? = db.read { c ->
        c.prepareStatement("SELECT * FROM platforms WHERE id=?").use { ps ->
            ps.setLong(1, id)
            ps.executeQuery().use { rs -> if (rs.next()) map(rs) else null }
        }
    }

    fun getByRommId(rommId: Long): Platform? = db.read { c ->
        c.prepareStatement("SELECT * FROM platforms WHERE rommId=?").use { ps ->
            ps.setLong(1, rommId)
            ps.executeQuery().use { rs -> if (rs.next()) map(rs) else null }
        }
    }

    /** Inserts or updates by rommId; returns the local id. */
    fun upsert(p: Platform): Long = db.write { c ->
        c.prepareStatement(
            """
            INSERT INTO platforms(rommId, slug, fsSlug, name, displayName, romCount, logoPath, urlLogo, customRomPath, customSavesPath, customStatesPath, preferredExtension, syncEnabled)
            VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?)
            ON CONFLICT(rommId) DO UPDATE SET
                slug=excluded.slug, fsSlug=excluded.fsSlug, name=excluded.name,
                displayName=excluded.displayName, romCount=excluded.romCount,
                urlLogo=excluded.urlLogo
            """.trimIndent(),
        ).use { ps ->
            ps.setLong(1, p.rommId)
            ps.setString(2, p.slug)
            ps.setString(3, p.fsSlug)
            ps.setString(4, p.name)
            ps.setString(5, p.displayName)
            ps.setInt(6, p.romCount)
            ps.setString(7, p.logoPath)
            ps.setString(8, p.urlLogo)
            ps.setString(9, p.customRomPath)
            ps.setString(10, p.customSavesPath)
            ps.setString(11, p.customStatesPath)
            ps.setString(12, p.preferredExtension)
            ps.setInt(13, if (p.syncEnabled) 1 else 0)
            ps.executeUpdate()
        }
        getByRommId(p.rommId)!!.id
    }

    fun updateLogoPath(id: Long, path: String) = db.write { c ->
        c.prepareStatement("UPDATE platforms SET logoPath=? WHERE id=?").use {
            it.setString(1, path); it.setLong(2, id); it.executeUpdate()
        }
    }

    fun setSyncEnabled(id: Long, enabled: Boolean) = db.write { c ->
        c.prepareStatement("UPDATE platforms SET syncEnabled=? WHERE id=?").use {
            it.setInt(1, if (enabled) 1 else 0); it.setLong(2, id); it.executeUpdate()
        }
    }

    fun setCustomRomPath(id: Long, path: String?) = db.write { c ->
        c.prepareStatement("UPDATE platforms SET customRomPath=? WHERE id=?").use {
            it.setString(1, path); it.setLong(2, id); it.executeUpdate()
        }
    }

    fun setCustomSavesPath(id: Long, path: String?) = db.write { c ->
        c.prepareStatement("UPDATE platforms SET customSavesPath=? WHERE id=?").use {
            it.setString(1, path); it.setLong(2, id); it.executeUpdate()
        }
    }

    fun setCustomStatesPath(id: Long, path: String?) = db.write { c ->
        c.prepareStatement("UPDATE platforms SET customStatesPath=? WHERE id=?").use {
            it.setString(1, path); it.setLong(2, id); it.executeUpdate()
        }
    }

    fun setPreferredExtension(id: Long, ext: String?) = db.write { c ->
        c.prepareStatement("UPDATE platforms SET preferredExtension=? WHERE id=?").use {
            it.setString(1, ext); it.setLong(2, id); it.executeUpdate()
        }
    }

    fun delete(id: Long) = db.write { c ->
        c.prepareStatement("DELETE FROM platforms WHERE id=?").use { it.setLong(1, id); it.executeUpdate() }
    }
}

// ---------------------------------------------------------------------------
// Games
// ---------------------------------------------------------------------------

class GameDao(private val db: Database) {
    private fun map(rs: ResultSet) = Game(
        id = rs.getLong("id"),
        rommId = rs.longOrNull("rommId"),
        platformId = rs.getLong("platformId"),
        platformSlug = rs.getString("platformSlug"),
        title = rs.getString("title"),
        sortTitle = rs.getString("sortTitle"),
        searchTitle = rs.getString("searchTitle"),
        fileName = rs.getString("fileName"),
        fsExtension = rs.getString("fsExtension"),
        localPath = rs.getString("localPath"),
        m3uPath = rs.getString("m3uPath"),
        isMultiDisc = rs.getInt("isMultiDisc") == 1,
        fileSizeBytes = rs.longOrNull("fileSizeBytes"),
        summary = rs.getString("summary"),
        releaseYear = rs.intOrNull("releaseYear"),
        genres = rs.getString("genres"),
        franchises = rs.getString("franchises"),
        companies = rs.getString("companies"),
        collections = rs.getString("collections"),
        gameModes = rs.getString("gameModes"),
        regions = rs.getString("regions"),
        languages = rs.getString("languages"),
        players = rs.getString("players"),
        rating = rs.doubleOrNull("rating"),
        youtubeVideoId = rs.getString("youtubeVideoId"),
        igdbId = rs.longOrNull("igdbId"),
        raId = rs.longOrNull("raId"),
        hasheousId = rs.longOrNull("hasheousId"),
        coverPath = rs.getString("coverPath"),
        urlCover = rs.getString("urlCover"),
        backgroundPath = rs.getString("backgroundPath"),
        gradientColors = rs.getString("gradientColors"),
        screenshotUrls = rs.getString("screenshotUrls"),
        urlTitleScreen = rs.getString("urlTitleScreen"),
        titleScreenPath = rs.getString("titleScreenPath"),
        screenshotPath = rs.getString("screenshotPath"),
        manualUrl = rs.getString("manualUrl"),
        userRating = rs.getInt("userRating"),
        userDifficulty = rs.getInt("userDifficulty"),
        completion = rs.getInt("completion"),
        status = rs.getString("status"),
        backlogged = rs.getInt("backlogged") == 1,
        nowPlaying = rs.getInt("nowPlaying") == 1,
        isFavorite = rs.getInt("isFavorite") == 1,
        isHidden = rs.getInt("isHidden") == 1,
        playCount = rs.getInt("playCount"),
        playTimeMinutes = rs.getInt("playTimeMinutes"),
        lastPlayed = rs.longOrNull("lastPlayed"),
        addedAt = rs.getLong("addedAt"),
        achievementCount = rs.getInt("achievementCount"),
        earnedAchievementCount = rs.getInt("earnedAchievementCount"),
        achievementsFetchedAt = rs.longOrNull("achievementsFetchedAt"),
        customSavesPath = rs.getString("customSavesPath"),
    )

    private fun query(sql: String, bind: (java.sql.PreparedStatement) -> Unit = {}): List<Game> = db.read { c ->
        c.prepareStatement(sql).use { ps -> bind(ps); ps.executeQuery().use { rs -> buildList { while (rs.next()) add(map(rs)) } } }
    }

    fun getById(id: Long): Game? = db.read { c ->
        c.prepareStatement("SELECT * FROM games WHERE id=?").use { ps ->
            ps.setLong(1, id); ps.executeQuery().use { rs -> if (rs.next()) map(rs) else null }
        }
    }

    fun getByRommId(rommId: Long): Game? = db.read { c ->
        c.prepareStatement("SELECT * FROM games WHERE rommId=?").use { ps ->
            ps.setLong(1, rommId); ps.executeQuery().use { rs -> if (rs.next()) map(rs) else null }
        }
    }

    fun getAllVisible(): List<Game> = query("SELECT * FROM games WHERE isHidden=0 ORDER BY sortTitle")

    /** Every game (including hidden) — used by the on-disk install scan. */
    fun getAll(): List<Game> = query("SELECT * FROM games ORDER BY sortTitle")

    fun getByPlatform(platformId: Long): List<Game> =
        query("SELECT * FROM games WHERE platformId=? AND isHidden=0 ORDER BY sortTitle") { it.setLong(1, platformId) }

    fun getAllHidden(): List<Game> = query("SELECT * FROM games WHERE isHidden=1 ORDER BY sortTitle")

    fun getHiddenByPlatform(platformId: Long): List<Game> =
        query("SELECT * FROM games WHERE platformId=? AND isHidden=1 ORDER BY sortTitle") { it.setLong(1, platformId) }

    fun search(term: String): List<Game> {
        val norm = "%${term.lowercase().trim()}%"
        return query("SELECT * FROM games WHERE isHidden=0 AND searchTitle LIKE ? ORDER BY sortTitle") { it.setString(1, norm) }
    }

    fun getFavorites(): List<Game> = query("SELECT * FROM games WHERE isFavorite=1 AND isHidden=0 ORDER BY sortTitle")

    fun getContinuePlaying(limit: Int = 20): List<Game> =
        query("SELECT * FROM games WHERE lastPlayed IS NOT NULL AND isHidden=0 ORDER BY lastPlayed DESC LIMIT ?") { it.setInt(1, limit) }

    fun getRecentlyAdded(limit: Int = 20): List<Game> =
        query("SELECT * FROM games WHERE isHidden=0 ORDER BY addedAt DESC LIMIT ?") { it.setInt(1, limit) }

    fun getMostPlayed(limit: Int = 20): List<Game> =
        query("SELECT * FROM games WHERE playCount>0 AND isHidden=0 ORDER BY playTimeMinutes DESC LIMIT ?") { it.setInt(1, limit) }

    fun getTopUnplayed(limit: Int = 20): List<Game> =
        query("SELECT * FROM games WHERE playCount=0 AND rating IS NOT NULL AND isHidden=0 ORDER BY rating DESC LIMIT ?") { it.setInt(1, limit) }

    fun getByIds(ids: List<Long>): List<Game> {
        if (ids.isEmpty()) return emptyList()
        val placeholders = ids.joinToString(",") { "?" }
        return query("SELECT * FROM games WHERE id IN ($placeholders)") { ps -> ids.forEachIndexed { i, v -> ps.setLong(i + 1, v) } }
    }

    fun countByPlatform(platformId: Long): Int = db.read { c ->
        c.prepareStatement("SELECT COUNT(*) FROM games WHERE platformId=? AND isHidden=0").use { ps ->
            ps.setLong(1, platformId); ps.executeQuery().use { rs -> if (rs.next()) rs.getInt(1) else 0 }
        }
    }

    fun upsertByRommId(g: Game): Long = db.write { c ->
        c.prepareStatement(
            """
            INSERT INTO games(rommId, platformId, platformSlug, title, sortTitle, searchTitle, fileName, fsExtension,
                localPath, m3uPath, isMultiDisc, fileSizeBytes, summary, releaseYear, genres, franchises, companies,
                gameModes, regions, languages, players, rating, youtubeVideoId, igdbId, raId, coverPath, urlCover,
                backgroundPath, gradientColors, screenshotUrls, manualUrl, userRating, userDifficulty, completion, status,
                backlogged, nowPlaying, isFavorite, isHidden, playCount, playTimeMinutes, lastPlayed, addedAt,
                achievementCount, earnedAchievementCount, achievementsFetchedAt, collections, hasheousId, customSavesPath,
                urlTitleScreen, titleScreenPath, screenshotPath)
            VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)
            ON CONFLICT(rommId) DO UPDATE SET
                platformId=excluded.platformId, platformSlug=excluded.platformSlug, title=excluded.title,
                sortTitle=excluded.sortTitle, searchTitle=excluded.searchTitle, fileName=excluded.fileName,
                fsExtension=excluded.fsExtension, isMultiDisc=excluded.isMultiDisc, fileSizeBytes=excluded.fileSizeBytes,
                summary=excluded.summary, releaseYear=excluded.releaseYear, genres=excluded.genres,
                franchises=excluded.franchises, companies=excluded.companies, collections=excluded.collections,
                gameModes=excluded.gameModes, regions=excluded.regions, languages=excluded.languages,
                players=excluded.players, rating=excluded.rating,
                youtubeVideoId=excluded.youtubeVideoId, igdbId=excluded.igdbId, raId=excluded.raId,
                hasheousId=excluded.hasheousId,
                urlCover=excluded.urlCover, screenshotUrls=excluded.screenshotUrls, manualUrl=excluded.manualUrl,
                urlTitleScreen=excluded.urlTitleScreen,
                userRating=excluded.userRating,
                userDifficulty=excluded.userDifficulty, completion=excluded.completion, status=excluded.status,
                backlogged=excluded.backlogged, nowPlaying=excluded.nowPlaying, isFavorite=excluded.isFavorite,
                achievementCount=excluded.achievementCount
            """.trimIndent(),
        ).use { ps -> bindGame(ps, g); ps.executeUpdate() }
        getByRommId(g.rommId!!)!!.id
    }

    private fun bindGame(ps: java.sql.PreparedStatement, g: Game) {
        ps.setObject(1, g.rommId)
        ps.setLong(2, g.platformId)
        ps.setString(3, g.platformSlug)
        ps.setString(4, g.title)
        ps.setString(5, g.sortTitle)
        ps.setString(6, g.searchTitle)
        ps.setString(7, g.fileName)
        ps.setString(8, g.fsExtension)
        ps.setString(9, g.localPath)
        ps.setString(10, g.m3uPath)
        ps.setInt(11, if (g.isMultiDisc) 1 else 0)
        ps.setObject(12, g.fileSizeBytes)
        ps.setString(13, g.summary)
        ps.setObject(14, g.releaseYear)
        ps.setString(15, g.genres)
        ps.setString(16, g.franchises)
        ps.setString(17, g.companies)
        ps.setString(18, g.gameModes)
        ps.setString(19, g.regions)
        ps.setString(20, g.languages)
        ps.setString(21, g.players)
        ps.setObject(22, g.rating)
        ps.setString(23, g.youtubeVideoId)
        ps.setObject(24, g.igdbId)
        ps.setObject(25, g.raId)
        ps.setString(26, g.coverPath)
        ps.setString(27, g.urlCover)
        ps.setString(28, g.backgroundPath)
        ps.setString(29, g.gradientColors)
        ps.setString(30, g.screenshotUrls)
        ps.setString(31, g.manualUrl)
        ps.setInt(32, g.userRating)
        ps.setInt(33, g.userDifficulty)
        ps.setInt(34, g.completion)
        ps.setString(35, g.status)
        ps.setInt(36, if (g.backlogged) 1 else 0)
        ps.setInt(37, if (g.nowPlaying) 1 else 0)
        ps.setInt(38, if (g.isFavorite) 1 else 0)
        ps.setInt(39, if (g.isHidden) 1 else 0)
        ps.setInt(40, g.playCount)
        ps.setInt(41, g.playTimeMinutes)
        ps.setObject(42, g.lastPlayed)
        ps.setLong(43, g.addedAt)
        ps.setInt(44, g.achievementCount)
        ps.setInt(45, g.earnedAchievementCount)
        ps.setObject(46, g.achievementsFetchedAt)
        ps.setString(47, g.collections)
        ps.setObject(48, g.hasheousId)
        // customSavesPath is a local-only override; it's inserted but never in the ON CONFLICT update
        // set, so a library re-sync never wipes it.
        ps.setString(49, g.customSavesPath)
        ps.setString(50, g.urlTitleScreen)
        // Cached art paths, like coverPath: inserted, never in the update set, so a re-sync keeps them.
        ps.setString(51, g.titleScreenPath)
        ps.setString(52, g.screenshotPath)
    }

    fun setCustomSavesPath(id: Long, path: String?) = db.write { c ->
        c.prepareStatement("UPDATE games SET customSavesPath=? WHERE id=?").use {
            it.setString(1, path); it.setLong(2, id); it.executeUpdate()
        }
    }

    fun setLocalPath(id: Long, path: String?, sizeBytes: Long?) = db.write { c ->
        c.prepareStatement("UPDATE games SET localPath=?, fileSizeBytes=COALESCE(?, fileSizeBytes) WHERE id=?").use {
            it.setString(1, path); it.setObject(2, sizeBytes); it.setLong(3, id); it.executeUpdate()
        }
    }

    fun setMultiDisc(id: Long, isMulti: Boolean, m3uPath: String?) = db.write { c ->
        c.prepareStatement("UPDATE games SET isMultiDisc=?, m3uPath=? WHERE id=?").use {
            it.setInt(1, if (isMulti) 1 else 0); it.setString(2, m3uPath); it.setLong(3, id); it.executeUpdate()
        }
    }

    fun setCoverPath(id: Long, path: String?) = db.write { c ->
        c.prepareStatement("UPDATE games SET coverPath=? WHERE id=?").use { it.setString(1, path); it.setLong(2, id); it.executeUpdate() }
    }

    fun setBackgroundPath(id: Long, path: String?) = db.write { c ->
        c.prepareStatement("UPDATE games SET backgroundPath=? WHERE id=?").use { it.setString(1, path); it.setLong(2, id); it.executeUpdate() }
    }

    fun setTitleScreenUrl(id: Long, url: String?) = db.write { c ->
        c.prepareStatement("UPDATE games SET urlTitleScreen=? WHERE id=?").use { it.setString(1, url); it.setLong(2, id); it.executeUpdate() }
    }

    fun setScreenshotUrls(id: Long, urls: String?) = db.write { c ->
        c.prepareStatement("UPDATE games SET screenshotUrls=? WHERE id=?").use { it.setString(1, urls); it.setLong(2, id); it.executeUpdate() }
    }

    fun setTitleScreenPath(id: Long, path: String?) = db.write { c ->
        c.prepareStatement("UPDATE games SET titleScreenPath=? WHERE id=?").use { it.setString(1, path); it.setLong(2, id); it.executeUpdate() }
    }

    fun setScreenshotPath(id: Long, path: String?) = db.write { c ->
        c.prepareStatement("UPDATE games SET screenshotPath=? WHERE id=?").use { it.setString(1, path); it.setLong(2, id); it.executeUpdate() }
    }

    fun setGradient(id: Long, colors: String?) = db.write { c ->
        c.prepareStatement("UPDATE games SET gradientColors=? WHERE id=?").use { it.setString(1, colors); it.setLong(2, id); it.executeUpdate() }
    }

    fun setFavorite(id: Long, favorite: Boolean) = db.write { c ->
        c.prepareStatement("UPDATE games SET isFavorite=? WHERE id=?").use { it.setInt(1, if (favorite) 1 else 0); it.setLong(2, id); it.executeUpdate() }
    }

    fun setHidden(id: Long, hidden: Boolean) = db.write { c ->
        c.prepareStatement("UPDATE games SET isHidden=? WHERE id=?").use { it.setInt(1, if (hidden) 1 else 0); it.setLong(2, id); it.executeUpdate() }
    }

    fun setUserRating(id: Long, rating: Int) = db.write { c ->
        c.prepareStatement("UPDATE games SET userRating=? WHERE id=?").use { it.setInt(1, rating); it.setLong(2, id); it.executeUpdate() }
    }

    fun setUserDifficulty(id: Long, difficulty: Int) = db.write { c ->
        c.prepareStatement("UPDATE games SET userDifficulty=? WHERE id=?").use { it.setInt(1, difficulty); it.setLong(2, id); it.executeUpdate() }
    }

    fun setCompletion(id: Long, completion: Int) = db.write { c ->
        c.prepareStatement("UPDATE games SET completion=? WHERE id=?").use { it.setInt(1, completion); it.setLong(2, id); it.executeUpdate() }
    }

    fun setStatus(id: Long, status: String?) = db.write { c ->
        c.prepareStatement("UPDATE games SET status=? WHERE id=?").use { it.setString(1, status); it.setLong(2, id); it.executeUpdate() }
    }

    fun setBacklogged(id: Long, value: Boolean) = db.write { c ->
        c.prepareStatement("UPDATE games SET backlogged=? WHERE id=?").use { it.setInt(1, if (value) 1 else 0); it.setLong(2, id); it.executeUpdate() }
    }

    fun setNowPlaying(id: Long, value: Boolean) = db.write { c ->
        c.prepareStatement("UPDATE games SET nowPlaying=? WHERE id=?").use { it.setInt(1, if (value) 1 else 0); it.setLong(2, id); it.executeUpdate() }
    }

    fun recordPlay(id: Long, addedMinutes: Int, playedAt: Long) = db.write { c ->
        c.prepareStatement("UPDATE games SET playCount=playCount+1, playTimeMinutes=playTimeMinutes+?, lastPlayed=? WHERE id=?").use {
            it.setInt(1, addedMinutes); it.setLong(2, playedAt); it.setLong(3, id); it.executeUpdate()
        }
    }

    fun setAchievementCounts(id: Long, total: Int, earned: Int, fetchedAt: Long) = db.write { c ->
        c.prepareStatement("UPDATE games SET achievementCount=?, earnedAchievementCount=?, achievementsFetchedAt=? WHERE id=?").use {
            it.setInt(1, total); it.setInt(2, earned); it.setLong(3, fetchedAt); it.setLong(4, id); it.executeUpdate()
        }
    }

    fun deleteByPlatform(platformId: Long): Int = db.write { c ->
        c.prepareStatement("DELETE FROM games WHERE platformId=?").use { it.setLong(1, platformId); it.executeUpdate() }
    }

    /**
     * Desync-safe variant of [deleteByPlatform] for the "show all collection games" mode: removes a
     * platform's games but keeps any that belong to a server-backed collection (USER/SMART/FAVORITE),
     * so desyncing a platform doesn't drop games a followed collection is meant to keep showing.
     * Derived collections (GENRE/GAME_MODE/FRANCHISE/VIRTUAL) don't count.
     */
    fun deleteByPlatformKeepingCollectionMembers(platformId: Long): Int = db.write { c ->
        c.prepareStatement(
            """
            DELETE FROM games WHERE platformId=? AND id NOT IN (
                SELECT cg.gameId FROM collection_games cg
                JOIN collections c ON c.id = cg.collectionId
                WHERE c.type IN ('USER','SMART','FAVORITE')
            )
            """.trimIndent(),
        ).use { it.setLong(1, platformId); it.executeUpdate() }
    }

    /**
     * Prunes games that live on a non-synced platform and have not been downloaded — used when the
     * "show all collection games" toggle is turned off, and to reconcile stragglers after a collection
     * sync. Downloaded games (localPath set) are kept so the user doesn't lose fetched content.
     */
    fun deleteUnsyncedUndownloadedGames(): Int = db.write { c ->
        c.prepareStatement(
            "DELETE FROM games WHERE localPath IS NULL AND platformId IN (SELECT id FROM platforms WHERE syncEnabled=0)",
        ).use { it.executeUpdate() }
    }

    /**
     * Reconciliation prune for the "show all collection games" mode: drops non-synced, non-downloaded
     * games that are no longer a member of any server-backed collection — the stragglers left behind
     * when a game is removed from a collection server-side. Current collection members are kept.
     */
    fun deleteUnsyncedOrphanGames(): Int = db.write { c ->
        c.prepareStatement(
            """
            DELETE FROM games WHERE localPath IS NULL
                AND platformId IN (SELECT id FROM platforms WHERE syncEnabled=0)
                AND id NOT IN (
                    SELECT cg.gameId FROM collection_games cg
                    JOIN collections c ON c.id = cg.collectionId
                    WHERE c.type IN ('USER','SMART','FAVORITE')
                )
            """.trimIndent(),
        ).use { it.executeUpdate() }
    }

    fun getRommIdsForPlatform(platformId: Long): Set<Long> = db.read { c ->
        c.prepareStatement("SELECT rommId FROM games WHERE platformId=? AND rommId IS NOT NULL").use { ps ->
            ps.setLong(1, platformId); ps.executeQuery().use { rs -> buildSet { while (rs.next()) add(rs.getLong(1)) } }
        }
    }

    /** Deletes games by server id (cascades to files/achievements/saves). Chunked under SQLite's bind limit. */
    fun deleteByRommIds(rommIds: List<Long>): Int = db.write { c ->
        rommIds.chunked(900).sumOf { chunk ->
            val placeholders = chunk.joinToString(",") { "?" }
            c.prepareStatement("DELETE FROM games WHERE rommId IN ($placeholders)").use { ps ->
                chunk.forEachIndexed { i, id -> ps.setLong(i + 1, id) }
                ps.executeUpdate()
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Game files
// ---------------------------------------------------------------------------

class GameFileDao(private val db: Database) {
    private fun map(rs: ResultSet) = GameFile(
        id = rs.getLong("id"),
        gameId = rs.getLong("gameId"),
        rommFileId = rs.getLong("rommFileId"),
        fileName = rs.getString("fileName"),
        category = rs.getString("category"),
        fileSizeBytes = rs.getLong("fileSizeBytes"),
        localPath = rs.getString("localPath"),
        discIndex = rs.intOrNull("discIndex"),
    )

    fun getByGame(gameId: Long): List<GameFile> = db.read { c ->
        c.prepareStatement("SELECT * FROM game_files WHERE gameId=? ORDER BY discIndex, fileName").use { ps ->
            ps.setLong(1, gameId); ps.executeQuery().use { rs -> buildList { while (rs.next()) add(map(rs)) } }
        }
    }

    fun replaceForGame(gameId: Long, files: List<GameFile>) = db.write { c ->
        c.prepareStatement("DELETE FROM game_files WHERE gameId=?").use { it.setLong(1, gameId); it.executeUpdate() }
        c.prepareStatement(
            "INSERT INTO game_files(gameId, rommFileId, fileName, category, fileSizeBytes, localPath, discIndex) VALUES(?,?,?,?,?,?,?)",
        ).use { ps ->
            files.forEach { f ->
                ps.setLong(1, gameId); ps.setLong(2, f.rommFileId); ps.setString(3, f.fileName)
                ps.setString(4, f.category); ps.setLong(5, f.fileSizeBytes); ps.setString(6, f.localPath)
                ps.setObject(7, f.discIndex); ps.addBatch()
            }
            ps.executeBatch()
        }
    }

    fun setLocalPath(id: Long, path: String) = db.write { c ->
        c.prepareStatement("UPDATE game_files SET localPath=? WHERE id=?").use { it.setString(1, path); it.setLong(2, id); it.executeUpdate() }
    }
}

// ---------------------------------------------------------------------------
// Collections
// ---------------------------------------------------------------------------

class CollectionDao(private val db: Database) {
    private fun map(rs: ResultSet, gameIds: List<Long>) = Collection(
        id = rs.getLong("id"),
        rommId = rs.longOrNull("rommId"),
        name = rs.getString("name"),
        description = rs.getString("description"),
        type = CollectionType.valueOf(rs.getString("type")),
        isFavorite = rs.getInt("isFavorite") == 1,
        coverPath = rs.getString("coverPath"),
        gameIds = gameIds,
        isPinned = rs.getInt("isPinned") == 1,
        pinOrder = rs.getInt("pinOrder"),
        addedAt = rs.getLong("addedAt"),
        isHidden = rs.getInt("isHidden") == 1,
    )

    private fun gameIdsFor(collectionId: Long): List<Long> = db.read { c ->
        c.prepareStatement("SELECT gameId FROM collection_games WHERE collectionId=?").use { ps ->
            ps.setLong(1, collectionId); ps.executeQuery().use { rs -> buildList { while (rs.next()) add(rs.getLong(1)) } }
        }
    }

    fun getAll(): List<Collection> = db.read { c ->
        c.prepareStatement("SELECT * FROM collections ORDER BY name").use { ps ->
            ps.executeQuery().use { rs -> buildList { while (rs.next()) add(map(rs, gameIdsFor(rs.getLong("id")))) } }
        }
    }

    fun getById(id: Long): Collection? = db.read { c ->
        c.prepareStatement("SELECT * FROM collections WHERE id=?").use { ps ->
            ps.setLong(1, id); ps.executeQuery().use { rs -> if (rs.next()) map(rs, gameIdsFor(rs.getLong("id"))) else null }
        }
    }

    fun getPinned(): List<Collection> = db.read { c ->
        c.prepareStatement("SELECT * FROM collections WHERE isPinned=1 ORDER BY pinOrder").use { ps ->
            ps.executeQuery().use { rs -> buildList { while (rs.next()) add(map(rs, gameIdsFor(rs.getLong("id")))) } }
        }
    }

    /** Upserts a collection identified by (rommId) or (name,type) for local ones. */
    fun upsert(col: Collection): Long = db.write { c ->
        val existingId: Long? = if (col.rommId != null) {
            c.prepareStatement("SELECT id FROM collections WHERE rommId=?").use { ps ->
                ps.setLong(1, col.rommId); ps.executeQuery().use { rs -> if (rs.next()) rs.getLong(1) else null }
            }
        } else {
            c.prepareStatement("SELECT id FROM collections WHERE name=? AND type=? AND rommId IS NULL").use { ps ->
                ps.setString(1, col.name); ps.setString(2, col.type.name)
                ps.executeQuery().use { rs -> if (rs.next()) rs.getLong(1) else null }
            }
        }
        val id: Long
        if (existingId == null) {
            c.prepareStatement(
                "INSERT INTO collections(rommId, name, description, type, isFavorite, coverPath, isPinned, pinOrder, addedAt, isHidden) VALUES(?,?,?,?,?,?,?,?,?,?)",
                java.sql.Statement.RETURN_GENERATED_KEYS,
            ).use { ps ->
                ps.setObject(1, col.rommId); ps.setString(2, col.name); ps.setString(3, col.description)
                ps.setString(4, col.type.name); ps.setInt(5, if (col.isFavorite) 1 else 0); ps.setString(6, col.coverPath)
                ps.setInt(7, if (col.isPinned) 1 else 0); ps.setInt(8, col.pinOrder)
                ps.setLong(9, col.addedAt); ps.setInt(10, if (col.isHidden) 1 else 0)
                ps.executeUpdate()
                id = ps.generatedKeys.use { if (it.next()) it.getLong(1) else 0L }
            }
        } else {
            id = existingId
            c.prepareStatement("UPDATE collections SET name=?, description=?, isFavorite=?, coverPath=? WHERE id=?").use { ps ->
                ps.setString(1, col.name); ps.setString(2, col.description); ps.setInt(3, if (col.isFavorite) 1 else 0)
                ps.setString(4, col.coverPath); ps.setLong(5, id); ps.executeUpdate()
            }
        }
        setGames(id, col.gameIds)
        id
    }

    fun addGame(collectionId: Long, gameId: Long) = db.write { c ->
        c.prepareStatement("INSERT OR IGNORE INTO collection_games(collectionId, gameId) VALUES(?,?)").use {
            it.setLong(1, collectionId); it.setLong(2, gameId); it.executeUpdate()
        }
    }

    fun removeGame(collectionId: Long, gameId: Long) = db.write { c ->
        c.prepareStatement("DELETE FROM collection_games WHERE collectionId=? AND gameId=?").use {
            it.setLong(1, collectionId); it.setLong(2, gameId); it.executeUpdate()
        }
    }

    fun setGames(collectionId: Long, gameIds: List<Long>) = db.write { c ->
        c.prepareStatement("DELETE FROM collection_games WHERE collectionId=?").use { it.setLong(1, collectionId); it.executeUpdate() }
        if (gameIds.isNotEmpty()) {
            c.prepareStatement("INSERT OR IGNORE INTO collection_games(collectionId, gameId) VALUES(?,?)").use { ps ->
                gameIds.forEach { ps.setLong(1, collectionId); ps.setLong(2, it); ps.addBatch() }
                ps.executeBatch()
            }
        }
    }

    fun setPinned(id: Long, pinned: Boolean, order: Int) = db.write { c ->
        c.prepareStatement("UPDATE collections SET isPinned=?, pinOrder=? WHERE id=?").use {
            it.setInt(1, if (pinned) 1 else 0); it.setInt(2, order); it.setLong(3, id); it.executeUpdate()
        }
    }

    fun setHidden(id: Long, hidden: Boolean) = db.write { c ->
        c.prepareStatement("UPDATE collections SET isHidden=? WHERE id=?").use {
            it.setInt(1, if (hidden) 1 else 0); it.setLong(2, id); it.executeUpdate()
        }
    }

    fun setCoverPath(id: Long, path: String?) = db.write { c ->
        c.prepareStatement("UPDATE collections SET coverPath=? WHERE id=?").use {
            it.setString(1, path); it.setLong(2, id); it.executeUpdate()
        }
    }

    fun delete(id: Long) = db.write { c ->
        c.prepareStatement("DELETE FROM collections WHERE id=?").use { it.setLong(1, id); it.executeUpdate() }
    }

    fun deleteByType(type: CollectionType) = db.write { c ->
        c.prepareStatement("DELETE FROM collections WHERE type=?").use { it.setString(1, type.name); it.executeUpdate() }
    }

    fun countByType(type: CollectionType): Int = db.read { c ->
        c.prepareStatement("SELECT COUNT(*) FROM collections WHERE type=?").use { ps ->
            ps.setString(1, type.name)
            ps.executeQuery().use { rs -> if (rs.next()) rs.getInt(1) else 0 }
        }
    }
}

// ---------------------------------------------------------------------------
// Firmware
// ---------------------------------------------------------------------------

class FirmwareDao(private val db: Database) {
    private fun map(rs: ResultSet) = Firmware(
        id = rs.getLong("id"),
        rommId = rs.getLong("rommId"),
        platformId = rs.getLong("platformId"),
        fileName = rs.getString("fileName"),
        fileSizeBytes = rs.getLong("fileSizeBytes"),
        md5Hash = rs.getString("md5Hash"),
        localPath = rs.getString("localPath"),
        isVerified = rs.getInt("isVerified") == 1,
    )

    fun getByPlatform(platformId: Long): List<Firmware> = db.read { c ->
        c.prepareStatement("SELECT * FROM firmware WHERE platformId=? ORDER BY fileName").use { ps ->
            ps.setLong(1, platformId); ps.executeQuery().use { rs -> buildList { while (rs.next()) add(map(rs)) } }
        }
    }

    fun getAll(): List<Firmware> = db.read { c ->
        c.prepareStatement("SELECT * FROM firmware ORDER BY fileName").use { ps ->
            ps.executeQuery().use { rs -> buildList { while (rs.next()) add(map(rs)) } }
        }
    }

    fun upsert(f: Firmware) = db.write { c ->
        c.prepareStatement(
            """
            INSERT INTO firmware(rommId, platformId, fileName, fileSizeBytes, md5Hash, localPath, isVerified)
            VALUES(?,?,?,?,?,?,?)
            ON CONFLICT(rommId) DO UPDATE SET fileName=excluded.fileName, fileSizeBytes=excluded.fileSizeBytes,
                md5Hash=excluded.md5Hash, isVerified=excluded.isVerified
            """.trimIndent(),
        ).use { ps ->
            ps.setLong(1, f.rommId); ps.setLong(2, f.platformId); ps.setString(3, f.fileName)
            ps.setLong(4, f.fileSizeBytes); ps.setString(5, f.md5Hash); ps.setString(6, f.localPath)
            ps.setInt(7, if (f.isVerified) 1 else 0)
            ps.executeUpdate()
        }
    }

    fun setLocalPath(rommId: Long, path: String) = db.write { c ->
        c.prepareStatement("UPDATE firmware SET localPath=? WHERE rommId=?").use { it.setString(1, path); it.setLong(2, rommId); it.executeUpdate() }
    }
}

// ---------------------------------------------------------------------------
// Downloads
// ---------------------------------------------------------------------------

class DownloadDao(private val db: Database) {
    private fun map(rs: ResultSet) = DownloadItem(
        id = rs.getLong("id"),
        gameId = rs.longOrNull("gameId"),
        rommId = rs.getLong("rommId"),
        rommFileId = rs.longOrNull("rommFileId"),
        platformSlug = rs.getString("platformSlug"),
        title = rs.getString("title"),
        fileName = rs.getString("fileName"),
        kind = DownloadKind.valueOf(rs.getString("kind")),
        totalBytes = rs.getLong("totalBytes"),
        downloadedBytes = rs.getLong("downloadedBytes"),
        status = DownloadStatus.valueOf(rs.getString("status")),
        error = rs.getString("error"),
        queuedAt = rs.getLong("queuedAt"),
    )

    fun getAll(): List<DownloadItem> = db.read { c ->
        c.prepareStatement("SELECT * FROM downloads ORDER BY queuedAt").use { ps ->
            ps.executeQuery().use { rs -> buildList { while (rs.next()) add(map(rs)) } }
        }
    }

    fun getActive(): List<DownloadItem> = db.read { c ->
        c.prepareStatement("SELECT * FROM downloads WHERE status IN ('QUEUED','DOWNLOADING','EXTRACTING','PAUSED','WAITING_FOR_STORAGE') ORDER BY queuedAt").use { ps ->
            ps.executeQuery().use { rs -> buildList { while (rs.next()) add(map(rs)) } }
        }
    }

    fun insert(item: DownloadItem): Long = db.write { c ->
        c.prepareStatement(
            "INSERT INTO downloads(gameId, rommId, rommFileId, platformSlug, title, fileName, kind, totalBytes, downloadedBytes, status, error, queuedAt) VALUES(?,?,?,?,?,?,?,?,?,?,?,?)",
            java.sql.Statement.RETURN_GENERATED_KEYS,
        ).use { ps ->
            ps.setObject(1, item.gameId); ps.setLong(2, item.rommId); ps.setObject(3, item.rommFileId)
            ps.setString(4, item.platformSlug); ps.setString(5, item.title); ps.setString(6, item.fileName)
            ps.setString(7, item.kind.name); ps.setLong(8, item.totalBytes); ps.setLong(9, item.downloadedBytes)
            ps.setString(10, item.status.name); ps.setString(11, item.error); ps.setLong(12, item.queuedAt)
            ps.executeUpdate()
            ps.generatedKeys.use { if (it.next()) it.getLong(1) else 0L }
        }
    }

    fun updateProgress(id: Long, downloaded: Long, total: Long) = db.write { c ->
        c.prepareStatement("UPDATE downloads SET downloadedBytes=?, totalBytes=? WHERE id=?").use {
            it.setLong(1, downloaded); it.setLong(2, total); it.setLong(3, id); it.executeUpdate()
        }
    }

    fun updateStatus(id: Long, status: DownloadStatus, error: String? = null) = db.write { c ->
        c.prepareStatement("UPDATE downloads SET status=?, error=? WHERE id=?").use {
            it.setString(1, status.name); it.setString(2, error); it.setLong(3, id); it.executeUpdate()
        }
    }

    fun resetInFlight() = db.write { c ->
        c.prepareStatement("UPDATE downloads SET status='QUEUED' WHERE status IN ('DOWNLOADING','EXTRACTING')").use { it.executeUpdate() }
    }

    fun delete(id: Long) = db.write { c ->
        c.prepareStatement("DELETE FROM downloads WHERE id=?").use { it.setLong(1, id); it.executeUpdate() }
    }

    fun clearCompletedAndFailed() = db.write { c ->
        c.prepareStatement("DELETE FROM downloads WHERE status IN ('COMPLETED', 'FAILED')").use { it.executeUpdate() }
    }
}

// ---------------------------------------------------------------------------
// Achievements
// ---------------------------------------------------------------------------

class AchievementDao(private val db: Database) {
    private fun map(rs: ResultSet) = Achievement(
        id = rs.getLong("id"),
        gameId = rs.getLong("gameId"),
        raAchievementId = rs.getLong("raAchievementId"),
        title = rs.getString("title"),
        description = rs.getString("description"),
        points = rs.getInt("points"),
        badgePath = rs.getString("badgePath"),
        badgeUrl = rs.getString("badgeUrl"),
        earned = rs.getInt("earned") == 1,
        earnedHardcore = rs.getInt("earnedHardcore") == 1,
        earnedDate = rs.getString("earnedDate"),
        displayOrder = rs.getInt("displayOrder"),
        type = rs.getString("type"),
    )

    fun getByGame(gameId: Long): List<Achievement> = db.read { c ->
        c.prepareStatement("SELECT * FROM achievements WHERE gameId=? ORDER BY displayOrder, points").use { ps ->
            ps.setLong(1, gameId); ps.executeQuery().use { rs -> buildList { while (rs.next()) add(map(rs)) } }
        }
    }

    /** The most recently earned achievement across all games (by earned date), or null if none earned. */
    fun latestEarned(): Achievement? = db.read { c ->
        c.prepareStatement(
            "SELECT * FROM achievements WHERE earned=1 AND earnedDate IS NOT NULL ORDER BY earnedDate DESC LIMIT 1",
        ).use { ps -> ps.executeQuery().use { rs -> if (rs.next()) map(rs) else null } }
    }

    fun replaceForGame(gameId: Long, list: List<Achievement>) = db.write { c ->
        c.prepareStatement("DELETE FROM achievements WHERE gameId=?").use { it.setLong(1, gameId); it.executeUpdate() }
        c.prepareStatement(
            "INSERT INTO achievements(gameId, raAchievementId, title, description, points, badgePath, badgeUrl, earned, earnedHardcore, earnedDate, displayOrder, type) VALUES(?,?,?,?,?,?,?,?,?,?,?,?)",
        ).use { ps ->
            list.forEach { a ->
                ps.setLong(1, gameId); ps.setLong(2, a.raAchievementId); ps.setString(3, a.title)
                ps.setString(4, a.description); ps.setInt(5, a.points); ps.setString(6, a.badgePath)
                ps.setString(7, a.badgeUrl); ps.setInt(8, if (a.earned) 1 else 0); ps.setInt(9, if (a.earnedHardcore) 1 else 0)
                ps.setString(10, a.earnedDate); ps.setInt(11, a.displayOrder)
                ps.setString(12, a.type); ps.addBatch()
            }
            ps.executeBatch()
        }
    }

    fun setBadgePath(id: Long, path: String) = db.write { c ->
        c.prepareStatement("UPDATE achievements SET badgePath=? WHERE id=?").use { it.setString(1, path); it.setLong(2, id); it.executeUpdate() }
    }
}

// ---------------------------------------------------------------------------
// Emulators & configs
// ---------------------------------------------------------------------------

class EmulatorDao(private val db: Database) {
    private fun map(rs: ResultSet) = Emulator(
        id = rs.getString("id"),
        name = rs.getString("name"),
        executablePath = rs.getString("executablePath"),
        kind = EmulatorKind.valueOf(rs.getString("kind")),
        coresDir = rs.getString("coresDir"),
        savesDir = rs.getString("savesDir"),
        statesDir = rs.getString("statesDir"),
        systemDir = rs.getString("systemDir"),
        manuallyAdded = rs.getInt("manuallyAdded") == 1,
        dirsUserEdited = rs.getInt("dirsUserEdited") == 1,
        sortOrder = rs.getInt("sortOrder"),
    )

    fun getAll(): List<Emulator> = db.read { c ->
        c.prepareStatement("SELECT * FROM emulators ORDER BY sortOrder, name").use { ps ->
            ps.executeQuery().use { rs -> buildList { while (rs.next()) add(map(rs)) } }
        }
    }

    fun getById(id: String): Emulator? = db.read { c ->
        c.prepareStatement("SELECT * FROM emulators WHERE id=?").use { ps ->
            ps.setString(1, id); ps.executeQuery().use { rs -> if (rs.next()) map(rs) else null }
        }
    }

    /**
     * Full upsert — overwrites every editable field, including the directory paths. Used by manual
     * add/edit only ([dev.rommcart.desktop.app.AppState] `addEmulatorManually` / `updateEmulator`).
     *
     * Sets `dirsUserEdited` unconditionally rather than reading it off [e]: reaching this method *is*
     * the user editing the paths, so making it structural means a future caller cannot forget to mark
     * the row and have detection quietly overwrite the correction on next boot.
     */
    fun upsert(e: Emulator) = db.write { c ->
        // New rows are appended (max order + 1); existing rows keep their order.
        c.prepareStatement(
            """
            INSERT INTO emulators(id, name, executablePath, kind, coresDir, savesDir, statesDir, systemDir, manuallyAdded, dirsUserEdited, sortOrder)
            VALUES(?,?,?,?,?,?,?,?,?,1, COALESCE((SELECT MAX(sortOrder) + 1 FROM emulators), 0))
            ON CONFLICT(id) DO UPDATE SET name=excluded.name, executablePath=excluded.executablePath, kind=excluded.kind,
                coresDir=excluded.coresDir, savesDir=excluded.savesDir, statesDir=excluded.statesDir, systemDir=excluded.systemDir,
                dirsUserEdited=1
            """.trimIndent(),
        ).use { ps -> bindEmulator(ps, e); ps.executeUpdate() }
    }

    /**
     * Upsert used by auto-detection (rescan, and the boot-time scan).
     *
     * Refreshes the directory columns on rows the user has never hand-corrected, and leaves them alone
     * on rows where `dirsUserEdited` is set. That split is the point: detection now resolves paths from
     * the user's real `retroarch.cfg` (see
     * [dev.rommcart.core.emulator.RetroArchCoreFolders]), so a corrected resolution has to be able to
     * reach an install that was detected by an older version — while a manual correction stays the
     * user's last word, since it is their only recourse when our resolution is wrong.
     *
     * `COALESCE(excluded.X, X)` keeps a stored value when this scan could not resolve one, so an
     * emulator temporarily missing its config does not get its directories blanked.
     */
    fun upsertDetected(e: Emulator) = db.write { c ->
        c.prepareStatement(
            """
            INSERT INTO emulators(id, name, executablePath, kind, coresDir, savesDir, statesDir, systemDir, manuallyAdded, dirsUserEdited, sortOrder)
            VALUES(?,?,?,?,?,?,?,?,?,0, COALESCE((SELECT MAX(sortOrder) + 1 FROM emulators), 0))
            ON CONFLICT(id) DO UPDATE SET name=excluded.name, executablePath=excluded.executablePath, kind=excluded.kind,
                coresDir=CASE WHEN dirsUserEdited=1 THEN coresDir ELSE COALESCE(excluded.coresDir, coresDir) END,
                savesDir=CASE WHEN dirsUserEdited=1 THEN savesDir ELSE COALESCE(excluded.savesDir, savesDir) END,
                statesDir=CASE WHEN dirsUserEdited=1 THEN statesDir ELSE COALESCE(excluded.statesDir, statesDir) END,
                systemDir=CASE WHEN dirsUserEdited=1 THEN systemDir ELSE COALESCE(excluded.systemDir, systemDir) END
            """.trimIndent(),
        ).use { ps -> bindEmulator(ps, e); ps.executeUpdate() }
    }

    private fun bindEmulator(ps: java.sql.PreparedStatement, e: Emulator) {
        ps.setString(1, e.id); ps.setString(2, e.name); ps.setString(3, e.executablePath); ps.setString(4, e.kind.name)
        ps.setString(5, e.coresDir); ps.setString(6, e.savesDir); ps.setString(7, e.statesDir); ps.setString(8, e.systemDir)
        ps.setInt(9, if (e.manuallyAdded) 1 else 0)
    }

    fun delete(id: String) = db.write { c ->
        c.prepareStatement("DELETE FROM emulators WHERE id=?").use { it.setString(1, id); it.executeUpdate() }
    }

    /** Persists a new ordering by assigning sortOrder = index for each id. */
    fun reorder(orderedIds: List<String>) = db.write { c ->
        c.prepareStatement("UPDATE emulators SET sortOrder=? WHERE id=?").use { ps ->
            orderedIds.forEachIndexed { index, id -> ps.setInt(1, index); ps.setString(2, id); ps.addBatch() }
            ps.executeBatch()
        }
    }
}

class EmulatorConfigDao(private val db: Database) {
    private fun map(rs: ResultSet) = EmulatorConfig(
        id = rs.getLong("id"),
        platformId = rs.getLong("platformId"),
        gameId = rs.longOrNull("gameId"),
        emulatorId = rs.getString("emulatorId"),
        coreId = rs.getString("coreId"),
        customArgs = rs.getString("customArgs"),
    )

    fun getForPlatform(platformId: Long): EmulatorConfig? = db.read { c ->
        c.prepareStatement("SELECT * FROM emulator_configs WHERE platformId=? AND gameId IS NULL").use { ps ->
            ps.setLong(1, platformId); ps.executeQuery().use { rs -> if (rs.next()) map(rs) else null }
        }
    }

    fun getForGame(gameId: Long): EmulatorConfig? = db.read { c ->
        c.prepareStatement("SELECT * FROM emulator_configs WHERE gameId=?").use { ps ->
            ps.setLong(1, gameId); ps.executeQuery().use { rs -> if (rs.next()) map(rs) else null }
        }
    }

    fun setForPlatform(platformId: Long, emulatorId: String, coreId: String?, customArgs: String?) = db.write { c ->
        c.prepareStatement("DELETE FROM emulator_configs WHERE platformId=? AND gameId IS NULL").use { it.setLong(1, platformId); it.executeUpdate() }
        c.prepareStatement("INSERT INTO emulator_configs(platformId, gameId, emulatorId, coreId, customArgs) VALUES(?,NULL,?,?,?)").use {
            it.setLong(1, platformId); it.setString(2, emulatorId); it.setString(3, coreId); it.setString(4, customArgs); it.executeUpdate()
        }
    }

    fun setForGame(gameId: Long, platformId: Long, emulatorId: String, coreId: String?, customArgs: String?) = db.write { c ->
        c.prepareStatement("DELETE FROM emulator_configs WHERE gameId=?").use { it.setLong(1, gameId); it.executeUpdate() }
        c.prepareStatement("INSERT INTO emulator_configs(platformId, gameId, emulatorId, coreId, customArgs) VALUES(?,?,?,?,?)").use {
            it.setLong(1, platformId); it.setLong(2, gameId); it.setString(3, emulatorId); it.setString(4, coreId); it.setString(5, customArgs); it.executeUpdate()
        }
    }

    fun clearForPlatform(platformId: Long) = db.write { c ->
        c.prepareStatement("DELETE FROM emulator_configs WHERE platformId=? AND gameId IS NULL").use { it.setLong(1, platformId); it.executeUpdate() }
    }

    fun clearForGame(gameId: Long) = db.write { c ->
        c.prepareStatement("DELETE FROM emulator_configs WHERE gameId=?").use { it.setLong(1, gameId); it.executeUpdate() }
    }

    /** Removes all assignments referencing a deleted emulator. */
    fun clearForEmulator(emulatorId: String) = db.write { c ->
        c.prepareStatement("DELETE FROM emulator_configs WHERE emulatorId=?").use { it.setString(1, emulatorId); it.executeUpdate() }
    }

    /** All platform-level assignments, keyed by platformId. */
    fun allPlatformConfigs(): Map<Long, EmulatorConfig> = db.read { c ->
        c.prepareStatement("SELECT * FROM emulator_configs WHERE gameId IS NULL").use { ps ->
            ps.executeQuery().use { rs -> buildMap { while (rs.next()) put(rs.getLong("platformId"), map(rs)) } }
        }
    }
}

// ---------------------------------------------------------------------------
// Play sessions
// ---------------------------------------------------------------------------

class PlaySessionDao(private val db: Database) {
    private fun map(rs: ResultSet) = PlaySession(
        id = rs.getLong("id"),
        gameId = rs.getLong("gameId"),
        rommId = rs.longOrNull("rommId"),
        startTime = rs.getLong("startTime"),
        endTime = rs.getLong("endTime"),
        durationMs = rs.getLong("durationMs"),
        uploaded = rs.getInt("uploaded") == 1,
    )

    fun insert(s: PlaySession): Long = db.write { c ->
        c.prepareStatement(
            "INSERT INTO play_sessions(gameId, rommId, startTime, endTime, durationMs, uploaded) VALUES(?,?,?,?,?,0)",
            java.sql.Statement.RETURN_GENERATED_KEYS,
        ).use { ps ->
            ps.setLong(1, s.gameId); ps.setObject(2, s.rommId); ps.setLong(3, s.startTime)
            ps.setLong(4, s.endTime); ps.setLong(5, s.durationMs); ps.executeUpdate()
            ps.generatedKeys.use { if (it.next()) it.getLong(1) else 0L }
        }
    }

    fun getPendingUpload(): List<PlaySession> = db.read { c ->
        c.prepareStatement("SELECT * FROM play_sessions WHERE uploaded=0 AND rommId IS NOT NULL").use { ps ->
            ps.executeQuery().use { rs -> buildList { while (rs.next()) add(map(rs)) } }
        }
    }

    fun markUploaded(ids: List<Long>) = db.write { c ->
        if (ids.isEmpty()) return@write
        val ph = ids.joinToString(",") { "?" }
        c.prepareStatement("UPDATE play_sessions SET uploaded=1 WHERE id IN ($ph)").use { ps ->
            ids.forEachIndexed { i, v -> ps.setLong(i + 1, v) }; ps.executeUpdate()
        }
    }
}

// ---------------------------------------------------------------------------
// Save sync
// ---------------------------------------------------------------------------

class SaveSyncDao(private val db: Database) {
    private fun map(rs: ResultSet) = SaveSyncRecord(
        id = rs.getLong("id"),
        gameId = rs.getLong("gameId"),
        rommId = rs.getLong("rommId"),
        emulator = rs.getString("emulator"),
        fileName = rs.getString("fileName"),
        kind = SaveKind.valueOf(rs.getString("kind")),
        slot = rs.getString("slot"),
        localPath = rs.getString("localPath"),
        localHash = rs.getString("localHash"),
        localModified = rs.getLong("localModified"),
        serverSaveId = rs.longOrNull("serverSaveId"),
        serverHash = rs.getString("serverHash"),
        serverUpdatedAt = rs.getString("serverUpdatedAt"),
        lastUploadedHash = rs.getString("lastUploadedHash"),
        status = SaveSyncStatus.valueOf(rs.getString("status")),
        serverFileName = rs.getString("serverFileName"),
    )

    /** [kind] filters to just saves or just states; omit to get both. */
    fun getByGame(gameId: Long, kind: SaveKind? = null): List<SaveSyncRecord> = db.read { c ->
        val sql = if (kind != null) "SELECT * FROM save_sync WHERE gameId=? AND kind=?" else "SELECT * FROM save_sync WHERE gameId=?"
        c.prepareStatement(sql).use { ps ->
            ps.setLong(1, gameId)
            if (kind != null) ps.setString(2, kind.name)
            ps.executeQuery().use { rs -> buildList { while (rs.next()) add(map(rs)) } }
        }
    }

    fun getAll(): List<SaveSyncRecord> = db.read { c ->
        c.prepareStatement("SELECT * FROM save_sync").use { ps ->
            ps.executeQuery().use { rs -> buildList { while (rs.next()) add(map(rs)) } }
        }
    }

    /**
     * Distinct game ids that have at least one record of [kind] (for library "has saves/states" filters).
     * Tombstones (localPath IS NULL — a record kept only for its sync baseline after its file went
     * missing) don't count: the filter means "files on this device".
     */
    fun gameIdsWith(kind: SaveKind): Set<Long> = db.read { c ->
        c.prepareStatement("SELECT DISTINCT gameId FROM save_sync WHERE kind=? AND localPath IS NOT NULL").use { ps ->
            ps.setString(1, kind.name)
            ps.executeQuery().use { rs -> buildSet { while (rs.next()) add(rs.getLong(1)) } }
        }
    }

    /** Conflicts awaiting a decision. Tombstones are excluded — with no local file there's no "keep local" to choose. */
    fun getConflicts(): List<SaveSyncRecord> = db.read { c ->
        c.prepareStatement("SELECT * FROM save_sync WHERE status='CONFLICT' AND localPath IS NOT NULL").use { ps ->
            ps.executeQuery().use { rs -> buildList { while (rs.next()) add(map(rs)) } }
        }
    }

    fun upsert(r: SaveSyncRecord): Long = db.write { c ->
        // Identity is (game, fileName, kind) — deliberately NOT including emulator, so re-labeling a
        // record's emulator (e.g. "retroarch" -> the actual core id) updates the row in place rather
        // than orphaning it and inserting a duplicate.
        val existing = c.prepareStatement(
            "SELECT id FROM save_sync WHERE gameId=? AND fileName=? AND kind=?",
        ).use { ps ->
            ps.setLong(1, r.gameId); ps.setString(2, r.fileName); ps.setString(3, r.kind.name)
            ps.executeQuery().use { rs -> if (rs.next()) rs.getLong(1) else null }
        }
        if (existing == null) {
            c.prepareStatement(
                "INSERT INTO save_sync(gameId, rommId, emulator, fileName, kind, slot, localPath, localHash, localModified, serverSaveId, serverHash, serverUpdatedAt, lastUploadedHash, status, serverFileName) VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
                java.sql.Statement.RETURN_GENERATED_KEYS,
            ).use { ps ->
                bindSave(ps, r); ps.executeUpdate()
                ps.generatedKeys.use { if (it.next()) it.getLong(1) else 0L }
            }
        } else {
            c.prepareStatement(
                "UPDATE save_sync SET rommId=?, emulator=?, slot=?, localPath=?, localHash=?, localModified=?, serverSaveId=?, serverHash=?, serverUpdatedAt=?, lastUploadedHash=?, status=?, serverFileName=? WHERE id=?",
            ).use { ps ->
                ps.setLong(1, r.rommId); ps.setString(2, r.emulator); ps.setObject(3, r.slot); ps.setString(4, r.localPath)
                ps.setString(5, r.localHash); ps.setLong(6, r.localModified); ps.setObject(7, r.serverSaveId)
                ps.setString(8, r.serverHash); ps.setString(9, r.serverUpdatedAt); ps.setString(10, r.lastUploadedHash)
                ps.setString(11, r.status.name); ps.setString(12, r.serverFileName); ps.setLong(13, existing); ps.executeUpdate()
            }
            existing
        }
    }

    private fun bindSave(ps: java.sql.PreparedStatement, r: SaveSyncRecord) {
        ps.setLong(1, r.gameId); ps.setLong(2, r.rommId); ps.setString(3, r.emulator); ps.setString(4, r.fileName)
        ps.setString(5, r.kind.name); ps.setObject(6, r.slot); ps.setString(7, r.localPath); ps.setString(8, r.localHash)
        ps.setLong(9, r.localModified); ps.setObject(10, r.serverSaveId); ps.setString(11, r.serverHash)
        ps.setString(12, r.serverUpdatedAt); ps.setString(13, r.lastUploadedHash); ps.setString(14, r.status.name)
        ps.setString(15, r.serverFileName)
    }

    fun updateStatus(id: Long, status: SaveSyncStatus) = db.write { c ->
        c.prepareStatement("UPDATE save_sync SET status=? WHERE id=?").use { it.setString(1, status.name); it.setLong(2, id); it.executeUpdate() }
    }

    fun delete(id: Long) = db.write { c ->
        c.prepareStatement("DELETE FROM save_sync WHERE id=?").use { it.setLong(1, id); it.executeUpdate() }
    }
}
