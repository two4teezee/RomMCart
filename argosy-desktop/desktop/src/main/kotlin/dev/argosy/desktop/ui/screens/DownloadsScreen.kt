package dev.argosy.desktop.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.argosy.core.model.DownloadItem
import dev.argosy.core.model.DownloadStatus
import dev.argosy.desktop.app.AppState
import dev.argosy.desktop.theme.GlassPanel
import dev.argosy.desktop.theme.LocalArgosyColors
import dev.argosy.desktop.theme.Tokens

@Composable
fun DownloadsScreen(app: AppState) {
    val colors = LocalArgosyColors.current
    val queue by app.downloadQueue.collectAsState()

    Column(Modifier.fillMaxSize().background(colors.base)) {
        Row(Modifier.fillMaxWidth().padding(Tokens.RowPad), verticalAlignment = Alignment.CenterVertically) {
            Text("Downloads", color = colors.onBase, fontSize = Tokens.Font3xl, fontWeight = FontWeight.Bold)
            Box(Modifier.weight(1f))
            FilterChip("Clear Completed and Failed", false) { app.downloadManager.clearCompletedAndFailed() }
        }
        if (queue.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("No downloads.", color = colors.onMuted)
            }
        } else {
            LazyColumn(Modifier.fillMaxSize().padding(horizontal = Tokens.RowPad), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(queue, key = { it.id }) { item ->
                    DownloadRow(item) { app.downloadManager.cancel(item.id) }
                }
            }
        }
    }
}

@Composable
private fun DownloadRow(item: DownloadItem, onCancel: () -> Unit) {
    val colors = LocalArgosyColors.current
    val cancellable = item.status == DownloadStatus.QUEUED || item.status == DownloadStatus.DOWNLOADING || item.status == DownloadStatus.EXTRACTING
    GlassPanel(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(item.title, color = colors.onBase, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                Text(statusLabel(item), color = statusColor(item, colors), fontSize = Tokens.FontSm)
                if (cancellable) {
                    Box(Modifier.padding(start = 8.dp)) { FilterChip("Cancel", false, onClick = onCancel) }
                }
            }
            Text("${item.platformSlug} • ${item.fileName}", color = colors.onFaint, fontSize = Tokens.FontXs, modifier = Modifier.padding(top = 2.dp))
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

private fun statusColor(item: DownloadItem, colors: dev.argosy.desktop.theme.ArgosyColors) = when (item.status) {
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
