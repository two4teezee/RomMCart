package dev.argosy.desktop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.VideogameAsset
import androidx.compose.material.icons.outlined.Bookmarks
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import dev.argosy.core.model.DownloadItem
import dev.argosy.core.model.DownloadStatus
import dev.argosy.desktop.app.AppState
import dev.argosy.desktop.app.Screen
import dev.argosy.desktop.theme.LocalArgosyColors
import dev.argosy.desktop.theme.Tokens

private data class NavItem(val label: String, val icon: ImageVector, val screen: Screen)

@Composable
fun NavRail(app: AppState) {
    val colors = LocalArgosyColors.current
    // Highlight follows the active tab (the tab a game/collection was opened under), not the raw
    // screen — so a game opened from Home keeps Home lit, from a collection keeps Collections lit.
    val activeTab by app.activeTab.collectAsState()
    val items = listOf(
        NavItem("Home", Icons.Filled.Home, Screen.Home),
        NavItem("Library", Icons.Filled.VideogameAsset, Screen.Library),
        NavItem("Collections", Icons.Outlined.Bookmarks, Screen.Collections),
        NavItem("Search", Icons.Filled.Search, Screen.Search),
        NavItem("Downloads", Icons.Filled.Download, Screen.Downloads),
        NavItem("Save Sync", Icons.Filled.Sync, Screen.SaveSync),
    )
    Column(
        Modifier
            .fillMaxHeight()
            .width(84.dp)
            .background(colors.surface)
            .padding(vertical = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text("A", color = colors.primary, modifier = Modifier.padding(bottom = 12.dp))
        items.forEach { item ->
            NavButton(item.label, item.icon, activeTab == item.screen) { app.goTop(item.screen) }
        }
        Spacer(Modifier.weight(1f))
        val syncingDownloaded by app.syncingDownloaded.collectAsState()
        // Action button (not a destination): reconciles only downloaded games with the server.
        NavButton(if (syncingDownloaded) "Syncing…" else "Sync Downloaded Games", Icons.Filled.CloudSync, selected = false) { app.syncDownloaded() }
        NavButton("Settings", Icons.Filled.Settings, activeTab == Screen.Settings) { app.goTop(Screen.Settings) }
    }
}

@Composable
private fun NavButton(label: String, icon: ImageVector, selected: Boolean, onClick: () -> Unit) {
    val colors = LocalArgosyColors.current
    val interaction = rememberInteraction()
    val focused = interaction.isFocused()
    Column(
        Modifier
            .width(72.dp)
            .clip(RoundedCornerShape(Tokens.RadiusCard))
            .background(if (selected || focused) colors.surfaceStrong else androidx.compose.ui.graphics.Color.Transparent)
            .focusItem(interaction, onConfirm = onClick)
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Icon(
            icon,
            contentDescription = label,
            tint = if (selected) colors.primary else colors.onMuted,
            modifier = Modifier.size(22.dp),
        )
        Text(
            label,
            color = if (selected) colors.onBase else colors.onMuted,
            fontSize = Tokens.FontXs,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
    }
}

@Composable
fun SyncProgressBar(progress: dev.argosy.core.sync.SyncProgress, modifier: Modifier = Modifier) {
    val colors = LocalArgosyColors.current
    androidx.compose.foundation.layout.Column(
        modifier
            .fillMaxWidth()
            .background(colors.panel)
            .padding(horizontal = Tokens.RowPad, vertical = 8.dp),
    ) {
        androidx.compose.foundation.layout.Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (progress.message.isNotBlank()) progress.message else "Syncing library...",
                color = colors.onBase,
                fontSize = Tokens.FontSm,
                modifier = Modifier.weight(1f),
            )
            if (progress.platformsTotal > 0) {
                Text(
                    "${progress.platformsDone}/${progress.platformsTotal}" +
                        (if (progress.gamesInPlatform > 0) "  •  ${progress.gamesInPlatform} games" else ""),
                    color = colors.onMuted,
                    fontSize = Tokens.FontXs,
                )
            }
        }
        val frac = progress.fraction
        if (frac >= 0f) {
            androidx.compose.material3.LinearProgressIndicator(
                progress = { frac },
                modifier = Modifier.fillMaxWidth().height(4.dp).padding(top = 6.dp),
                color = colors.primary,
                trackColor = colors.surfaceStrong,
            )
        } else {
            androidx.compose.material3.LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth().height(4.dp).padding(top = 6.dp),
                color = colors.primary,
                trackColor = colors.surfaceStrong,
            )
        }
    }
}

/** Subtle integrated progress bar for active downloads, mirroring [SyncProgressBar]'s look. Renders nothing when idle. */
@Composable
fun DownloadProgressBar(queue: List<DownloadItem>, modifier: Modifier = Modifier) {
    val active = queue.filter {
        it.status == DownloadStatus.DOWNLOADING || it.status == DownloadStatus.EXTRACTING || it.status == DownloadStatus.QUEUED
    }
    if (active.isEmpty()) return

    val colors = LocalArgosyColors.current
    val inFlight = active.filter { it.status == DownloadStatus.DOWNLOADING || it.status == DownloadStatus.EXTRACTING }
    val totalBytes = inFlight.sumOf { it.totalBytes }
    val downloadedBytes = inFlight.sumOf { it.downloadedBytes }
    val frac = if (totalBytes > 0) (downloadedBytes.toFloat() / totalBytes).coerceIn(0f, 1f) else null

    androidx.compose.foundation.layout.Column(
        modifier
            .fillMaxWidth()
            .background(colors.panel)
            .padding(horizontal = Tokens.RowPad, vertical = 8.dp),
    ) {
        androidx.compose.foundation.layout.Row(verticalAlignment = Alignment.CenterVertically) {
            val label = if (active.size == 1) "Downloading ${active.first().title}..." else "Downloading ${active.size} games..."
            Text(label, color = colors.onBase, fontSize = Tokens.FontSm, modifier = Modifier.weight(1f))
        }
        if (frac != null) {
            androidx.compose.material3.LinearProgressIndicator(
                progress = { frac },
                modifier = Modifier.fillMaxWidth().height(4.dp).padding(top = 6.dp),
                color = colors.primary,
                trackColor = colors.surfaceStrong,
            )
        } else {
            androidx.compose.material3.LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth().height(4.dp).padding(top = 6.dp),
                color = colors.primary,
                trackColor = colors.surfaceStrong,
            )
        }
    }
}

@Composable
fun OfflineBadge(modifier: Modifier = Modifier) {
    val colors = LocalArgosyColors.current
    androidx.compose.foundation.layout.Row(
        modifier
            .clip(RoundedCornerShape(Tokens.RadiusPill))
            .background(colors.panel)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(Icons.Filled.CloudOff, contentDescription = null, tint = Tokens.Warning, modifier = Modifier.size(16.dp))
        Text("Offline", color = colors.onMuted, fontSize = Tokens.FontSm)
    }
}
