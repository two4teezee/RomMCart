package dev.rommcart.desktop.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.painter.Painter

/**
 * Loads a remote media asset for transient display. [fetchToTemp] streams the asset to an ephemeral
 * on-disk cache and returns its local path (or null on failure); the bytes are then decoded via the
 * existing [rememberLocalPainter], so nothing new about decoding/persistence is invented here.
 *
 * Returns null while the fetch is in flight or if it failed — callers render a placeholder for null.
 * The [LaunchedEffect] is keyed on [url], so scrolling a tile out of view or navigating away cancels
 * the in-flight fetch and a stale result can't be applied.
 */
@Composable
fun rememberRemoteImage(url: String?, fetchToTemp: suspend (String) -> String?): Painter? {
    var localPath by remember(url) { mutableStateOf<String?>(null) }
    LaunchedEffect(url) {
        if (url != null) localPath = fetchToTemp(url)
    }
    return rememberLocalPainter(localPath)
}
