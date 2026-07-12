package dev.argosy.desktop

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
import dev.argosy.core.di.coreModule
import dev.argosy.desktop.app.AppState
import dev.argosy.desktop.app.desktopModule
import dev.argosy.desktop.input.GamepadService
import dev.argosy.desktop.input.InputDispatcher
import dev.argosy.desktop.input.LocalInputDispatcher
import dev.argosy.desktop.input.LocalModality
import dev.argosy.desktop.input.ModalityTracker
import dev.argosy.desktop.theme.ArgosyTheme
import dev.argosy.desktop.theme.toColorOrNull
import dev.argosy.desktop.ui.RootShell
import dev.argosy.desktop.util.SingleInstance
import kotlinx.coroutines.CoroutineScope
import org.koin.core.context.startKoin
import org.koin.core.qualifier.named

fun main() = application {
    // slf4j-simple config (must be set before the first logger is created). Keep third-party
    // libraries quiet, but let our own dev.argosy.* loggers surface auth/sync diagnostics.
    remember {
        System.setProperty("org.slf4j.simpleLogger.defaultLogLevel", "warn")
        System.setProperty("org.slf4j.simpleLogger.log.dev.argosy", "info")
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

    val gamepad = remember {
        GamepadService(modality = modality, onEvent = { dispatcher.dispatch(it) }, scope = appScope)
    }

    LaunchedEffect(Unit) {
        appState.boot()
        gamepad.start()
    }

    val settings by appState.settingsFlow.collectAsState()
    val windowState = rememberWindowState(size = DpSize(1440.dp, 900.dp))

    // Keep running in the tray so downloads/sync continue when the window closes.
    var windowVisible by remember { mutableStateOf(true) }

    Tray(
        icon = rememberVectorPainter(Icons.Filled.SportsEsports),
        tooltip = "Argosy Desktop",
        menu = {
            Item("Show Argosy", onClick = { windowVisible = true })
            Item("Quit", onClick = { gamepad.stop(); SingleInstance.release(); exitApplication() })
        },
    )

    Window(
        onCloseRequest = { windowVisible = false },
        state = windowState,
        visible = windowVisible,
        title = "Argosy Desktop",
    ) {
        CompositionLocalProvider(
            LocalModality provides modality,
            LocalInputDispatcher provides dispatcher,
        ) {
            ArgosyTheme(themeMode = settings.theme, highlightColor = settings.highlightColor?.toColorOrNull()) {
                RootShell(appState)
            }
        }
    }
}
