package dev.rommcart.desktop.app

import dev.rommcart.core.db.CollectionDao
import dev.rommcart.core.db.GameDao
import dev.rommcart.core.model.Collection
import dev.rommcart.core.prefs.SettingsStore
import org.jetbrains.skia.Canvas
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.jetbrains.skia.Rect
import org.jetbrains.skia.Surface
import java.io.File
import java.security.MessageDigest

/**
 * Builds a collection "cover" by tiling up to four member games' box art into a single 2:3 mosaic,
 * written to `<imageCache>/collections/` and recorded as the collection's `coverPath`. Regenerated
 * whenever a collection's membership changes so the mosaic tracks its current games. The output
 * filename embeds a signature of the contributing covers, so a changed mosaic gets a new path and the
 * path-keyed painter cache reloads it (stale mosaics for the same collection are pruned).
 */
class CollectionCoverComposer(
    private val settings: SettingsStore,
    private val gameDao: GameDao,
    private val collectionDao: CollectionDao,
) {
    private val dir: File get() = File(settings.current.effectiveImageCacheDir, "collections").apply { mkdirs() }

    /** Rebuilds the mosaic for one collection. Returns true if its coverPath changed. */
    fun regenerate(collectionId: Long): Boolean {
        val col = collectionDao.getById(collectionId) ?: return false
        val covers = col.gameIds.asSequence()
            .mapNotNull { gameDao.getById(it)?.coverPath }
            .filter { it.isNotBlank() && File(it).isFile }
            .distinct()
            .take(4)
            .toList()
        if (covers.isEmpty()) return false
        val target = File(dir, "col_${collectionId}_${signature(covers)}.jpg")
        if (!target.isFile || target.length() == 0L) {
            val bytes = runCatching { renderMosaic(covers) }.getOrNull() ?: return false
            target.writeBytes(bytes)
            // Drop stale mosaics for this collection so the cache dir doesn't accumulate them.
            dir.listFiles { f -> f.name.startsWith("col_${collectionId}_") && f.name != target.name }
                ?.forEach { it.delete() }
        }
        val path = target.absolutePath
        if (col.coverPath == path) return false
        collectionDao.setCoverPath(collectionId, path)
        return true
    }

    /** Rebuilds every collection's mosaic (e.g. after a sync, once covers have been cached). */
    fun regenerateAll() {
        collectionDao.getAll().forEach { runCatching { regenerate(it.id) } }
    }

    private fun signature(paths: List<String>): String {
        val md = MessageDigest.getInstance("SHA-1")
        val raw = "$LAYOUT_VERSION|${paths.joinToString("|")}".toByteArray()
        return md.digest(raw).joinToString("") { "%02x".format(it) }.take(16)
    }

    private fun renderMosaic(coverPaths: List<String>): ByteArray {
        val images = coverPaths.mapNotNull { p -> runCatching { Image.makeFromEncoded(File(p).readBytes()) }.getOrNull() }
        require(images.isNotEmpty()) { "no decodable covers" }
        val surface = Surface.makeRasterN32Premul(W, H)
        val canvas = surface.canvas
        canvas.clear(BG)
        cellsFor(images.size).forEachIndexed { i, cell -> drawCropped(canvas, images[i], cell) }
        val data = surface.makeImageSnapshot().encodeToData(EncodedImageFormat.JPEG, JPEG_QUALITY)
            ?: error("encode failed")
        return data.bytes
    }

    /** Cell rectangles (separated by a gap) for [n] covers across the 2:3 canvas. */
    private fun cellsFor(n: Int): List<Rect> {
        val w = W.toFloat(); val h = H.toFloat()
        val midX = w / 2f; val midY = h / 2f
        val half = GAP / 2f
        return when (n) {
            1 -> listOf(Rect.makeLTRB(0f, 0f, w, h))
            2 -> listOf(
                Rect.makeLTRB(0f, 0f, w, midY - half),
                Rect.makeLTRB(0f, midY + half, w, h),
            )
            3 -> listOf(
                Rect.makeLTRB(0f, 0f, w, midY - half),               // top, full width
                Rect.makeLTRB(0f, midY + half, midX - half, h),      // bottom-left
                Rect.makeLTRB(midX + half, midY + half, w, h),       // bottom-right
            )
            else -> listOf(
                Rect.makeLTRB(0f, 0f, midX - half, midY - half),
                Rect.makeLTRB(midX + half, 0f, w, midY - half),
                Rect.makeLTRB(0f, midY + half, midX - half, h),
                Rect.makeLTRB(midX + half, midY + half, w, h),
            )
        }
    }

    /** Draws [image] center-cropped to fill [dst]. */
    private fun drawCropped(canvas: Canvas, image: Image, dst: Rect) {
        val scale = maxOf(dst.width / image.width, dst.height / image.height)
        val cropW = dst.width / scale; val cropH = dst.height / scale
        val sx = (image.width - cropW) / 2f; val sy = (image.height - cropH) / 2f
        val src = Rect.makeLTRB(sx, sy, sx + cropW, sy + cropH)
        canvas.drawImageRect(image, src, dst, null)
    }

    companion object {
        private const val W = 600
        private const val H = 900
        private const val GAP = 10f
        private const val BG = 0xFF14161C.toInt()
        private const val JPEG_QUALITY = 88
        private const val LAYOUT_VERSION = "v1"
    }
}
