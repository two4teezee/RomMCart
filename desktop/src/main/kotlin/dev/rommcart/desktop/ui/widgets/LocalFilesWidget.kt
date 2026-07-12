package dev.rommcart.desktop.ui.widgets

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.PermMedia
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.VideogameAsset
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import dev.rommcart.desktop.app.AppState
import dev.rommcart.desktop.theme.Eyebrow
import dev.rommcart.desktop.theme.LocalRomMCartColors
import dev.rommcart.desktop.theme.Tokens
import dev.rommcart.desktop.ui.Tooltip
import dev.rommcart.desktop.ui.hoverButton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Shows how much space the local ROM / BIOS / media folders take up, with quick buttons to open each
 * folder in the system file browser. Off by default (opt in via Settings › Widgets).
 */
object LocalFilesWidget : HomeWidget {
    override val id = "local-files"
    override val title = "Local Files"
    override val description = "On-disk size of your games, BIOS and media — with quick links to each folder."
    override val size = WidgetSize.U1

    @Composable
    override fun Content(app: AppState, modifier: Modifier) {
        val colors = LocalRomMCartColors.current
        val settings by app.settingsFlow.collectAsState()
        val roms = settings.effectiveRomsDir
        val bios = settings.effectiveBiosDir
        val media = settings.effectiveImageCacheDir

        var gamesSize by remember { mutableStateOf<Long?>(null) }
        var biosSize by remember { mutableStateOf<Long?>(null) }
        var mediaSize by remember { mutableStateOf<Long?>(null) }
        var refreshKey by remember { mutableStateOf(0) }
        // Directory sizes are walked off the UI thread; nulls render as "…" while (re)computing.
        androidx.compose.runtime.LaunchedEffect(roms, bios, media, refreshKey) {
            gamesSize = null; biosSize = null; mediaSize = null
            withContext(Dispatchers.IO) {
                gamesSize = dirSize(roms)
                biosSize = dirSize(bios)
                mediaSize = dirSize(media)
            }
        }

        WidgetCard(modifier = modifier, containerColor = colors.panel.copy(alpha = 0.4f)) {
            Column(Modifier.fillMaxSize().padding(10.dp)) {
                Eyebrow("Local Storage")
                Spacer(Modifier.height(8.dp))
                StatLine("Games", gamesSize)
                StatLine("BIOS", biosSize)
                StatLine("Media", mediaSize)
                Spacer(Modifier.weight(1f))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    BarButton(Icons.Filled.VideogameAsset, "Open Games folder") { app.openFolder(roms) }
                    BarButton(Icons.Filled.Memory, "Open BIOS folder") { app.openFolder(bios) }
                    BarButton(Icons.Filled.PermMedia, "Open Media folder") { app.openFolder(media) }
                    BarButton(Icons.Filled.Refresh, "Refresh") { refreshKey++ }
                }
            }
        }
    }
}

@Composable
private fun StatLine(label: String, bytes: Long?) {
    val colors = LocalRomMCartColors.current
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            label,
            color = colors.onBase,
            fontWeight = FontWeight.Bold,
            fontSize = Tokens.FontXs,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Text(formatBytes(bytes), color = colors.onMuted, fontSize = Tokens.FontXs, maxLines = 1)
    }
}

@Composable
private fun BarButton(icon: ImageVector, tooltip: String, onClick: () -> Unit) {
    val colors = LocalRomMCartColors.current
    Tooltip(tooltip) {
        Box(
            Modifier.size(26.dp).clip(CircleShape)
                .background(colors.surface)
                .border(1.dp, colors.onMuted.copy(alpha = 0.4f), CircleShape)
                .hoverButton(onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = tooltip, tint = colors.onMuted, modifier = Modifier.size(15.dp))
        }
    }
}

/** Total size of all files under [path] (recursive), or 0 if the folder is missing. */
private fun dirSize(path: String): Long =
    File(path).walkTopDown().filter { it.isFile }.sumOf { it.length() }

private fun formatBytes(bytes: Long?): String {
    if (bytes == null) return "…"
    if (bytes <= 0) return "0 B"
    val units = listOf("B", "KB", "MB", "GB", "TB")
    var value = bytes.toDouble(); var unit = 0
    while (value >= 1024 && unit < units.lastIndex) { value /= 1024; unit++ }
    return if (unit == 0) "$bytes B" else "%.1f %s".format(value, units[unit])
}
