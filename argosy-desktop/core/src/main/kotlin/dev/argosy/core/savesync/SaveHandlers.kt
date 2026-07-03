package dev.argosy.core.savesync

import dev.argosy.core.model.Emulator
import dev.argosy.core.model.EmulatorKind
import dev.argosy.core.model.Game
import java.io.File

/** A save file discovered on disk for a game. */
data class LocalSave(
    val file: File,
    val emulator: String?,
    val slot: String? = null,
)

/**
 * Resolves where an emulator stores a game's save files. Pluggable per emulator,
 * mirroring Argosy's PlatformSaveHandlerRegistry but for desktop paths.
 */
interface SaveHandler {
    fun handles(emulator: Emulator): Boolean
    fun findSaves(game: Game, emulator: Emulator): List<LocalSave>
    /** Directory where a downloaded save should be written for this emulator. */
    fun targetDir(game: Game, emulator: Emulator): File?
}

/** RetroArch: saves/ and states/ dirs, files named after the ROM. */
class RetroArchSaveHandler : SaveHandler {
    override fun handles(emulator: Emulator) = emulator.kind == EmulatorKind.RETROARCH

    override fun findSaves(game: Game, emulator: Emulator): List<LocalSave> {
        val dir = emulator.savesDir?.let(::File) ?: return emptyList()
        if (!dir.isDirectory) return emptyList()
        val base = game.fileName.substringBeforeLast('.')
        return dir.listFiles { f ->
            f.isFile && (f.name.startsWith(base) && (f.extension == "srm" || f.extension == "sav" || f.extension.startsWith("rt")))
        }?.map { LocalSave(it, "retroarch") } ?: emptyList()
    }

    override fun targetDir(game: Game, emulator: Emulator): File? = emulator.savesDir?.let(::File)?.apply { mkdirs() }
}

/** Standalone emulators: probe a per-emulator memcards/saves directory. */
class StandaloneSaveHandler : SaveHandler {
    override fun handles(emulator: Emulator) = emulator.kind == EmulatorKind.STANDALONE

    override fun findSaves(game: Game, emulator: Emulator): List<LocalSave> {
        val dir = savesDirFor(emulator) ?: return emptyList()
        if (!dir.isDirectory) return emptyList()
        return dir.listFiles { f -> f.isFile }?.map { LocalSave(it, emulator.id) } ?: emptyList()
    }

    override fun targetDir(game: Game, emulator: Emulator): File? = savesDirFor(emulator)?.apply { mkdirs() }

    private fun savesDirFor(emulator: Emulator): File? {
        emulator.savesDir?.let { return File(it) }
        val installDir = File(emulator.executablePath).parentFile ?: return null
        // Common per-emulator save locations relative to the executable.
        return when (emulator.id) {
            "pcsx2" -> File(installDir, "memcards")
            "duckstation" -> File(installDir, "memcards")
            "ppsspp" -> File(installDir, "memstick/PSP/SAVEDATA")
            "dolphin" -> File(installDir, "User/GC")
            else -> File(installDir, "saves").takeIf { it.isDirectory }
        }
    }
}
