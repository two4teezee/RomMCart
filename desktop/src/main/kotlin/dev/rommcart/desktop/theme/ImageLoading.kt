package dev.rommcart.desktop.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.toComposeImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jetbrains.skia.Codec
import org.jetbrains.skia.Data
import org.jetbrains.skia.Image
import java.io.File
import java.util.Collections

/** The 2:3 portrait ratio assumed for a cover whose real dimensions aren't known yet. */
const val DefaultCoverAspect: Float = 2f / 3f

/**
 * Caches each cover's width/height aspect ratio (w/h), read cheaply from the image header via Skia's
 * codec — no full pixel decode. Lets the justified "don't crop" grid pack rows to real widths without
 * decoding every cover, and without the layout reflowing as images load in.
 */
object CoverAspectCache {
    private val map = java.util.concurrent.ConcurrentHashMap<String, Float>()

    /** The cached aspect, or null if not read yet. */
    fun cached(path: String?): Float? = path?.let { map[it] }

    /** Reads (and caches) the cover's aspect from its header. Cheap; safe to call for a whole library. */
    suspend fun load(path: String): Float {
        map[path]?.let { return it }
        val aspect = withContext(Dispatchers.IO) {
            runCatching {
                val file = File(path)
                if (!file.isFile) return@runCatching null
                Data.makeFromBytes(file.readBytes()).use { data ->
                    Codec.makeFromData(data).use { codec ->
                        val info = codec.imageInfo
                        if (info.width > 0 && info.height > 0) info.width.toFloat() / info.height else null
                    }
                }
            }.getOrNull() ?: DefaultCoverAspect
        }
        map[path] = aspect
        return aspect
    }
}

/** Small LRU-ish in-memory painter cache keyed by absolute path. */
private object PainterCache {
    private const val MAX = 400
    private val map = Collections.synchronizedMap(
        object : LinkedHashMap<String, BitmapPainter>(64, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, BitmapPainter>?): Boolean = size > MAX
        },
    )

    operator fun get(key: String): BitmapPainter? = map[key]
    operator fun set(key: String, value: BitmapPainter) { map[key] = value }
}

/**
 * Loads a local image file into a Compose painter off the UI thread. Returns null
 * until loaded (or if the path is null/missing). Used for offline-first cover art.
 */
@Composable
fun rememberLocalPainter(path: String?): Painter? {
    var painter by remember(path) { mutableStateOf<Painter?>(path?.let { PainterCache[it] }) }
    LaunchedEffect(path) {
        if (path == null || painter != null) return@LaunchedEffect
        val loaded = withContext(Dispatchers.IO) {
            runCatching {
                val file = File(path)
                if (!file.isFile) return@runCatching null
                val bytes = file.readBytes()
                val bmp = Image.makeFromEncoded(bytes).toComposeImageBitmap()
                BitmapPainter(bmp)
            }.getOrNull()
        }
        if (loaded != null) {
            PainterCache[path] = loaded
            painter = loaded
        }
    }
    return painter
}
