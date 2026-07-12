package dev.rommcart.core.savesync

import dev.rommcart.core.emulator.RetroArchCoreFolders
import dev.rommcart.core.model.Emulator
import dev.rommcart.core.model.EmulatorKind
import dev.rommcart.core.model.Game
import dev.rommcart.core.model.SaveKind
import java.io.File

/** A save or state file discovered on disk for a game. */
data class LocalSave(
    val file: File,
    val emulator: String?,
    val kind: SaveKind = SaveKind.SAVE,
    val slot: String? = null,
)

/**
 * Resolves where an emulator stores a game's save files and save-states — two distinct
 * directories/categories, matching RomM's own saves-vs-states split (see [SaveKind]).
 */
interface SaveHandler {
    fun handles(emulator: Emulator): Boolean

    /** Discovers both save and state files for [game]; each entry's [LocalSave.kind] says which. */
    fun findLocal(game: Game, emulator: Emulator, coreId: String? = null): List<LocalSave>

    /** Directory where a downloaded save/state should be written, per [kind]. */
    fun targetDir(game: Game, emulator: Emulator, kind: SaveKind, coreId: String? = null): File?
}

/**
 * RetroArch: saves/ and states/ dirs, files named after the ROM. RetroArch can additionally sort
 * these into a per-core subfolder (named after the core's `corename`, not its libretro id) — see
 * [RetroArchCoreFolders]. We scan both the subfolder and the flat root, since files saved before
 * that setting was enabled can still be sitting flat.
 */
class RetroArchSaveHandler : SaveHandler {
    override fun handles(emulator: Emulator) = emulator.kind == EmulatorKind.RETROARCH

    override fun findLocal(game: Game, emulator: Emulator, coreId: String?): List<LocalSave> {
        val base = game.fileName.substringBeforeLast('.')
        val coreFolder = RetroArchCoreFolders.coreName(emulator.coresDir, coreId)

        fun candidateDirs(root: String?): List<File> {
            val rootDir = root?.let(::File)?.takeIf { it.isDirectory } ?: return emptyList()
            val sub = coreFolder?.let { File(rootDir, it) }?.takeIf { it.isDirectory }
            return listOfNotNull(sub, rootDir)
        }

        // Saves and states live in separate dirs, so within savesDir anything named after the ROM
        // that isn't a state or a screenshot is a save. This catches the many per-core SRAM
        // extensions (.srm, .sav, .rtc, .flash, .eep, .mcr, .dsv, .bkr, ...) without an allow-list
        // that silently drops formats it doesn't know about.
        val saves = candidateDirs(emulator.savesDir).flatMap { dir ->
            dir.listFiles { f ->
                f.isFile && f.name.startsWith(base) &&
                    !f.name.contains(".state") &&
                    f.extension.lowercase() !in setOf("png", "jpg", "jpeg")
            }?.toList() ?: emptyList()
        }.map { LocalSave(it, "retroarch", SaveKind.SAVE) }

        // RetroArch state files are named "<rom>.state", "<rom>.state1", "<rom>.state.auto", plus an
        // auto-captured ".state<N>.png" thumbnail sidecar we don't want counted as its own state.
        val states = candidateDirs(emulator.statesDir).flatMap { dir ->
            dir.listFiles { f ->
                f.isFile && f.name.startsWith(base) && f.name.contains(".state") &&
                    f.extension.lowercase() !in setOf("png", "jpg", "jpeg")
            }?.toList() ?: emptyList()
        }.map { LocalSave(it, "retroarch", SaveKind.STATE) }

        return saves + states
    }

    override fun targetDir(game: Game, emulator: Emulator, kind: SaveKind, coreId: String?): File? {
        val dir = if (kind == SaveKind.STATE) emulator.statesDir else emulator.savesDir
        val root = dir?.let(::File) ?: return null
        val coreFolder = RetroArchCoreFolders.coreName(emulator.coresDir, coreId)
        val useSubfolder = coreFolder != null && RetroArchCoreFolders.sortByCoreEnabled(emulator.coresDir, kind)
        val target = if (useSubfolder) File(root, coreFolder) else root
        return target.apply { mkdirs() }
    }
}

/**
 * Standalone emulators: use the emulator's configured saves/states dir if set (via the Settings
 * edit dialog), otherwise fall back to [StandaloneSaveConventions]'s per-emulator best guess.
 */
class StandaloneSaveHandler : SaveHandler {
    override fun handles(emulator: Emulator) = emulator.kind == EmulatorKind.STANDALONE

    override fun findLocal(game: Game, emulator: Emulator, coreId: String?): List<LocalSave> {
        // Standalone folders are shared across games, so scope to files that reference this ROM.
        // Some emulators name files by the ROM title (DuckStation memory cards), others by an
        // internal serial (DuckStation save states, e.g. "SLUS-00681_1.sav") — match either.
        val base = game.fileName.substringBeforeLast('.')
        val serial = if (emulator.id == "duckstation") DuckStationCatalog.serialFor(game.fileName) else null
        fun belongsToGame(f: File): Boolean =
            f.isFile && (f.name.contains(base, ignoreCase = true) ||
                (serial != null && f.name.contains(serial, ignoreCase = true)))

        fun scan(dirs: List<File>, kind: SaveKind): List<LocalSave> =
            dirs.filter { it.isDirectory }
                .flatMap { it.listFiles { f -> belongsToGame(f) }?.toList() ?: emptyList() }
                .distinctBy { it.absolutePath }
                .map { LocalSave(it, emulator.id, kind) }

        return scan(savesDirsFor(emulator), SaveKind.SAVE) + scan(statesDirsFor(emulator), SaveKind.STATE)
    }

    override fun targetDir(game: Game, emulator: Emulator, kind: SaveKind, coreId: String?): File? {
        val dirs = if (kind == SaveKind.STATE) statesDirsFor(emulator) else savesDirsFor(emulator)
        // Write to an existing folder (the emulator's real data dir) over a stale/wrong configured
        // path; fall back to the OS convention if neither exists yet.
        return (dirs.firstOrNull { it.isDirectory } ?: dirs.lastOrNull())?.apply { mkdirs() }
    }

    /**
     * Candidate save dirs, most-specific first: the user's configured dir, then the OS convention.
     * Scanning both means a stale or wrong configured path self-heals to the correct default folder.
     */
    private fun savesDirsFor(emulator: Emulator): List<File> =
        candidateDirs(emulator, emulator.savesDir) { StandaloneSaveConventions.defaultSavesDir(it.id, installDir(it)) }

    private fun statesDirsFor(emulator: Emulator): List<File> =
        candidateDirs(emulator, emulator.statesDir) { StandaloneSaveConventions.defaultStatesDir(it.id, installDir(it)) }

    private fun candidateDirs(emulator: Emulator, configured: String?, convention: (Emulator) -> File): List<File> =
        listOfNotNull(configured?.let(::File), convention(emulator)).distinctBy { it.absolutePath }

    private fun installDir(emulator: Emulator): File =
        File(emulator.executablePath).parentFile ?: File(emulator.executablePath)
}
