package dev.rommcart.desktop.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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

/** Full-screen grid of platform tiles — the same tiles the Home screen shows in its Platforms rail. */
@Composable
fun PlatformsScreen(app: AppState) {
    dev.rommcart.desktop.ui.hints.ScreenHints(
        dev.rommcart.desktop.input.InputButton.DPAD to "Navigate",
        dev.rommcart.desktop.input.InputButton.LB_RB to "Section",
        dev.rommcart.desktop.input.InputButton.B to "Back",
        dev.rommcart.desktop.input.InputButton.A to "Open",
    )
    val colors = LocalRomMCartColors.current
    val library by app.library.collectAsState()
    val platforms = library.browsablePlatforms
    val gridState = rememberLazyGridState()

    Box(Modifier.fillMaxSize()) {
        // Backdrop (a random platform icon at 300%) is drawn by the window-level BackdropLayer.
        dev.rommcart.desktop.ui.RegisterBackdrop(rememberRandomPlatformIcon(platforms), zoom = 3f)
        Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(Tokens.RowPad), verticalAlignment = Alignment.CenterVertically) {
            Column {
                Text("Platforms", color = colors.onBase, fontSize = Tokens.Font3xl, fontWeight = FontWeight.Bold)
                Text("${platforms.size} platforms", color = colors.onMuted, fontSize = Tokens.FontSm, modifier = Modifier.padding(top = 2.dp))
            }
        }
        if (platforms.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("No platforms in your library yet.", color = colors.onMuted)
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 176.dp),
                state = gridState,
                modifier = Modifier.fillMaxSize().padding(horizontal = Tokens.RowPad - 6.dp),
                contentPadding = PaddingValues(bottom = 48.dp),
            ) {
                items(platforms, key = { it.id }) { platform ->
                    PlatformTile(platform) { app.navigate(Screen.PlatformLibrary(platform.id)) }
                }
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
