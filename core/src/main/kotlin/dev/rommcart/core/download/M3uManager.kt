package dev.rommcart.core.download

import java.io.File

/**
 * Generates local .m3u playlists for multi-disc games once all discs are present,
 * mirroring Argosy's M3uManager (psx/saturn/dreamcast and similar).
 */
object M3uManager {
    private val M3U_PLATFORMS = setOf("psx", "ps1", "playstation", "saturn", "dreamcast", "dc", "segacd", "pcenginecd", "pcecd")

    fun needsM3u(platformSlug: String): Boolean =
        M3U_PLATFORMS.any { platformSlug.contains(it, ignoreCase = true) }

    /**
     * Writes an .m3u listing [discFiles] (relative names) into [gameDir].
     * Returns the m3u file, or null if fewer than 2 discs.
     */
    fun generate(gameDir: File, baseName: String, discFiles: List<File>): File? {
        if (discFiles.size < 2) return null
        val sorted = discFiles.sortedBy { it.name.lowercase() }
        val m3u = File(gameDir, "$baseName.m3u")
        m3u.writeText(sorted.joinToString("\n") { it.name })
        return m3u
    }
}
