package dev.rommcart.core.savesync

import dev.rommcart.core.db.Database
import dev.rommcart.core.db.SaveSyncDao
import dev.rommcart.core.model.SaveKind
import dev.rommcart.core.model.SaveSyncRecord
import dev.rommcart.core.model.SaveSyncStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SaveSyncDaoTombstoneTest {

    private fun newDb() = Database.openInMemory()

    private fun record(
        gameId: Long = 1,
        localPath: String? = "C:/saves/game.srm",
        status: SaveSyncStatus = SaveSyncStatus.SYNCED,
    ) = SaveSyncRecord(
        gameId = gameId,
        rommId = 100,
        emulator = "mgba",
        fileName = "game.srm",
        kind = SaveKind.SAVE,
        slot = "autosave",
        localPath = localPath,
        localHash = if (localPath == null) null else "LOCAL",
        localModified = if (localPath == null) 0 else 1_700_000_000_000,
        serverSaveId = 55,
        lastUploadedHash = "BASELINE",
        status = status,
    )

    @Test
    fun tombstoningPreservesTheSyncBaseline() {
        val db = newDb()
        val dao = SaveSyncDao(db)
        val id = dao.upsert(record())
        dao.upsert(record(localPath = null))

        val stored = dao.getByGame(1).single()
        assertEquals(id, stored.id, "tombstone must land on the same row, not create a new one")
        assertNull(stored.localPath)
        assertNull(stored.localHash)
        assertEquals("BASELINE", stored.lastUploadedHash)
        assertEquals(55L, stored.serverSaveId)
        db.close()
    }

    @Test
    fun tombstonesAreInvisibleToFileFacingQueries() {
        val db = newDb()
        val dao = SaveSyncDao(db)
        dao.upsert(record(gameId = 1, localPath = null))
        dao.upsert(record(gameId = 2))

        assertEquals(setOf(2L), dao.gameIdsWith(SaveKind.SAVE))
        db.close()
    }

    @Test
    fun tombstonedConflictsAreNotSurfacedForResolution() {
        val db = newDb()
        val dao = SaveSyncDao(db)
        dao.upsert(record(gameId = 1, localPath = null, status = SaveSyncStatus.CONFLICT))
        dao.upsert(record(gameId = 2, status = SaveSyncStatus.CONFLICT))

        val conflicts = dao.getConflicts()
        assertEquals(1, conflicts.size)
        assertEquals(2L, conflicts.single().gameId)
        db.close()
    }

    @Test
    fun aReturningFileRehydratesTheSameRowWithItsBaselineIntact() {
        val db = newDb()
        val dao = SaveSyncDao(db)
        val id = dao.upsert(record())
        dao.upsert(record(localPath = null))
        // scanLocal rebuilds from `existing`, so the baseline survives the round trip.
        val tombstone = dao.getByGame(1).single()
        dao.upsert(tombstone.copy(localPath = "C:/saves/game.srm", localHash = "LOCAL2", localModified = 1_700_000_001_000))

        val revived = dao.getByGame(1).single()
        assertEquals(id, revived.id)
        assertEquals("BASELINE", revived.lastUploadedHash)
        assertEquals("LOCAL2", revived.localHash)
        assertTrue(dao.gameIdsWith(SaveKind.SAVE).contains(1L))
        db.close()
    }
}
