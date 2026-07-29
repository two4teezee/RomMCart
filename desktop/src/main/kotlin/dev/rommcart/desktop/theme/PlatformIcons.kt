package dev.rommcart.desktop.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.toComposeImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jetbrains.skia.Data
import org.jetbrains.skia.Image
import org.jetbrains.skia.Surface
import org.jetbrains.skia.svg.SVGDOM
import java.util.Collections

/** Bundled platform icons (Libretro set) live under resources at `/platforms/<slug>.<ext>`. */
private object PlatformIconCache {
    private const val MAX = 300
    private val painters = Collections.synchronizedMap(
        object : LinkedHashMap<String, BitmapPainter>(64, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, BitmapPainter>?): Boolean = size > MAX
        },
    )
    /** Slugs we've already looked up and found nothing for, so we don't retry on every recomposition. */
    val missing: MutableSet<String> = Collections.synchronizedSet(HashSet())

    operator fun get(key: String): BitmapPainter? = painters[key]
    operator fun set(key: String, value: BitmapPainter) { painters[key] = value }
}

private const val RENDER_PX = 128

/**
 * Loads the bundled icon for a platform [slug] (preferring SVG, then PNG, then ICO), decoded off the UI
 * thread and cached. Returns null while loading or when no icon exists for the slug.
 */
@Composable
fun rememberPlatformIconPainter(slug: String?): Painter? {
    if (slug.isNullOrBlank()) return null
    var painter by remember(slug) { mutableStateOf<Painter?>(PlatformIconCache[slug]) }
    LaunchedEffect(slug) {
        if (painter != null || slug in PlatformIconCache.missing) return@LaunchedEffect
        val loaded = withContext(Dispatchers.IO) { loadPlatformIcon(slug) }
        if (loaded != null) { PlatformIconCache[slug] = loaded; painter = loaded } else PlatformIconCache.missing.add(slug)
    }
    return painter
}

/** Bundled app-icon painters, decoded once from pre-rasterized PNGs and cached across recompositions. */
private val iconCache = Collections.synchronizedMap(HashMap<String, BitmapPainter>())

@Composable
private fun rememberIconPainter(resource: String): Painter? {
    var painter by remember(resource) { mutableStateOf<Painter?>(iconCache[resource]) }
    LaunchedEffect(resource) {
        if (painter != null) return@LaunchedEffect
        val loaded = withContext(Dispatchers.IO) {
            readResource(resource)?.let { runCatching { BitmapPainter(Image.makeFromEncoded(it).toComposeImageBitmap()) }.getOrNull() }
        }
        if (loaded != null) { iconCache[resource] = loaded; painter = loaded }
    }
    return painter
}

/** The circular in-app badge shown in the nav rail. */
@Composable
fun rememberNavRailBadgePainter(): Painter? = rememberIconPainter("/icon/navrailbadge.png")

/** The full-bleed square icon used for the OS window and system-tray icon. */
@Composable
fun rememberWindowIconPainter(): Painter? = rememberIconPainter("/icon/app.png")

/** Bundled sample cover art used by the Theme preview (background + box-art sample). */
@Composable
fun rememberSampleBoxArtPainter(): Painter? = rememberIconPainter("/sample_boxart/jungle_commando.png")

private fun loadPlatformIcon(slug: String): BitmapPainter? {
    // Prefer the colored raster icons. The SVGs style their fills via CSS <style> classes, which Skia's
    // SVGDOM doesn't parse (everything renders black), so SVG is only a last-resort fallback.
    for (ext in listOf("png", "ico", "svg")) {
        val bytes = readResource("/platforms/$slug.$ext") ?: continue
        val bitmap = runCatching {
            if (ext == "svg") renderSvg(bytes) else Image.makeFromEncoded(bytes).toComposeImageBitmap()
        }.getOrNull() ?: continue
        return BitmapPainter(bitmap)
    }
    return null
}

private fun readResource(path: String): ByteArray? =
    PlatformIconCache::class.java.getResourceAsStream(path)?.use { it.readBytes() }

/** Rasterises an SVG to a square bitmap; the SVG's own preserveAspectRatio keeps non-square art undistorted. */
private fun renderSvg(bytes: ByteArray): ImageBitmap {
    val dom = SVGDOM(Data.makeFromBytes(bytes))
    dom.setContainerSize(RENDER_PX.toFloat(), RENDER_PX.toFloat())
    val surface = Surface.makeRasterN32Premul(RENDER_PX, RENDER_PX)
    dom.render(surface.canvas)
    return surface.makeImageSnapshot().toComposeImageBitmap()
}
