package dev.rommcart.core.emulator.atlas

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Guards the vendored emu-atlas data. `scripts/sync_atlas_data.py` refreshes those files from upstream
 * and the sync workflow runs this suite before opening its PR, so these assertions are what stops a
 * breaking upstream change from being merged as a routine data bump.
 */
class AtlasDataTest {

    @Test
    fun firmwareTableLoadsAtTheSchemaThisBuildReads() {
        // Fail-closed: a table that silently failed to load looks exactly like one that verifies nothing.
        assertEquals(388, AtlasData.firmwareCount)
    }

    @Test
    fun ruleCardsLoad() {
        assertEquals(3, AtlasData.ruleCardCount)
    }

    @Test
    fun knownFirmwareResolvesItsPublishedIdentity() {
        val scph = assertNotNull(AtlasData.firmwareIdentity("scph5501.bin"))
        assertNotNull(scph.md5)
        assertNotNull(scph.sha1)
        assertTrue(scph.size!! > 0)
        assertTrue(scph.isComparable)
    }

    @Test
    fun aFileWithASubdirectoryEntryResolvesFromItsBareName() {
        // The table keys some entries the way the declaring core asks for them ("dc/naomi.zip"), but a
        // client holding the file knows its name, not the subfolder the core wants it in.
        assertNotNull(AtlasData.firmwareIdentity("dc/naomi.zip"))
        assertNotNull(AtlasData.firmwareIdentity("naomi.zip"))
    }

    @Test
    fun unknownFirmwareNameHasNoIdentity() {
        assertNull(AtlasData.firmwareIdentity("definitely_not_a_bios.bin"))
    }

    @Test
    fun containerFormatsAreMarkedNonComparable() {
        // A romset zip's whole-file hash changes with romset version and merge mode while the file stays
        // correct, so comparing it would flag good files as corrupt. neogeo.zip is the case that matters:
        // it is mandatory, and a false "corrupt" verdict on it is worse than no verdict.
        assertFalse(assertNotNull(AtlasData.firmwareIdentity("neogeo.zip")).isComparable)
        assertFalse(assertNotNull(AtlasData.firmwareIdentity("ecwolf.pk3")).isComparable)
        assertTrue(assertNotNull(AtlasData.firmwareIdentity("scph5501.bin")).isComparable)
    }

    @Test
    fun identitiesAreReachableByTheirBytes() {
        val scph = assertNotNull(AtlasData.firmwareIdentity("scph5501.bin"))
        val byBytes = AtlasData.firmwareByMd5(scph.md5!!)
        assertTrue(byBytes.any { it.fileName == "scph5501.bin" })
        // Lookup must not be case-sensitive on the hex digest a caller happens to have.
        assertEquals(byBytes, AtlasData.firmwareByMd5(scph.md5!!.uppercase()))
    }

    // --- rule cards ------------------------------------------------------------------------------

    @Test
    fun ruleCardMatchesEveryNameItClaimsNotJustTheCoreId() {
        val card = assertNotNull(AtlasData.ruleCardFor("flycast"))
        assertEquals("flycast", card.coreId)
        // The card lists its .so basename and the display library_name the core binary reports.
        assertNotNull(AtlasData.ruleCardFor("flycast_libretro.so"))
        assertNotNull(AtlasData.ruleCardFor("Flycast"))
    }

    @Test
    fun ruleCardNamesTheLiveOptionThatGovernsItRatherThanItsValue() {
        // The boundary that keeps this from being a stale path list: the card says which key decides,
        // the current value is always read off the machine.
        val card = assertNotNull(AtlasData.ruleCardFor("flycast"))
        assertEquals("reicast_per_content_vmus", card.governingOptionKey)
        assertEquals("disabled", card.governingOptionDefault)
        assertTrue(card.modes.containsKey("disabled"))
    }

    @Test
    fun coresWithTheStandardRuleHaveNoCard() {
        assertNull(AtlasData.ruleCardFor("snes9x"))
        assertNull(AtlasData.ruleCardFor(null))
    }

    @Test
    fun fileSetsWithAFillableHoleResolveAndOnesWithoutStayUnknown() {
        val card = assertNotNull(AtlasData.ruleCardFor("flycast"))
        // "disabled" declares literal names — nothing to fill.
        val fixed = assertNotNull(AtlasData.resolveFiles(card.modes.getValue("disabled"), "Zelda"))
        assertTrue(fixed.contains("dc_nvmem.bin"))

        // "All VMUs" keys off <save_id>, a serial the emulator reads out of the ROM itself. We cannot
        // fill it, and a guessed save filename is a save silently not synced — so: unknown, not a guess.
        assertNull(AtlasData.resolveFiles(card.modes.getValue("All VMUs"), "Zelda"))
    }
}
