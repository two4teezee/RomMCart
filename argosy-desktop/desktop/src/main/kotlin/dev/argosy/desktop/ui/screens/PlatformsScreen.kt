package dev.argosy.desktop.ui.screens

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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.argosy.desktop.app.AppState
import dev.argosy.desktop.app.Screen
import dev.argosy.desktop.theme.LocalArgosyColors
import dev.argosy.desktop.theme.Tokens

/** Full-screen grid of platform tiles — the same tiles the Home screen shows in its Platforms rail. */
@Composable
fun PlatformsScreen(app: AppState) {
    val colors = LocalArgosyColors.current
    val library by app.library.collectAsState()
    val platforms = library.browsablePlatforms
    val gridState = rememberLazyGridState()

    Column(Modifier.fillMaxSize().background(colors.base)) {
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
