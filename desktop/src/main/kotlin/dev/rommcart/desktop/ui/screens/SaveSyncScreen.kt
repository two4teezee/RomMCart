package dev.rommcart.desktop.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.rommcart.core.model.SaveSyncRecord
import dev.rommcart.desktop.app.AppState
import dev.rommcart.desktop.theme.GlassPanel
import dev.rommcart.desktop.theme.LocalRomMCartColors
import dev.rommcart.desktop.theme.Tokens

@Composable
fun SaveSyncScreen(app: AppState) {
    dev.rommcart.desktop.ui.hints.ScreenHints(
        dev.rommcart.desktop.input.InputButton.DPAD to "Navigate",
        dev.rommcart.desktop.input.InputButton.B to "Back",
        dev.rommcart.desktop.input.InputButton.A to "Select",
    )
    val colors = LocalRomMCartColors.current
    val conflicts by app.saveConflicts.collectAsState()
    val conn by app.connectionState.collectAsState()
    val progress by app.saveSyncProgress.collectAsState()
    val connected = conn is dev.rommcart.core.api.ConnectionState.Connected

    Column(Modifier.fillMaxSize().background(colors.base)) {
        Row(Modifier.fillMaxWidth().padding(Tokens.RowPad), verticalAlignment = Alignment.CenterVertically) {
            Text("Save Sync", color = colors.onBase, fontSize = Tokens.Font3xl, fontWeight = FontWeight.Bold)
            Box(Modifier.weight(1f))
            FilterChip(if (progress.running) "Syncing…" else "Sync Now", false, enabled = connected && !progress.running, outlined = true) { app.syncAllSaves() }
            Box(Modifier.padding(start = 12.dp)) {
                Text(if (connected) "Connected" else "Offline", color = if (connected) Tokens.Success else Tokens.Warning)
            }
        }

        if (conflicts.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("No save conflicts. Everything is in sync.", color = colors.onMuted)
            }
        } else {
            Text(
                "Conflicts require your decision:",
                color = colors.onMuted,
                modifier = Modifier.padding(horizontal = Tokens.RowPad, vertical = 8.dp),
            )
            LazyColumn(Modifier.fillMaxSize().padding(horizontal = Tokens.RowPad), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(conflicts, key = { it.id }) { record -> ConflictRow(app, record) }
            }
        }
    }
}

@Composable
private fun ConflictRow(app: AppState, record: SaveSyncRecord) {
    val colors = LocalRomMCartColors.current
    GlassPanel(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp)) {
            val game = app.gameById(record.gameId)
            Text(game?.title ?: "Unknown game", color = colors.onBase, fontWeight = FontWeight.SemiBold)
            Text(record.fileName, color = colors.onFaint, fontSize = Tokens.FontSm)
            Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip("Keep Local", false) { app.resolveConflict(record, keepLocal = true) }
                FilterChip("Keep Server", false) { app.resolveConflict(record, keepLocal = false) }
            }
        }
    }
}
