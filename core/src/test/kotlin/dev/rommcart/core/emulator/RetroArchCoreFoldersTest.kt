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
        // Real configs list sort_savefiles_by_content_enable alphabetically ahead of
        // sort_savefiles_enable, so the old prefix match read the wrong one. RetroArchConfig keys on
        // the whole graph run, which is what makes these distinct.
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

    // --- the save-root ladder -------------------------------------------------------------------

    @Test
    fun savefileDirectoryFromTheConfigBeatsThePlatformDefault() {
        // The bug this fixes: a user who set a custom save path in RetroArch had every save missed,
        // because detection hardcoded <installDir>/saves and never read the key.
        val (root, cores) = installRoot()
        writeCfg(File(root, "retroarch.cfg"), """savefile_directory = "/mnt/my-saves"""")

        assertEquals(File("/mnt/my-saves"), RetroArchCoreFolders.saveRoot(cores, root, SaveKind.SAVE))
    }

    @Test
    fun unsetSavefileDirectoryFallsBackToThePlatformDefault() {
        // The stock case, and the one no config can answer — this is the behaviour that must not change.
        val (root, cores) = installRoot()
        writeCfg(File(root, "retroarch.cfg"), """savefile_directory = "default"""")

        assertEquals(File(root, "saves"), RetroArchCoreFolders.saveRoot(cores, root, SaveKind.SAVE))
        assertEquals(File(root, "states"), RetroArchCoreFolders.saveRoot(cores, root, SaveKind.STATE))
    }

    @Test
    fun noConfigAtAllStillAnswersWithThePlatformDefault() {
        // Never return a computed path we aren't sure of: an unreadable config drops to what this app
        // did before it read configs at all, which is visible and harmless when wrong.
        val (root, cores) = installRoot()

        assertEquals(File(root, "saves"), RetroArchCoreFolders.saveRoot(cores, root, SaveKind.SAVE))
    }

    @Test
    fun appRelativeSaveDirResolvesAgainstTheExecutable() {
        // ":\saves" is the stock spelling on Windows portable — our primary platform's common case,
        // and the one emu-atlas returns unresolved because it cannot know which binary runs.
        val (root, cores) = installRoot()
        writeCfg(File(root, "retroarch.cfg"), """savefile_directory = ":\saves"""")
        val exe = File(root, "retroarch.exe").apply { writeText("") }

        assertEquals(
            File(root, "saves"),
            RetroArchCoreFolders.saveRoot(cores, root, SaveKind.SAVE, exe.absolutePath),
        )
    }

    @Test
    fun appRelativeSaveDirWithoutAnExecutableFallsBackRatherThanInventingAPath() {
        val (root, cores) = installRoot()
        writeCfg(File(root, "retroarch.cfg"), """savefile_directory = ":\saves"""")

        assertEquals(File(root, "saves"), RetroArchCoreFolders.saveRoot(cores, root, SaveKind.SAVE))
    }

    @Test
    fun savefilesInContentDirOverridesEveryPathKey() {
        val (root, cores) = installRoot()
        writeCfg(
            File(root, "retroarch.cfg"),
            """savefiles_in_content_dir = "true"""",
            """savefile_directory = "/mnt/ignored"""",
        )
        val content = File(root, "roms/snes").apply { mkdirs() }

        assertEquals(content, RetroArchCoreFolders.saveRoot(cores, root, SaveKind.SAVE, contentDir = content))
        // States have their own key, so the saves setting must not leak across.
        assertEquals(File(root, "states"), RetroArchCoreFolders.saveRoot(cores, root, SaveKind.STATE))
    }

    // --- the two sorting stages -----------------------------------------------------------------

    @Test
    fun contentComponentIsAppliedBeforeTheCoreComponent() {
        // RetroArch's order (runloop.c:8822-8841). Getting it backwards puts saves in
        // <root>/mGBA/Zelda instead of <root>/Zelda/mGBA.
        val (root, cores) = installRoot()
        writeCfg(
            File(root, "retroarch.cfg"),
            """sort_savefiles_by_content_enable = "true"""",
            """sort_savefiles_enable = "true"""",
        )
        val saves = File(root, "saves")

        assertEquals(
            File(File(saves, "Zelda"), "mGBA"),
            RetroArchCoreFolders.applySorting(saves, cores, SaveKind.SAVE, "Zelda", "mGBA"),
        )
    }

    @Test
    fun eachSortingStageIsAppliedOnlyWhenItsFlagIsOn() {
        val (root, cores) = installRoot()
        writeCfg(File(root, "retroarch.cfg"), """sort_savefiles_enable = "true"""")
        val saves = File(root, "saves")

        assertEquals(
            File(saves, "mGBA"),
            RetroArchCoreFolders.applySorting(saves, cores, SaveKind.SAVE, "Zelda", "mGBA"),
        )
    }

    @Test
    fun aSortingStageWhoseInputIsUnknownIsSkippedNotFilledWithAPlaceholder() {
        // A core whose .info was never downloaded has no corename. Appending "<library_name>" or the
        // raw core id would send the save to a folder RetroArch never uses.
        val (root, cores) = installRoot()
        writeCfg(File(root, "retroarch.cfg"), *sortOn)
        val saves = File(root, "saves")

        assertEquals(saves, RetroArchCoreFolders.applySorting(saves, cores, SaveKind.SAVE, null, null))
    }

    // --- freshness ------------------------------------------------------------------------------

    @Test
    fun editingTheConfigInvalidatesTheCachedLayout() {
        // These values drive writes. Serving a stale root after the user flips a setting mid-session
        // would land every subsequent save in the wrong folder until restart.
        val (root, cores) = installRoot()
        val cfg = File(root, "retroarch.cfg")
        writeCfg(cfg, """savefile_directory = "/mnt/first"""")
        assertEquals(File("/mnt/first"), RetroArchCoreFolders.saveRoot(cores, root, SaveKind.SAVE))

        writeCfg(cfg, """savefile_directory = "/mnt/second-and-longer"""")
        cfg.setLastModified(cfg.lastModified() + 2000)

        assertEquals(File("/mnt/second-and-longer"), RetroArchCoreFolders.saveRoot(cores, root, SaveKind.SAVE))
    }
}
