package dev.rommcart.desktop.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.CircleShape
import dev.rommcart.core.storage.StorageDir
import java.io.File
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.UnfoldMore
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.focusable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.material.icons.filled.DragIndicator
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.zIndex
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.rommcart.core.api.ConnectionState
import dev.rommcart.core.emulator.EmulatorRegistry
import dev.rommcart.core.prefs.BorderThickness
import dev.rommcart.core.prefs.BoxArtStyle
import dev.rommcart.core.prefs.ThemeMode
import dev.rommcart.desktop.app.AppState
import dev.rommcart.desktop.app.Screen
import dev.rommcart.desktop.input.LocalFocusActions
import androidx.compose.ui.graphics.painter.Painter
import dev.rommcart.desktop.theme.ArtBackdrop
import dev.rommcart.desktop.theme.BoxArtTile
import dev.rommcart.desktop.theme.rememberSampleBoxArtPainter
import dev.rommcart.desktop.theme.GlassPanel
import dev.rommcart.desktop.theme.LocalRomMCartColors
import dev.rommcart.desktop.theme.Tokens
import dev.rommcart.desktop.theme.toColorOrNull
import dev.rommcart.desktop.theme.toHexString
import dev.rommcart.desktop.ui.focusGlow
import dev.rommcart.desktop.ui.focusItem
import dev.rommcart.desktop.ui.highlightBorder
import dev.rommcart.desktop.ui.highlightBorderColor
import dev.rommcart.desktop.ui.highlightBorderWidth
import dev.rommcart.desktop.ui.hoverButton
import dev.rommcart.desktop.ui.hoverHighlight
import dev.rommcart.desktop.ui.isFocused
import dev.rommcart.desktop.ui.isHighlighted
import dev.rommcart.desktop.ui.isHovered
import dev.rommcart.desktop.ui.rememberInteraction
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/** Not private: callers deep-link into a section (the first-run wizard's finish buttons). */
enum class SettingsSection(val label: String) {
    SERVER("Server"), STORAGE("Storage"), DISPLAY("Theme"), INTERFACE("Interface"), WIDGETS("Widgets"), EMULATORS("Emulators"), PLATFORM("Platform Settings"), APP_SYNC("App Sync Options"), ABOUT("About")
}

/** Step to the adjacent settings section (LT/RT), clamped at the ends — mirrors the game/platform tabs. */
private fun SettingsSection.step(delta: Int): SettingsSection {
    val order = SettingsSection.entries
    return order[(ordinal + delta).coerceIn(0, order.lastIndex)]
}

/**
 * [initialSection] deep-links straight into a tab (e.g. the first-run wizard finishing on
 * "Open Emulator Settings"); [onInitialSectionConsumed] fires once so the target applies to this
 * visit only and a later Settings open lands on the default tab.
 */
@Composable
fun SettingsScreen(
    app: AppState,
    initialSection: SettingsSection? = null,
    onInitialSectionConsumed: () -> Unit = {},
) {
    dev.rommcart.desktop.ui.hints.ScreenHints(
        dev.rommcart.desktop.input.InputButton.DPAD to "Navigate",
        dev.rommcart.desktop.input.InputButton.LB_RB to "Section",
        dev.rommcart.desktop.input.InputButton.LT_RT to "Tabs",
        dev.rommcart.desktop.input.InputButton.B to "Back",
        dev.rommcart.desktop.input.InputButton.A to "Change",
    )
    val colors = LocalRomMCartColors.current
    val library by app.library.collectAsState()
    var section by remember { mutableStateOf(initialSection ?: SettingsSection.SERVER) }
    LaunchedEffect(Unit) { onInitialSectionConsumed() }
    // Triggers (LT/RT) step between the settings tabs, matching the game/platform detail views.
    dev.rommcart.desktop.input.ScreenInputHandler {
        when (it) {
            dev.rommcart.desktop.input.InputEvent.TRIGGER_LEFT -> { section = section.step(-1); true }
            dev.rommcart.desktop.input.InputEvent.TRIGGER_RIGHT -> { section = section.step(1); true }
            else -> false
        }
    }

    Box(Modifier.fillMaxSize()) {
        // Backdrop (a random platform icon at 300%) is drawn by the window-level BackdropLayer.
        dev.rommcart.desktop.ui.RegisterBackdrop(rememberRandomPlatformIcon(library.browsablePlatforms), zoom = 3f)
        Row(Modifier.fillMaxSize()) {
            // Both columns start at ScreenHeaderTop so "Settings" and the selected section's title sit on
            // the same line as each other — and as the Library/Platforms/Collections headers.
            Column(
                Modifier.width(220.dp).fillMaxHeight()
                    .padding(start = Tokens.SpaceLg, end = Tokens.SpaceLg, bottom = Tokens.SpaceLg, top = Tokens.ScreenHeaderTop),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text("Settings", color = colors.onBase, fontSize = Tokens.Font2xl, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 12.dp))
                SettingsSection.entries.forEach { s -> SidebarItem(s.label, section == s) { section = s } }
            }
            Box(
                Modifier.weight(1f).fillMaxHeight()
                    .padding(start = Tokens.SpaceXl, end = Tokens.SpaceXl, bottom = Tokens.SpaceXl, top = Tokens.ScreenHeaderTop),
            ) {
                when (section) {
                    SettingsSection.SERVER -> ServerSection(app)
                    SettingsSection.STORAGE -> StorageSection(app)
                    SettingsSection.DISPLAY -> DisplaySection(app)
                    SettingsSection.INTERFACE -> InterfaceSection(app)
                    SettingsSection.WIDGETS -> WidgetsSection(app)
                    SettingsSection.EMULATORS -> EmulatorsSection(app)
                    SettingsSection.PLATFORM -> PlatformSettingsSection(app)
                    SettingsSection.APP_SYNC -> AppSyncSection(app)
                    SettingsSection.ABOUT -> AboutSection(app)
                }
            }
        }
    }
}

@Composable
private fun SidebarItem(label: String, active: Boolean, onClick: () -> Unit) {
    val colors = LocalRomMCartColors.current
    val interaction = rememberInteraction()
    val focused = interaction.isFocused()
    val hovered = interaction.isHovered()
    Box(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(Tokens.RadiusCard))
            .background(if (active || focused) colors.surfaceStrong else Color.Transparent)
            // Subtle mouse-hover veil (mouse modality only), matching the nav rail items.
            .hoverHighlight(hovered && !active && !focused)
            .focusItem(interaction, onConfirm = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        // Selected uses onBase (always readable) + weight for emphasis, not `primary` — a custom accent
        // can be near-white and would be unreadable on the light-theme surfaceStrong fill. Matches the nav rail.
        Text(
            label,
            color = if (active) colors.onBase else colors.onMuted,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
        )
    }
}

@Composable
private fun ServerSection(app: AppState) {
    val settings by app.settingsFlow.collectAsState()
    val conn by app.connectionState.collectAsState()
    val progress by app.syncProgress.collectAsState()
    val library by app.library.collectAsState()
    val connected = conn is ConnectionState.Connected
    var showReEnterCredentials by remember { mutableStateOf(false) }

    // Platform sync options (folded in below the connection details, from the former dedicated tab).
    val syncPlatforms = library.platforms.filter { it.romCount > 0 }
    var collections by remember { mutableStateOf<List<dev.rommcart.core.api.RomMCollection>>(emptyList()) }
    var loadingCatalog by remember { mutableStateOf(false) }
    // The platform sync selection is STAGED locally: toggles update [pending] only. Nothing is
    // persisted until "Sync Now", so navigating away or closing the app discards the pending changes
    // and the saved selection stays as it was on entry ([initialSelection], also used by Reset).
    var initialSelection by remember { mutableStateOf<Map<Long, Boolean>?>(null) }
    val pending = remember { mutableStateMapOf<Long, Boolean>() }
    LaunchedEffect(connected, syncPlatforms.size) {
        if (connected && initialSelection == null && syncPlatforms.isNotEmpty()) {
            val snapshot = syncPlatforms.associate { it.id to it.syncEnabled }
            initialSelection = snapshot
            pending.putAll(snapshot)
        }
    }
    fun pendingEnabled(id: Long, saved: Boolean) = pending[id] ?: saved
    val pendingEnabledCount = syncPlatforms.count { pendingEnabled(it.id, it.syncEnabled) }

    // Fetches the server catalog (platform + collection lists); shared by the two panels' Refresh buttons.
    fun refreshCatalog() {
        if (loadingCatalog) return
        loadingCatalog = true
        app.scope.launch {
            app.fetchServerCatalog().onSuccess { collections = it.collections }
            loadingCatalog = false
        }
    }
    val selectableCollections = collections.filter { it.id != null && it.romCount > 0 }
    val followedCount = selectableCollections.count { it.id in settings.followedCollectionRommIds }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(Tokens.SpaceLg),
    ) {
        SectionTitle("Server")

        if (conn is ConnectionState.SessionExpired) {
            GlassPanel(Modifier.fillMaxWidth()) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        "Your session expired and couldn't be refreshed. Sign in again to restore server access.",
                        color = Tokens.Warning,
                        fontSize = Tokens.FontSm,
                        modifier = Modifier.weight(1f),
                    )
                    FilterChip("Sign in again", false) { showReEnterCredentials = true }
                }
            }
        }
        SettingsGroup("RomM Server") {
            SettingRow("Server URL", settings.serverUrl ?: "Not configured")
            SettingsDivider()
            SettingRow("Signed in as", settings.username ?: "—")
            SettingsDivider()
            SettingRow("Status", connectionLabel(conn))
            SettingsDivider()
            SettingRow("Device ID", settings.deviceId?.take(24) ?: "—")
            SettingsDivider()
            SettingRow("Manage connection", "Sync your library, re-authenticate, or point at a different server") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip("Re-Enter Credentials", false) { showReEnterCredentials = true }
                    FilterChip("Reconfigure", false) { app.navigate(Screen.FirstRun) }
                }
            }
        }

        SettingsGroup("Platform Sync Options") {
            if (!connected) {
                SettingRow("Not connected", "Connect to a server to choose which platforms to keep in sync.")
            } else {
                SettingRow("Sync $pendingEnabledCount/${syncPlatforms.size} Platforms from Server") {
                    FilterChip(if (loadingCatalog) "Loading..." else "Refresh", false, outlined = true) { refreshCatalog() }
                    FilterChip("Select All", false) { syncPlatforms.forEach { pending[it.id] = true } }
                    FilterChip("Select None", false) { syncPlatforms.forEach { pending[it.id] = false } }
                    FilterChip("Reset", false) { initialSelection?.let { pending.clear(); pending.putAll(it) } }
                    FilterChip(if (progress.running) "Syncing..." else "Sync Now", false) {
                        if (!progress.running) {
                            // Commit the staged selection, then sync. This is the only path that persists it.
                            app.setPlatformsSyncSelection(pending.toMap())
                            initialSelection = pending.toMap()
                            app.syncLibrary()
                        }
                    }
                }
                SettingsDivider()
                // Flat mode: rows sit directly inside this group's card (no nested GlassCards). The
                // panel's own header is dropped since the row above already carries the count + actions.
                // Platform toggles are staged into [pending]; only "Sync Now" persists them.
                dev.rommcart.desktop.ui.screens.SyncSelectionPanel(
                    app,
                    collections,
                    showHeader = false,
                    flat = true,
                    showPlatforms = true,
                    showCollections = false,
                    platformChecked = { p -> pendingEnabled(p.id, p.syncEnabled) },
                    onPlatformToggle = { id, enabled -> pending[id] = enabled },
                )
            }
        }

        SettingsGroup("Collection Sync Options") {
            if (!connected) {
                SettingRow("Not connected", "Connect to a server to choose which collections to keep in sync.")
            } else {
                SettingRow("Sync $followedCount/${selectableCollections.size} Collections from Server") {
                    FilterChip(if (loadingCatalog) "Loading..." else "Refresh", false, outlined = true) { refreshCatalog() }
                    FilterChip("Select All", false) { app.setCollectionsFollowed(selectableCollections.mapNotNull { it.id }, true) }
                    FilterChip("Select None", false) { app.setCollectionsFollowed(selectableCollections.mapNotNull { it.id }, false) }
                    FilterChip(if (progress.running) "Syncing..." else "Sync Now", false) {
                        if (!progress.running) app.syncCollections()
                    }
                }
                SettingsDivider()
                // Collection follows persist immediately (non-destructive); "Sync Now" pulls them in.
                dev.rommcart.desktop.ui.screens.SyncSelectionPanel(
                    app,
                    collections,
                    showHeader = false,
                    flat = true,
                    showPlatforms = false,
                    showCollections = true,
                )
            }
        }
    }

    if (showReEnterCredentials) {
        ReEnterCredentialsDialog(app, onDismiss = { showReEnterCredentials = false })
    }
}

private data class PendingDirChange(val kind: StorageDir, val newPath: String)

@Composable
private fun StorageSection(app: AppState) {
    val settings by app.settingsFlow.collectAsState()
    var pending by remember { mutableStateOf<PendingDirChange?>(null) }

    fun choose(kind: StorageDir, current: String) {
        val picked = dev.rommcart.desktop.util.DirectoryPicker.pick("Select folder", current) ?: return
        if (File(picked).absolutePath == File(current).absolutePath) return
        if (app.storageHasContents(kind)) {
            pending = PendingDirChange(kind, picked)
        } else {
            app.changeStorageDirectory(kind, picked, moveContents = false)
        }
    }

    LazyColumn(verticalArrangement = Arrangement.spacedBy(Tokens.SpaceLg)) {
        item { SectionTitle("Storage") }
        item {
            SettingsGroup("Folders") {
                SettingRow("ROMs directory", settings.effectiveRomsDir) { FilterChip("Change", false) { choose(StorageDir.ROMS, settings.effectiveRomsDir) } }
                SettingsDivider()
                SettingRow("BIOS directory", settings.effectiveBiosDir) { FilterChip("Change", false) { choose(StorageDir.BIOS, settings.effectiveBiosDir) } }
                SettingsDivider()
                SettingRow("Media cache", settings.effectiveImageCacheDir) { FilterChip("Change", false) { choose(StorageDir.IMAGES, settings.effectiveImageCacheDir) } }
            }
        }
        item {
            SettingsGroup("Local files") {
                SettingRow(
                    "Scan RomMCart Directories for Existing Games and BIOS Files",
                    "Match games and BIOS already in the RomMCart folders (e.g. a fresh install or after a desync) and mark them installed",
                ) {
                    FilterChip("Scan", false, outlined = true) { app.scanRomDirectories() }
                }
            }
        }
        item {
            SettingsGroup("Downloads") {
                SettingRow("Concurrent downloads", "Applies to newly started downloads") {
                    Stepper(settings.maxConcurrentDownloads, 1, 8) { app.setConcurrentDownloads(it) }
                }
            }
        }
    }

    pending?.let { change ->
        MoveContentsDialog(
            onMove = { app.changeStorageDirectory(change.kind, change.newPath, moveContents = true); pending = null },
            onKeep = { app.changeStorageDirectory(change.kind, change.newPath, moveContents = false); pending = null },
            onCancel = { pending = null },
        )
    }
}

@Composable
private fun Stepper(value: Int, min: Int, max: Int, onChange: (Int) -> Unit) {
    val colors = LocalRomMCartColors.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        FilterChip("-", false) { if (value > min) onChange(value - 1) }
        Text("$value", color = colors.onBase, modifier = Modifier.padding(horizontal = 16.dp))
        FilterChip("+", false) { if (value < max) onChange(value + 1) }
    }
}

@Composable
private fun MoveContentsDialog(onMove: () -> Unit, onKeep: () -> Unit, onCancel: () -> Unit) {
    val colors = LocalRomMCartColors.current
    Box(
        Modifier.fillMaxSize().background(colors.scrim),
        contentAlignment = Alignment.Center,
    ) {
        GlassPanel(Modifier.width(460.dp)) {
            Column(Modifier.padding(24.dp)) {
                Text("Move existing contents?", color = colors.onBase, fontSize = Tokens.FontXl, fontWeight = FontWeight.Bold)
                Text(
                    "The current folder contains files. Move them to the new location and remap your library, or leave them where they are and only use the new folder for future items?",
                    color = colors.onMuted,
                    modifier = Modifier.padding(top = 8.dp, bottom = 16.dp),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip("Move contents", false, onClick = onMove)
                    FilterChip("Keep in place", false, onClick = onKeep)
                    FilterChip("Cancel", false, onClick = onCancel)
                }
            }
        }
    }
}

@Composable
private fun DisplaySection(app: AppState) {
    val settings by app.settingsFlow.collectAsState()
    val themeOptions = remember { ThemeMode.entries.map { it to it.name.lowercase().replaceFirstChar { c -> c.uppercase() } } }
    val hintBarOptions = remember { dev.rommcart.core.prefs.GamepadHintBarMode.entries.map { it to it.name.lowercase().replaceFirstChar { c -> c.uppercase() } } }
    val strengthSel = listOf(0.6f, 1.0f, 1.4f).minByOrNull { kotlin.math.abs(it - settings.focusGlowIntensity) } ?: 1.0f
    val shadowIntensitySel = listOf(0.6f, 1.0f, 1.4f, 1.8f).minByOrNull { kotlin.math.abs(it - settings.boxArtInnerShadowIntensity) } ?: 1.0f
    // "Theme" heading spans the top; below it, scrollable settings on the left and a live preview on
    // the right. The preview's caption + panel mirror a left group, so their panels line up.
    Column(Modifier.fillMaxSize()) {
        SectionTitle("Theme")
        Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Tokens.SpaceLg)) {
        LazyColumn(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(Tokens.SpaceLg)) {
            item {
                SettingsGroup("Appearance") {
                    SettingRow("Theme", "Overall light or dark appearance") {
                        SettingsDropdown(settings.theme, themeOptions) { app.settings.update { s -> s.copy(theme = it) } }
                    }
                    SettingsDivider()
                    HighlightColorRow(app, settings.highlightColor)
                    SettingsDivider()
                    BackgroundControl(app, settings.backdropTint, settings.backdropBlur)
                    run {
                        val atDefault = settings.backdropTint == BackdropTintDefault && settings.backdropBlur == BackdropBlurDefault
                        SettingRow("Reset", "Restore the default tint and blur") {
                            FilterChip("Reset to default", false, enabled = !atDefault, outlined = true) {
                                app.settings.update { it.copy(backdropTint = BackdropTintDefault, backdropBlur = BackdropBlurDefault) }
                            }
                        }
                    }
                    SettingsDivider()
                    SettingToggle(
                        "Colorize RomMCart Icon",
                        "Tint the nav-rail badge toward your theme color",
                        settings.colorizeAppIcon,
                    ) { app.settings.update { it.copy(colorizeAppIcon = !it.colorizeAppIcon) } }
                    SettingsDivider()
                    SettingRow("Gamepad hint bar", "Smart shows the button bar only while a controller is connected") {
                        SettingsDropdown(settings.gamepadHintBar, hintBarOptions) { app.settings.update { s -> s.copy(gamepadHintBar = it) } }
                    }
                }
            }
            item {
                SettingsGroup("Border highlight") {
                    SettingToggle("Border highlight", "A solid accent border on the focused / hovered element", settings.borderHighlightEnabled) { app.settings.update { it.copy(borderHighlightEnabled = !it.borderHighlightEnabled) } }
                    if (settings.borderHighlightEnabled) {
                        SettingsDivider()
                        SettingToggle("Show on mouse over", "Highlight the element under the cursor", settings.borderHighlightOnHover) { app.settings.update { it.copy(borderHighlightOnHover = !it.borderHighlightOnHover) } }
                        SettingsDivider()
                        SettingToggle("Show on gamepad attention", "Highlight the element the controller is on", settings.borderHighlightOnGamepad) { app.settings.update { it.copy(borderHighlightOnGamepad = !it.borderHighlightOnGamepad) } }
                        SettingsDivider()
                        SettingRow("Border thickness", "How thick the highlight border is drawn") {
                            SettingsDropdown(
                                settings.borderHighlightThickness,
                                listOf(
                                    BorderThickness.NONE to "None",
                                    BorderThickness.THIN to "Thin",
                                    BorderThickness.MEDIUM to "Medium",
                                    BorderThickness.LARGE to "Large",
                                    BorderThickness.XL to "XL",
                                ),
                            ) { app.settings.update { s -> s.copy(borderHighlightThickness = it) } }
                        }
                        SettingsDivider()
                        AccentColorRow("Border color", settings.borderHighlightColor) { hex -> app.settings.update { it.copy(borderHighlightColor = hex) } }
                    }
                }
            }
            item {
                SettingsGroup("Focus glow") {
                    SettingToggle("Focus glow", "A soft glow that blooms outward from the border", settings.focusGlowEnabled) { app.settings.update { it.copy(focusGlowEnabled = !it.focusGlowEnabled) } }
                    if (settings.focusGlowEnabled) {
                        SettingsDivider()
                        SettingToggle("Show on mouse over", "Glow the element under the cursor", settings.focusGlowOnHover) { app.settings.update { it.copy(focusGlowOnHover = !it.focusGlowOnHover) } }
                        SettingsDivider()
                        SettingToggle("Show on gamepad attention", "Glow the element the controller is on", settings.focusGlowOnGamepad) { app.settings.update { it.copy(focusGlowOnGamepad = !it.focusGlowOnGamepad) } }
                        SettingsDivider()
                        SettingRow("Glow strength", "How intense the glow appears") {
                            SettingsDropdown(strengthSel, listOf(0.6f to "Subtle", 1.0f to "Normal", 1.4f to "Bold")) { app.settings.update { s -> s.copy(focusGlowIntensity = it) } }
                        }
                        SettingsDivider()
                        AccentColorRow("Glow color", settings.focusGlowColor) { hex -> app.settings.update { it.copy(focusGlowColor = hex) } }
                    }
                }
            }
            item {
                SettingsGroup("Box art inner shadow") {
                    SettingToggle("Box art inner shadow", "A soft shadow cast inward from the cover's edges — box art only", settings.boxArtInnerShadowEnabled) { app.settings.update { it.copy(boxArtInnerShadowEnabled = !it.boxArtInnerShadowEnabled) } }
                    if (settings.boxArtInnerShadowEnabled) {
                        SettingsDivider()
                        SettingToggle("Show on mouse over", "Shadow the box art under the cursor", settings.boxArtInnerShadowOnHover) { app.settings.update { it.copy(boxArtInnerShadowOnHover = !it.boxArtInnerShadowOnHover) } }
                        SettingsDivider()
                        SettingToggle("Show on gamepad attention", "Shadow the box art the controller is on", settings.boxArtInnerShadowOnGamepad) { app.settings.update { it.copy(boxArtInnerShadowOnGamepad = !it.boxArtInnerShadowOnGamepad) } }
                        SettingsDivider()
                        SettingRow("Shadow intensity", "How deep the inner shadow appears") {
                            SettingsDropdown(shadowIntensitySel, listOf(0.6f to "Subtle", 1.0f to "Normal", 1.4f to "Bold", 1.8f to "Extra Bold")) { app.settings.update { s -> s.copy(boxArtInnerShadowIntensity = it) } }
                        }
                        SettingsDivider()
                        AccentColorRow("Shadow color", settings.boxArtInnerShadowColor) { hex -> app.settings.update { it.copy(boxArtInnerShadowColor = hex) } }
                    }
                }
            }
        }
        Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            GroupCaption("Preview")
            HighlightPreview(Modifier.weight(1f).fillMaxWidth())
        }
        }
    }
}

/**
 * Live preview for the theme settings: the blurred/tinted background (reflecting the Background tint +
 * blur, since [ArtBackdrop] reads the same [dev.rommcart.desktop.theme.LocalBackdropStyle]) behind a
 * sample box art and a few buttons the user can hover or focus to see the current border + glow. They use
 * the same [isHighlighted]/[focusGlow]/[highlightBorder] plumbing as the real UI, so everything reflects
 * the settings the moment they change.
 */
@Composable
private fun HighlightPreview(modifier: Modifier = Modifier) {
    val colors = LocalRomMCartColors.current
    val sampleCover = rememberSampleBoxArtPainter()
    GlassPanel(modifier.fillMaxWidth()) {
        // Live background: the sample cover blurred + tinted per the current Background settings. Clipped
        // to the panel by GlassPanel's rounded-corner clip.
        ArtBackdrop(painter = sampleCover, modifier = Modifier.matchParentSize())
        // Contents vertically centred within the panel.
        Column(
            Modifier.fillMaxSize().padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                "Hover or focus these to preview your theme, background, highlight and glow.",
                color = colors.onFaint,
                fontSize = Tokens.FontXs,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
            PreviewBoxArt(sampleCover)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                PreviewPill("Play")
                PreviewCircle(Icons.Filled.Download)
                PreviewCircle(Icons.Filled.Favorite)
                PreviewCircle(Icons.Filled.Star)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip("Files", active = false, outlined = true) {}
                FilterChip("Media", active = true, outlined = true) {}
            }
        }
    }
}

/** A focusable sample box art that zooms + highlights like a real GameCard cover. */
@Composable
private fun PreviewBoxArt(painter: Painter?) {
    val interaction = rememberInteraction()
    val focused = interaction.isFocused()
    val hovered = interaction.isHovered()
    val highlighted = interaction.isHighlighted()
    val scale by animateFloatAsState(
        targetValue = if (focused || hovered) Tokens.FocusScale else 1f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = 400f),
        label = "previewScale",
    )
    Box(Modifier.width(130.dp).focusItem(interaction, onConfirm = {})) {
        // Glow on its own layer scaled in lockstep with the art (matches GameCard).
        Box(Modifier.matchParentSize().scale(scale).focusGlow(interaction, RoundedCornerShape(Tokens.RadiusArt)))
        BoxArtTile(
            painter = painter,
            title = "Sample Game",
            focused = highlighted,
            hovered = hovered,
            scaleOverride = scale,
            highlightColor = highlightBorderColor(),
            highlightWidth = highlightBorderWidth(),
            interactionSource = interaction,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** A surface pill sample button. */
@Composable
private fun PreviewPill(label: String) {
    val colors = LocalRomMCartColors.current
    val interaction = rememberInteraction()
    val focused = interaction.isHighlighted()
    val hovered = interaction.isHovered()
    val pill = RoundedCornerShape(Tokens.RadiusPill)
    Row(
        Modifier.height(40.dp)
            .focusGlow(interaction, pill)
            .clip(pill)
            .background(if (focused) colors.surfaceStrong else colors.surface)
            .hoverHighlight(hovered && !focused)
            .highlightBorder(focused, pill, colors.outline)
            .focusItem(interaction, onConfirm = {})
            .padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Filled.PlayArrow, null, tint = if (focused) colors.primary else colors.onMuted, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(label, color = if (focused) colors.onBase else colors.onMuted, fontWeight = FontWeight.SemiBold, fontSize = Tokens.FontSm)
    }
}

/** A circular sample button. */
@Composable
private fun PreviewCircle(icon: ImageVector) {
    val colors = LocalRomMCartColors.current
    val interaction = rememberInteraction()
    val focused = interaction.isHighlighted()
    val hovered = interaction.isHovered()
    Box(
        Modifier.size(40.dp)
            .focusGlow(interaction, CircleShape)
            .clip(CircleShape)
            .background(if (focused) colors.surfaceStrong else colors.surface)
            .hoverHighlight(hovered && !focused)
            .highlightBorder(focused, CircleShape, colors.outline)
            .focusItem(interaction, onConfirm = {}),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, null, tint = if (focused) colors.primary else colors.onMuted, modifier = Modifier.size(18.dp))
    }
}

/** Accent-color picker (border/glow/shadow): channel sliders, with "Match Theme Color" to reset to null. */
@Composable
private fun AccentColorRow(label: String, colorHex: String?, onSet: (String?) -> Unit) {
    ColorSlider(label, colorHex, resetLabel = "Match Theme Color", onSet = onSet)
}

// Every channel bar snaps to this many discrete stops.
private const val ColorSliderSteps = 24

private fun hsl(h: Float, s: Float, l: Float): Color =
    Color.hsl(h.coerceIn(0f, 359.999f), s.coerceIn(0f, 1f), l.coerceIn(0f, 1f))

private fun snapHue(hueDeg: Float): Float {
    val inc = 360f / ColorSliderSteps
    return ((hueDeg / inc).roundToInt().mod(ColorSliderSteps)) * inc
}

/** Snaps a 0–1 channel (saturation / contrast) to the same number of stops as the hue bar. */
private fun snapUnit(value: Float): Float {
    val inc = 1f / ColorSliderSteps
    return (value / inc).roundToInt().coerceIn(0, ColorSliderSteps) * inc
}

/**
 * HSL components (hue 0–360, saturation 0–1, lightness 0–1) of a colour, so a stored "#RRGGBB" can be
 * decomposed back onto the three channel sliders.
 */
private fun Color.toHsl(): Triple<Float, Float, Float> {
    val max = maxOf(red, green, blue)
    val min = minOf(red, green, blue)
    val l = (max + min) / 2f
    val d = max - min
    // Denominator collapses at pure black/white, where saturation is undefined — report 0.
    val denom = 1f - kotlin.math.abs(2f * l - 1f)
    val s = if (d == 0f || denom <= 0.0001f) 0f else (d / denom).coerceIn(0f, 1f)
    val h = when {
        d == 0f -> 0f
        max == red -> 60f * ((green - blue) / d)
        max == green -> 60f * ((blue - red) / d + 2f)
        else -> 60f * ((red - green) / d + 4f)
    }
    return Triple((h + 360f) % 360f, s, l.coerceIn(0f, 1f))
}

/**
 * Argosy-style colour picker: three stacked gradient bars — Color (hue), Saturation and Contrast
 * (lightness) — each snapping to [ColorSliderSteps] discrete stops. Drag/click to pick; a controller
 * steps the focused bar with Left/Right. [onSet] receives the "#RRGGBB" hex, or null via the reset chip.
 *
 * While no explicit colour is set the bars decompose the accent itself, so the markers still sit at the
 * colour being followed; touching any bar commits an explicit colour built from all three channels.
 */
@Composable
private fun ColorSlider(label: String, colorHex: String?, resetLabel: String, showReset: Boolean = true, onSet: (String?) -> Unit) {
    val colors = LocalRomMCartColors.current
    val current = colorHex?.toColorOrNull()
    val base = current ?: colors.primary
    val (rawH, rawS, l) = base.toHsl()
    // Pure black/white carry no hue or saturation, and any grey carries no hue — all read 0. Taken at
    // face value that slams those markers to the far left and strands the picker on greyscale, since
    // dragging Hue/Saturation can't tint a black. So cache the last values from a colour that genuinely
    // had them and keep using those; dragging Contrast back off the end then restores the real colour.
    // (A plain remembered array, not snapshot state: it's a cache, and must read back in this pass.)
    val lastChroma = remember { floatArrayOf(rawH, rawS) }
    val lightnessDegenerate = l <= 0f || l >= 1f
    if (!lightnessDegenerate) lastChroma[1] = rawS
    val s = if (lightnessDegenerate) lastChroma[1] else rawS
    if (!lightnessDegenerate && rawS > 0f) lastChroma[0] = rawH
    val h = if (lightnessDegenerate || rawS <= 0f) lastChroma[0] else rawH
    // Read the latest hex inside the (Unit-keyed) pointer loops without capturing a stale one.
    val latestHex by rememberUpdatedState(colorHex)
    val latestOnSet by rememberUpdatedState(onSet)

    fun commit(nh: Float, ns: Float, nl: Float) {
        val hex = hsl(nh, ns, nl).toHexString()
        if (hex != latestHex) latestOnSet(hex)
    }

    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(label, color = colors.onBase, fontSize = Tokens.FontMd)
            if (current != null) {
                Box(Modifier.size(20.dp).clip(CircleShape).background(current).border(1.dp, colors.outline, CircleShape))
            } else {
                Text(resetLabel, color = colors.onFaint, fontSize = Tokens.FontSm)
            }
        }
        // Each bar previews its own channel sweeping across the other two channels' current values.
        ChannelSlider(
            caption = "Color",
            gradient = remember(s, l) { (0..36).map { hsl(it * 360f / 36, s, l) } },
            position = snapHue(h) / 360f,
            onPick = { commit(snapHue(it * 360f), s, l) },
            onStep = { commit(snapHue(h + it * (360f / ColorSliderSteps)), s, l) },
        )
        ChannelSlider(
            caption = "Saturation",
            gradient = remember(h, l) { (0..12).map { hsl(h, it / 12f, l) } },
            position = snapUnit(s),
            onPick = { commit(h, snapUnit(it), l) },
            onStep = { commit(h, snapUnit(s + it * (1f / ColorSliderSteps)), l) },
        )
        ChannelSlider(
            caption = "Contrast",
            gradient = remember(h, s) { (0..12).map { hsl(h, s, it / 12f) } },
            position = snapUnit(l),
            onPick = { commit(h, s, snapUnit(it)) },
            onStep = { commit(h, s, snapUnit(l + it * (1f / ColorSliderSteps))) },
        )
        if (showReset) FilterChip(resetLabel, false) { onSet(null) }
    }
}

/**
 * One captioned gradient bar of a [ColorSlider]. [position] is the thumb's 0–1 spot; [onPick] receives
 * the 0–1 fraction a click/drag landed on, [onStep] a -1/+1 controller nudge.
 */
@Composable
private fun ChannelSlider(
    caption: String,
    gradient: List<Color>,
    position: Float,
    onPick: (Float) -> Unit,
    onStep: (Int) -> Unit,
) {
    val colors = LocalRomMCartColors.current
    val density = LocalDensity.current
    val shape = RoundedCornerShape(Tokens.RadiusSm)
    val interaction = rememberInteraction()
    val focused = interaction.isFocused()
    var barWidth by remember { mutableStateOf(0) }
    val latestOnPick by rememberUpdatedState(onPick)

    // Controller: Left/Right step this bar while it holds focus (consumed so focus doesn't move).
    dev.rommcart.desktop.input.ScreenInputHandler(dev.rommcart.desktop.input.InputDispatcher.PRIORITY_SCREEN + 20) { e ->
        if (!focused) return@ScreenInputHandler false
        when (e) {
            dev.rommcart.desktop.input.InputEvent.LEFT -> { onStep(-1); true }
            dev.rommcart.desktop.input.InputEvent.RIGHT -> { onStep(1); true }
            else -> false
        }
    }

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (caption.isNotEmpty()) Text(caption, color = colors.onFaint, fontSize = Tokens.FontXs)
        Box(
            Modifier.fillMaxWidth().height(28.dp)
                .focusGlow(interaction, shape)
                .clip(shape)
                .background(Brush.horizontalGradient(gradient))
                .then(if (focused) Modifier.border(2.dp, Color.White, shape) else Modifier)
                .onSizeChanged { barWidth = it.width }
                .focusable(interactionSource = interaction)
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            val ev = awaitPointerEvent()
                            val ch = ev.changes.firstOrNull()
                            if (ch != null && ch.pressed && barWidth > 0) {
                                latestOnPick((ch.position.x / barWidth).coerceIn(0f, 1f))
                            }
                        }
                    }
                },
        ) {
            // Offset the thumb rather than sizing a spacer to the fraction: at position 0 that spacer
            // collapsed to zero width and squeezed the thumb out of existence. Travelling over
            // (bar - thumb) also keeps the thumb fully inside the bar at both ends.
            if (barWidth > 0) {
                val thumbWidth = 14.dp
                val travel = (barWidth - with(density) { thumbWidth.roundToPx() }).coerceAtLeast(0)
                val x = (position.coerceIn(0f, 1f) * travel).roundToInt()
                Box(
                    Modifier.offset { IntOffset(x, 0) }.size(thumbWidth, 28.dp)
                        .background(Color.White, RoundedCornerShape(Tokens.RadiusBar))
                        .border(2.dp, Color.Black.copy(alpha = 0.35f), RoundedCornerShape(Tokens.RadiusBar)),
                )
            }
        }
    }
}

@Composable
private fun InterfaceSection(app: AppState) {
    val settings by app.settingsFlow.collectAsState()
    val tabOptions = remember { dev.rommcart.core.prefs.GameDetailTab.entries.map { it to it.label } }
    LazyColumn(verticalArrangement = Arrangement.spacedBy(Tokens.SpaceLg)) {
        item { SectionTitle("Interface") }
        item {
            SettingsGroup("Box Art") {
                SettingRow("Box art size", "How large game covers are drawn in the grid and home rails") {
                    SettingsDropdown(
                        settings.boxArtSize,
                        dev.rommcart.core.prefs.BoxArtSize.entries.map { it to it.label },
                    ) { choice -> app.settings.update { s -> s.copy(boxArtSize = choice) } }
                }
                SettingsDivider()
                SettingRow(
                    "Show Continue Playing games art",
                    "Which artwork the Home screen's Continue Playing rail shows. Title screens and " +
                        "screenshots come from the server and are cached as that rail needs them; a game " +
                        "with neither keeps its cover.",
                ) {
                    SettingsDropdown(
                        settings.continuePlayingArt,
                        dev.rommcart.core.prefs.ContinuePlayingArt.entries.map { it to it.label },
                    ) { choice -> app.settings.update { s -> s.copy(continuePlayingArt = choice) } }
                }
                SettingsDivider()
                SettingToggle(
                    "Show full box art",
                    "Show every cover whole at a shared height — covers keep their natural width instead of being cropped",
                    settings.doNotCropBoxArt,
                ) { app.settings.update { it.copy(doNotCropBoxArt = !it.doNotCropBoxArt) } }
            }
        }
        item {
            SettingsGroup("Navigation") {
                SettingToggle(
                    "Show navigation arrows",
                    "Show the history arrows in the navigation rail",
                    settings.navRailArrowsEnabled,
                ) { app.settings.update { it.copy(navRailArrowsEnabled = !it.navRailArrowsEnabled) } }
            }
        }
        item {
            SettingsGroup("Detailed Game View") {
                SettingRow("Default tab view when opening game", "Which tab a game's detail view lands on") {
                    SettingsDropdown(settings.defaultGameDetailTab, tabOptions) { choice ->
                        app.settings.update { s -> s.copy(defaultGameDetailTab = choice) }
                    }
                }
                SettingsDivider()
                SettingToggle(
                    "Sticky tab view",
                    "Opening another game (Next/Previous, etc.) keeps the tab you were on instead of the default",
                    settings.stickyGameDetailTab,
                ) { app.settings.update { it.copy(stickyGameDetailTab = !it.stickyGameDetailTab) } }
            }
        }
    }
}

@Composable
private fun WidgetsSection(app: AppState) {
    val settings by app.settingsFlow.collectAsState()
    val homeWidgets = remember(settings.widgetOrder) {
        dev.rommcart.desktop.ui.widgets.orderedWidgets(settings.widgetOrder)
            .map { WidgetRowInfo(it.id, it.title, it.description) }
    }
    val gameWidgets = remember(settings.gameWidgetOrder) {
        dev.rommcart.desktop.ui.widgets.orderedGameWidgets(settings.gameWidgetOrder)
            .map { WidgetRowInfo(it.id, it.title, it.description) }
    }
    LazyColumn(verticalArrangement = Arrangement.spacedBy(Tokens.SpaceLg)) {
        item { SectionTitle("Widgets") }
        item {
            ReorderableWidgetGroup(
                title = "Home screen widgets",
                widgets = homeWidgets,
                enabledIds = settings.enabledWidgetIds.toSet(),
                onToggle = { id ->
                    app.settings.update {
                        val ids = it.enabledWidgetIds.toMutableList()
                        if (id in ids) ids.remove(id) else ids.add(id)
                        it.copy(enabledWidgetIds = ids)
                    }
                },
                onReorder = { ordered -> app.settings.update { it.copy(widgetOrder = ordered) } },
            )
        }
        item {
            ReorderableWidgetGroup(
                title = "Detailed game view widgets",
                widgets = gameWidgets,
                enabledIds = settings.enabledGameWidgetIds.toSet(),
                onToggle = { id ->
                    app.settings.update {
                        val ids = it.enabledGameWidgetIds.toMutableList()
                        if (id in ids) ids.remove(id) else ids.add(id)
                        it.copy(enabledGameWidgetIds = ids)
                    }
                },
                onReorder = { ordered -> app.settings.update { it.copy(gameWidgetOrder = ordered) } },
            )
        }
    }
}

/** Row metadata for the reorderable widget list — decoupled from the HomeWidget/GameWidget types. */
private data class WidgetRowInfo(val id: String, val title: String, val description: String)

/**
 * A [SettingsGroup] of widget toggles, each with a left-edge drag handle for reordering. Dragging a
 * handle reorders a local working copy live; the new order is persisted (via [onReorder]) on drop, and
 * the display order feeds both this list and where the widgets actually render.
 */
@Composable
private fun ReorderableWidgetGroup(
    title: String,
    widgets: List<WidgetRowInfo>,
    enabledIds: Set<String>,
    onToggle: (String) -> Unit,
    onReorder: (List<String>) -> Unit,
) {
    // Local order drives the layout so a drag animates smoothly; it re-syncs from props between drags
    // (so a toggle or a newly-registered widget still shows up) but is left alone mid-drag.
    var order by remember { mutableStateOf(widgets) }
    var draggingId by remember { mutableStateOf<String?>(null) }
    var dragOffset by remember { mutableStateOf(0f) }
    val heights = remember { mutableStateMapOf<String, Int>() }
    LaunchedEffect(widgets, draggingId) { if (draggingId == null) order = widgets }

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        GroupCaption(title)
        GlassPanel(Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth()) {
                order.forEachIndexed { index, w ->
                    androidx.compose.runtime.key(w.id) {
                        val dragging = draggingId == w.id
                        Box(
                            Modifier.fillMaxWidth()
                                .onSizeChanged { heights[w.id] = it.height }
                                .zIndex(if (dragging) 1f else 0f)
                                .graphicsLayer { translationY = if (dragging) dragOffset else 0f },
                        ) {
                            Column {
                                WidgetReorderRow(
                                    info = w,
                                    enabled = w.id in enabledIds,
                                    dragging = dragging,
                                    onToggle = { onToggle(w.id) },
                                    dragHandle = Modifier.pointerInput(w.id) {
                                        detectDragGestures(
                                            onDragStart = { draggingId = w.id; dragOffset = 0f },
                                            onDragEnd = { draggingId = null; dragOffset = 0f; onReorder(order.map { it.id }) },
                                            onDragCancel = { draggingId = null; dragOffset = 0f },
                                        ) { change, delta ->
                                            change.consume()
                                            dragOffset += delta.y
                                            val cur = order.indexOfFirst { it.id == w.id }
                                            if (cur < 0) return@detectDragGestures
                                            // Once dragged past half of a neighbour, swap with it and rebase the
                                            // offset by that neighbour's height so the row stays under the cursor.
                                            if (dragOffset < 0 && cur > 0) {
                                                val above = heights[order[cur - 1].id] ?: 0
                                                if (-dragOffset > above / 2f) {
                                                    order = order.toMutableList().also { it.add(cur - 1, it.removeAt(cur)) }
                                                    dragOffset += above
                                                }
                                            } else if (dragOffset > 0 && cur < order.lastIndex) {
                                                val below = heights[order[cur + 1].id] ?: 0
                                                if (dragOffset > below / 2f) {
                                                    order = order.toMutableList().also { it.add(cur + 1, it.removeAt(cur)) }
                                                    dragOffset -= below
                                                }
                                            }
                                        }
                                    },
                                )
                                if (index < order.lastIndex) SettingsDivider()
                            }
                        }
                    }
                }
            }
        }
    }
}

/** One widget row: a left-edge drag handle, the title/description, and the enable toggle. */
@Composable
private fun WidgetReorderRow(
    info: WidgetRowInfo,
    enabled: Boolean,
    dragging: Boolean,
    onToggle: () -> Unit,
    dragHandle: Modifier,
) {
    val colors = LocalRomMCartColors.current
    Row(
        Modifier.fillMaxWidth()
            // A dragged row lifts onto a subtle surface fill so it reads as detached from the list.
            .background(if (dragging) colors.surface else Color.Transparent)
            .padding(start = 8.dp, end = 16.dp, top = 14.dp, bottom = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        dev.rommcart.desktop.ui.Tooltip("Drag to reorder") {
            Box(dragHandle.size(28.dp), contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.DragIndicator, "Drag to reorder", tint = colors.onFaint, modifier = Modifier.size(20.dp))
            }
        }
        Column(Modifier.weight(1f).padding(start = 8.dp, end = 16.dp)) {
            Text(info.title, color = colors.onBase, fontSize = Tokens.FontMd)
            Text(info.description, color = colors.onFaint, fontSize = Tokens.FontXs, modifier = Modifier.padding(top = 3.dp))
        }
        val interaction = rememberInteraction()
        val focused = interaction.isHighlighted()
        val shape = RoundedCornerShape(Tokens.RadiusPill)
        Box(
            Modifier.height(34.dp).focusGlow(interaction, shape).clip(shape)
                .highlightBorder(focused, shape, colors.outline)
                .focusItem(interaction, onConfirm = onToggle),
            contentAlignment = Alignment.Center,
        ) {
            Switch(checked = enabled, onCheckedChange = null)
        }
    }
}

@Composable
private fun HighlightColorRow(app: AppState, highlightColor: String?) {
    // Reset lives in its own row (matching the Background subsection) rather than inline in the slider.
    ColorSlider("Theme Color", highlightColor, resetLabel = "Default", showReset = false) { hex ->
        app.settings.update { it.copy(highlightColor = hex) }
    }
    SettingRow("Reset", "Restore the default theme color") {
        FilterChip("Reset to default", false, enabled = highlightColor != null, outlined = true) {
            app.settings.update { it.copy(highlightColor = null) }
        }
    }
}

/** Defaults for the Background subsection's tint and blur (mirroring [AppSettings]); used by its Reset. */
private const val BackdropTintDefault = 7
private const val BackdropBlurDefault = 7

/**
 * The Background control, styled like [ColorSlider] (Theme Color): a bold "Background" header over the
 * Tint and Blur bars, each with a subtle caption + current level — matching the Color/Saturation/Contrast
 * sliders. The Reset action sits in its own row below (see the caller).
 */
@Composable
private fun BackgroundControl(app: AppState, tint: Int, blur: Int) {
    val colors = LocalRomMCartColors.current
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text("Background", color = colors.onBase, fontSize = Tokens.FontMd)
        LevelChannel(
            caption = "Tint",
            value = tint,
            min = 1,
            max = 10,
            valueLabel = if (tint <= 1) "None" else "$tint",
            gradient = remember(colors.surface, colors.onBase) { listOf(colors.onBase, colors.surface) },
            onSet = { v -> app.settings.update { it.copy(backdropTint = v) } },
        )
        LevelChannel(
            caption = "Blur",
            value = blur,
            min = 0,
            max = 10,
            valueLabel = if (blur <= 0) "None" else "$blur",
            gradient = remember(colors.surface, colors.primary) { listOf(colors.primary, colors.surface) },
            onSet = { v -> app.settings.update { it.copy(backdropBlur = v) } },
        )
    }
}

/**
 * One integer-level bar within [BackgroundControl]: a subtle [caption] + current level over a
 * [ChannelSlider], mirroring the captioned bars of [ColorSlider].
 */
@Composable
private fun LevelChannel(
    caption: String,
    value: Int,
    min: Int,
    max: Int,
    valueLabel: String,
    gradient: List<Color>,
    onSet: (Int) -> Unit,
) {
    val colors = LocalRomMCartColors.current
    val span = (max - min).coerceAtLeast(1)
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(caption, color = colors.onFaint, fontSize = Tokens.FontXs)
            Text(valueLabel, color = colors.onFaint, fontSize = Tokens.FontXs)
        }
        ChannelSlider(
            caption = "",
            gradient = gradient,
            position = (value.coerceIn(min, max) - min).toFloat() / span,
            onPick = { frac -> onSet((min + (frac * span).roundToInt()).coerceIn(min, max)) },
            onStep = { delta -> onSet((value + delta).coerceIn(min, max)) },
        )
    }
}

@Composable
private fun EmulatorsSection(app: AppState) {
    val colors = LocalRomMCartColors.current
    val library by app.library.collectAsState()
    var selectedId by remember { mutableStateOf<String?>(null) }
    var showAdd by remember { mutableStateOf(false) }

    var confirmRemove by remember { mutableStateOf(false) }

    val emulators = library.emulators
    val selected = emulators.firstOrNull { it.id == selectedId } ?: emulators.firstOrNull()

    Column(Modifier.fillMaxSize()) {
        SectionTitle("Emulators")
        Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Tokens.SpaceLg)) {
            // Left: the emulators list (one card each) + actions beneath.
            Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                GroupCaption("Emulators")
                if (emulators.isEmpty()) {
                    GlassPanel(Modifier.weight(1f).fillMaxWidth()) {
                        Box(Modifier.fillMaxSize().padding(16.dp)) {
                            Text("No emulators yet. Rescan to auto-detect, or add one manually.", color = colors.onMuted, fontSize = Tokens.FontSm)
                        }
                    }
                } else {
                    LazyColumn(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(emulators, key = { it.id }) { emu ->
                            EmulatorCard(emu, selected?.id == emu.id, onClick = { selectedId = emu.id })
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip("Add Emulator", false) { showAdd = true }
                    FilterChip("Rescan", false) { app.detectEmulators() }
                    if (selected != null) FilterChip("Remove", false) { confirmRemove = true }
                }
            }
            // Right: inline settings for the selected emulator (executable, type, dir overrides).
            // Platform-to-emulator assignment now lives on the Platform Settings tab.
            Column(Modifier.weight(1.3f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                GroupCaption(if (selected == null) "Emulator settings" else "Settings for ${selected.name}")
                if (selected == null) {
                    GlassPanel(Modifier.weight(1f).fillMaxWidth()) {
                        Box(Modifier.fillMaxSize().padding(16.dp)) {
                            Text("Select an emulator to edit its settings.", color = colors.onMuted, fontSize = Tokens.FontSm)
                        }
                    }
                } else {
                    EmulatorSettingsPanel(app, selected, Modifier.weight(1f).fillMaxWidth())
                }
            }
        }
    }

    if (showAdd) EmulatorFormDialog(app, onDismiss = { showAdd = false })

    if (confirmRemove && selected != null) {
        ConfirmDialog(
            title = "Remove ${selected.name}?",
            message = "This removes the emulator from RomMCart and any platform assignments using it. Installed files on disk are not touched.",
            confirmLabel = "Remove",
            onConfirm = { app.removeEmulator(selected.id); confirmRemove = false },
            onCancel = { confirmRemove = false },
        )
    }
}

/** Shared across the screens in this package (emulator removal, forcing a save upload over another device). */
@Composable
internal fun ConfirmDialog(
    title: String,
    message: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
) {
    val colors = LocalRomMCartColors.current
    Box(Modifier.fillMaxSize().background(colors.scrim), contentAlignment = Alignment.Center) {
        GlassPanel(Modifier.width(440.dp)) {
            Column(Modifier.padding(24.dp)) {
                Text(title, color = colors.onBase, fontSize = Tokens.FontXl, fontWeight = FontWeight.Bold)
                Text(message, color = colors.onMuted, modifier = Modifier.padding(top = 8.dp, bottom = 16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(confirmLabel, false, onClick = onConfirm)
                    FilterChip("Cancel", false, onClick = onCancel)
                }
            }
        }
    }
}

@Composable
private fun EmulatorCard(emu: dev.rommcart.core.model.Emulator, selected: Boolean, onClick: () -> Unit) {
    val colors = LocalRomMCartColors.current
    val interaction = rememberInteraction()
    val focused = interaction.isHighlighted()
    val hovered = interaction.isHovered()
    val shape = RoundedCornerShape(Tokens.RadiusCard)
    Row(
        Modifier.fillMaxWidth()
            // An individual glass card per emulator (like the file/save rows on the game detail view).
            // Selection swaps the resting border for the same accent border + glow as our buttons.
            .focusGlow(interaction, shape)
            .clip(shape)
            .background(colors.panel.copy(alpha = 0.3f))
            .hoverHighlight(hovered && !selected && !focused)
            .highlightBorder(selected || focused, shape, idleColor = colors.panelBorder, idleWidth = 1.dp)
            .focusItem(interaction, onConfirm = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(emu.name, color = if (selected) colors.primary else colors.onBase, fontSize = Tokens.FontMd, fontWeight = FontWeight.SemiBold)
                if (emu.manuallyAdded) Text("  ·  manual", color = colors.onFaint, fontSize = Tokens.FontXs)
            }
            Text(emu.executablePath, color = colors.onFaint, fontSize = Tokens.FontXs, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.padding(top = 3.dp))
            Text(emu.kind.name, color = colors.accent, fontSize = Tokens.FontXs, modifier = Modifier.padding(top = 2.dp))
        }
    }
}

/** Local, editable copy of an emulator's fields, shared by the Add dialog and the inline settings panel. */
private class EmulatorFieldState(initial: dev.rommcart.core.model.Emulator?) {
    var name by mutableStateOf(initial?.name ?: "")
    var exePath by mutableStateOf(initial?.executablePath ?: "")
    var isRetroArch by mutableStateOf(initial?.kind == dev.rommcart.core.model.EmulatorKind.RETROARCH)
    var coresDir by mutableStateOf(initial?.coresDir ?: "")
    var savesDir by mutableStateOf(initial?.savesDir ?: "")
    var statesDir by mutableStateOf(initial?.statesDir ?: "")
    var systemDir by mutableStateOf(initial?.systemDir ?: "")
    var error by mutableStateOf<String?>(null)
}

/**
 * Builds an [dev.rommcart.core.model.Emulator] from edited [state], filling blank directory fields with
 * kind-appropriate defaults. When [initial] is non-null its id / manual flag / sort order are preserved
 * (an edit); otherwise a new id is minted (an add).
 */
private fun buildEmulator(initial: dev.rommcart.core.model.Emulator?, state: EmulatorFieldState): dev.rommcart.core.model.Emulator {
    val exeFile = File(state.exePath)
    val installDir = exeFile.parentFile
    val isMacBundle = dev.rommcart.core.emulator.MacAppBundle.isBundle(state.exePath)
    val macDocs = if (isMacBundle) dev.rommcart.core.emulator.MacAppBundle.retroArchDocumentsDir() else null
    val id = initial?.id
        ?: ("custom-" + state.name.lowercase().replace(Regex("[^a-z0-9]"), "-") + "-" + (System.currentTimeMillis() % 100000))

    val defaultCores = if (isMacBundle) {
        File(dev.rommcart.core.emulator.MacAppBundle.retroArchSupportDir(), "cores")
    } else {
        File(installDir, "cores")
    }
    // Saves/states defaults differ by kind: RetroArch uses its own (mac-aware) convention; standalone
    // emulators use a per-emulator guess (memcards, savestates, etc.) — see StandaloneSaveConventions.
    val defaultSaves = if (state.isRetroArch) {
        macDocs?.resolve("saves") ?: File(installDir, "saves")
    } else {
        dev.rommcart.core.savesync.StandaloneSaveConventions.defaultSavesDir(id, installDir)
    }
    val defaultStates = if (state.isRetroArch) {
        macDocs?.resolve("states") ?: File(installDir, "states")
    } else {
        dev.rommcart.core.savesync.StandaloneSaveConventions.defaultStatesDir(id, installDir)
    }

    return dev.rommcart.core.model.Emulator(
        id = id,
        name = state.name.trim(),
        executablePath = exeFile.absolutePath,
        kind = if (state.isRetroArch) dev.rommcart.core.model.EmulatorKind.RETROARCH else dev.rommcart.core.model.EmulatorKind.STANDALONE,
        coresDir = if (state.isRetroArch) state.coresDir.ifBlank { defaultCores.absolutePath } else null,
        savesDir = state.savesDir.ifBlank { defaultSaves.absolutePath },
        statesDir = state.statesDir.ifBlank { defaultStates.absolutePath },
        systemDir = if (state.isRetroArch) state.systemDir.ifBlank { (macDocs?.resolve("system") ?: File(installDir, "system")).absolutePath } else null,
        manuallyAdded = initial?.manuallyAdded ?: true,
        sortOrder = initial?.sortOrder ?: 0,
    )
}

/** Returns a validation error for [state], or null when it's ready to persist. */
private fun validateEmulator(state: EmulatorFieldState): String? = when {
    state.name.isBlank() -> "Name is required"
    state.exePath.isBlank() || !dev.rommcart.core.emulator.MacAppBundle.isValidExecutable(state.exePath) -> "Choose a valid executable"
    else -> null
}

/**
 * The shared editable field layout (name, executable, type, and directory overrides) for an emulator.
 * When [showDividers] is set, a hairline separates each option (used by the inline settings panel; the
 * compact Add modal leaves them off).
 */
@Composable
private fun EmulatorFieldEditors(state: EmulatorFieldState, showDividers: Boolean = false) {
    val colors = LocalRomMCartColors.current

    @Composable
    fun divider() { if (showDividers) FieldDivider() }

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        LabeledField("Name") {
            SmallTextField(state.name, "e.g. RetroArch") { state.name = it }
        }
        divider()

        LabeledField("Executable") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(state.exePath.ifBlank { "No file selected" }, color = colors.onFaint, fontSize = Tokens.FontXs, modifier = Modifier.weight(1f))
                FilterChip("Browse", false) {
                    dev.rommcart.desktop.util.FilePicker.pick("Select emulator executable", state.exePath.ifBlank { null })?.let {
                        state.exePath = it
                        if (state.name.isBlank()) state.name = File(it).nameWithoutExtension
                    }
                }
            }
        }
        divider()

        LabeledField("Type") {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                FilterChip("Standalone", !state.isRetroArch) { state.isRetroArch = false }
                FilterChip("RetroArch (libretro)", state.isRetroArch) { state.isRetroArch = true }
            }
        }
        divider()

        if (state.isRetroArch) {
            DirectoryFieldRow("Cores folder", state.coresDir, "Defaults based on the executable") { state.coresDir = it }
            divider()
        }
        // Saves/states locations apply to every emulator kind — standalone emulators
        // (memcards, savestates, etc.) need per-emulator overrides just as much as RetroArch.
        DirectoryFieldRow("Saves folder", state.savesDir, "Defaults based on the emulator") { state.savesDir = it }
        RetroArchLayoutNote(state, dev.rommcart.core.model.SaveKind.SAVE)
        divider()
        DirectoryFieldRow("States folder", state.statesDir, "Defaults based on the emulator") { state.statesDir = it }
        RetroArchLayoutNote(state, dev.rommcart.core.model.SaveKind.STATE)
        if (state.isRetroArch) {
            divider()
            DirectoryFieldRow("System/BIOS folder", state.systemDir, "Defaults based on the executable") { state.systemDir = it }
        }

        state.error?.let { Text(it, color = Tokens.Danger, fontSize = Tokens.FontSm) }
    }
}

/** Modal for adding a new emulator. Editing an existing emulator happens inline in [EmulatorSettingsPanel]. */
@Composable
private fun EmulatorFormDialog(app: AppState, onDismiss: () -> Unit) {
    val colors = LocalRomMCartColors.current
    val state = remember { EmulatorFieldState(null) }

    Box(Modifier.fillMaxSize().background(colors.scrim), contentAlignment = Alignment.Center) {
        GlassPanel(Modifier.width(520.dp)) {
            Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Add Emulator", color = colors.onBase, fontSize = Tokens.FontXl, fontWeight = FontWeight.Bold)

                EmulatorFieldEditors(state)

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 4.dp)) {
                    FilterChip("Add", false) {
                        val err = validateEmulator(state)
                        if (err != null) {
                            state.error = err
                        } else {
                            app.addEmulatorManually(buildEmulator(null, state))
                            onDismiss()
                        }
                    }
                    FilterChip("Cancel", false, onClick = onDismiss)
                }
            }
        }
    }
}

/** Inline editor for the selected emulator's settings (right panel of the Emulators tab). */
@Composable
private fun EmulatorSettingsPanel(app: AppState, emu: dev.rommcart.core.model.Emulator, modifier: Modifier = Modifier) {
    val colors = LocalRomMCartColors.current
    // Re-init the editable copy whenever the selected emulator changes.
    val state = remember(emu.id) { EmulatorFieldState(emu) }

    GlassPanel(modifier) {
        LazyColumn(Modifier.fillMaxSize().padding(20.dp)) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    EmulatorFieldEditors(state, showDividers = true)
                    FieldDivider()

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        FilterChip("Save changes", false) {
                            val err = validateEmulator(state)
                            if (err != null) {
                                state.error = err
                            } else {
                                state.error = null
                                app.updateEmulator(buildEmulator(emu, state))
                            }
                        }
                        FilterChip("Reset", false) {
                            state.name = emu.name
                            state.exePath = emu.executablePath
                            state.isRetroArch = emu.kind == dev.rommcart.core.model.EmulatorKind.RETROARCH
                            state.coresDir = emu.coresDir ?: ""
                            state.savesDir = emu.savesDir ?: ""
                            state.statesDir = emu.statesDir ?: ""
                            state.systemDir = emu.systemDir ?: ""
                            state.error = null
                        }
                        Text(if (emu.manuallyAdded) "· manually added" else "· auto-detected", color = colors.onFaint, fontSize = Tokens.FontXs)
                    }
                }
            }
        }
    }
}

// ————————————————————————————————————————————————————————————————————————————————————————————————
// Platform Settings tab: platforms on the left, per-platform configuration on the right (emulator +
// core assignment, directory overrides, preferred extension, launch args, BIOS/firmware, sync).
// ————————————————————————————————————————————————————————————————————————————————————————————————

@Composable
private fun PlatformSettingsSection(app: AppState) {
    val colors = LocalRomMCartColors.current
    val library by app.library.collectAsState()
    var selectedId by remember { mutableStateOf<Long?>(null) }

    val platforms = library.browsablePlatforms
    val selected = platforms.firstOrNull { it.id == selectedId } ?: platforms.firstOrNull()

    Column(Modifier.fillMaxSize()) {
        SectionTitle("Platform Settings")
        Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Tokens.SpaceLg)) {
            // Left: the platform list (one card each).
            Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                GroupCaption("Platforms")
                if (platforms.isEmpty()) {
                    GlassPanel(Modifier.weight(1f).fillMaxWidth()) {
                        Box(Modifier.fillMaxSize().padding(16.dp)) {
                            Text("No platforms yet. Sync your library first.", color = colors.onMuted, fontSize = Tokens.FontSm)
                        }
                    }
                } else {
                    LazyColumn(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(platforms, key = { it.id }) { platform ->
                            PlatformCard(platform, selected?.id == platform.id, library.platformConfigs[platform.id], library.emulators) { selectedId = platform.id }
                        }
                    }
                }
            }
            // Right: settings for the selected platform.
            Column(Modifier.weight(1.6f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                GroupCaption(if (selected == null) "Platform settings" else "Settings for ${selected.displayName}")
                if (selected == null) {
                    GlassPanel(Modifier.weight(1f).fillMaxWidth()) {
                        Box(Modifier.fillMaxSize().padding(16.dp)) {
                            Text("Select a platform to configure it.", color = colors.onMuted, fontSize = Tokens.FontSm)
                        }
                    }
                } else {
                    PlatformSettingsPanel(app, selected, library, Modifier.weight(1f).fillMaxWidth())
                }
            }
        }
    }
}

@Composable
private fun PlatformCard(
    platform: dev.rommcart.core.model.Platform,
    selected: Boolean,
    config: dev.rommcart.core.model.EmulatorConfig?,
    emulators: List<dev.rommcart.core.model.Emulator>,
    onClick: () -> Unit,
) {
    val colors = LocalRomMCartColors.current
    val interaction = rememberInteraction()
    val focused = interaction.isHighlighted()
    val hovered = interaction.isHovered()
    val assignedName = config?.let { c -> emulators.firstOrNull { it.id == c.emulatorId }?.name }
    val shape = RoundedCornerShape(Tokens.RadiusCard)
    Row(
        Modifier.fillMaxWidth()
            // An individual glass card per platform (like the file/save rows on the game detail view).
            // Selection swaps the resting border for the same accent border + glow as our buttons.
            .focusGlow(interaction, shape)
            .clip(shape)
            .background(colors.panel.copy(alpha = 0.3f))
            .hoverHighlight(hovered && !selected && !focused)
            .highlightBorder(selected || focused, shape, idleColor = colors.panelBorder, idleWidth = 1.dp)
            .focusItem(interaction, onConfirm = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(platform.displayName, color = if (selected) colors.primary else colors.onBase, fontSize = Tokens.FontMd, fontWeight = FontWeight.SemiBold)
            Text(
                assignedName?.let { "$it · ${platform.romCount} games" } ?: "Auto-detect · ${platform.romCount} games",
                color = colors.onFaint,
                fontSize = Tokens.FontXs,
                modifier = Modifier.padding(top = 3.dp),
            )
        }
    }
}

/** The per-platform settings editor. Used both by the Platform Settings tab and the platform detail view. */
@Composable
internal fun PlatformSettingsPanel(
    app: AppState,
    platform: dev.rommcart.core.model.Platform,
    library: dev.rommcart.desktop.app.LibraryState,
    modifier: Modifier = Modifier,
) {
    val config = library.platformConfigs[platform.id]
    val assignedEmu = config?.let { c -> library.emulators.firstOrNull { it.id == c.emulatorId } }
    val emuOptions = remember(library.emulators) {
        listOf("" to "None (auto-detect)") + library.emulators.map { it.id to it.name }
    }

    // Deferred fields committed together via the Save button (avoids a DB write + reload per keystroke).
    var romDir by remember(platform.id) { mutableStateOf(platform.customRomPath ?: "") }
    var savesDir by remember(platform.id) { mutableStateOf(platform.customSavesPath ?: "") }
    var statesDir by remember(platform.id) { mutableStateOf(platform.customStatesPath ?: "") }
    var ext by remember(platform.id) { mutableStateOf(platform.preferredExtension ?: "") }
    var args by remember(platform.id, config?.customArgs) { mutableStateOf(config?.customArgs ?: "") }

    // Re-read on download-queue changes too, so a completed BIOS download flips localPath and the
    // "N of M downloaded" tally updates without needing to reselect the platform.
    val downloadQueue by app.downloadQueue.collectAsState()
    val firmware = remember(platform.id, library, downloadQueue) { app.firmwareForPlatform(platform.id) }
    val firmwareOnDisk = firmware.count { it.localPath != null }

    LazyColumn(modifier, verticalArrangement = Arrangement.spacedBy(Tokens.SpaceLg)) {
        item {
            SettingsGroup() {
                SettingRow("Assigned emulator", "Which installed emulator runs this platform's games") {
                    SettingsDropdown(config?.emulatorId ?: "", emuOptions) { id ->
                        if (id.isBlank()) {
                            app.clearPlatformEmulator(platform.id)
                        } else {
                            val emu = library.emulators.firstOrNull { it.id == id } ?: return@SettingsDropdown
                            val core = if (emu.kind == dev.rommcart.core.model.EmulatorKind.RETROARCH) EmulatorRegistry.defaultCore(platform.slug) else null
                            app.setPlatformEmulator(platform.id, id, core)
                        }
                    }
                }
                if (assignedEmu != null && assignedEmu.kind == dev.rommcart.core.model.EmulatorKind.RETROARCH) {
                    SettingsDivider()
                    SettingRow("RetroArch core", "The libretro core used for this platform") {
                        val installed = remember(assignedEmu.id) { app.installedCores(assignedEmu.id) }
                        val suggested = EmulatorRegistry.defaultCore(platform.slug)
                        val coreOptions = (listOfNotNull(suggested) + installed).distinct()
                        if (coreOptions.isEmpty()) {
                            Text("No cores found", color = LocalRomMCartColors.current.onFaint, fontSize = Tokens.FontSm)
                        } else {
                            SettingsDropdown(config?.coreId ?: suggested ?: coreOptions.first(), coreOptions.map { it to it }) { core ->
                                app.setPlatformEmulator(platform.id, assignedEmu.id, core)
                            }
                        }
                    }
                }
            }
        }
        item {
            SettingsGroup("Directories & launch") {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    DirectoryFieldRow("ROM directory", romDir, "Defaults to the global ROMs folder") { romDir = it }
                    FieldDivider()
                    DirectoryFieldRow("Save directory", savesDir, "Defaults to the assigned emulator's saves folder") { savesDir = it }
                    FieldDivider()
                    DirectoryFieldRow("Save-state directory", statesDir, "Defaults to the assigned emulator's states folder") { statesDir = it }
                    FieldDivider()
                    LabeledField("Preferred file extension") {
                        SmallTextField(ext, "e.g. chd (blank = automatic)") { ext = it }
                    }
                    FieldDivider()
                    LabeledField("Custom launch arguments") {
                        SmallTextField(args, if (config == null) "Assign an emulator first" else "Extra args appended at launch") { args = it }
                    }
                    FieldDivider()
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip("Save", false) {
                            app.setPlatformOverrides(platform.id, romDir, savesDir, statesDir, ext, args)
                        }
                        FilterChip("Reset", false) {
                            romDir = platform.customRomPath ?: ""
                            savesDir = platform.customSavesPath ?: ""
                            statesDir = platform.customStatesPath ?: ""
                            ext = platform.preferredExtension ?: ""
                            args = config?.customArgs ?: ""
                        }
                    }
                }
            }
        }
        item {
            SettingsGroup("BIOS / Firmware") {
                if (firmware.isEmpty()) {
                    SettingRow("No firmware on the server", "RomM has no BIOS/firmware files for this platform")
                } else {
                    SettingRow("BIOS / Firmware files", "$firmwareOnDisk of ${firmware.size} downloaded to the BIOS folder") {
                        FilterChip("Download missing", false, enabled = firmwareOnDisk < firmware.size, outlined = true) {
                            app.downloadFirmware(firmware.filter { it.localPath == null }, platform.slug)
                        }
                    }
                }
            }
        }
        item {
            val syncProgress by app.syncProgress.collectAsState()
            SettingsGroup("Library") {
                SettingToggle(
                    "Sync this platform",
                    "Include this platform when syncing your library from RomM",
                    platform.syncEnabled,
                ) { app.setPlatformSyncEnabled(platform.id, !platform.syncEnabled) }
                SettingsDivider()
                SettingRow(
                    "Sync now",
                    "Pull this platform's games from RomM without syncing the rest of your library",
                ) {
                    FilterChip(if (syncProgress.running) "Syncing..." else "Sync", false) {
                        if (!syncProgress.running) app.syncPlatform(platform.id)
                    }
                }
            }
        }
    }
}

/**
 * States where RetroArch's own config overrides the folder above, so the field never quietly shows a path
 * saves do not go to.
 *
 * Under `savefiles_in_content_dir` the root is the ROM's own folder — a property of each game, not of the
 * install, so no single path could be correct here. The two sort settings keep the root but add
 * subfolders beneath it. All three are read from the user's real `retroarch.cfg`.
 */
@Composable
private fun RetroArchLayoutNote(state: EmulatorFieldState, kind: dev.rommcart.core.model.SaveKind) {
    if (!state.isRetroArch || state.coresDir.isBlank()) return
    val layout = remember(state.coresDir, state.exePath) {
        dev.rommcart.core.emulator.RetroArchCoreFolders.layoutFor(state.coresDir, state.exePath)
    }
    val note = when {
        layout.inContentDir(kind) -> "RetroArch is set to keep these beside each ROM, so this folder is not used."
        layout.sortByContent(kind) && layout.sortByCore(kind) ->
            "RetroArch sorts these into <content folder>/<core> beneath this folder."
        layout.sortByContent(kind) -> "RetroArch sorts these into a per-content subfolder beneath this folder."
        layout.sortByCore(kind) -> "RetroArch sorts these into a per-core subfolder beneath this folder."
        else -> return
    }
    Text(note, color = LocalRomMCartColors.current.onFaint, fontSize = Tokens.FontXs)
}

@Composable
private fun DirectoryFieldRow(label: String, value: String, placeholder: String, onChange: (String) -> Unit) {
    LabeledField(label) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) {
                SmallTextField(value, placeholder, onChange)
            }
            FilterChip("Browse", false) {
                dev.rommcart.desktop.util.DirectoryPicker.pick("Select $label", value.ifBlank { null })?.let(onChange)
            }
        }
    }
}

@Composable
private fun SmallTextField(value: String, placeholder: String, onChange: (String) -> Unit) {
    val colors = LocalRomMCartColors.current
    val focusActions = LocalFocusActions.current
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(Tokens.RadiusCard)).background(colors.surface).padding(horizontal = 12.dp, vertical = 10.dp)) {
        if (value.isEmpty()) Text(placeholder, color = colors.onFaint, fontSize = Tokens.FontSm)
        androidx.compose.foundation.text.BasicTextField(
            value = value,
            onValueChange = onChange,
            singleLine = true,
            textStyle = androidx.compose.ui.text.TextStyle(color = colors.onBase, fontSize = Tokens.FontMd),
            cursorBrush = androidx.compose.ui.graphics.SolidColor(colors.primary),
            modifier = Modifier.fillMaxWidth()
                .onFocusChanged { fs -> focusActions.textInputFocused = fs.isFocused },
        )
    }
}

@Composable
private fun AppSyncSection(app: AppState) {
    val settings by app.settingsFlow.collectAsState()
    var showSyncMediaWarning by remember { mutableStateOf(false) }

    LazyColumn(verticalArrangement = Arrangement.spacedBy(Tokens.SpaceLg)) {
        item { SectionTitle("App Sync Options") }
        item {
            // What the nav rail's Sync button does. Any combination is valid; enabled passes run in
            // sequence on one press.
            SettingsGroup("Sync button behavior") {
                SettingToggle(
                    "Sync all downloaded games",
                    "Refresh metadata, saves and states for every game you have downloaded",
                    settings.syncButtonDownloadedGames,
                ) { app.settings.update { it.copy(syncButtonDownloadedGames = !it.syncButtonDownloadedGames) } }
                SettingsDivider()
                SettingToggle(
                    "Sync selected platforms",
                    "Pull the library for the platforms chosen in Platform Sync Options",
                    settings.syncButtonSelectedPlatforms,
                ) { app.settings.update { it.copy(syncButtonSelectedPlatforms = !it.syncButtonSelectedPlatforms) } }
                SettingsDivider()
                SettingToggle(
                    "Sync selected collections",
                    "Pull the collections followed in Collection Sync Options",
                    settings.syncButtonSelectedCollections,
                ) { app.settings.update { it.copy(syncButtonSelectedCollections = !it.syncButtonSelectedCollections) } }
            }
        }
        item {
            SettingsGroup("Save sync") {
                SettingToggle("Save sync enabled", "Sync save files and save states with the server", settings.saveSyncEnabled) { app.settings.update { it.copy(saveSyncEnabled = !it.saveSyncEnabled) } }
                SettingsDivider()
                SettingToggle("Sync save on game start", "Pull the latest save from the server before launching", settings.autoSyncOnGameStart) { app.settings.update { it.copy(autoSyncOnGameStart = !it.autoSyncOnGameStart) } }
                SettingsDivider()
                SettingToggle("Sync save on game close", "Push your save to the server after you finish playing", settings.saveWatcherEnabled) { app.settings.update { it.copy(saveWatcherEnabled = !it.saveWatcherEnabled) } }
                SettingsDivider()
                SettingToggle("Periodic background save sync", "Reconcile saves on a timer while the app is running", settings.backgroundSaveSyncEnabled) { app.setBackgroundSaveSyncEnabled(!settings.backgroundSaveSyncEnabled) }
            }
        }
        item {
            SettingsGroup("Library sync") {
                SettingToggle("Delete orphaned games on sync", "Remove local entries that no longer exist on the server", settings.deleteOrphansOnSync) { app.settings.update { it.copy(deleteOrphansOnSync = !it.deleteOrphansOnSync) } }
                SettingsDivider()
                SettingToggle("Download media for downloaded games", "Fetch covers, screenshots, logos and manuals when you download a game", settings.autoDownloadMediaOnDownload) {
                    app.settings.update { it.copy(autoDownloadMediaOnDownload = !it.autoDownloadMediaOnDownload) }
                }
                SettingsDivider()
                SettingToggle("Download media for synced games", "Fetch media for your entire synced library — storage cost can be large", settings.autoDownloadMediaOnSync) {
                    // Turning ON has a real storage cost, so confirm first; turning OFF is immediate.
                    if (!settings.autoDownloadMediaOnSync) showSyncMediaWarning = true
                    else app.settings.update { it.copy(autoDownloadMediaOnSync = false) }
                }
            }
        }
        item {
            SettingsGroup("Collections") {
                SettingToggle(
                    "Show all games in Collection regardless of platform sync status",
                    "View and download every game in a followed collection, even from platforms you aren't syncing",
                    settings.showAllCollectionGames,
                ) { app.setShowAllCollectionGames(!settings.showAllCollectionGames) }
            }
        }
    }

    if (showSyncMediaWarning) {
        ConfirmDialog(
            title = "Download media for every synced game?",
            message = "This downloads covers, screenshots, logos and manuals for your entire synced library " +
                "on each sync. Storage requirements can be significant. We recommend leaving this off unless " +
                "you specifically want a fully offline media library.",
            confirmLabel = "Turn on anyway",
            onConfirm = {
                app.settings.update { it.copy(autoDownloadMediaOnSync = true) }
                showSyncMediaWarning = false
            },
            onCancel = { showSyncMediaWarning = false },
        )
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, color = LocalRomMCartColors.current.onBase, fontSize = Tokens.Font2xl, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 4.dp))
}

// ————————————————————————————————————————————————————————————————————————————————————————————————
// About
// ————————————————————————————————————————————————————————————————————————————————————————————————

@Composable
private fun AboutSection(app: AppState) {
    var showReset by remember { mutableStateOf(false) }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(Tokens.SpaceLg),
    ) {
        SectionTitle("About")

        SettingsGroup("RomMCart") {
            SettingRow("Application", "RomMCart — a desktop client for RomM game libraries.")
            SettingsDivider()
            SettingRow(
                if (dev.rommcart.desktop.app.BuildInfo.isDev) "Version (dev build)" else "Version",
                dev.rommcart.desktop.app.BuildInfo.version,
            ) {
                UpdateControl(app)
            }
        }

        SettingsGroup("Danger Zone") {
            SettingRow(
                "Factory Reset",
                "Erase all local data — the library database, your settings, and cached images — and return the app to a fresh install.",
            ) {
                DangerButton("Factory Reset") { showReset = true }
            }
        }
    }

    if (showReset) {
        FactoryResetDialog(
            onConfirm = { includeLibrary -> app.factoryReset(includeLibrary) },
            onCancel = { showReset = false },
        )
    }
}

/**
 * The version row's trailing control: a status line plus the "Check for Updates" button.
 *
 * When a newer release is found we offer to install it in place — download, verify, restart — but only
 * where that can actually work: a packaged build (jpackage sets `jpackage.app-path`) on Windows or
 * macOS, where the release publishes both a matching installer and a checksum to verify it against.
 * Everything else (Linux, `./gradlew :desktop:run`, releases predating the updater) falls back to the
 * original behaviour of opening the release page in a browser.
 */
@Composable
private fun UpdateControl(app: AppState) {
    val colors = LocalRomMCartColors.current
    val status by app.updateStatus.collectAsState()
    val install by app.updateInstallState.collectAsState()
    val checking = status is dev.rommcart.core.update.UpdateStatus.Checking

    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        // The install flow owns the row once it's underway; the check status is behind it.
        when (val i = install) {
            is dev.rommcart.core.update.UpdateInstallState.Downloading -> {
                val pct = (i.fraction * 100).toInt()
                Text(
                    if (i.fraction < 0) "Downloading…" else "Downloading… $pct%",
                    color = colors.onMuted,
                    fontSize = Tokens.FontSm,
                )
                FilterChip("Cancel", false) { app.cancelUpdateDownload() }
            }
            is dev.rommcart.core.update.UpdateInstallState.Verifying ->
                Text("Verifying…", color = colors.onMuted, fontSize = Tokens.FontSm)
            is dev.rommcart.core.update.UpdateInstallState.Ready -> {
                Text("Ready to install ${i.version}", color = colors.accent, fontSize = Tokens.FontSm)
                FilterChip("Restart & Install", false) { app.applyUpdate(i.file) }
            }
            is dev.rommcart.core.update.UpdateInstallState.Failed -> {
                Text(i.message, color = Tokens.Warning, fontSize = Tokens.FontSm)
                (status as? dev.rommcart.core.update.UpdateStatus.Available)?.let { s ->
                    FilterChip("Download", false) { app.openUrl(s.url) }
                }
            }
            else -> when (val s = status) {
                is dev.rommcart.core.update.UpdateStatus.UpToDate ->
                    Text("You're up to date", color = colors.onMuted, fontSize = Tokens.FontSm)
                is dev.rommcart.core.update.UpdateStatus.Available -> {
                    Text("Update available — ${s.version}", color = colors.accent, fontSize = Tokens.FontSm)
                    val asset = s.asset.takeIf { dev.rommcart.core.update.PlatformTarget.supportsInAppInstall }
                    if (asset != null) {
                        FilterChip("Install", false) { app.downloadUpdate(asset, s.version) }
                        FilterChip("Notes", false) { app.openUrl(s.url) }
                    } else {
                        FilterChip("Download", false) { app.openUrl(s.url) }
                    }
                }
                is dev.rommcart.core.update.UpdateStatus.Failed ->
                    Text("Couldn't check", color = Tokens.Warning, fontSize = Tokens.FontSm)
                else -> {}
            }
        }
        FilterChip(if (checking) "Checking…" else "Check for Updates", false, outlined = true) {
            if (!checking) app.checkForUpdates(dev.rommcart.desktop.app.BuildInfo.version)
        }
    }
}

/** Destructive confirmation for [AboutSection]'s Factory Reset, with an opt-in to also wipe downloads. */
@Composable
private fun FactoryResetDialog(onConfirm: (Boolean) -> Unit, onCancel: () -> Unit) {
    val colors = LocalRomMCartColors.current
    var includeLibrary by remember { mutableStateOf(false) }
    dev.rommcart.desktop.ui.hints.ScreenHints(
        dev.rommcart.desktop.input.InputButton.A to "Confirm",
        dev.rommcart.desktop.input.InputButton.B to "Cancel",
    )
    // Trap BACK to cancel and swallow paging/tab/menu input while the modal is up.
    dev.rommcart.desktop.input.ScreenInputHandler(dev.rommcart.desktop.input.InputDispatcher.PRIORITY_MODAL) { e ->
        when (e) {
            dev.rommcart.desktop.input.InputEvent.BACK -> { onCancel(); true }
            dev.rommcart.desktop.input.InputEvent.QUICK_MENU, dev.rommcart.desktop.input.InputEvent.START,
            dev.rommcart.desktop.input.InputEvent.PAGE_LEFT, dev.rommcart.desktop.input.InputEvent.PAGE_RIGHT,
            dev.rommcart.desktop.input.InputEvent.TRIGGER_LEFT, dev.rommcart.desktop.input.InputEvent.TRIGGER_RIGHT -> true
            else -> false
        }
    }
    Box(Modifier.fillMaxSize().background(colors.scrim), contentAlignment = Alignment.Center) {
        GlassPanel(Modifier.width(460.dp)) {
            Column(Modifier.padding(24.dp)) {
                Text("Factory reset?", color = colors.onBase, fontSize = Tokens.FontXl, fontWeight = FontWeight.Bold)
                Text(
                    "This erases all local RomMCart data — the library database, your settings, and cached " +
                        "images — and closes the app. The next launch starts from the First-Run wizard. This " +
                        "cannot be undone.",
                    color = colors.onMuted,
                    modifier = Modifier.padding(top = 8.dp, bottom = 12.dp),
                )
                Row(
                    Modifier.clickable { includeLibrary = !includeLibrary }.padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(checked = includeLibrary, onCheckedChange = { includeLibrary = it })
                    Spacer(Modifier.width(8.dp))
                    Text("Also delete downloaded ROMs and BIOS files", color = colors.onBase, fontSize = Tokens.FontSm)
                }
                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DangerButton(if (includeLibrary) "Erase everything" else "Erase app data") { onConfirm(includeLibrary) }
                    FilterChip("Cancel", false, onClick = onCancel)
                }
            }
        }
    }
}

/** A pill button styled for destructive actions: Danger-tinted at rest, filled Danger on hover/focus. */
@Composable
private fun DangerButton(label: String, onClick: () -> Unit) {
    val interaction = rememberInteraction()
    val focused = interaction.isHighlighted()
    val hovered = interaction.isHovered()
    val filled = focused || hovered
    val shape = RoundedCornerShape(Tokens.RadiusPill)
    Box(
        Modifier
            .focusGlow(interaction, shape)
            .clip(shape)
            .background(if (filled) Tokens.Danger else Tokens.Danger.copy(alpha = 0.16f))
            .highlightBorder(focused, shape, Tokens.Danger.copy(alpha = 0.6f))
            .focusItem(interaction, onConfirm = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Text(label, color = if (filled) Color.White else Tokens.Danger, fontSize = Tokens.FontSm, fontWeight = FontWeight.SemiBold)
    }
}

// ————————————————————————————————————————————————————————————————————————————————————————————————
// Shared settings layout: a titled panel of rows (title + description on the left, control on the
// right), separated by hairlines. Keeps our existing panel colours; only the arrangement is new.
// ————————————————————————————————————————————————————————————————————————————————————————————————

/** The small caption shown above a settings panel. */
@Composable
private fun GroupCaption(text: String) {
    Text(text, color = LocalRomMCartColors.current.onMuted, fontSize = Tokens.FontSm, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 4.dp))
}

/** A titled group: a small caption above a panel that holds a column of [SettingRow]s / [SettingsDivider]s. */
@Composable
private fun SettingsGroup(title: String? = null, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (title != null) GroupCaption(title)
        GlassPanel(Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth(), content = content)
        }
    }
}

/** One setting: a bold title with an optional description beneath, and its control pinned to the right. */
@Composable
private fun SettingRow(title: String, description: String? = null, control: @Composable RowScope.() -> Unit = {}) {
    val colors = LocalRomMCartColors.current
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 16.dp)) {
            Text(title, color = colors.onBase, fontSize = Tokens.FontMd)
            if (description != null) {
                Text(description, color = colors.onFaint, fontSize = Tokens.FontXs, modifier = Modifier.padding(top = 3.dp))
            }
        }
        control()
    }
}

/** Hairline between two rows within a [SettingsGroup]. */
@Composable
private fun SettingsDivider() {
    Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(1.dp).background(LocalRomMCartColors.current.onFaint.copy(alpha = 0.15f)))
}

/**
 * A full-width hairline that lines up with field content. Unlike [SettingsDivider] it adds no inset of
 * its own, so it aligns correctly when placed inside an already-padded field column (the emulator and
 * platform settings panels).
 */
@Composable
internal fun FieldDivider() {
    Box(Modifier.fillMaxWidth().height(1.dp).background(LocalRomMCartColors.current.onFaint.copy(alpha = 0.15f)))
}

/** A field label sitting tightly above its full-width control — the stacked equivalent of a [SettingRow]. */
@Composable
private fun LabeledField(label: String, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, color = LocalRomMCartColors.current.onMuted, fontSize = Tokens.FontXs)
        content()
    }
}

/**
 * A [SettingRow] whose control is a toggle switch. The switch sits inside a focusable pill that carries
 * the same resting border + accent-on-focus + focus glow as the app's buttons, so it's clear when a
 * controller/keyboard is on it. The [Switch] itself is display-only (`onCheckedChange = null`) — the pill
 * owns the click/confirm, so a mouse tap doesn't double-toggle.
 */
@Composable
private fun SettingToggle(title: String, description: String? = null, checked: Boolean, onToggle: () -> Unit) {
    val colors = LocalRomMCartColors.current
    val interaction = rememberInteraction()
    val focused = interaction.isHighlighted()
    val shape = RoundedCornerShape(Tokens.RadiusPill)
    SettingRow(title, description) {
        Box(
            Modifier
                // Hug the ~52x32 Material3 track. Pinning the height also defeats the Switch's 48dp minimum
                // touch target, which otherwise inflates this box and leaves the border floating well
                // above/below the visible track (the source of the "not hugging" gap).
                .height(34.dp)
                .focusGlow(interaction, shape)
                .clip(shape)
                .highlightBorder(focused, shape, colors.outline)
                .focusItem(interaction, onConfirm = onToggle),
            contentAlignment = Alignment.Center,
        ) {
            Switch(checked = checked, onCheckedChange = null)
        }
    }
}

/**
 * A dropdown control showing the active value (with a chevron). Click / A opens the menu; a controller
 * can also step values with Left/Right while the control is focused.
 */
@Composable
internal fun <T> SettingsDropdown(selected: T, options: List<Pair<T, String>>, onSelect: (T) -> Unit) {
    val colors = LocalRomMCartColors.current
    var expanded by remember { mutableStateOf(false) }
    val label = options.firstOrNull { it.first == selected }?.second ?: selected.toString()
    val shape = RoundedCornerShape(Tokens.RadiusSm)
    val interaction = rememberInteraction()
    val focused = interaction.isHighlighted()
    val hovered = interaction.isHovered()
    val hasFocus = interaction.isFocused()
    fun step(dir: Int) {
        val i = options.indexOfFirst { it.first == selected }.takeIf { it >= 0 } ?: 0
        onSelect(options[(i + dir).mod(options.size)].first)
    }
    // Controller: Left/Right cycle the value while focused (consumed so focus stays put).
    dev.rommcart.desktop.input.ScreenInputHandler(dev.rommcart.desktop.input.InputDispatcher.PRIORITY_SCREEN + 20) { e ->
        if (!hasFocus) return@ScreenInputHandler false
        when (e) {
            dev.rommcart.desktop.input.InputEvent.LEFT -> { step(-1); true }
            dev.rommcart.desktop.input.InputEvent.RIGHT -> { step(1); true }
            else -> false
        }
    }
    // The menu is sized to the control it drops out of, rather than to its own widest item.
    val density = LocalDensity.current
    var anchorWidth by remember { mutableStateOf(0) }
    Box {
        Row(
            // Bounded width so the weighted label below doesn't make the control fill the whole row
            // (which would squeeze the setting's title/description column to nothing).
            Modifier.widthIn(min = 150.dp, max = 240.dp)
                .onSizeChanged { anchorWidth = it.width }
                .focusGlow(interaction, shape)
                .clip(shape)
                .background(if (focused) colors.surfaceStrong else colors.surface)
                .hoverHighlight(hovered && !focused)
                .highlightBorder(focused, shape, colors.outline)
                .focusItem(interaction, onConfirm = { expanded = true })
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(label, color = colors.onBase, fontSize = Tokens.FontSm, modifier = Modifier.weight(1f))
            Spacer(Modifier.width(8.dp))
            Icon(Icons.Filled.UnfoldMore, contentDescription = "Change", tint = colors.onMuted, modifier = Modifier.size(16.dp))
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = anchorWidthModifier(anchorWidth, density),
        ) {
            options.forEach { (value, text) ->
                DropdownMenuItem(text = { Text(text, fontSize = Tokens.FontSm) }, onClick = { onSelect(value); expanded = false })
            }
        }
    }
}

/**
 * Pins a dropdown menu to the measured width (in px) of the control it drops out of, so the popup lines
 * up with its anchor instead of shrink-wrapping its widest item. No-ops until the anchor has been laid
 * out, so the menu is never forced to zero width.
 */
private fun anchorWidthModifier(anchorWidth: Int, density: androidx.compose.ui.unit.Density): Modifier =
    if (anchorWidth > 0) Modifier.width(with(density) { anchorWidth.toDp() }) else Modifier


private fun connectionLabel(conn: ConnectionState): String = when (conn) {
    is ConnectionState.Connected -> "Connected (${conn.capabilities.rawVersion})"
    is ConnectionState.Connecting -> "Connecting..."
    is ConnectionState.Failed -> "Failed: ${conn.reason}"
    is ConnectionState.Disconnected -> "Offline"
    is ConnectionState.SessionExpired -> "Session expired — sign in again"
}
