package dev.rommcart.desktop.theme

import dev.rommcart.core.cache.ImageReencoder
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.jetbrains.skia.Rect
import org.jetbrains.skia.Surface

/** Skia-backed [ImageReencoder]: decode → downscale to a max edge → encode WebP. */
class SkiaImageReencoder : ImageReencoder {
    override fun toWebp(bytes: ByteArray, maxEdge: Int, quality: Int): ByteArray? = runCatching {
        val img = Image.makeFromEncoded(bytes)
        val w = img.width
        val h = img.height
        if (w <= 0 || h <= 0) return null
        val longEdge = maxOf(w, h)
        val scale = if (longEdge > maxEdge) maxEdge.toFloat() / longEdge else 1f
        val tw = (w * scale).toInt().coerceAtLeast(1)
        val th = (h * scale).toInt().coerceAtLeast(1)
        val surface = Surface.makeRasterN32Premul(tw, th)
        surface.canvas.drawImageRect(
            img,
            Rect.makeWH(w.toFloat(), h.toFloat()),
            Rect.makeWH(tw.toFloat(), th.toFloat()),
            null,
        )
        surface.makeImageSnapshot().encodeToData(EncodedImageFormat.WEBP, quality)?.bytes
    }.getOrNull()
}
