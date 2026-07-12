package dev.rommcart.core

import dev.rommcart.core.db.Database
import dev.rommcart.core.db.GameDao
import dev.rommcart.core.db.PlatformDao
import dev.rommcart.core.model.Game
import dev.rommcart.core.model.Platform
import dev.rommcart.core.util.TextUtils
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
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
    fun orphanDeletionRemovesDirtyRows() {
        val db = newDb()
        val platformDao = PlatformDao(db)
        val gameDao = GameDao(db)
        val pid = platformDao.upsert(Platform(0, rommId = 2, slug = "gb", fsSlug = "gb", name = "GB", displayName = "Game Boy"))
        gameDao.upsertByRommId(Game(rommId = 200, platformId = pid, platformSlug = "gb", title = "Tetris", sortTitle = "tetris", searchTitle = "tetris"))

        gameDao.markPlatformDirty(pid)
        // Re-sync only game 200 -> clears its dirty flag.
        gameDao.upsertByRommId(Game(rommId = 200, platformId = pid, platformSlug = "gb", title = "Tetris", sortTitle = "tetris", searchTitle = "tetris"))
        val removed = gameDao.deleteDirty(pid)
        assertEquals(0, removed)
        assertNotNull(gameDao.getByRommId(200))
        db.close()
    }
}
