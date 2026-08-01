package dev.rommcart.desktop.ui.widgets

import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AllInclusive
import androidx.compose.material.icons.filled.FilterAlt
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.rommcart.core.api.RomMStats
import dev.rommcart.core.model.Firmware
import dev.rommcart.desktop.app.AppState
import dev.rommcart.desktop.theme.Eyebrow
import dev.rommcart.desktop.theme.LocalRomMCartColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * Mirrors [LocalFilesWidget] but reports the *server-side* library instead of local disk usage. A
 * lower-left toggle switches between only-synced platforms and every platform on the server; the
 * displayed figures cycle every ten seconds between library counts (games / platforms / favorites)
 * and storage sizes (games / BIOS). A lower-right button opens the configured server. Off by default
 * (opt in via Settings › Widgets).
 *
 * "All platforms" figures come from data the client doesn't fully sync, so some values are sourced
 * from the server rather than the local DB: the games count from each platform's server-reported
 * `romCount`, and the game-storage size from `GET /api/stats` (cached; falls back to the last good
 * value, or "…" when never fetched). The Saves + States row is a server-wide total from that same
 * stats call, so it is identical in both scopes and shows "…" until stats are fetched.
 */
object ServerStorageWidget : HomeWidget {
    override val id = "server-storage"
    override val title = "Server Storage"
    override val description = "Your RomM library at a glance: counts and storage size, for synced or all platforms."
    override val size = WidgetSize.U1

    /** Sticky scope filter: false = synced platforms only, true = every platform on the server. */
    private const val TOGGLE_SHOW_ALL = "show-all"

    @Composable
    override fun Content(app: AppState, modifier: Modifier) {
        val colors = LocalRomMCartColors.current
        val settings by app.settingsFlow.collectAsState()
        val library by app.library.collectAsState()
        val connState by app.connectionState.collectAsState()
        val serverUrl = settings.serverUrl?.takeIf { it.isNotBlank() }

        // Scope: false = only synced platforms, true = every platform on the server.
        val showAll = toggleState(app, TOGGLE_SHOW_ALL)
        // Displayed frame; cycles counts (0) -> sizes (1) every ten seconds.
        var page by remember { mutableStateOf(0) }
        LaunchedEffect(Unit) {
            while (true) {
                delay(10_000)
                page = (page + 1) % 2
            }
        }

        // Server-wide totals come from /api/stats; keep the last good value across connection drops.
        var stats by remember { mutableStateOf<RomMStats?>(null) }
        LaunchedEffect(connState) { app.fetchServerStats()?.let { stats = it } }

        // Firmware carries per-platform ids, so it's walked off-thread to split synced vs. all.
        var firmware by remember { mutableStateOf<List<Firmware>?>(null) }
        LaunchedEffect(library.platforms) {
            withContext(Dispatchers.IO) { firmware = app.allFirmware() }
        }
        val syncedPlatformIds = remember(library.platforms) {
            library.platforms.filter { it.syncEnabled }.map { it.id }.toSet()
        }

        // Counts: games and platforms widen to the whole server in "all" mode. Saves + States is a
        // server-wide total from /api/stats (not platform-scoped), so it reads the same in both modes.
        val gamesCount = if (showAll) library.platforms.sumOf { it.romCount } else library.allGames.size
        // "All" counts only non-empty platforms (matches the server's own "platforms with roms" stat).
        val platformsCount =
            if (showAll) library.platforms.count { it.romCount > 0 } else syncedPlatformIds.size
        val savesStatesCount: Int? = stats?.let { it.saves + it.states }

        // Sizes: game bytes from /api/stats when "all" (else summed locally); BIOS filtered by scope.
        val gamesBytes: Long? =
            if (showAll) stats?.totalFilesizeBytes else library.allGames.sumOf { it.fileSizeBytes ?: 0L }
        val biosBytes: Long? = firmware?.let { fw ->
            (if (showAll) fw else fw.filter { it.platformId in syncedPlatformIds }).sumOf { it.fileSizeBytes }
        }

        WidgetCard(modifier = modifier, containerColor = colors.panel.copy(alpha = 0.4f)) {
            Column(Modifier.fillMaxSize().padding(10.dp)) {
                Eyebrow(if (showAll) "Server · All" else "Server · Synced")
                Spacer(Modifier.height(8.dp))
                Crossfade(targetState = page, label = "server-storage-frame") { p ->
                    Column(Modifier.fillMaxWidth()) {
                        if (p == 0) {
                            StatLine("Games", formatCount(gamesCount))
                            StatLine("Platforms", formatCount(platformsCount))
                            StatLine("Saves + States", savesStatesCount?.let { formatCount(it) } ?: "…")
                        } else {
                            StatLine("Game storage", gamesBytes)
                            StatLine("BIOS storage", biosBytes)
                        }
                    }
                }
                Spacer(Modifier.weight(1f))
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    WidgetIconButton(
                        if (showAll) Icons.Filled.AllInclusive else Icons.Filled.FilterAlt,
                        tooltip = if (showAll) {
                            "Showing all platforms — click to show synced only"
                        } else {
                            "Showing synced platforms — click to show all"
                        },
                        size = 26.dp,
                        iconSize = 15.dp,
                    ) { setToggle(app, TOGGLE_SHOW_ALL, !showAll) }
                    if (serverUrl != null) {
                        WidgetIconButton(
                            Icons.Filled.OpenInBrowser,
                            tooltip = "Open server",
                            size = 26.dp,
                            iconSize = 15.dp,
                        ) { app.openUrl(serverUrl) }
                    }
                }
            }
        }
    }
}

/** A plain integer with thousands separators, e.g. 1,234. */
private fun formatCount(n: Int): String = "%,d".format(n)
