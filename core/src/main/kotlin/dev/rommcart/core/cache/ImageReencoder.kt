package dev.rommcart.core.cache

/**
 * Downscales + re-encodes raster images. Implemented in the desktop module (Skia) and injected, so
 * [ImageCache] (core, no image toolkit) can shrink covers/backgrounds on download without pulling a
 * codec into core.
 */
fun interface ImageReencoder {
    /**
     * Decodes [bytes], scales it down so its longest edge is at most [maxEdge] px (never upscales),
     * and re-encodes it as WebP at [quality] (0–100). Returns null when the image can't be processed,
     * in which case the caller keeps the original bytes.
     */
    fun toWebp(bytes: ByteArray, maxEdge: Int, quality: Int): ByteArray?
}
