package dev.rommcart.core.savesync

import dev.rommcart.core.util.AppPaths
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Resolves a game's PlayStation serial (e.g. "SLUS-00681") from DuckStation's own game-list cache.
 * DuckStation names save states by serial (`<serial>_<slot>.sav`) rather than by ROM filename, so
 * without this mapping we can't attribute a state file to a game. Memory cards, by contrast, are
 * named by title and match directly.
 *
 * `gamelist.cache` is a binary cache that stores, in sequence, each scanned ROM's serial followed
 * by its file path. We extract printable strings and pair every serial-shaped token with the next
 * path token, keying by a normalized basename so RomM's filename can be matched against DuckStation's.
 */
object DuckStationCatalog {
    private val serialPattern = Regex("^[A-Z]{3,4}-\\d{3,5}$")
    private val cacheByPath = ConcurrentHashMap<String, Map<String, String>>()

    /** The serial for [romFileName], or null if DuckStation hasn't catalogued it. */
    fun serialFor(romFileName: String): String? {
        val cacheFile = gamelistCache() ?: return null
        val map = cacheByPath.getOrPut(cacheFile.absolutePath) { parse(cacheFile) }
        return map[normalize(romFileName)]
    }

    private fun gamelistCache(): File? {
        val home = File(System.getProperty("user.home"))
        val candidates = when {
            AppPaths.isMac -> listOf(File(home, "Library/Application Support/DuckStation/cache/gamelist.cache"))
            AppPaths.isWindows -> listOf(File(System.getenv("APPDATA") ?: home.path, "DuckStation/cache/gamelist.cache"))
            else -> listOf(
                File(home, ".local/share/duckstation/cache/gamelist.cache"),
                File(home, ".config/duckstation/cache/gamelist.cache"),
            )
        }
        return candidates.firstOrNull { it.isFile }
    }

    /** Maps normalized ROM basename -> serial by pairing each serial token with the path that follows it. */
    private fun parse(cache: File): Map<String, String> = runCatching {
        val strings = printableStrings(cache.readBytes())
        val result = HashMap<String, String>()
        var pendingSerial: String? = null
        for (s in strings) {
            when {
                serialPattern.matches(s) -> pendingSerial = s
                pendingSerial != null && looksLikePath(s) -> {
                    result[normalize(File(s).name)] = pendingSerial
                    pendingSerial = null
                }
            }
        }
        result
    }.getOrDefault(emptyMap())

    private fun looksLikePath(s: String): Boolean =
        (s.contains('/') || s.contains('\\')) && s.substringAfterLast('.').length in 2..4

    /** Runs of printable ASCII, length >= 4 — enough to isolate serials and paths from the binary cache. */
    private fun printableStrings(bytes: ByteArray): List<String> {
        val out = ArrayList<String>()
        val sb = StringBuilder()
        for (b in bytes) {
            val c = b.toInt()
            if (c in 0x20..0x7E) {
                sb.append(c.toChar())
            } else {
                if (sb.length >= 4) out.add(sb.toString())
                sb.setLength(0)
            }
        }
        if (sb.length >= 4) out.add(sb.toString())
        return out
    }

    /** Reduces a filename to alphanumerics for tolerant matching (spaces vs underscores, punctuation). */
    private fun normalize(name: String): String =
        name.substringBeforeLast('.').lowercase().filter { it.isLetterOrDigit() }
}
