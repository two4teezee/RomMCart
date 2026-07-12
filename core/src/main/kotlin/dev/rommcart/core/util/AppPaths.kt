package dev.rommcart.core.util

import java.io.File

/**
 * Resolves per-OS application data directories. Windows-first, with sensible
 * macOS/Linux fallbacks so the core stays portable.
 */
object AppPaths {
    private val os: String = System.getProperty("os.name").lowercase()

    val isWindows: Boolean get() = os.contains("win")
    val isMac: Boolean get() = os.contains("mac")

    /** Root for config + database, e.g. %APPDATA%\RomMCart on Windows. */
    val dataDir: File by lazy {
        val dir = when {
            isWindows -> File(System.getenv("APPDATA") ?: (System.getProperty("user.home") + "\\AppData\\Roaming"), "RomMCart")
            isMac -> File(System.getProperty("user.home"), "Library/Application Support/RomMCart")
            else -> File(
                System.getenv("XDG_DATA_HOME") ?: (System.getProperty("user.home") + "/.local/share"),
                "rommcart",
            )
        }
        dir.mkdirs()
        dir
    }

    /** Large cache data (images). */
    val cacheDir: File by lazy {
        val dir = when {
            isWindows -> File(System.getenv("LOCALAPPDATA") ?: dataDir.path, "RomMCart\\cache")
            isMac -> File(System.getProperty("user.home"), "Library/Caches/RomMCart")
            else -> File(
                System.getenv("XDG_CACHE_HOME") ?: (System.getProperty("user.home") + "/.cache"),
                "rommcart",
            )
        }
        dir.mkdirs()
        dir
    }

    val imageCacheDir: File get() = File(cacheDir, "images").apply { mkdirs() }
    val databaseFile: File get() = File(dataDir, "rommcart.db")
    val settingsFile: File get() = File(dataDir, "settings.json")
    val logFile: File get() = File(dataDir, "rommcart.log")

    /** Default ROM library location when the user has not chosen one. */
    val defaultRomsDir: File by lazy {
        File(System.getProperty("user.home"), if (isWindows) "RomMCart\\roms" else "RomMCart/roms")
    }

    val defaultBiosDir: File by lazy {
        File(System.getProperty("user.home"), if (isWindows) "RomMCart\\bios" else "RomMCart/bios")
    }
}

/** Makes a string safe for use as a file or directory name on all OSes. */
fun sanitizeFileName(name: String): String =
    name.replace(Regex("[\\\\/:*?\"<>|]"), "_").trim().trimEnd('.').ifBlank { "_" }
