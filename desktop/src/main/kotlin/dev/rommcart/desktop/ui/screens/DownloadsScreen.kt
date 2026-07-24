package dev.rommcart.desktop.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.rommcart.core.activity.ActivityCategory
import dev.rommcart.core.activity.ActivityDirection
import dev.rommcart.core.activity.ActivityEntry
import dev.rommcart.core.activity.ActivityStatus
import dev.rommcart.core.model.DownloadItem
import dev.rommcart.core.model.DownloadKind
import dev.rommcart.core.model.DownloadStatus
import dev.rommcart.desktop.app.AppState
import dev.rommcart.desktop.theme.ArtBackdrop
import dev.rommcart.desktop.theme.GlassCard
import dev.rommcart.desktop.theme.LocalRomMCartColors
import dev.rommcart.desktop.theme.Tokens
import dev.rommcart.desktop.ui.Tooltip
import dev.rommcart.desktop.ui.hoverButton

/** Filter categories spanning both the download queue and the sync activity log. */
private enum class DlFilter(val label: String) { ALL("All"), GAMES("Games"), FIRMWARE("Firmware"), MEDIA("Media"), SAVES("Saves"), UPLOADS("Uploads") }

/** A unified row source: a queued download or a logged sync/media activity. */
private sealed interface DlRow {
    val ts: Long
    val category: DlFilter
    val direction: ActivityDirection

    data class Download(val item: DownloadItem) : DlRow {
        override val ts get() = item.queuedAt
        override val category get() = if (item.kind == DownloadKind.FIRMWARE) DlFilter.FIRMWARE else DlFilter.GAMES
        // Game/firmware transfers only ever pull down from the server.
        override val direction get() = ActivityDirection.DOWNLOAD
    }

    data class Activity(val entry: ActivityEntry) : DlRow {
        override val ts get() = entry.updatedAt
        override val category get() = if (entry.category == ActivityCategory.MEDIA) DlFilter.MEDIA else DlFilter.SAVES
        override val direction get() = entry.direction
    }
}

@Composable
fun DownloadsScreen(app: AppState) {
    dev.rommcart.desktop.ui.hints.ScreenHints(
        dev.rommcart.desktop.input.InputButton.DPAD to "Navigate",
        dev.rommcart.desktop.input.InputButton.LB_RB to "Section",
        dev.rommcart.desktop.input.InputButton.B to "Back",
        dev.rommcart.desktop.input.InputButton.A to "Select",
    )
    val colors = LocalRomMCartColors.current
    val library by app.library.collectAsState()
    val queue by app.downloadQueue.collectAsState()
    val activities by app.activityLog.entries.collectAsState()
    var filter by remember { mutableStateOf(DlFilter.ALL) }

    val rows = remember(queue, activities) {
        (queue.map { DlRow.Download(it) } + activities.map { DlRow.Activity(it) }).sortedByDescending { it.ts }
    }
    val filtered = rows.filter {
        when (filter) {
            DlFilter.ALL -> true
            DlFilter.UPLOADS -> it.direction == ActivityDirection.UPLOAD
            else -> it.category == filter
        }
    }
    val hasFailures = queue.any { it.status == DownloadStatus.FAILED } ||
        activities.any { it.status == ActivityStatus.FAILED && it.retry != null }

    Box(Modifier.fillMaxSize()) {
        // Backdrop (a random platform icon at 300%) is drawn by the window-level BackdropLayer.
        dev.rommcart.desktop.ui.RegisterBackdrop(rememberRandomPlatformIcon(library.browsablePlatforms), zoom = 3f)
        Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(Tokens.RowPad), verticalAlignment = Alignment.CenterVertically) {
            Text("Downloads and Syncs", color = colors.onBase, fontSize = Tokens.Font3xl, fontWeight = FontWeight.Bold)
        }

        // Type filter (all download and sync types) plus the Retry / Clear actions, in one row.
        Row(
            Modifier.fillMaxWidth().padding(horizontal = Tokens.RowPad).padding(bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            DlFilter.entries.forEach { f ->
                FilterChip(f.label, filter == f, outlined = true) { filter = f }
            }
            Box(Modifier.weight(1f))
            FilterChip("Retry", false, enabled = hasFailures, outlined = true) { app.retryAllFailed() }
            FilterChip("Clear Completed and Failed", false, outlined = true) { app.clearFinishedActivity() }
        }

        if (filtered.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(if (rows.isEmpty()) "No downloads or sync activity." else "Nothing to show for this filter.", color = colors.onMuted)
            }
        } else {
            LazyColumn(Modifier.fillMaxSize().padding(horizontal = Tokens.RowPad), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(filtered, key = { rowKey(it) }) { row ->
                    when (row) {
                        is DlRow.Download -> DownloadRow(app, row.item) { app.downloadManager.cancel(row.item.id) }
                        is DlRow.Activity -> ActivityRow(app, row.entry)
                    }
                }
            }
        }
        }
    }
}

private fun rowKey(row: DlRow): String = when (row) {
    is DlRow.Download -> "dl-${row.item.id}"
    is DlRow.Activity -> "act-${row.entry.id}"
}

@Composable
private fun DownloadRow(app: AppState, item: DownloadItem, onCancel: () -> Unit) {
    val colors = LocalRomMCartColors.current
    val cancellable = item.status == DownloadStatus.QUEUED || item.status == DownloadStatus.DOWNLOADING || item.status == DownloadStatus.EXTRACTING
    GlassCard(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    DirectionBadge(ActivityDirection.DOWNLOAD)
                    Text(item.title, color = colors.onBase, fontWeight = FontWeight.SemiBold)
                }
                val kindLabel = if (item.kind == DownloadKind.FIRMWARE) "Firmware" else "Game file"
                Text("$kindLabel • ${item.platformSlug} • ${item.fileName}", color = colors.onFaint, fontSize = Tokens.FontXs, modifier = Modifier.padding(top = 2.dp))
                if (item.status == DownloadStatus.DOWNLOADING || item.status == DownloadStatus.EXTRACTING) {
                    val progress = if (item.totalBytes > 0) (item.downloadedBytes.toFloat() / item.totalBytes).coerceIn(0f, 1f) else 0f
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier.fillMaxWidth().height(4.dp).padding(top = 8.dp).clip(RoundedCornerShape(Tokens.RadiusPill)),
                        color = colors.primary,
                        trackColor = colors.surfaceStrong,
                    )
                    Text(
                        "${formatBytes(item.downloadedBytes)} / ${formatBytes(item.totalBytes)}",
                        color = colors.onFaint,
                        fontSize = Tokens.FontXs,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
                item.error?.let { Text(it, color = Tokens.Danger, fontSize = Tokens.FontXs, modifier = Modifier.padding(top = 4.dp)) }
            }
            Text(statusLabel(item), color = statusColor(item, colors), fontSize = Tokens.FontSm, modifier = Modifier.padding(start = 12.dp))
            if (cancellable) {
                Box(Modifier.padding(start = 8.dp)) { FilterChip("Cancel", false, onClick = onCancel) }
            }
            FolderRevealButton { app.revealDownload(item) }
        }
    }
}

@Composable
private fun ActivityRow(app: AppState, entry: ActivityEntry) {
    val colors = LocalRomMCartColors.current
    val (label, color) = when (entry.status) {
        ActivityStatus.RUNNING -> "In progress" to colors.primary
        ActivityStatus.SUCCESS -> "Completed" to Tokens.Success
        ActivityStatus.FAILED -> "Failed" to Tokens.Danger
    }
    val typeLabel = if (entry.category == ActivityCategory.MEDIA) "Media" else "Save"
    GlassCard(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    DirectionBadge(entry.direction)
                    Text(entry.title, color = colors.onBase, fontWeight = FontWeight.SemiBold)
                }
                Text("$typeLabel • ${entry.subtitle}", color = colors.onFaint, fontSize = Tokens.FontXs, modifier = Modifier.padding(top = 2.dp))
                entry.error?.let { Text(it, color = Tokens.Danger, fontSize = Tokens.FontXs, modifier = Modifier.padding(top = 4.dp)) }
            }
            Text(label, color = color, fontSize = Tokens.FontSm, modifier = Modifier.padding(start = 12.dp))
            FolderRevealButton { app.revealActivity(entry) }
        }
    }
}

/** A small ↑ Upload / ↓ Download pill shown at the start of each row so transfer direction reads at a glance. */
@Composable
private fun DirectionBadge(direction: ActivityDirection) {
    val colors = LocalRomMCartColors.current
    val upload = direction == ActivityDirection.UPLOAD
    val tint = if (upload) colors.accent else colors.onMuted
    Row(
        Modifier.padding(end = 10.dp)
            .clip(RoundedCornerShape(Tokens.RadiusPill))
            .background(tint.copy(alpha = 0.14f))
            .padding(horizontal = 8.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            if (upload) Icons.Filled.ArrowUpward else Icons.Filled.ArrowDownward,
            contentDescription = if (upload) "Upload" else "Download",
            tint = tint,
            modifier = Modifier.size(12.dp),
        )
        Text(if (upload) "Upload" else "Download", color = tint, fontSize = Tokens.FontXs, fontWeight = FontWeight.Medium, modifier = Modifier.padding(start = 3.dp))
    }
}

/** Small folder button on the right of each row that opens the file's location in the system browser. */
@Composable
private fun FolderRevealButton(onClick: () -> Unit) {
    val colors = LocalRomMCartColors.current
    Tooltip("Open file location") {
        Box(
            Modifier.padding(start = 10.dp).size(26.dp).clip(RoundedCornerShape(Tokens.RadiusChip)).hoverButton(onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Filled.FolderOpen, contentDescription = "Open file location", tint = colors.onMuted, modifier = Modifier.size(17.dp))
        }
    }
}

private fun statusLabel(item: DownloadItem) = when (item.status) {
    DownloadStatus.QUEUED -> "Queued"
    DownloadStatus.DOWNLOADING -> "Downloading"
    DownloadStatus.EXTRACTING -> "Extracting"
    DownloadStatus.COMPLETED -> "Completed"
    DownloadStatus.FAILED -> "Failed"
    DownloadStatus.PAUSED -> "Paused"
    DownloadStatus.WAITING_FOR_STORAGE -> "Low space"
}

private fun statusColor(item: DownloadItem, colors: dev.rommcart.desktop.theme.RomMCartColors) = when (item.status) {
    DownloadStatus.COMPLETED -> Tokens.Success
    DownloadStatus.FAILED -> Tokens.Danger
    DownloadStatus.WAITING_FOR_STORAGE -> Tokens.Warning
    else -> colors.primary
}

private fun formatBytes(bytes: Long): String {
    if (bytes <= 0) return "0 B"
    val units = listOf("B", "KB", "MB", "GB")
    var value = bytes.toDouble()
    var unit = 0
    while (value >= 1024 && unit < units.size - 1) { value /= 1024; unit++ }
    return "%.1f %s".format(value, units[unit])
}
