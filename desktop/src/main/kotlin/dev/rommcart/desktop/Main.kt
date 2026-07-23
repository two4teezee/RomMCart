package dev.rommcart.desktop

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Tray
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import dev.rommcart.core.di.coreModule
import dev.rommcart.desktop.app.AppState
import dev.rommcart.desktop.app.desktopModule
import dev.rommcart.desktop.input.GamepadService
import dev.rommcart.desktop.input.InputDispatcher
import dev.rommcart.desktop.input.LocalInputDispatcher
import dev.rommcart.desktop.input.LocalModality
import dev.rommcart.desktop.input.ModalityTracker
import dev.rommcart.desktop.theme.RomMCartTheme
import dev.rommcart.desktop.theme.rememberWindowIconPainter
import dev.rommcart.desktop.theme.toColorOrNull
import dev.rommcart.desktop.ui.RootShell
import dev.rommcart.desktop.util.SingleInstance
import kotlinx.coroutines.CoroutineScope
import org.koin.core.context.startKoin
import org.koin.core.qualifier.named

fun main() = application {
    // slf4j-simple config (must be set before the first logger is created). Keep third-party
    // libraries quiet, but let our own dev.rommcart.* loggers surface auth/sync diagnostics.
    remember {
        System.setProperty("org.slf4j.simpleLogger.defaultLogLevel", "warn")
        System.setProperty("org.slf4j.simpleLogger.log.dev.rommcart", "info")
        System.setProperty("org.slf4j.simpleLogger.showThreadName", "false")
        System.setProperty("org.slf4j.simpleLogger.showDateTime", "true")
        System.setProperty("org.slf4j.simpleLogger.dateTimeFormat", "HH:mm:ss.SSS")
    }

    // Single-instance guard: if another instance is running, exit immediately.
    val primary = remember { SingleInstance.acquire() }
    if (!primary) {
        exitApplication()
        return@application
    }

    val koin = remember { startKoin { modules(coreModule, desktopModule) }.koin }
    val appState = remember { koin.get<AppState>() }
    val modality = remember { koin.get<ModalityTracker>() }
    val dispatcher = remember { koin.get<InputDispatcher>() }
    val appScope = remember { koin.get<CoroutineScope>(named("appScope")) }

    // Set from the window's focus state below; read from the gamepad poll thread, so it's atomic.
    val windowFocused = remember { java.util.concurrent.atomic.AtomicBoolean(false) }
    val gamepad = remember {
        // Gamepad polling runs on a background thread, but dispatching drives Compose focus/state, which
        // MUST happen on the UI thread (AWT EDT) — otherwise gamepad input corrupts/crashes composition.
        GamepadService(
            modality = modality,
            onEvent = { e -> java.awt.EventQueue.invokeLater { dispatcher.dispatch(e) } },
            scope = appScope,
            isActive = { windowFocused.get() },
        )
    }

    LaunchedEffect(Unit) {
        appState.boot()
        gamepad.start()
    }

    val settings by appState.settingsFlow.collectAsState()
    val windowState = rememberWindowState(size = DpSize(1440.dp, 900.dp))

    // Keep running in the tray so downloads/sync continue when the window closes.
    var windowVisible by remember { mutableStateOf(true) }

    // Square brand icon for the OS window/taskbar and tray; falls back to a glyph until it decodes.
    val brandIcon = rememberWindowIconPainter() ?: rememberVectorPainter(Icons.Filled.SportsEsports)

    Tray(
        icon = brandIcon,
        tooltip = "RomMCart",
        menu = {
            Item("Show RomMCart", onClick = { windowVisible = true })
            Item("Quit", onClick = { gamepad.stop(); SingleInstance.release(); exitApplication() })
        },
    )

    Window(
        onCloseRequest = { windowVisible = false },
        state = windowState,
        visible = windowVisible,
        title = "RomMCart",
        icon = brandIcon,
    ) {
        // Only let the gamepad drive the app while this window actually holds focus.
        val focused = androidx.compose.ui.platform.LocalWindowInfo.current.isWindowFocused
        LaunchedEffect(focused) { windowFocused.set(focused) }

        CompositionLocalProvider(
            LocalModality provides modality,
            LocalInputDispatcher provides dispatcher,
            dev.rommcart.desktop.input.LocalGamepadConnected provides gamepad.connected,
        ) {
            RomMCartTheme(themeMode = settings.theme, highlightColor = settings.highlightColor?.toColorOrNull()) {
                RootShell(appState)
            }
        }
    }
}
