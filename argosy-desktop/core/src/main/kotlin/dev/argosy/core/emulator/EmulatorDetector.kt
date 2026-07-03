package dev.argosy.core.emulator

import dev.argosy.core.db.EmulatorDao
import dev.argosy.core.model.Emulator
import dev.argosy.core.model.EmulatorKind
import dev.argosy.core.util.AppPaths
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
        found.forEach { emulatorDao.upsert(it) }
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
        return Emulator(
            id = known.id,
            name = known.name,
            executablePath = exe.absolutePath,
            kind = if (known.isRetroArch) EmulatorKind.RETROARCH else EmulatorKind.STANDALONE,
            coresDir = if (known.isRetroArch) findCoresDir(installDir)?.absolutePath else null,
            savesDir = if (known.isRetroArch) File(installDir, "saves").absolutePath else null,
            statesDir = if (known.isRetroArch) File(installDir, "states").absolutePath else null,
            systemDir = if (known.isRetroArch) File(installDir, "system").absolutePath else null,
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
        }
        // 3. PATH lookup.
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
