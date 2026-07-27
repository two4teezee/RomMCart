package dev.rommcart.core

import dev.rommcart.core.db.CollectionDao
import dev.rommcart.core.db.Database
import dev.rommcart.core.db.GameDao
import dev.rommcart.core.db.PlatformDao
import dev.rommcart.core.model.Collection
import dev.rommcart.core.model.CollectionType
import dev.rommcart.core.model.Game
import dev.rommcart.core.model.Platform
import dev.rommcart.core.util.TextUtils
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DatabaseTest {
    private fun newDb() = Database.openInMemory()

    @Test
    fun platformUpsertIsIdempotentByRommId() {
        val db = newDb()
        val dao = PlatformDao(db)
        val id1 = dao.upsert(Platform(0, rommId = 10, slug = "snes", fsSlug = "snes", name = "SNES", displayName = "SNES", romCount = 5))
        val id2 = dao.upsert(Platform(0, rommId = 10, slug = "snes", fsSlug = "snes", name = "SNES", displayName = "Super Nintendo", romCount = 7))
        assertEquals(id1, id2)
        assertEquals("Super Nintendo", dao.getById(id1)?.displayName)
        assertEquals(7, dao.getById(id1)?.romCount)
        db.close()
    }

    @Test
    fun platformOverrideColumnsRoundTripAndSurviveResync() {
        val db = newDb()
        val dao = PlatformDao(db)
        val id = dao.upsert(Platform(0, rommId = 20, slug = "psx", fsSlug = "psx", name = "PSX", displayName = "PlayStation"))

        dao.setCustomRomPath(id, "/roms/psx")
        dao.setCustomSavesPath(id, "/saves/psx")
        dao.setCustomStatesPath(id, "/states/psx")
        dao.setPreferredExtension(id, "chd")

        dao.getById(id)!!.let { p ->
            assertEquals("/roms/psx", p.customRomPath)
            assertEquals("/saves/psx", p.customSavesPath)
            assertEquals("/states/psx", p.customStatesPath)
            assertEquals("chd", p.preferredExtension)
        }

        // A re-sync (upsert on the same rommId) must not wipe the user's local-only overrides.
        dao.upsert(Platform(0, rommId = 20, slug = "psx", fsSlug = "psx", name = "PSX", displayName = "Sony PlayStation", romCount = 42))
        dao.getById(id)!!.let { p ->
            assertEquals("Sony PlayStation", p.displayName)
            assertEquals(42, p.romCount)
            assertEquals("/roms/psx", p.customRomPath)
            assertEquals("/saves/psx", p.customSavesPath)
            assertEquals("/states/psx", p.customStatesPath)
            assertEquals("chd", p.preferredExtension)
        }
        db.close()
    }

    @Test
    fun gameUpsertAndSearchRoundTrip() {
        val db = newDb()
        val platformDao = PlatformDao(db)
        val gameDao = GameDao(db)
        val pid = platformDao.upsert(Platform(0, rommId = 1, slug = "n64", fsSlug = "n64", name = "N64", displayName = "Nintendo 64"))

        val title = "The Legend of Zelda: Ocarina of Time"
        gameDao.upsertByRommId(
            Game(
                rommId = 100,
                platformId = pid,
                platformSlug = "n64",
                title = title,
                sortTitle = TextUtils.sortTitle(title),
                searchTitle = TextUtils.normalizeSearch(title),
            ),
        )

        val byRomm = gameDao.getByRommId(100)
        assertNotNull(byRomm)
        assertEquals(title, byRomm.title)

        assertTrue(gameDao.search("ocarina").any { it.rommId == 100L })
        assertTrue(gameDao.getByPlatform(pid).isNotEmpty())
        db.close()
    }

    @Test
    fun gameCustomSavesPathSurvivesResync() {
        val db = newDb()
        val platformDao = PlatformDao(db)
        val gameDao = GameDao(db)
        val pid = platformDao.upsert(Platform(0, rommId = 5, slug = "ps2", fsSlug = "ps2", name = "PS2", displayName = "PlayStation 2"))
        val id = gameDao.upsertByRommId(Game(rommId = 500, platformId = pid, platformSlug = "ps2", title = "ICO", sortTitle = "ico", searchTitle = "ico"))

        gameDao.setCustomSavesPath(id, "/saves/ico")
        assertEquals("/saves/ico", gameDao.getById(id)?.customSavesPath)

        // A metadata re-sync (upsert on the same rommId) must not wipe the local save-path override.
        gameDao.upsertByRommId(Game(rommId = 500, platformId = pid, platformSlug = "ps2", title = "ICO (USA)", sortTitle = "ico usa", searchTitle = "ico usa"))
        gameDao.getById(id)!!.let {
            assertEquals("ICO (USA)", it.title)
            assertEquals("/saves/ico", it.customSavesPath)
        }
        db.close()
    }

    @Test
    fun rommIdsForPlatformTracksUpserts() {
        val db = newDb()
        val platformDao = PlatformDao(db)
        val gameDao = GameDao(db)
        val pid = platformDao.upsert(Platform(0, rommId = 2, slug = "gb", fsSlug = "gb", name = "GB", displayName = "Game Boy"))
        val otherPid = platformDao.upsert(Platform(0, rommId = 3, slug = "gba", fsSlug = "gba", name = "GBA", displayName = "Game Boy Advance"))

        gameDao.upsertByRommId(Game(rommId = 200, platformId = pid, platformSlug = "gb", title = "Tetris", sortTitle = "tetris", searchTitle = "tetris"))
        gameDao.upsertByRommId(Game(rommId = 201, platformId = pid, platformSlug = "gb", title = "Dr. Mario", sortTitle = "dr. mario", searchTitle = "dr mario"))
        gameDao.upsertByRommId(Game(rommId = 300, platformId = otherPid, platformSlug = "gba", title = "Metroid Fusion", sortTitle = "metroid fusion", searchTitle = "metroid fusion"))

        assertEquals(setOf(200L, 201L), gameDao.getRommIdsForPlatform(pid))

        // Re-upserting an existing game must not duplicate its rommId.
        gameDao.upsertByRommId(Game(rommId = 200, platformId = pid, platformSlug = "gb", title = "Tetris", sortTitle = "tetris", searchTitle = "tetris"))
        assertEquals(setOf(200L, 201L), gameDao.getRommIdsForPlatform(pid))
        db.close()
    }

    @Test
    fun deleteByRommIdsRemovesOnlyTheGivenGames() {
        val db = newDb()
        val platformDao = PlatformDao(db)
        val gameDao = GameDao(db)
        val pid = platformDao.upsert(Platform(0, rommId = 2, slug = "gb", fsSlug = "gb", name = "GB", displayName = "Game Boy"))

        gameDao.upsertByRommId(Game(rommId = 200, platformId = pid, platformSlug = "gb", title = "Tetris", sortTitle = "tetris", searchTitle = "tetris"))
        gameDao.upsertByRommId(Game(rommId = 201, platformId = pid, platformSlug = "gb", title = "Dr. Mario", sortTitle = "dr. mario", searchTitle = "dr mario"))
        gameDao.upsertByRommId(Game(rommId = 202, platformId = pid, platformSlug = "gb", title = "Kirby", sortTitle = "kirby", searchTitle = "kirby"))

        // Prune the two that were "removed on the server", mirroring the sync path (local minus server set).
        val serverIds = setOf(201L)
        val orphans = (gameDao.getRommIdsForPlatform(pid) - serverIds).toList()
        assertEquals(2, gameDao.deleteByRommIds(orphans))

        assertEquals(setOf(201L), gameDao.getRommIdsForPlatform(pid))
        assertNull(gameDao.getByRommId(200))
        assertNotNull(gameDao.getByRommId(201))
        assertEquals(0, gameDao.deleteByRommIds(emptyList()))
        db.close()
    }

    @Test
    fun deleteByPlatformOnlyRemovesThatPlatform() {
        val db = newDb()
        val platformDao = PlatformDao(db)
        val gameDao = GameDao(db)
        val pid = platformDao.upsert(Platform(0, rommId = 2, slug = "gb", fsSlug = "gb", name = "GB", displayName = "Game Boy"))
        val otherPid = platformDao.upsert(Platform(0, rommId = 3, slug = "gba", fsSlug = "gba", name = "GBA", displayName = "Game Boy Advance"))
        gameDao.upsertByRommId(Game(rommId = 200, platformId = pid, platformSlug = "gb", title = "Tetris", sortTitle = "tetris", searchTitle = "tetris"))
        gameDao.upsertByRommId(Game(rommId = 300, platformId = otherPid, platformSlug = "gba", title = "Metroid Fusion", sortTitle = "metroid fusion", searchTitle = "metroid fusion"))

        val removed = gameDao.deleteByPlatform(pid)

        assertEquals(1, removed)
        assertNull(gameDao.getByRommId(200))
        assertEquals(0, gameDao.countByPlatform(pid))
        assertNotNull(gameDao.getByRommId(300))
        db.close()
    }

    private fun game(rommId: Long, platformId: Long, slug: String, downloaded: Boolean = false) = Game(
        rommId = rommId,
        platformId = platformId,
        platformSlug = slug,
        title = "Game $rommId",
        sortTitle = "game $rommId",
        searchTitle = "game $rommId",
        localPath = if (downloaded) "/roms/$slug/$rommId.rom" else null,
    )

    @Test
    fun deleteByPlatformKeepingCollectionMembersKeepsServerCollectionGames() {
        val db = newDb()
        val platformDao = PlatformDao(db)
        val gameDao = GameDao(db)
        val collectionDao = CollectionDao(db)
        val pid = platformDao.upsert(Platform(0, rommId = 2, slug = "gb", fsSlug = "gb", name = "GB", displayName = "Game Boy"))

        val memberId = gameDao.upsertByRommId(game(200, pid, "gb"))
        gameDao.upsertByRommId(game(201, pid, "gb")) // orphan — not in any collection
        collectionDao.upsert(Collection(rommId = 900, name = "Faves", type = CollectionType.USER, gameIds = listOf(memberId)))

        val removed = gameDao.deleteByPlatformKeepingCollectionMembers(pid)

        assertEquals(1, removed)
        assertNotNull(gameDao.getByRommId(200)) // kept — belongs to a USER collection
        assertNull(gameDao.getByRommId(201)) // removed — orphan
        // A game in a derived (genre) collection is NOT protected.
        db.close()
    }

    @Test
    fun deleteByPlatformKeepingCollectionMembersIgnoresDerivedCollections() {
        val db = newDb()
        val platformDao = PlatformDao(db)
        val gameDao = GameDao(db)
        val collectionDao = CollectionDao(db)
        val pid = platformDao.upsert(Platform(0, rommId = 2, slug = "gb", fsSlug = "gb", name = "GB", displayName = "Game Boy"))

        val gId = gameDao.upsertByRommId(game(200, pid, "gb"))
        // Derived genre collection membership must not shield a game from desync.
        collectionDao.upsert(Collection(rommId = null, name = "Puzzle", type = CollectionType.GENRE, gameIds = listOf(gId)))

        assertEquals(1, gameDao.deleteByPlatformKeepingCollectionMembers(pid))
        assertNull(gameDao.getByRommId(200))
        db.close()
    }

    @Test
    fun deleteUnsyncedUndownloadedGamesPrunesOnlyNonSyncedUndownloaded() {
        val db = newDb()
        val platformDao = PlatformDao(db)
        val gameDao = GameDao(db)
        val syncedPid = platformDao.upsert(Platform(0, rommId = 2, slug = "gb", fsSlug = "gb", name = "GB", displayName = "Game Boy"))
        val unsyncedPid = platformDao.upsert(Platform(0, rommId = 3, slug = "gba", fsSlug = "gba", name = "GBA", displayName = "Game Boy Advance"))
        platformDao.setSyncEnabled(unsyncedPid, false)

        gameDao.upsertByRommId(game(200, syncedPid, "gb")) // synced — keep
        gameDao.upsertByRommId(game(300, unsyncedPid, "gba")) // non-synced, undownloaded — prune
        gameDao.upsertByRommId(game(301, unsyncedPid, "gba", downloaded = true)) // non-synced, downloaded — keep

        assertEquals(1, gameDao.deleteUnsyncedUndownloadedGames())
        assertNotNull(gameDao.getByRommId(200))
        assertNull(gameDao.getByRommId(300))
        assertNotNull(gameDao.getByRommId(301))
        db.close()
    }

    @Test
    fun deleteUnsyncedOrphanGamesKeepsCollectionMembersAndDownloads() {
        val db = newDb()
        val platformDao = PlatformDao(db)
        val gameDao = GameDao(db)
        val collectionDao = CollectionDao(db)
        val syncedPid = platformDao.upsert(Platform(0, rommId = 2, slug = "gb", fsSlug = "gb", name = "GB", displayName = "Game Boy"))
        val unsyncedPid = platformDao.upsert(Platform(0, rommId = 3, slug = "gba", fsSlug = "gba", name = "GBA", displayName = "Game Boy Advance"))
        platformDao.setSyncEnabled(unsyncedPid, false)

        val memberId = gameDao.upsertByRommId(game(300, unsyncedPid, "gba")) // in collection — keep
        gameDao.upsertByRommId(game(301, unsyncedPid, "gba")) // orphan, undownloaded — prune
        gameDao.upsertByRommId(game(302, unsyncedPid, "gba", downloaded = true)) // orphan but downloaded — keep
        gameDao.upsertByRommId(game(200, syncedPid, "gb")) // synced, orphan — keep (platform synced)
        collectionDao.upsert(Collection(rommId = 900, name = "Faves", type = CollectionType.USER, gameIds = listOf(memberId)))

        assertEquals(1, gameDao.deleteUnsyncedOrphanGames())
        assertNotNull(gameDao.getByRommId(300))
        assertNull(gameDao.getByRommId(301))
        assertNotNull(gameDao.getByRommId(302))
        assertNotNull(gameDao.getByRommId(200))
        db.close()
    }
}
