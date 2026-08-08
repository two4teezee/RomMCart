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
 * RetroArch: saves/ and states/ dirs, files named after the ROM.
 *
 * Neither the root nor the leaf is fixed. The root is a user setting (`savefile_directory`, or the ROM's
 * own folder under `savefiles_in_content_dir`), and RetroArch can sort beneath it twice — first into a
 * folder named after the ROM's own directory (`sort_savefiles_by_content_enable`), then into one named
 * after the core's `corename`, not its libretro id (`sort_savefiles_enable`). [RetroArchCoreFolders]
 * resolves all of that off the real config.
 *
 * Writes go to exactly one directory; reads scan every candidate, because files written before a setting
 * was changed are still sitting where the old setting put them.
 */
class RetroArchSaveHandler : SaveHandler {
    override fun handles(emulator: Emulator) = emulator.kind == EmulatorKind.RETROARCH

    override fun findLocal(game: Game, emulator: Emulator, coreId: String?): List<LocalSave> {
        val base = game.fileName.substringBeforeLast('.')

        fun scan(kind: SaveKind, accept: (File) -> Boolean): List<LocalSave> =
            candidateDirs(game, emulator, kind, coreId)
                .filter { it.isDirectory }
                .flatMap { it.listFiles { f -> f.isFile && f.name.startsWith(base) && accept(f) }?.toList() ?: emptyList() }
                .distinctBy { it.absolutePath }
                .map { LocalSave(it, "retroarch", kind) }

        // Saves and states live in separate dirs, so within savesDir anything named after the ROM
        // that isn't a state or a screenshot is a save. This catches the many per-core SRAM
        // extensions (.srm, .sav, .rtc, .flash, .eep, .mcr, .dsv, .bkr, ...) without an allow-list
        // that silently drops formats it doesn't know about.
        val saves = scan(SaveKind.SAVE) { !it.name.contains(".state") && !isImage(it) }

        // RetroArch state files are named "<rom>.state", "<rom>.state1", "<rom>.state.auto", plus an
        // auto-captured ".state<N>.png" thumbnail sidecar we don't want counted as its own state.
        val states = scan(SaveKind.STATE) { it.name.contains(".state") && !isImage(it) }

        return saves + states
    }

    override fun targetDir(game: Game, emulator: Emulator, kind: SaveKind, coreId: String?): File? {
        val root = rootFor(game, emulator, kind) ?: return null
        return RetroArchCoreFolders.applySorting(
            root = root,
            coresDir = emulator.coresDir,
            kind = kind,
            contentDirName = contentDir(game)?.name,
            coreFolder = RetroArchCoreFolders.coreName(emulator.coresDir, coreId),
            executablePath = emulator.executablePath,
        ).apply { mkdirs() }
    }

    /**
     * The save/state root for this game.
     *
     * A configured [Emulator.savesDir]/[Emulator.statesDir] wins: it is either what detection resolved off
     * the config, or a path the user typed in Settings to correct us, and a manual correction is the only
     * recourse a user has for a layout we model wrongly. The one exception is `savefiles_in_content_dir`,
     * where the root genuinely is a property of the ROM rather than of the install and no stored column
     * could hold it.
     */
    private fun rootFor(game: Game, emulator: Emulator, kind: SaveKind): File? {
        val layout = RetroArchCoreFolders.layoutFor(emulator.coresDir, emulator.executablePath)
        if (layout.inContentDir(kind)) return contentDir(game)
        val configured = if (kind == SaveKind.STATE) emulator.statesDir else emulator.savesDir
        return configured?.let(::File)
    }

    /**
     * Every directory a save for this game could be sitting in, most-specific first — both sorting stages
     * applied, then each partial, then the bare root. A user who turned `sort_savefiles_enable` on last
     * week still has last month's saves lying flat.
     */
    private fun candidateDirs(game: Game, emulator: Emulator, kind: SaveKind, coreId: String?): List<File> {
        val roots = listOfNotNull(
            rootFor(game, emulator, kind),
            contentDir(game),
            (if (kind == SaveKind.STATE) emulator.statesDir else emulator.savesDir)?.let(::File),
        ).distinctBy { it.absolutePath }

        val contentName = contentDir(game)?.name
        val coreFolder = RetroArchCoreFolders.coreName(emulator.coresDir, coreId)
        return roots.flatMap { root ->
            listOfNotNull(
                contentName?.let { c -> coreFolder?.let { File(File(root, c), it) } },
                coreFolder?.let { File(root, it) },
                contentName?.let { File(root, it) },
                root,
            )
        }.distinctBy { it.absolutePath }
    }

    /** The ROM's own directory — what `savefiles_in_content_dir` and the content sort stage key off. */
    private fun contentDir(game: Game): File? =
        (game.localPath ?: game.m3uPath)?.let { File(it).parentFile }

    private fun isImage(f: File) = f.extension.lowercase() in setOf("png", "jpg", "jpeg")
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
