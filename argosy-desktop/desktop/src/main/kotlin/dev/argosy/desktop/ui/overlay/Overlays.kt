package dev.argosy.desktop.ui.overlay

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.argosy.core.prefs.ThemeMode
import dev.argosy.desktop.app.AppState
import dev.argosy.desktop.app.Screen
import dev.argosy.desktop.theme.GlassPanel
import dev.argosy.desktop.theme.LocalArgosyColors
import dev.argosy.desktop.theme.Tokens
import dev.argosy.desktop.ui.focusItem
import dev.argosy.desktop.ui.isFocused
import dev.argosy.desktop.ui.rememberInteraction
import dev.argosy.desktop.ui.screens.FilterChip

/** L3 Quick Menu: fast discovery (search, random, most played, favorites). */
@Composable
fun QuickMenu(app: AppState, onDismiss: () -> Unit) {
    val colors = LocalArgosyColors.current
    Box(Modifier.fillMaxSize().background(colors.scrim).clickable(onClick = onDismiss)) {
        GlassPanel(Modifier.align(Alignment.Center).width(420.dp)) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Quick Menu", color = colors.onBase, fontSize = Tokens.FontXl, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 8.dp))
                QuickItem("Search") { onDismiss(); app.navigate(Screen.Search) }
                QuickItem("Random game") {
                    onDismiss()
                    app.library.value.allGames.randomOrNull()?.let { app.navigate(Screen.GameDetail(it.id)) }
                }
                QuickItem("Continue playing") { onDismiss(); app.goTop(Screen.Home) }
                QuickItem("Favorites") { onDismiss(); app.navigate(Screen.Library) }
                QuickItem("Downloads") { onDismiss(); app.goTop(Screen.Downloads) }
                QuickItem("Settings") { onDismiss(); app.goTop(Screen.Settings) }
            }
        }
    }
}

@Composable
private fun QuickItem(label: String, onClick: () -> Unit) {
    val colors = LocalArgosyColors.current
    val interaction = rememberInteraction()
    val focused = interaction.isFocused()
    Box(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(Tokens.RadiusCard))
            .background(if (focused) colors.surfaceStrong else Color.Transparent)
            .focusItem(interaction, onConfirm = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Text(label, color = if (focused) colors.onBase else colors.onMuted)
    }
}

/** R3 Quick Settings: right-side panel for theme, sounds, sync. */
@Composable
fun QuickSettings(app: AppState, onDismiss: () -> Unit) {
    val colors = LocalArgosyColors.current
    val settings by app.settingsFlow.collectAsState()
    Box(Modifier.fillMaxSize().background(colors.scrim).clickable(onClick = onDismiss)) {
        GlassPanel(Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(340.dp), cornerRadius = 0.dp) {
            Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text("Quick Settings", color = colors.onBase, fontSize = Tokens.FontXl, fontWeight = FontWeight.Bold)
                Text("Theme", color = colors.onMuted, fontSize = Tokens.FontSm)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ThemeMode.entries.forEach { mode ->
                        FilterChip(mode.name.lowercase().replaceFirstChar { it.uppercase() }, settings.theme == mode) {
                            app.settings.update { it.copy(theme = mode) }
                        }
                    }
                }
                ToggleRow("UI sounds", settings.uiSoundsEnabled) { app.settings.update { it.copy(uiSoundsEnabled = !it.uiSoundsEnabled) } }
                ToggleRow("Save sync", settings.saveSyncEnabled) { app.settings.update { it.copy(saveSyncEnabled = !it.saveSyncEnabled) } }
                ToggleRow("CRT mode", settings.crtMode) { app.settings.update { it.copy(crtMode = !it.crtMode) } }
            }
        }
    }
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, onToggle: () -> Unit) {
    val colors = LocalArgosyColors.current
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = colors.onBase, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = { onToggle() })
    }
}

/** Toast/snackbar. */
@Composable
fun Toast(message: String, modifier: Modifier = Modifier) {
    val colors = LocalArgosyColors.current
    Box(
        modifier.clip(RoundedCornerShape(Tokens.RadiusPill)).background(colors.panel).padding(horizontal = 20.dp, vertical = 12.dp),
    ) {
        Text(message, color = colors.onBase)
    }
}

/** Dialogs for disc choice and "no emulator" launch results. */
@Composable
fun LaunchDialogs(app: AppState) {
    val colors = LocalArgosyColors.current
    val result by app.launchResult.collectAsState()
    when (val r = result) {
        is dev.argosy.core.emulator.LaunchResult.NeedsDiscChoice -> {
            Box(Modifier.fillMaxSize().background(colors.scrim).clickable { app.dismissLaunchResult() }) {
                GlassPanel(Modifier.align(Alignment.Center).width(420.dp)) {
                    Column(Modifier.padding(20.dp)) {
                        Text("Choose a disc", color = colors.onBase, fontSize = Tokens.FontXl, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 12.dp))
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(r.discs, key = { it.gameFileId }) { disc ->
                                QuickItem(disc.label) {
                                    app.dismissLaunchResult()
                                    app.launch(r.game, disc.path)
                                }
                            }
                        }
                    }
                }
            }
        }
        is dev.argosy.core.emulator.LaunchResult.NeedsEmulator -> {
            Box(Modifier.fillMaxSize().background(colors.scrim).clickable { app.dismissLaunchResult() }) {
                GlassPanel(Modifier.align(Alignment.Center).width(420.dp)) {
                    Column(Modifier.padding(24.dp)) {
                        Text("No emulator configured", color = colors.onBase, fontSize = Tokens.FontXl, fontWeight = FontWeight.Bold)
                        Text(
                            "No emulator was found for ${r.game.platformSlug}. Install one and rescan in Settings > Emulators.",
                            color = colors.onMuted,
                            modifier = Modifier.padding(top = 8.dp, bottom = 16.dp),
                        )
                        FilterChip("Open Emulator Settings", false) { app.dismissLaunchResult(); app.goTop(Screen.Settings) }
                    }
                }
            }
        }
        else -> {}
    }
}
