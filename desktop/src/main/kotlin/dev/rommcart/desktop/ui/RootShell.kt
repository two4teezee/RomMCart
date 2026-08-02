package dev.rommcart.desktop.ui

import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.core.tween
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.ui.draw.clip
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
import dev.rommcart.desktop.ui.screens.LocalBoxArtWidth
import dev.rommcart.desktop.ui.screens.LocalDoNotCropBoxArt
import dev.rommcart.desktop.ui.screens.width
import dev.rommcart.desktop.ui.screens.LibraryScreen
import dev.rommcart.desktop.ui.screens.SaveSyncScreen
import dev.rommcart.desktop.ui.screens.PlatformsScreen
import dev.rommcart.desktop.ui.screens.SettingsScreen

@OptIn(ExperimentalSharedTransitionApi::class)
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

    // Settings section to open on the next Settings entry — set when the first-run wizard finishes into
    // a specific tab, consumed by [SettingsScreen] on arrival.
    var pendingSettingsSection by remember { mutableStateOf<dev.rommcart.desktop.ui.screens.SettingsSection?>(null) }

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
    val innerShadowConfig = BoxArtInnerShadowConfig(
        enabled = settings.boxArtInnerShadowEnabled,
        onHover = settings.boxArtInnerShadowOnHover,
        onGamepad = settings.boxArtInnerShadowOnGamepad,
        intensity = settings.boxArtInnerShadowIntensity,
        color = settings.boxArtInnerShadowColor?.toColorOrNull(),
    )
    val backdropStyle = dev.rommcart.desktop.theme.BackdropStyle(
        blur = settings.backdropBlur,
        tint = settings.backdropTint,
    )

    CompositionLocalProvider(
        LocalFocusActions provides focusActions,
        LocalBackdrop provides backdrop,
        LocalFooterHost provides footerHost,
        LocalHighlightBorder provides borderConfig,
        LocalFocusGlow provides glowConfig,
        LocalBoxArtInnerShadow provides innerShadowConfig,
        dev.rommcart.desktop.theme.LocalBackdropStyle provides backdropStyle,
        LocalBoxArtWidth provides settings.boxArtSize.width,
        LocalDoNotCropBoxArt provides settings.doNotCropBoxArt,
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
                FirstRunScreen(app, onOpenSettings = { pendingSettingsSection = it; app.goTop(Screen.Settings) })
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
                        // Shared-element cover morph + content crossfade, the Compose analogue of RomM's
                        // web View-Transitions. Only a game-detail enter/leave animates; everything else
                        // snaps, preserving the app's instant nav feel.
                        androidx.compose.animation.SharedTransitionLayout {
                            androidx.compose.animation.AnimatedContent(
                                targetState = screen,
                                contentKey = { screenKey(it) },
                                transitionSpec = {
                                    // Morph when a game detail or an expanded collection is entering or
                                    // leaving — but not between two of the same kind (e.g. prev/next game,
                                    // which should stay instant).
                                    fun morphable(s: Screen) =
                                        s is Screen.GameDetail || s is Screen.CollectionView
                                    val morph = (morphable(targetState) || morphable(initialState)) &&
                                        targetState::class != initialState::class
                                    if (morph) {
                                        (androidx.compose.animation.fadeIn(tween(CoverMorphMillis)) togetherWith
                                            androidx.compose.animation.fadeOut(tween(CoverMorphMillis)))
                                            .using(androidx.compose.animation.SizeTransform(clip = false))
                                    } else {
                                        androidx.compose.animation.EnterTransition.None togetherWith
                                            androidx.compose.animation.ExitTransition.None
                                    }
                                },
                                modifier = Modifier.fillMaxSize(),
                                label = "screen",
                            ) { target ->
                                CompositionLocalProvider(
                                    LocalSharedTransitionScope provides this@SharedTransitionLayout,
                                    LocalNavAnimatedScope provides this@AnimatedContent,
                                ) {
                                    stateHolder.SaveableStateProvider(screenKey(target)) {
                                        ScreenContent(
                                            app,
                                            target,
                                            pendingSettingsSection,
                                        ) { pendingSettingsSection = null }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Connection banner. The back/forward arrows used to sit above it in this corner; they now
            // live in the nav rail, so it can claim the top-right outright.
            val conn by app.connectionState.collectAsState()
            if (conn is ConnectionState.Disconnected || conn is ConnectionState.Failed) {
                OfflineBadge(Modifier.align(Alignment.TopEnd).padding(top = 16.dp, end = 16.dp))
            }

            // Persistent floating progress dock (bottom-right); shows live sync + download + save-sync
            // progress, plus a tappable conflict card and a fading post-play "saves synced" flash.
            val syncProgress by app.syncProgress.collectAsState()
            val downloadQueue by app.downloadQueue.collectAsState()
            val saveSyncProgress by app.saveSyncProgress.collectAsState()
            val saveConflicts by app.saveConflicts.collectAsState()
            val saveSyncFlash by app.saveSyncFlash.collectAsState()
            val mediaConvert by app.imageCache.convertProgress.collectAsState()
            val syncTask by app.syncTask.collectAsState()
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
                    syncTask,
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
private fun ScreenContent(
    app: AppState,
    screen: Screen,
    // Settings deep-link (set by the first-run wizard's finish buttons), applied to the next Settings
    // open and cleared once used. Kept out of [Screen] so nav-rail tab equality stays a plain object check.
    pendingSettingsSection: dev.rommcart.desktop.ui.screens.SettingsSection? = null,
    onSettingsSectionConsumed: () -> Unit = {},
) {
    when (screen) {
        is Screen.Home -> HomeScreen(app)
        is Screen.Library -> LibraryScreen(app, null)
        is Screen.PlatformLibrary -> LibraryScreen(app, screen.platformId)
        is Screen.Collections -> CollectionsScreen(app)
        is Screen.CollectionView -> CollectionsScreen(app, screen.collectionId)
        is Screen.Downloads -> DownloadsScreen(app)
        is Screen.SaveSync -> SaveSyncScreen(app)
        is Screen.Settings -> SettingsScreen(app, pendingSettingsSection, onSettingsSectionConsumed)
        is Screen.Platforms -> PlatformsScreen(app)
        // key() so stepping game→game (Previous/Next) disposes the old subtree and builds fresh Skia
        // graphics layers, instead of recomposing in place — reusing the blurred backdrop + clip layers
        // across the swap corrupts rounded corners / box-art cropping.
        is Screen.GameDetail -> androidx.compose.runtime.key(screen.gameId) { GameDetailScreen(app, screen.gameId) }
        is Screen.FirstRun -> {}
    }
}
