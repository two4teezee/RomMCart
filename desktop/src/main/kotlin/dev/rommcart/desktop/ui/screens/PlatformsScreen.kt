package dev.rommcart.desktop.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.rommcart.core.model.Platform
import dev.rommcart.desktop.app.AppState
import dev.rommcart.desktop.app.Screen
import dev.rommcart.desktop.theme.ArtBackdrop
import dev.rommcart.desktop.theme.LocalRomMCartColors
import dev.rommcart.desktop.theme.Tokens
import dev.rommcart.desktop.theme.rememberPlatformIconPainter
import dev.rommcart.desktop.ui.dragScroll

private enum class PlatformsTab { PLATFORMS, SYNC }

/** Full-screen grid of platform tiles, plus a "Sync Settings" tab for choosing which to keep synced. */
@Composable
fun PlatformsScreen(app: AppState) {
    var tab by remember { mutableStateOf(PlatformsTab.PLATFORMS) }
    dev.rommcart.desktop.ui.hints.ScreenHints(
        dev.rommcart.desktop.input.InputButton.DPAD to "Navigate",
        dev.rommcart.desktop.input.InputButton.LT_RT to "Tabs",
        dev.rommcart.desktop.input.InputButton.LB_RB to "Section",
        dev.rommcart.desktop.input.InputButton.B to "Back",
        dev.rommcart.desktop.input.InputButton.A to "Open",
    )
    // Triggers step between the two tabs, matching the platform detail view.
    dev.rommcart.desktop.input.ScreenInputHandler {
        when (it) {
            dev.rommcart.desktop.input.InputEvent.TRIGGER_LEFT -> { tab = PlatformsTab.PLATFORMS; true }
            dev.rommcart.desktop.input.InputEvent.TRIGGER_RIGHT -> { tab = PlatformsTab.SYNC; true }
            else -> false
        }
    }
    val colors = LocalRomMCartColors.current
    val library by app.library.collectAsState()
    val platforms = library.browsablePlatforms
    val gridState = rememberLazyGridState()

    Box(Modifier.fillMaxSize()) {
        // Backdrop (a random platform icon at 300%) is drawn by the window-level BackdropLayer.
        dev.rommcart.desktop.ui.RegisterBackdrop(rememberRandomPlatformIcon(platforms), zoom = 3f)
        Column(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxWidth().padding(start = Tokens.RowPad, end = Tokens.RowPad, top = Tokens.ScreenHeaderTop)) {
                Text("Platforms", color = colors.onBase, fontSize = Tokens.Font3xl, fontWeight = FontWeight.Bold)
                Text("${platforms.size} platforms", color = colors.onMuted, fontSize = Tokens.FontSm, modifier = Modifier.padding(top = 2.dp))
                Spacer(Modifier.height(12.dp))
                dev.rommcart.desktop.ui.UnderlineTabBar(
                    tabs = listOf(PlatformsTab.PLATFORMS to "Platforms", PlatformsTab.SYNC to "Sync Settings"),
                    selected = tab,
                    onSelect = { tab = it },
                )
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when (tab) {
                    PlatformsTab.PLATFORMS -> if (platforms.isEmpty()) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text("No platforms in your library yet.", color = colors.onMuted)
                        }
                    } else {
                        LazyVerticalGrid(
                            columns = GridCells.Adaptive(minSize = 176.dp),
                            state = gridState,
                            modifier = Modifier.fillMaxSize().padding(horizontal = Tokens.RowPad - 6.dp, vertical = 14.dp)
                                .dragScroll(gridState, Orientation.Vertical),
                            contentPadding = PaddingValues(bottom = 48.dp),
                        ) {
                            items(platforms, key = { it.id }) { platform ->
                                PlatformTile(platform) { app.navigate(Screen.PlatformLibrary(platform.id)) }
                            }
                        }
                    }
                    PlatformsTab.SYNC -> PlatformSyncSettings(
                        app,
                        Modifier.fillMaxSize().padding(start = Tokens.RowPad, end = Tokens.RowPad, top = 14.dp, bottom = Tokens.RowPad),
                    )
                }
            }
        }
    }
}

/**
 * Picks a random platform's icon for the blurred backdrop, keeping the same pick as long as that
 * platform stays in the list (so it doesn't reshuffle on every recomposition), and persists it across
 * navigation via [rememberSaveable].
 */
@Composable
fun rememberRandomPlatformIcon(platforms: List<Platform>): Painter? {
    var pickedId by rememberSaveable { mutableStateOf(-1L) }
    val picked = remember(platforms, pickedId) {
        platforms.firstOrNull { it.id == pickedId } ?: platforms.filter { it.slug.isNotBlank() }.randomOrNull()
    }
    LaunchedEffect(picked?.id) { picked?.let { pickedId = it.id } }
    return rememberPlatformIconPainter(picked?.slug)
}
