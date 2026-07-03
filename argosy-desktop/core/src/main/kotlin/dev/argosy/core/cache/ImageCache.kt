package dev.argosy.core.cache

import dev.argosy.core.api.RomMConnection
import dev.argosy.core.db.GameDao
import dev.argosy.core.db.PlatformDao
import dev.argosy.core.prefs.SettingsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File
import java.security.MessageDigest

/**
 * Downloads and caches cover art, backgrounds, platform logos and RA badges to a
 * local directory, then records the local path in the DB so the UI renders
 * offline-first (Argosy's ImageCacheManager equivalent).
 */
class ImageCache(
    private val connection: RomMConnection,
    private val settings: SettingsStore,
    private val gameDao: GameDao,
    private val platformDao: PlatformDao,
    scope: CoroutineScope,
) {
    private val root: File get() = File(settings.current.effectiveImageCacheDir).apply { mkdirs() }
    private val coversDir get() = File(root, "covers").apply { mkdirs() }
    private val backgroundsDir get() = File(root, "backgrounds").apply { mkdirs() }
    private val logosDir get() = File(root, "logos").apply { mkdirs() }
    private val badgesDir get() = File(root, "badges").apply { mkdirs() }

    private val queue = Channel<CacheTask>(Channel.UNLIMITED)

    private val _pending = MutableStateFlow(0)
    val pending: StateFlow<Int> = _pending.asStateFlow()

    init {
        repeat(WORKERS) {
            scope.launch(Dispatchers.IO) {
                for (task in queue) {
                    runCatching { process(task) }
                    _pending.value = (_pending.value - 1).coerceAtLeast(0)
                }
            }
        }
    }

    private sealed interface CacheTask {
        data class Cover(val gameId: Long, val url: String) : CacheTask
        data class Background(val gameId: Long, val url: String) : CacheTask
        data class Logo(val platformId: Long, val url: String) : CacheTask
        data class Badge(val achievementId: Long, val url: String, val onDone: (File) -> Unit) : CacheTask
    }

    fun queueCover(gameId: Long, url: String) {
        _pending.value++
        queue.trySend(CacheTask.Cover(gameId, url))
    }

    fun queueBackground(gameId: Long, url: String) {
        _pending.value++
        queue.trySend(CacheTask.Background(gameId, url))
    }

    fun queueLogo(platformId: Long, url: String) {
        _pending.value++
        queue.trySend(CacheTask.Logo(platformId, url))
    }

    fun queueBadge(achievementId: Long, url: String, onDone: (File) -> Unit) {
        _pending.value++
        queue.trySend(CacheTask.Badge(achievementId, url, onDone))
    }

    /**
     * Downloads a badge to the cache immediately (suspending) and returns the local
     * file, or null on failure. Used to cache achievement badges before display.
     */
    suspend fun cacheBadge(url: String): File? {
        val api = connection.api ?: return null
        val file = File(badgesDir, hashName(url, ".png"))
        if (file.exists() && file.length() > 0) return file
        return runCatching { api.downloadAsset(url, file); file }
            .getOrNull()
            ?.takeIf { it.exists() && it.length() > 0 }
    }

    /** Enqueues covers + logos for anything not yet cached (called after sync). */
    fun refreshMissing() {
        platformDao.getAll().forEach { p ->
            if (p.logoPath == null && !p.urlLogo.isNullOrBlank()) queueLogo(p.id, p.urlLogo!!)
        }
        gameDao.getAllVisible().forEach { g ->
            if (g.coverPath == null && !g.urlCover.isNullOrBlank()) queueCover(g.id, g.urlCover!!)
        }
    }

    private suspend fun process(task: CacheTask) {
        val api = connection.api ?: return
        when (task) {
            is CacheTask.Cover -> {
                val file = File(coversDir, hashName(task.url, ".jpg"))
                if (!file.exists()) api.downloadAsset(task.url, file)
                gameDao.setCoverPath(task.gameId, file.absolutePath)
            }
            is CacheTask.Background -> {
                val file = File(backgroundsDir, hashName(task.url, ".jpg"))
                if (!file.exists()) api.downloadAsset(task.url, file)
                gameDao.setBackgroundPath(task.gameId, file.absolutePath)
            }
            is CacheTask.Logo -> {
                val file = File(logosDir, hashName(task.url, ".png"))
                if (!file.exists()) api.downloadAsset(task.url, file)
                platformDao.updateLogoPath(task.platformId, file.absolutePath)
            }
            is CacheTask.Badge -> {
                val file = File(badgesDir, hashName(task.url, ".png"))
                if (!file.exists()) api.downloadAsset(task.url, file)
                task.onDone(file)
            }
        }
    }

    private fun hashName(url: String, ext: String): String {
        val md = MessageDigest.getInstance("SHA-1")
        val hex = md.digest(url.toByteArray()).joinToString("") { "%02x".format(it) }
        return hex + ext
    }

    companion object {
        private const val WORKERS = 4
    }
}
