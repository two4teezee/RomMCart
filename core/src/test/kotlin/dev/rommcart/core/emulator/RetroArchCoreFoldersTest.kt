package dev.rommcart.core.emulator

import dev.rommcart.core.model.SaveKind
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * [RetroArchCoreFolders] caches per `coresDir`, so every test builds its own throwaway install
 * root rather than sharing one — otherwise the first test's answer would be served to the rest.
 */
class RetroArchCoreFoldersTest {

    /** Creates an install root with `cores/`, returning its cores dir path (the API's entry point). */
    private fun installRoot(): Pair<File, String> {
        val root = Files.createTempDirectory("retroarch").toFile().apply { deleteOnExit() }
        val cores = File(root, "cores").apply { mkdirs() }
        return root to cores.absolutePath
    }

    private fun writeCfg(file: File, vararg lines: String) {
        file.parentFile.mkdirs()
        file.writeText(lines.joinToString("\n"))
    }

    private fun writeInfo(root: File, coreId: String, coreName: String) {
        File(root, "info").mkdirs()
        File(root, "info/${coreId}_libretro.info").writeText(
            """
            display_name = "$coreName (v1.0)"
            corename = "$coreName"
            categories = "Emulator"
            """.trimIndent(),
        )
    }

    private val sortOn = arrayOf(
        """sort_savefiles_enable = "true"""",
        """sort_savestates_enable = "true"""",
    )

    // --- config discovery: the three real install layouts -------------------------------------

    @Test
    fun findsConfigAtInstallRoot() {
        // Windows portable and Linux XDG both keep retroarch.cfg beside cores/.
        val (root, cores) = installRoot()
        writeCfg(File(root, "retroarch.cfg"), *sortOn)

        assertTrue(RetroArchCoreFolders.sortByCoreEnabled(cores, SaveKind.SAVE))
        assertTrue(RetroArchCoreFolders.sortByCoreEnabled(cores, SaveKind.STATE))
    }

    @Test
    fun findsConfigUnderConfigSubdir() {
        // macOS: ~/Library/Application Support/RetroArch/config/retroarch.cfg
        val (root, cores) = installRoot()
        writeCfg(File(root, "config/retroarch.cfg"), *sortOn)

        assertTrue(RetroArchCoreFolders.sortByCoreEnabled(cores, SaveKind.SAVE))
        assertTrue(RetroArchCoreFolders.sortByCoreEnabled(cores, SaveKind.STATE))
    }

    @Test
    fun configDirWithOnlyPerCoreOverridesDoesNotMaskRootConfig() {
        // The regression this guards: on Windows portable, config/ exists and is full of per-core
        // override configs, but the main retroarch.cfg is at the root. Probing for the config/
        // *directory* rather than the file inside it made sorting read as disabled.
        val (root, cores) = installRoot()
        File(root, "config/mGBA").mkdirs()
        File(root, "config/mGBA/mGBA.cfg").writeText("""video_scale = "3"""")
        writeCfg(File(root, "retroarch.cfg"), *sortOn)

        assertTrue(RetroArchCoreFolders.sortByCoreEnabled(cores, SaveKind.SAVE))
    }

    @Test
    fun rootConfigWinsWhenBothLayoutsPresent() {
        val (root, cores) = installRoot()
        writeCfg(File(root, "retroarch.cfg"), """sort_savefiles_enable = "true"""")
        writeCfg(File(root, "config/retroarch.cfg"), """sort_savefiles_enable = "false"""")

        assertTrue(RetroArchCoreFolders.sortByCoreEnabled(cores, SaveKind.SAVE))
    }

    @Test
    fun noConfigAnywhereDisablesSorting() {
        val (_, cores) = installRoot()
        assertFalse(RetroArchCoreFolders.sortByCoreEnabled(cores, SaveKind.SAVE))
    }

    @Test
    fun nullCoresDirDisablesSorting() {
        assertFalse(RetroArchCoreFolders.sortByCoreEnabled(null, SaveKind.SAVE))
    }

    // --- sort flags ---------------------------------------------------------------------------

    @Test
    fun sortingIsOffByDefaultWhenFlagsAreFalse() {
        // RetroArch ships both flags false, so per-core subfolders must never be assumed.
        val (root, cores) = installRoot()
        writeCfg(
            File(root, "retroarch.cfg"),
            """sort_savefiles_enable = "false"""",
            """sort_savestates_enable = "false"""",
        )

        assertFalse(RetroArchCoreFolders.sortByCoreEnabled(cores, SaveKind.SAVE))
        assertFalse(RetroArchCoreFolders.sortByCoreEnabled(cores, SaveKind.STATE))
    }

    @Test
    fun savesAndStatesFlagsAreReadIndependently() {
        val (root, cores) = installRoot()
        writeCfg(
            File(root, "retroarch.cfg"),
            """sort_savefiles_enable = "true"""",
            """sort_savestates_enable = "false"""",
        )

        assertTrue(RetroArchCoreFolders.sortByCoreEnabled(cores, SaveKind.SAVE))
        assertFalse(RetroArchCoreFolders.sortByCoreEnabled(cores, SaveKind.STATE))
    }

    @Test
    fun byContentFlagsAreNotMistakenForTheCoreSortFlags() {
        // Keys are matched by prefix, and real configs list sort_savefiles_by_content_enable
        // alphabetically ahead of sort_savefiles_enable — a looser match would read the wrong one.
        val (root, cores) = installRoot()
        writeCfg(
            File(root, "retroarch.cfg"),
            """sort_savefiles_by_content_enable = "true"""",
            """sort_savefiles_enable = "false"""",
            """sort_savestates_by_content_enable = "true"""",
            """sort_savestates_enable = "false"""",
        )

        assertFalse(RetroArchCoreFolders.sortByCoreEnabled(cores, SaveKind.SAVE))
        assertFalse(RetroArchCoreFolders.sortByCoreEnabled(cores, SaveKind.STATE))
    }

    @Test
    fun missingFlagDisablesSorting() {
        val (root, cores) = installRoot()
        writeCfg(File(root, "retroarch.cfg"), """video_fullscreen = "true"""")

        assertFalse(RetroArchCoreFolders.sortByCoreEnabled(cores, SaveKind.SAVE))
    }

    // --- corename resolution ------------------------------------------------------------------

    @Test
    fun coreNameIsTheInfoFilesCorenameNotTheCoreId() {
        // The whole point of the .info lookup: the folder RetroArch writes to is the corename,
        // which routinely differs from the libretro id in case and punctuation.
        val (root, cores) = installRoot()
        writeInfo(root, "mgba", "mGBA")
        writeInfo(root, "pcsx_rearmed", "PCSX-ReARMed")
        writeInfo(root, "mednafen_neopop", "Beetle NeoPop")

        assertEquals("mGBA", RetroArchCoreFolders.coreName(cores, "mgba"))
        assertEquals("PCSX-ReARMed", RetroArchCoreFolders.coreName(cores, "pcsx_rearmed"))
        assertEquals("Beetle NeoPop", RetroArchCoreFolders.coreName(cores, "mednafen_neopop"))
    }

    @Test
    fun coreNameFallsBackToInfoDirNestedUnderCores() {
        val (_, cores) = installRoot()
        File(cores, "info").mkdirs()
        File(cores, "info/snes9x_libretro.info").writeText("""corename = "Snes9x"""")

        assertEquals("Snes9x", RetroArchCoreFolders.coreName(cores, "snes9x"))
    }

    @Test
    fun coreNameIsNullWhenInfoFileIsAbsent() {
        // Common in practice — a platform's assigned core may simply not be downloaded yet.
        val (root, cores) = installRoot()
        writeInfo(root, "gambatte", "Gambatte")

        assertNull(RetroArchCoreFolders.coreName(cores, "melonds"))
    }

    @Test
    fun coreNameIsNullWithoutCoresDirOrCoreId() {
        val (root, cores) = installRoot()
        writeInfo(root, "gambatte", "Gambatte")

        assertNull(RetroArchCoreFolders.coreName(null, "gambatte"))
        assertNull(RetroArchCoreFolders.coreName(cores, null))
    }

    @Test
    fun coreNameIsNullWhenInfoFileOmitsCorename() {
        val (root, cores) = installRoot()
        File(root, "info").mkdirs()
        File(root, "info/gambatte_libretro.info").writeText("""display_name = "Nintendo - Game Boy"""")

        assertNull(RetroArchCoreFolders.coreName(cores, "gambatte"))
    }
}
