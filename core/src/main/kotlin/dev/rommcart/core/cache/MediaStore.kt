package dev.rommcart.core.cache

import dev.rommcart.core.api.RomMConnection
import dev.rommcart.core.prefs.SettingsStore
import dev.rommcart.core.util.sanitizeFileName
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest

/**
 * Fetches game media (screenshots, video thumbnails, manual) for the Media tab.
 *
 * Two roots under the image-cache folder:
 *  - [tempDir] holds transient copies used only for on-screen display. It's wiped on launch and on
 *    JVM shutdown, so viewing media never leaves anything behind ([clearTemp]).
 *  - [mediaDir] holds copies the user explicitly chose to keep ([saveToLibrary]) — the only
 *    permanent writes this class makes.
 *
 * Mirrors [ImageCache]'s conventions (hashed filenames, `api.downloadAsset`).
 */
class MediaStore(
    private val connection: RomMConnection,
    private val settings: SettingsStore,
) {
    private val root: File get() = File(settings.current.effectiveImageCacheDir).apply { mkdirs() }
    private val tempDir: File get() = File(root, "media-temp").apply { mkdirs() }
    private val mediaDir: File get() = File(root, "media").apply { mkdirs() }

    init {
        // Wipe any leftovers from a previous session up front, and again on a clean exit.
        clearTemp()
        Runtime.getRuntime().addShutdownHook(Thread { runCatching { clearTemp() } })
    }

    /**
     * Streams an asset to the transient display cache and returns the local file. Deterministic name
     * keyed by URL, so re-viewing reuses the same file rather than re-downloading. Null on failure.
     */
    suspend fun fetchToTemp(pathOrUrl: String): File? {
        val api = connection.api ?: return null
        val file = File(tempDir, hashName(pathOrUrl, extOf(pathOrUrl)))
        if (file.exists() && file.length() > 0) return file
        return runCatching { withContext(Dispatchers.IO) { api.downloadAsset(pathOrUrl, file); file } }
            .getOrNull()
            ?.takeIf { it.exists() && it.length() > 0 }
    }

    /**
     * Permanently saves an asset to `<imageCache>/media/<platformSlug>/<title>/<fileName>`. Reuses the
     * transient copy if it's already been fetched for display, otherwise downloads fresh. Null on failure.
     */
    suspend fun saveToLibrary(pathOrUrl: String, platformSlug: String, title: String, fileName: String): File? {
        val api = connection.api ?: return null
        val destDir = File(File(mediaDir, sanitizeFileName(platformSlug)), sanitizeFileName(title)).apply { mkdirs() }
        val dest = File(destDir, sanitizeFileName(fileName))
        return runCatching {
            withContext(Dispatchers.IO) {
                val cached = File(tempDir, hashName(pathOrUrl, extOf(pathOrUrl)))
                if (cached.exists() && cached.length() > 0) cached.copyTo(dest, overwrite = true) else api.downloadAsset(pathOrUrl, dest)
                dest
            }
        }.getOrNull()?.takeIf { it.exists() && it.length() > 0 }
    }

    /** The library folder for a given game's saved media. */
    private fun libraryDir(platformSlug: String, title: String): File =
        File(File(mediaDir, sanitizeFileName(platformSlug)), sanitizeFileName(title))

    /** The on-disk media folder for a game (for "reveal in file browser"). */
    fun libraryDirFor(platformSlug: String, title: String): File = libraryDir(platformSlug, title)

    /** True when [fileName] has already been saved to the library for this game. */
    fun isSaved(platformSlug: String, title: String, fileName: String): Boolean =
        savedFile(platformSlug, title, fileName) != null

    /** The saved media file for [fileName], or null if it isn't in the library. */
    fun savedFile(platformSlug: String, title: String, fileName: String): File? =
        File(libraryDir(platformSlug, title), sanitizeFileName(fileName)).takeIf { it.exists() && it.length() > 0 }

    /** All media files saved to the library for a game — used to display downloaded media offline. */
    fun savedFiles(platformSlug: String, title: String): List<File> =
        libraryDir(platformSlug, title).listFiles()?.filter { it.isFile && it.length() > 0 }?.sortedBy { it.name }.orEmpty()

    /** Removes all transient display files. Safe to call any time. */
    fun clearTemp() {
        runCatching { tempDir.listFiles()?.forEach { it.delete() } }
    }

    /** Best-effort file extension from a URL/path (defaults to .img), used to name the cached file. */
    private fun extOf(url: String): String {
        val name = url.substringBefore('?').substringAfterLast('/')
        val ext = name.substringAfterLast('.', "")
        return if (ext.isNotBlank() && ext.length <= 5) ".$ext" else ".img"
    }

    private fun hashName(url: String, ext: String): String {
        val md = MessageDigest.getInstance("SHA-1")
        val hex = md.digest(url.toByteArray()).joinToString("") { "%02x".format(it) }
        return hex + ext
    }
}
