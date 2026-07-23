package dev.rommcart.core.emulator

import dev.rommcart.core.db.EmulatorConfigDao
import dev.rommcart.core.db.EmulatorDao
import dev.rommcart.core.db.GameDao
import dev.rommcart.core.db.GameFileDao
import dev.rommcart.core.db.PlatformDao
import dev.rommcart.core.model.Emulator
import dev.rommcart.core.model.EmulatorKind
import dev.rommcart.core.model.Game
import java.io.File

sealed interface LaunchResult {
    data class Started(val process: Process, val game: Game) : LaunchResult
    data class NeedsDiscChoice(val game: Game, val discs: List<DiscOption>) : LaunchResult
    data class NeedsEmulator(val game: Game) : LaunchResult
    data class Error(val message: String) : LaunchResult
}

data class DiscOption(val gameFileId: Long, val label: String, val path: String)

/**
 * Resolves the right emulator + core for a game and launches it via ProcessBuilder.
 * Replaces Argosy's Intent-based launcher. Multi-disc games without an m3u return
 * [LaunchResult.NeedsDiscChoice] so the UI can present a picker.
 */
class GameLauncher(
    private val gameDao: GameDao,
    private val gameFileDao: GameFileDao,
    private val emulatorDao: EmulatorDao,
    private val configDao: EmulatorConfigDao,
    private val platformDao: PlatformDao,
) {
    /** Launches [game], optionally with an explicit disc file already chosen. */
    fun launch(game: Game, chosenDiscPath: String? = null): LaunchResult {
        val romPath = resolveRomPath(game, chosenDiscPath)
            ?: return LaunchResult.Error("Game is not downloaded")

        // Multi-disc without m3u and no explicit choice -> ask UI.
        if (chosenDiscPath == null && game.isMultiDisc && game.m3uPath == null) {
            val discs = gameFileDao.getByGame(game.id)
                .filter { it.localPath != null }
                .map { DiscOption(it.id, it.fileName, it.localPath!!) }
            if (discs.size > 1) return LaunchResult.NeedsDiscChoice(game, discs)
        }

        val config = configDao.getForGame(game.id) ?: configDao.getForPlatform(game.platformId)
        val emulator = config?.let { emulatorDao.getById(it.emulatorId) }
            ?: autoSelectEmulator(game.platformSlug)
            ?: return LaunchResult.NeedsEmulator(game)

        val command = buildCommand(emulator, config?.coreId, romPath, game.platformSlug, config?.customArgs)
            ?: return LaunchResult.Error("Could not build launch command for ${emulator.name}")

        return try {
            val process = ProcessBuilder(command)
                .directory(File(emulator.executablePath).parentFile)
                .redirectErrorStream(true)
                .start()
            LaunchResult.Started(process, game)
        } catch (e: Exception) {
            LaunchResult.Error("Failed to launch: ${e.message}")
        }
    }

    private fun resolveRomPath(game: Game, chosenDiscPath: String?): String? {
        if (chosenDiscPath != null) return chosenDiscPath
        game.m3uPath?.let { if (File(it).exists()) return it }
        game.localPath?.let { if (File(it).exists()) return it }
        // Fall back to an available disc, preferring one that matches the platform's preferred extension.
        val candidates = gameFileDao.getByGame(game.id).filter { it.localPath != null && File(it.localPath!!).exists() }
        val preferred = platformDao.getById(game.platformId)?.preferredExtension
            ?.takeIf { it.isNotBlank() }?.lowercase()?.removePrefix(".")
        if (preferred != null) {
            candidates.firstOrNull { File(it.localPath!!).extension.lowercase() == preferred }?.let { return it.localPath }
        }
        return candidates.firstOrNull()?.localPath
    }

    private fun autoSelectEmulator(platformSlug: String): Emulator? =
        EmulatorRegistry.autoSelect(platformSlug, emulatorDao.getAll())

    private fun buildCommand(
        emulator: Emulator,
        coreId: String?,
        romPath: String,
        platformSlug: String,
        customArgs: String?,
    ): List<String>? {
        val known = EmulatorRegistry.byId(emulator.id)
        // A macOS .app bundle can't be exec'd directly (it's a directory) — resolve to the real binary inside it.
        val exePath = if (MacAppBundle.isBundle(emulator.executablePath)) {
            MacAppBundle.resolveExecutable(emulator.executablePath) ?: emulator.executablePath
        } else {
            emulator.executablePath
        }
        val command = mutableListOf(exePath)

        if (emulator.kind == EmulatorKind.RETROARCH) {
            val corePath = resolveCorePath(emulator, coreId ?: EmulatorRegistry.defaultCore(platformSlug))
                ?: return null
            command += listOf("-L", corePath, romPath)
        } else {
            val template = known?.argsTemplate ?: "\"{rom}\""
            // Split template respecting the substituted rom path as a single arg.
            template.split(" ").forEach { token ->
                when {
                    token.contains("{rom}") -> command += romPath
                    token.contains("{core}") -> {}
                    token.isNotBlank() -> command += token.trim('"')
                }
            }
        }
        customArgs?.split(" ")?.filter { it.isNotBlank() }?.let { command += it }
        return command
    }

    /** Finds the libretro core .dll/.so/.dylib for [coreId] under the cores dir. */
    private fun resolveCorePath(emulator: Emulator, coreId: String?): String? {
        if (coreId == null) return null
        val coresDir = emulator.coresDir?.let(::File) ?: return null
        if (!coresDir.isDirectory) return null
        val ext = when {
            System.getProperty("os.name").lowercase().contains("win") -> "dll"
            System.getProperty("os.name").lowercase().contains("mac") -> "dylib"
            else -> "so"
        }
        // RetroArch cores are named e.g. "snes9x_libretro.dll".
        val exact = File(coresDir, "${coreId}_libretro.$ext")
        if (exact.isFile) return exact.absolutePath
        return coresDir.listFiles { f -> f.name.startsWith(coreId) && f.name.endsWith(".$ext") }
            ?.firstOrNull()?.absolutePath
    }

    /** Lists installed RetroArch cores (ids) for a given emulator, for UI pickers. */
    fun listInstalledCores(emulatorId: String): List<String> {
        val emu = emulatorDao.getById(emulatorId) ?: return emptyList()
        val dir = emu.coresDir?.let(::File) ?: return emptyList()
        if (!dir.isDirectory) return emptyList()
        return dir.listFiles { f -> f.name.endsWith("_libretro.dll") || f.name.endsWith("_libretro.so") || f.name.endsWith("_libretro.dylib") }
            ?.map { it.name.substringBefore("_libretro") }
            ?.sorted()
            ?: emptyList()
    }
}
