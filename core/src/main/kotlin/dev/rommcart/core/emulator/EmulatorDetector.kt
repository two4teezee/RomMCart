package dev.rommcart.core.emulator

import dev.rommcart.core.db.EmulatorDao
import dev.rommcart.core.model.Emulator
import dev.rommcart.core.model.EmulatorKind
import dev.rommcart.core.model.SaveKind
import dev.rommcart.core.util.AppPaths
import java.io.File

/**
 * Detects installed emulators on this machine. Windows-first: scans Program
 * Files, LocalAppData, common portable roots, and PATH. macOS/Linux use PATH +
 * conventional locations.
 */
class EmulatorDetector(private val emulatorDao: EmulatorDao) {

    /** Scans for known emulators and upserts any found. Returns the found list. */
    fun detectAndStore(): List<Emulator> {
        val found = detect()
        // upsertDetected (not upsert): never clobbers a user's manual path corrections made via the
        // edit dialog — this runs on every app boot, not just an explicit Rescan click.
        found.forEach { emulatorDao.upsertDetected(it) }
        return emulatorDao.getAll()
    }

    fun detect(): List<Emulator> {
        val roots = searchRoots()
        val results = mutableListOf<Emulator>()
        for (known in EmulatorRegistry.KNOWN) {
            val exe = locate(known, roots) ?: continue
            results += toEmulator(known, exe)
        }
        return results
    }

    private fun toEmulator(known: EmulatorRegistry.KnownEmulator, exe: File): Emulator {
        val installDir = exe.parentFile
        val isMacBundle = AppPaths.isMac && MacAppBundle.isBundle(exe.absolutePath)
        // RetroArch.app on macOS doesn't keep cores/saves/states inside the (often read-only,
        // notarized) bundle — real installs put them under ~/Library/Application Support and
        // ~/Documents instead. See MacAppBundle for how this was confirmed.
        val coresDir = when {
            !known.isRetroArch -> null
            isMacBundle -> MacAppBundle.retroArchSupportDir().resolve("cores").absolutePath
            else -> findCoresDir(installDir)?.absolutePath
        }
        val macDocs = if (isMacBundle) MacAppBundle.retroArchDocumentsDir() else null
        // The root RetroArch's own platform defaults hang off: the .app bundle on macOS (whose data lives
        // outside it), otherwise the folder holding the executable.
        val installRoot = if (isMacBundle) exe else installDir

        // For RetroArch these come from the user's real retroarch.cfg where it sets them, falling back to
        // the platform default when it doesn't — which is the stock case, and the one no config can answer.
        // Standalone emulators get a best-effort default too (see StandaloneSaveConventions), so newly
        // auto-detected entries have an editable starting point in Settings rather than silently relying
        // on a lazily-computed fallback the user never sees.
        fun retroArchDir(kind: SaveKind, fallbackLeaf: String): String =
            RetroArchCoreFolders.saveRoot(coresDir, installRoot, kind, exe.absolutePath)?.absolutePath
                ?: (macDocs?.resolve(fallbackLeaf) ?: File(installDir, fallbackLeaf)).absolutePath

        val savesDir = if (known.isRetroArch) {
            retroArchDir(SaveKind.SAVE, "saves")
        } else {
            dev.rommcart.core.savesync.StandaloneSaveConventions.defaultSavesDir(known.id, installDir).absolutePath
        }
        val statesDir = if (known.isRetroArch) {
            retroArchDir(SaveKind.STATE, "states")
        } else {
            dev.rommcart.core.savesync.StandaloneSaveConventions.defaultStatesDir(known.id, installDir).absolutePath
        }
        val systemDir = if (known.isRetroArch) {
            RetroArchCoreFolders.layoutFor(coresDir, exe.absolutePath).systemDirectory
                ?: (macDocs?.resolve("system") ?: File(installDir, "system")).absolutePath
        } else {
            null
        }
        return Emulator(
            id = known.id,
            name = known.name,
            executablePath = exe.absolutePath,
            kind = if (known.isRetroArch) EmulatorKind.RETROARCH else EmulatorKind.STANDALONE,
            coresDir = coresDir,
            savesDir = savesDir,
            statesDir = statesDir,
            systemDir = systemDir,
        )
    }

    private fun findCoresDir(installDir: File): File? =
        listOf(File(installDir, "cores"), File(installDir, "core")).firstOrNull { it.isDirectory }

    private fun locate(known: EmulatorRegistry.KnownEmulator, roots: List<File>): File? {
        // 1. Direct install subdirs under known roots.
        for (root in roots) {
            for (sub in known.windowsInstallDirs) {
                val dir = File(root, sub)
                known.executables.forEach { exeName ->
                    val f = File(dir, exeName)
                    if (f.isFile) return f
                }
            }
            // 2. Executable directly under a root.
            known.executables.forEach { exeName ->
                val f = File(root, exeName)
                if (f.isFile) return f
            }
            // 3. macOS .app bundle directly under a root (e.g. /Applications/RetroArch.app). App
            // names conventionally match the emulator's display name.
            if (AppPaths.isMac) {
                val bundle = File(root, "${known.name}.app")
                if (MacAppBundle.isBundle(bundle.absolutePath)) return bundle
            }
        }
        // 4. PATH lookup.
        return known.executables.firstNotNullOfOrNull { onPath(it) }
    }

    private fun onPath(exeName: String): File? {
        val path = System.getenv("PATH") ?: return null
        val sep = if (AppPaths.isWindows) ";" else ":"
        return path.split(sep).map { File(it, exeName) }.firstOrNull { it.isFile }
    }

    private fun searchRoots(): List<File> {
        val roots = mutableListOf<File>()
        if (AppPaths.isWindows) {
            listOfNotNull(
                System.getenv("ProgramFiles"),
                System.getenv("ProgramFiles(x86)"),
                System.getenv("LOCALAPPDATA"),
                System.getenv("APPDATA"),
            ).forEach { roots += File(it) }
            // Common portable emulator roots.
            File.listRoots().forEach { drive ->
                listOf("Emulators", "Emulation", "Games\\Emulators", "RetroArch").forEach {
                    roots += File(drive, it)
                }
            }
            roots += File(System.getProperty("user.home"), "Emulators")
        } else if (AppPaths.isMac) {
            roots += File("/Applications")
            roots += File(System.getProperty("user.home"), "Applications")
            roots += File("/opt/homebrew/bin")
            roots += File("/usr/local/bin")
        } else {
            roots += File("/usr/bin")
            roots += File("/usr/local/bin")
            roots += File(System.getProperty("user.home"), ".local/bin")
            roots += File("/var/lib/flatpak/exports/bin")
            roots += File(System.getProperty("user.home"), ".var/app")
        }
        return roots.filter { it.exists() }.distinct()
    }
}
