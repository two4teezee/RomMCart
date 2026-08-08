package dev.rommcart.core.db

import dev.rommcart.core.model.Emulator
import dev.rommcart.core.model.EmulatorKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * The refresh rule for auto-detected directories, in both directions.
 *
 * It has to cut both ways or one of two failures follows: detection that never refreshes cannot deliver
 * a corrected resolution to anyone who already ran an older build, and detection that always refreshes
 * wipes the manual correction that is a user's only recourse when our resolution is wrong.
 */
class EmulatorDaoTest {

    private fun dao() = EmulatorDao(Database.openInMemory())

    private fun retroArch(saves: String, states: String = "$saves/../states") = Emulator(
        id = "retroarch",
        name = "RetroArch",
        executablePath = "/opt/RetroArch/retroarch",
        kind = EmulatorKind.RETROARCH,
        coresDir = "/opt/RetroArch/cores",
        savesDir = saves,
        statesDir = states,
        systemDir = "/opt/RetroArch/system",
    )

    @Test
    fun detectionRefreshesDirectoriesOnRowsTheUserNeverTouched() {
        // The upgrade path: a row written by an older detection that never read retroarch.cfg gets the
        // corrected resolution on the next scan, without the user removing and re-adding the emulator.
        val dao = dao()
        dao.upsertDetected(retroArch("/opt/RetroArch/saves"))
        dao.upsertDetected(retroArch("/mnt/my-saves"))

        val stored = assertNotNull(dao.getById("retroarch"))
        assertEquals("/mnt/my-saves", stored.savesDir)
        assertFalse(stored.dirsUserEdited)
    }

    @Test
    fun detectionLeavesHandCorrectedDirectoriesAlone() {
        val dao = dao()
        dao.upsertDetected(retroArch("/opt/RetroArch/saves"))
        dao.upsert(retroArch("/mnt/user-knows-best"))

        dao.upsertDetected(retroArch("/opt/RetroArch/saves"))

        val stored = assertNotNull(dao.getById("retroarch"))
        assertEquals("/mnt/user-knows-best", stored.savesDir)
        assertTrue(stored.dirsUserEdited)
    }

    @Test
    fun goingThroughTheManualPathMarksTheRowEvenWhenTheModelDoesNot() {
        // The flag is set by the write path, not carried on the model, so a caller cannot forget it and
        // have detection silently overwrite the correction on next boot.
        val dao = dao()
        dao.upsert(retroArch("/mnt/typed-by-hand").copy(dirsUserEdited = false))

        assertTrue(assertNotNull(dao.getById("retroarch")).dirsUserEdited)
    }

    @Test
    fun aScanThatResolvesNothingDoesNotBlankStoredDirectories() {
        // An emulator whose config is temporarily unreadable must not lose the paths we already had.
        val dao = dao()
        dao.upsertDetected(retroArch("/mnt/my-saves"))
        dao.upsertDetected(
            retroArch("/mnt/my-saves").copy(savesDir = null, statesDir = null, systemDir = null, coresDir = null),
        )

        val stored = assertNotNull(dao.getById("retroarch"))
        assertEquals("/mnt/my-saves", stored.savesDir)
        assertEquals("/opt/RetroArch/system", stored.systemDir)
        assertEquals("/opt/RetroArch/cores", stored.coresDir)
    }

    @Test
    fun detectionStillRefreshesIdentityFieldsOnAHandCorrectedRow() {
        // Only the directories are the user's word. An emulator reinstalled elsewhere must still have
        // its executable path corrected, or launching breaks.
        val dao = dao()
        dao.upsert(retroArch("/mnt/user-knows-best"))
        dao.upsertDetected(
            retroArch("/opt/RetroArch/saves").copy(executablePath = "/new/location/retroarch"),
        )

        val stored = assertNotNull(dao.getById("retroarch"))
        assertEquals("/new/location/retroarch", stored.executablePath)
        assertEquals("/mnt/user-knows-best", stored.savesDir)
    }
}
