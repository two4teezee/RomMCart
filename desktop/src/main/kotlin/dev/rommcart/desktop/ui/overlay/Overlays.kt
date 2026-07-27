package dev.rommcart.desktop.ui.overlay

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.rommcart.desktop.app.AppState
import dev.rommcart.desktop.app.Screen
import dev.rommcart.desktop.input.InputButton
import dev.rommcart.desktop.input.InputDispatcher
import dev.rommcart.desktop.input.InputEvent
import dev.rommcart.desktop.input.ScreenInputHandler
import dev.rommcart.desktop.ui.hints.ScreenHints
import dev.rommcart.desktop.theme.GlassPanel
import dev.rommcart.desktop.theme.LocalRomMCartColors
import dev.rommcart.desktop.theme.Tokens
import dev.rommcart.desktop.ui.focusGlow
import dev.rommcart.desktop.ui.focusItem
import dev.rommcart.desktop.ui.hoverHighlight
import dev.rommcart.desktop.ui.isFocused
import dev.rommcart.desktop.ui.isHovered
import dev.rommcart.desktop.ui.rememberInteraction
import dev.rommcart.desktop.ui.screens.FilterChip

/** One selectable Quick Menu action. */
private class QuickAction(val label: String, val action: () -> Unit)

/** L3 Quick Menu: fast discovery (search, random, most played, favorites). */
@Composable
fun QuickMenu(app: AppState, onDismiss: () -> Unit) {
    val colors = LocalRomMCartColors.current
    ScreenHints(InputButton.DPAD to "Navigate", InputButton.B to "Close", InputButton.A to "Select")

    val items = remember {
        listOf(
            QuickAction("Platforms") { onDismiss(); app.goTop(Screen.Platforms) },
            QuickAction("Random game") { onDismiss(); app.library.value.allGames.randomOrNull()?.let { app.openGame(it.id) } },
            QuickAction("Continue playing") { onDismiss(); app.goTop(Screen.Home) },
            QuickAction("Favorites") { onDismiss(); app.navigate(Screen.Library) },
            QuickAction("Downloads") { onDismiss(); app.goTop(Screen.Downloads) },
            QuickAction("Settings") { onDismiss(); app.goTop(Screen.Settings) },
        )
    }
    val requesters = remember { List(items.size) { FocusRequester() } }
    var focusedIdx by remember { mutableStateOf(0) }

    // The menu OWNS input while open (PRIORITY_MODAL): it drives its own d-pad focus by index and invokes
    // the focused action on confirm, so nothing leaks to the screen beneath the scrim. This is why a bare
    // overlay (no Popup focus scope) still selects reliably — we never depend on global focus traversal.
    ScreenInputHandler(InputDispatcher.PRIORITY_MODAL) { e ->
        when (e) {
            InputEvent.BACK, InputEvent.QUICK_MENU, InputEvent.START -> { onDismiss(); true }
            InputEvent.UP -> { focusedIdx = (focusedIdx - 1 + items.size) % items.size; runCatching { requesters[focusedIdx].requestFocus() }; true }
            InputEvent.DOWN -> { focusedIdx = (focusedIdx + 1) % items.size; runCatching { requesters[focusedIdx].requestFocus() }; true }
            InputEvent.CONFIRM -> { items[focusedIdx].action(); true }
            InputEvent.PAGE_LEFT, InputEvent.PAGE_RIGHT -> true
            else -> false
        }
    }
    // Land focus in the menu once it's laid out, so the very first d-pad press moves within it.
    LaunchedEffect(Unit) { withFrameNanos {}; runCatching { requesters.first().requestFocus() } }

    Box(Modifier.fillMaxSize().background(colors.scrim).clickable(onClick = onDismiss)) {
        GlassPanel(Modifier.align(Alignment.Center).width(420.dp)) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Quick Menu", color = colors.onBase, fontSize = Tokens.FontXl, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 8.dp))
                items.forEachIndexed { i, item ->
                    QuickItem(item.label, focusRequester = requesters[i], onFocused = { focusedIdx = i }, onClick = item.action)
                }
            }
        }
    }
}

@Composable
private fun QuickItem(
    label: String,
    focusRequester: FocusRequester? = null,
    onFocused: () -> Unit = {},
    onClick: () -> Unit,
) {
    val colors = LocalRomMCartColors.current
    val interaction = rememberInteraction()
    val focused = interaction.isFocused()
    val hovered = interaction.isHovered()
    Box(
        Modifier.fillMaxWidth()
            .focusGlow(interaction, RoundedCornerShape(Tokens.RadiusCard))
            .clip(RoundedCornerShape(Tokens.RadiusCard))
            .background(if (focused) colors.surfaceStrong else Color.Transparent)
            .hoverHighlight(hovered && !focused)
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .onFocusChanged { if (it.isFocused) onFocused() }
            .focusItem(interaction, onConfirm = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Text(label, color = if (focused) colors.onBase else colors.onMuted)
    }
}

/** Dialogs for disc choice and "no emulator" launch results. */
@Composable
fun LaunchDialogs(app: AppState) {
    val colors = LocalRomMCartColors.current
    val result by app.launchResult.collectAsState()
    when (val r = result) {
        is dev.rommcart.core.emulator.LaunchResult.NeedsDiscChoice -> {
            ScreenHints(InputButton.B to "Cancel", InputButton.A to "Select")
            ScreenInputHandler(InputDispatcher.PRIORITY_MODAL) { e ->
                when (e) {
                    InputEvent.BACK -> { app.dismissLaunchResult(); true }
                    InputEvent.QUICK_MENU, InputEvent.START, InputEvent.PAGE_LEFT, InputEvent.PAGE_RIGHT -> true
                    else -> false
                }
            }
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
        is dev.rommcart.core.emulator.LaunchResult.NeedsEmulator -> {
            ScreenHints(InputButton.B to "Close", InputButton.A to "Select")
            ScreenInputHandler(InputDispatcher.PRIORITY_MODAL) { e ->
                when (e) {
                    InputEvent.BACK -> { app.dismissLaunchResult(); true }
                    InputEvent.QUICK_MENU, InputEvent.START, InputEvent.PAGE_LEFT, InputEvent.PAGE_RIGHT -> true
                    else -> false
                }
            }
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
