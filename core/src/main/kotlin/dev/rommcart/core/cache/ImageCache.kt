package dev.rommcart.core.cache

import dev.rommcart.core.api.RomMConnection
import dev.rommcart.core.db.AchievementDao
import dev.rommcart.core.db.GameDao
import dev.rommcart.core.db.PlatformDao
import dev.rommcart.core.prefs.SettingsStore
import dev.rommcart.core.util.sanitizeFileName
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Downloads and caches cover art, backgrounds, title screens, screenshots, platform logos and RA
 * badges, recording the local path in the DB so the UI renders offline-first. Files are organised
 * per-platform/per-game (mirroring the media folder): `covers/<platform>/<title>/cover.webp`,
 * `backgrounds/…/background.webp`, `titlescreens/…/titlescreen.webp`, `screenshots/…/screenshot.webp`,
 * `badges/<platform>/<title>/<achievementId>.<ext>`, and `logos/<platform>/logo.<ext>`. Covers and
 * backgrounds are downscaled + re-encoded to WebP on download (via [reencoder]) to bound file sizes.
 */
class ImageCache(
    private val connection: RomMConnection,
    private val settings: SettingsStore,
    private val gameDao: GameDao,
    private val platformDao: PlatformDao,
    private val achievementDao: AchievementDao,
    private val reencoder: ImageReencoder,
    scope: CoroutineScope,
) {
    private val root: File get() = File(settings.current.effectiveImageCacheDir).apply { mkdirs() }

    /** `<root>/<kind>/<platform>/<title>/` — the per-game bucket for covers, backgrounds and badges. */
    private fun assetDir(kind: String, platformSlug: String, title: String): File =
        File(File(File(root, kind), sanitizeFileName(platformSlug)), sanitizeFileName(title)).apply { mkdirs() }

    /** `<root>/logos/<platform>/` — logos are platform-level, not per-game. */
    private fun logoDir(platformSlug: String): File =
        File(File(root, "logos"), sanitizeFileName(platformSlug)).apply { mkdirs() }

    private val queue = Channel<CacheTask>(Channel.UNLIMITED)

    private val _pending = MutableStateFlow(0)
    val pending: StateFlow<Int> = _pending.asStateFlow()

    /** Progress of the one-time cover/background WebP conversion pass (for the progress dock). */
    data class ConvertProgress(val running: Boolean = false, val done: Int = 0, val total: Int = 0)
    private val _convert = MutableStateFlow(ConvertProgress())
    val convertProgress: StateFlow<ConvertProgress> = _convert.asStateFlow()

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
        data class TitleScreen(val gameId: Long, val url: String) : CacheTask
        data class Screenshot(val gameId: Long, val url: String) : CacheTask
        data class Logo(val platformId: Long, val url: String) : CacheTask
    }

    fun queueCover(gameId: Long, url: String) {
        _pending.value++
        queue.trySend(CacheTask.Cover(gameId, url))
    }

    fun queueBackground(gameId: Long, url: String) {
        _pending.value++
        queue.trySend(CacheTask.Background(gameId, url))
    }

    /**
     * Caches a game's title screen. Queued per-game for the Continue Playing rail rather than in
     * [refreshMissing], so choosing that art style doesn't pull an extra image for the whole library.
     */
    fun queueTitleScreen(gameId: Long, url: String) {
        _pending.value++
        queue.trySend(CacheTask.TitleScreen(gameId, url))
    }

    /** Caches a game's first screenshot. Rail-scoped for the same reason as [queueTitleScreen]. */
    fun queueScreenshot(gameId: Long, url: String) {
        _pending.value++
        queue.trySend(CacheTask.Screenshot(gameId, url))
    }

    fun queueLogo(platformId: Long, url: String) {
        _pending.value++
        queue.trySend(CacheTask.Logo(platformId, url))
    }

    /**
     * Downloads an achievement badge into the game's badge folder and returns the local file (or null
     * on failure). Badges keep their original format (small PNGs), organised per platform/game.
     *
     * The filename is keyed on the URL as well as the achievement id: an achievement's art switches from
     * the locked to the unlocked badge the moment it's earned, and keying on the id alone made the
     * existing file a permanent cache hit — so the earned count would update while the icon stayed locked.
     */
    suspend fun cacheBadge(platformSlug: String, title: String, achievementRaId: Long, url: String): File? {
        val api = connection.api ?: return null
        val dir = assetDir("badges", platformSlug, title)
        val file = File(dir, "$achievementRaId-${Integer.toHexString(url.hashCode())}${extOf(url).ifBlank { ".png" }}")
        if (file.exists() && file.length() > 0) return file
        return runCatching { api.downloadAsset(url, file); file }
            .getOrNull()
            ?.takeIf { it.exists() && it.length() > 0 }
            ?.also { pruneStaleBadges(dir, achievementRaId, keep = it.name) }
    }

    /**
     * Removes this achievement's superseded art — the opposite lock state, and any file left by the
     * older id-only naming — so flipping states doesn't accumulate copies.
     */
    private fun pruneStaleBadges(dir: File, achievementRaId: Long, keep: String) {
        val prefix = "$achievementRaId-"
        dir.listFiles()?.forEach { f ->
            val superseded = f.name != keep &&
                (f.name.startsWith(prefix) || f.nameWithoutExtension == achievementRaId.toString())
            if (superseded) runCatching { f.delete() }
        }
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
                val game = gameDao.getById(task.gameId) ?: return
                downloadArt(task.url, assetDir("covers", game.platformSlug, game.title), "cover", COVER_MAX_EDGE)
                    ?.let { gameDao.setCoverPath(task.gameId, it.absolutePath) }
            }
            is CacheTask.Background -> {
                val game = gameDao.getById(task.gameId) ?: return
                downloadArt(task.url, assetDir("backgrounds", game.platformSlug, game.title), "background", BACKGROUND_MAX_EDGE)
                    ?.let { gameDao.setBackgroundPath(task.gameId, it.absolutePath) }
            }
            is CacheTask.TitleScreen -> {
                val game = gameDao.getById(task.gameId) ?: return
                downloadArt(task.url, assetDir("titlescreens", game.platformSlug, game.title), "titlescreen", SCENE_MAX_EDGE)
                    ?.let { gameDao.setTitleScreenPath(task.gameId, it.absolutePath) }
            }
            is CacheTask.Screenshot -> {
                val game = gameDao.getById(task.gameId) ?: return
                downloadArt(task.url, assetDir("screenshots", game.platformSlug, game.title), "screenshot", SCENE_MAX_EDGE)
                    ?.let { gameDao.setScreenshotPath(task.gameId, it.absolutePath) }
            }
            is CacheTask.Logo -> {
                val platform = platformDao.getById(task.platformId) ?: return
                val file = File(logoDir(platform.slug), "logo${extOf(task.url).ifBlank { ".png" }}")
                if (!file.exists() || file.length() == 0L) api.downloadAsset(task.url, file)
                platformDao.updateLogoPath(task.platformId, file.absolutePath)
            }
        }
    }

    /** Downloads cover/background art, downscaling + re-encoding to WebP; returns the stored file. */
    private suspend fun downloadArt(url: String, dir: File, base: String, maxEdge: Int): File? {
        val api = connection.api ?: return null
        val dest = File(dir, "$base.webp")
        if (dest.exists() && dest.length() > 0) return dest
        val tmp = File(dir, "$base.download")
        return runCatching {
            api.downloadAsset(url, tmp)
            val raw = tmp.readBytes()
            val webp = reencoder.toWebp(raw, maxEdge, WEBP_QUALITY)
            // Drop any earlier copy in another format (e.g. a migrated cover.jpg) so we don't keep dupes.
            dir.listFiles { f -> f.name.startsWith("$base.") && f != dest && f != tmp }?.forEach { it.delete() }
            dest.writeBytes(webp ?: raw) // fall back to original bytes; Skia decodes by content, so the ext is cosmetic
            dest
        }.getOrNull().also { tmp.delete() }?.takeIf { it.exists() && it.length() > 0 }
    }

    /**
     * One-time relocation of previously-cached art (flat, hash-named) into the per-platform/per-game
     * layout, rewriting the DB paths. Idempotent: anything already in place is skipped. Preserves the
     * original bytes/format (new downloads are the ones re-encoded to WebP).
     */
    suspend fun migrateLayout() = withContext(Dispatchers.IO) {
        (gameDao.getAllVisible() + gameDao.getAllHidden()).forEach { g ->
            relocate(g.coverPath, assetDir("covers", g.platformSlug, g.title), "cover") { gameDao.setCoverPath(g.id, it) }
            relocate(g.backgroundPath, assetDir("backgrounds", g.platformSlug, g.title), "background") { gameDao.setBackgroundPath(g.id, it) }
            achievementDao.getByGame(g.id).forEach { a ->
                relocate(a.badgePath, assetDir("badges", g.platformSlug, g.title), a.raAchievementId.toString()) { achievementDao.setBadgePath(a.id, it) }
            }
        }
        platformDao.getAll().forEach { p ->
            relocate(p.logoPath, logoDir(p.slug), "logo") { platformDao.updateLogoPath(p.id, it) }
        }
    }

    /**
     * One-time pass that shrinks already-cached covers/backgrounds: decode → downscale → re-encode to
     * WebP in place, replacing the old file and updating the DB path. Idempotent (skips `*.webp`); an
     * image that can't be decoded is left untouched.
     */
    suspend fun reencodeExistingArt() = withContext(Dispatchers.IO) {
        val games = gameDao.getAllVisible() + gameDao.getAllHidden()
        _convert.value = ConvertProgress(running = true, done = 0, total = games.size)
        try {
            games.forEachIndexed { i, g ->
                reencodeInPlace(g.coverPath, assetDir("covers", g.platformSlug, g.title), "cover", COVER_MAX_EDGE) { gameDao.setCoverPath(g.id, it) }
                reencodeInPlace(g.backgroundPath, assetDir("backgrounds", g.platformSlug, g.title), "background", BACKGROUND_MAX_EDGE) { gameDao.setBackgroundPath(g.id, it) }
                _convert.value = _convert.value.copy(done = i + 1)
            }
        } finally {
            _convert.value = ConvertProgress(running = false)
        }
    }

    private fun reencodeInPlace(currentPath: String?, dir: File, base: String, maxEdge: Int, setPath: (String) -> Unit) {
        val old = currentPath?.takeIf { it.isNotBlank() }?.let { File(it) } ?: return
        if (!old.isFile || old.name == "$base.webp") return
        val webp = runCatching { reencoder.toWebp(old.readBytes(), maxEdge, WEBP_QUALITY) }.getOrNull() ?: return
        val dest = File(dir, "$base.webp")
        runCatching {
            dest.writeBytes(webp)
            if (old.absolutePath != dest.absolutePath) old.delete()
            setPath(dest.absolutePath)
        }
    }

    private fun relocate(currentPath: String?, targetDir: File, baseName: String, setPath: (String) -> Unit) {
        val old = currentPath?.takeIf { it.isNotBlank() }?.let { File(it) } ?: return
        if (!old.isFile) return
        if (old.parentFile?.absolutePath == targetDir.absolutePath) return // already migrated
        val ext = old.extension.let { if (it.isBlank()) "" else ".$it" }
        val dest = File(targetDir, "$baseName$ext")
        runCatching {
            old.copyTo(dest, overwrite = true)
            old.delete()
            setPath(dest.absolutePath)
        }
    }

    private fun extOf(pathOrUrl: String): String {
        val clean = pathOrUrl.substringBefore('?').substringBefore('#')
        val ext = clean.substringAfterLast('.', "")
        return if (ext.isBlank() || ext.length > 5) "" else ".${ext.lowercase()}"
    }

    companion object {
        private const val WORKERS = 4
        private const val COVER_MAX_EDGE = 640      // covers display at ~150dp; 640px is crisp even in the detail view
        private const val BACKGROUND_MAX_EDGE = 1440 // full-bleed backdrop art
        private const val SCENE_MAX_EDGE = 960      // title screens/screenshots display at ~300dp in the rail
        private const val WEBP_QUALITY = 80
    }
}
