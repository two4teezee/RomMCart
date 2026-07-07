package dev.argosy.desktop.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.LaunchedEffect
import dev.argosy.desktop.app.AppState
import dev.argosy.desktop.app.Screen
import dev.argosy.desktop.input.LocalFocusActions
import dev.argosy.desktop.theme.LocalArgosyColors
import dev.argosy.desktop.theme.Tokens

@Composable
fun SearchScreen(app: AppState) {
    val colors = LocalArgosyColors.current
    val focusActions = LocalFocusActions.current
    var query by remember { mutableStateOf("") }
    val results = remember(query) { app.searchGames(query) }
    val focusRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) { runCatching { focusRequester.requestFocus() } }

    Column(Modifier.fillMaxSize().background(colors.base)) {
        Text("Search", color = colors.onBase, fontSize = Tokens.Font3xl, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = Tokens.RowPad, top = Tokens.RowPad))
        Box(
            Modifier.padding(Tokens.RowPad).fillMaxWidth()
                .clip(RoundedCornerShape(Tokens.RadiusPill))
                .background(colors.surface)
                .padding(horizontal = 20.dp, vertical = 14.dp),
        ) {
            if (query.isEmpty()) Text("Type to search your library...", color = colors.onFaint)
            BasicTextField(
                value = query,
                onValueChange = { query = it },
                singleLine = true,
                textStyle = TextStyle(color = colors.onBase, fontSize = Tokens.FontLg),
                cursorBrush = SolidColor(colors.primary),
                modifier = Modifier.fillMaxWidth().focusRequester(focusRequester)
                    .onFocusChanged { focusActions.textInputFocused = it.isFocused },
            )
        }
        LazyVerticalGrid(
            columns = GridCells.Adaptive(150.dp),
            modifier = Modifier.fillMaxSize().padding(horizontal = Tokens.RowPad - 6.dp),
            contentPadding = PaddingValues(bottom = 48.dp),
        ) {
            items(results, key = { it.id }) { game ->
                GameCard(game, onOpen = { app.openGame(game.id, results.map { it.id }) })
            }
        }
    }
}
