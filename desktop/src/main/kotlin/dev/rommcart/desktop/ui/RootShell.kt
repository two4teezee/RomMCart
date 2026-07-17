package dev.rommcart.desktop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp
import dev.rommcart.core.api.ConnectionState
import dev.rommcart.desktop.app.AppState
import dev.rommcart.desktop.app.Screen
import dev.rommcart.desktop.input.FocusActions
import dev.rommcart.desktop.input.InputDispatcher
import dev.rommcart.desktop.input.InputEvent
import dev.rommcart.desktop.input.InputHandler
import dev.rommcart.desktop.input.InputModality
import dev.rommcart.desktop.input.LocalFocusActions
import dev.rommcart.desktop.input.LocalGamepadConnected
import dev.rommcart.desktop.input.LocalInputDispatcher
import dev.rommcart.desktop.input.LocalModality
import dev.rommcart.core.prefs.GamepadHintBarMode
import dev.rommcart.desktop.theme.LocalRomMCartColors
import dev.rommcart.desktop.theme.toColorOrNull
import dev.rommcart.desktop.ui.hints.FooterHostController
import dev.rommcart.desktop.ui.hints.GamepadHintBar
import dev.rommcart.desktop.ui.hints.LocalFooterHost
import androidx.compose.runtime.CompositionLocalProvider
import dev.rommcart.desktop.ui.overlay.QuickMenu
import dev.rommcart.desktop.ui.overlay.LaunchDialogs
import dev.rommcart.desktop.ui.screens.CollectionsScreen
import dev.rommcart.desktop.ui.screens.DownloadsScreen
import dev.rommcart.desktop.ui.screens.FirstRunScreen
import dev.rommcart.desktop.ui.screens.GameDetailScreen
import dev.rommcart.desktop.ui.screens.HomeScreen
import dev.rommcart.desktop.ui.screens.LibraryScreen
import dev.rommcart.desktop.ui.screens.SaveSyncScreen
import dev.rommcart.desktop.ui.screens.PlatformsScreen
import dev.rommcart.desktop.ui.screens.SettingsScreen

@Composable
fun RootShell(app: AppState) {
    val colors = LocalRomMCartColors.current
    val screen by app.screen.collectAsState()
    val focusManager = LocalFocusManager.current
    val dispatcher = LocalInputDispatcher.current
    val modality = LocalModality.current
    val focusActions = remember { FocusActions() }

    // Drives every screen's backdrop from the hovered element; reset per screen so each shows its own default.
    val backdropScope = rememberCoroutineScope()
    val backdrop = remember { BackdropController(backdropScope) }
    LaunchedEffect(screenKey(screen)) { backdrop.reset() }

    var quickMenuOpen by remember { mutableStateOf(false) }

    // Global gamepad/abstract-input handler: nav via focus traversal, actions via
    // the focused element's registered callbacks, plus overlays/back/sections.
    DisposableEffect(dispatcher, focusManager) {
        val handler = object : InputHandler {
            override fun onEvent(event: InputEvent): Boolean {
                when (event) {
                    InputEvent.UP -> focusManager.moveFocus(FocusDirection.Up)
                    InputEvent.DOWN -> focusManager.moveFocus(FocusDirection.Down)
                    InputEvent.LEFT -> focusManager.moveFocus(FocusDirection.Left)
                    InputEvent.RIGHT -> focusManager.moveFocus(FocusDirection.Right)
                    InputEvent.CONFIRM -> if (!focusActions.invokeConfirm()) focusManager.moveFocus(FocusDirection.Enter)
                    InputEvent.CONTEXT_MENU -> if (!focusActions.invokeContext()) return false
                    InputEvent.SECONDARY -> if (!focusActions.invokeSecondary()) return false
                    InputEvent.BACK -> {
                        when {
                            quickMenuOpen -> quickMenuOpen = false
                            else -> app.back()
                        }
                    }
                    InputEvent.QUICK_MENU, InputEvent.START -> quickMenuOpen = !quickMenuOpen
                    InputEvent.PAGE_LEFT -> cycleSection(app, -1)
                    InputEvent.PAGE_RIGHT -> cycleSection(app, 1)
                    else -> return false
                }
                return true
            }
        }
        val id = dispatcher.push(InputDispatcher.PRIORITY_SCREEN, handler)
        onDispose { dispatcher.removeHandler(handler) }
    }

    // Gamepad hint bar: registration host + visibility policy (Smart = controller connected). A short
    // fall-time keeps a flaky controller from flapping the bar.
    val footerHost = remember { FooterHostController() }
    val settings by app.settingsFlow.collectAsState()
    val gamepadConnected by LocalGamepadConnected.current.collectAsState()
    val barMode = settings.gamepadHintBar
    val wantBar = when (barMode) {
        GamepadHintBarMode.ALWAYS -> true
        GamepadHintBarMode.NEVER -> false
        GamepadHintBarMode.SMART -> gamepadConnected
    }
    var hintBarShown by remember { mutableStateOf(wantBar) }
    LaunchedEffect(wantBar) {
        if (wantBar) hintBarShown = true
        else { kotlinx.coroutines.delay(1000); hintBarShown = false }
    }
    val hintBarVisible = hintBarShown && footerHost.top != null

    val borderConfig = HighlightBorderConfig(
        enabled = settings.borderHighlightEnabled,
        onHover = settings.borderHighlightOnHover,
        onGamepad = settings.borderHighlightOnGamepad,
        color = settings.borderHighlightColor?.toColorOrNull(),
        width = settings.borderHighlightThickness.widthDp.dp,
    )
    val glowConfig = FocusGlowConfig(
        enabled = settings.focusGlowEnabled,
        onHover = settings.focusGlowOnHover,
        onGamepad = settings.focusGlowOnGamepad,
        intensity = settings.focusGlowIntensity,
        color = settings.focusGlowColor?.toColorOrNull(),
    )

    CompositionLocalProvider(
        LocalFocusActions provides focusActions,
        LocalBackdrop provides backdrop,
        LocalFooterHost provides footerHost,
        LocalHighlightBorder provides borderConfig,
        LocalFocusGlow provides glowConfig,
    ) {
        Column(Modifier.fillMaxSize().background(colors.base)) {
        Box(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                // Genuine mouse activity (a real cursor move, press, or wheel scroll) switches modality
                // back to MOUSE, so hover chrome returns and controller focus chrome hides. Crucially we
                // only count a Move whose position actually changed: controller navigation scrolls the
                // grid under a resting cursor, which emits synthetic same-position Move events — those
                // must NOT flip us back to MOUSE, or the highlight snaps to the card under the cursor.
                // Initial pass + no consume, so children still receive the events.
                .pointerInput(Unit) {
                    var last: androidx.compose.ui.geometry.Offset? = null
                    awaitPointerEventScope {
                        while (true) {
                            val e = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                            when (e.type) {
                                androidx.compose.ui.input.pointer.PointerEventType.Press,
                                androidx.compose.ui.input.pointer.PointerEventType.Scroll ->
                                    modality.report(InputModality.MOUSE)
                                androidx.compose.ui.input.pointer.PointerEventType.Move -> {
                                    val pos = e.changes.firstOrNull()?.position
                                    if (pos != null && pos != last) modality.report(InputModality.MOUSE)
                                    last = pos
                                }
                                else -> {}
                            }
                        }
                    }
                }
                .onPreviewKeyEvent { e ->
                    if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    // Let a focused text field handle its own keys (typing, backspace, arrow-key
                    // caret movement) instead of hijacking them as gamepad-style shortcuts.
                    if (focusActions.textInputFocused) return@onPreviewKeyEvent false
                    modality.report(InputModality.KEYBOARD)
                    val mapped = when (e.key) {
                        Key.DirectionUp -> InputEvent.UP
                        Key.DirectionDown -> InputEvent.DOWN
                        Key.DirectionLeft -> InputEvent.LEFT
                        Key.DirectionRight -> InputEvent.RIGHT
                        Key.Enter, Key.NumPadEnter, Key.Spacebar -> InputEvent.CONFIRM
                        Key.Escape, Key.Backspace -> InputEvent.BACK
                        Key.F -> InputEvent.QUICK_MENU
                        else -> null
                    }
                    if (mapped != null) dispatcher.dispatch(mapped) else false
                },
        ) {
            if (screen is Screen.FirstRun) {
                FirstRunScreen(app)
            } else {
                // One full-window backdrop behind everything (incl. the translucent nav rail), so the
                // art originates at the window's top-left and fills it. Screens register their art.
                BackdropLayer()
                Row(Modifier.fillMaxSize()) {
                    NavRail(app)
                    Box(Modifier.weight(1f).fillMaxSize()) {
                        // Preserve each destination's UI state (filters, sort, scroll position) across
                        // navigation, so returning to Library/Collections lands exactly where you left.
                        val stateHolder = rememberSaveableStateHolder()
                        stateHolder.SaveableStateProvider(screenKey(screen)) {
                            ScreenContent(app, screen)
                        }
                    }
                }
            }

            // Section back/forward arrows (top-right of Library/Collections). Hidden by a full-screen
            // overlay (media lightbox) and by an open right-side panel (filters / collection picker) —
            // otherwise the arrows sit over the panel and, being focusable, catch controller focus that
            // should stay inside the panel.
            val arrows by app.navArrows.collectAsState()
            val overlayOpen by app.overlayOpen.collectAsState()
            val rightPanelOpen by app.rightPanelOpen.collectAsState()
            if (arrows.visible && !overlayOpen && !rightPanelOpen) {
                SectionNavArrows(
                    arrows,
                    onBack = { app.sectionBack() },
                    onForward = { app.sectionForward() },
                    modifier = Modifier.align(Alignment.TopEnd).padding(top = 14.dp, end = 16.dp),
                )
            }

            // Connection banner (nudged below the arrows so they don't overlap).
            val conn by app.connectionState.collectAsState()
            if (conn is ConnectionState.Disconnected || conn is ConnectionState.Failed) {
                OfflineBadge(Modifier.align(Alignment.TopEnd).padding(top = if (arrows.visible) 60.dp else 16.dp, end = 16.dp))
            }

            // Persistent floating progress dock (bottom-right); shows live sync + download + save-sync
            // progress, plus a tappable conflict card and a fading post-play "saves synced" flash.
            val syncProgress by app.syncProgress.collectAsState()
            val downloadQueue by app.downloadQueue.collectAsState()
            val saveSyncProgress by app.saveSyncProgress.collectAsState()
            val saveConflicts by app.saveConflicts.collectAsState()
            val saveSyncFlash by app.saveSyncFlash.collectAsState()
            val mediaConvert by app.imageCache.convertProgress.collectAsState()
            val toast by app.toast.collectAsState()
            Column(
                Modifier.align(Alignment.BottomEnd).padding(20.dp),
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                // All transient feedback shares the one standardized bottom-right card.
                ToastFlash(toast)
                SaveSyncFlash(saveSyncFlash)
                ProgressDock(
                    syncProgress,
                    downloadQueue,
                    saveSyncProgress,
                    saveConflicts.size,
                    mediaConvert,
                    onResolveConflicts = { app.navigate(Screen.SaveSync) },
                )
            }

            if (quickMenuOpen) QuickMenu(app) { quickMenuOpen = false }

            LaunchDialogs(app)
        }

        // The gamepad hint bar sits below the content (a real layout sibling), so content — and the
        // floating progress dock inside the weighted Box above — shift up when it appears.
        androidx.compose.animation.AnimatedVisibility(
            visible = hintBarVisible,
            enter = androidx.compose.animation.expandVertically(),
            exit = androidx.compose.animation.shrinkVertically(),
        ) {
            GamepadHintBar(footerHost)
        }
        }
    }
}

@Composable
private fun SectionNavArrows(
    arrows: dev.rommcart.desktop.app.NavArrows,
    onBack: () -> Unit,
    onForward: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalRomMCartColors.current
    Row(
        modifier
            .clip(RoundedCornerShape(50))
            .background(colors.surface)
            .padding(horizontal = 4.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ArrowButton(Icons.Filled.ChevronLeft, "Back", arrows.canBack, onBack)
        ArrowButton(Icons.Filled.ChevronRight, "Forward", arrows.canForward, onForward)
    }
}

@Composable
private fun ArrowButton(icon: ImageVector, desc: String, enabled: Boolean, onClick: () -> Unit) {
    val colors = LocalRomMCartColors.current
    Box(
        Modifier.size(34.dp).clip(CircleShape).clickable(enabled = enabled) { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = desc, tint = if (enabled) colors.onBase else colors.onFaint, modifier = Modifier.size(22.dp))
    }
}

private fun cycleSection(app: AppState, delta: Int) {
    val sections = listOf(Screen.Home, Screen.Library, Screen.Collections, Screen.Platforms, Screen.Downloads, Screen.Settings)
    val current = app.screen.value
    val idx = sections.indexOfFirst { it::class == current::class }.takeIf { it >= 0 } ?: 0
    val next = ((idx + delta) % sections.size + sections.size) % sections.size
    app.goTop(sections[next])
}

/** Stable per-destination key so each screen's saved UI state (filters/scroll) is kept separate. */
private fun screenKey(s: Screen): String = when (s) {
    is Screen.GameDetail -> "game:${s.gameId}"
    is Screen.PlatformLibrary -> "platform:${s.platformId}"
    is Screen.CollectionView -> "collection:${s.collectionId}"
    else -> s::class.simpleName ?: "screen"
}

@Composable
private fun ScreenContent(app: AppState, screen: Screen) {
    when (screen) {
        is Screen.Home -> HomeScreen(app)
        is Screen.Library -> LibraryScreen(app, null)
        is Screen.PlatformLibrary -> LibraryScreen(app, screen.platformId)
        is Screen.Collections -> CollectionsScreen(app)
        is Screen.CollectionView -> CollectionsScreen(app, screen.collectionId)
        is Screen.Downloads -> DownloadsScreen(app)
        is Screen.SaveSync -> SaveSyncScreen(app)
        is Screen.Settings -> SettingsScreen(app)
        is Screen.Platforms -> PlatformsScreen(app)
        // key() so stepping game→game (Previous/Next) disposes the old subtree and builds fresh Skia
        // graphics layers, instead of recomposing in place — reusing the blurred backdrop + clip layers
        // across the swap corrupts rounded corners / box-art cropping.
        is Screen.GameDetail -> androidx.compose.runtime.key(screen.gameId) { GameDetailScreen(app, screen.gameId) }
        is Screen.FirstRun -> {}
    }
}
