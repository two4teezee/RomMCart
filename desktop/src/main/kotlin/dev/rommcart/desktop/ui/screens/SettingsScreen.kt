package dev.rommcart.desktop.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.zIndex
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.rommcart.core.api.ConnectionState
import dev.rommcart.core.emulator.EmulatorRegistry
import dev.rommcart.core.prefs.BoxArtStyle
import dev.rommcart.core.prefs.ThemeMode
import dev.rommcart.desktop.app.AppState
import dev.rommcart.desktop.app.Screen
import dev.rommcart.desktop.input.LocalFocusActions
import dev.rommcart.desktop.theme.GlassPanel
import dev.rommcart.desktop.theme.LocalRomMCartColors
import dev.rommcart.desktop.theme.Tokens
import dev.rommcart.desktop.theme.toColorOrNull
import dev.rommcart.desktop.theme.toHexString
import dev.rommcart.desktop.ui.focusItem
import dev.rommcart.desktop.ui.hoverButton
import dev.rommcart.desktop.ui.isFocused
import dev.rommcart.desktop.ui.isHovered
import dev.rommcart.desktop.ui.rememberInteraction
import kotlinx.coroutines.launch

private enum class SettingsSection(val label: String) {
    SERVER("Server"), STORAGE("Storage"), DISPLAY("Display"), WIDGETS("Widgets"), EMULATORS("Emulators"), APP_SYNC("App Sync Options"), PLATFORM_SYNC("Platform Sync Options")
}

@Composable
fun SettingsScreen(app: AppState) {
    val colors = LocalRomMCartColors.current
    val library by app.library.collectAsState()
    var section by remember { mutableStateOf(SettingsSection.SERVER) }

    Box(Modifier.fillMaxSize()) {
        // Backdrop (a random platform icon at 300%) is drawn by the window-level BackdropLayer.
        dev.rommcart.desktop.ui.RegisterBackdrop(rememberRandomPlatformIcon(library.browsablePlatforms), zoom = 3f)
        Row(Modifier.fillMaxSize()) {
            Column(Modifier.width(220.dp).fillMaxHeight().padding(Tokens.SpaceLg), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Settings", color = colors.onBase, fontSize = Tokens.Font2xl, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 12.dp))
                SettingsSection.entries.forEach { s -> SidebarItem(s.label, section == s) { section = s } }
            }
            Box(Modifier.weight(1f).fillMaxHeight().padding(Tokens.SpaceXl)) {
                when (section) {
                    SettingsSection.SERVER -> ServerSection(app)
                    SettingsSection.STORAGE -> StorageSection(app)
                    SettingsSection.DISPLAY -> DisplaySection(app)
                    SettingsSection.WIDGETS -> WidgetsSection(app)
                    SettingsSection.EMULATORS -> EmulatorsSection(app)
                    SettingsSection.APP_SYNC -> AppSyncSection(app)
                    SettingsSection.PLATFORM_SYNC -> PlatformSyncSection(app)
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
    Box(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(Tokens.RadiusCard))
            .background(if (active || focused) colors.surfaceStrong else Color.Transparent)
            .focusItem(interaction, onConfirm = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        Text(label, color = if (active) colors.primary else colors.onMuted)
    }
}

@Composable
private fun ServerSection(app: AppState) {
    val settings by app.settingsFlow.collectAsState()
    val conn by app.connectionState.collectAsState()
    var showReEnterCredentials by remember { mutableStateOf(false) }

    LazyColumn(verticalArrangement = Arrangement.spacedBy(Tokens.SpaceMd)) {
        item { SectionTitle("RomM Server") }
        if (conn is ConnectionState.SessionExpired) {
            item {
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
        }
        item {
            GlassPanel(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    InfoField("Server URL", settings.serverUrl ?: "Not configured")
                    InfoField("User", settings.username ?: "-")
                    InfoField("Status", connectionLabel(conn))
                    InfoField("Device ID", settings.deviceId?.take(24) ?: "-")
                    Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip("Sync Library", false) { app.syncLibrary() }
                        FilterChip("Re-Enter Credentials", false) { showReEnterCredentials = true }
                        FilterChip("Reconfigure", false) { app.navigate(Screen.FirstRun) }
                    }
                }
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
    val colors = LocalRomMCartColors.current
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

    LazyColumn(verticalArrangement = Arrangement.spacedBy(Tokens.SpaceMd)) {
        item { SectionTitle("Storage") }
        item {
            GlassPanel(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    DirectoryRow("ROMs directory", settings.effectiveRomsDir) { choose(StorageDir.ROMS, settings.effectiveRomsDir) }
                    DirectoryRow("BIOS directory", settings.effectiveBiosDir) { choose(StorageDir.BIOS, settings.effectiveBiosDir) }
                    DirectoryRow("Image cache", settings.effectiveImageCacheDir) { choose(StorageDir.IMAGES, settings.effectiveImageCacheDir) }
                }
            }
        }
        item {
            GlassPanel(Modifier.fillMaxWidth()) {
                Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Concurrent downloads", color = colors.onBase)
                        Text("Applies to newly started downloads", color = colors.onFaint, fontSize = Tokens.FontXs)
                    }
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
private fun DirectoryRow(label: String, value: String, onChange: () -> Unit) {
    val colors = LocalRomMCartColors.current
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label, color = colors.onFaint, fontSize = Tokens.FontXs)
            Text(value, color = colors.onBase, fontSize = Tokens.FontMd)
        }
        FilterChip("Change", false, onClick = onChange)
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
    LazyColumn(verticalArrangement = Arrangement.spacedBy(Tokens.SpaceMd)) {
        item { SectionTitle("Display") }
        item {
            GlassPanel(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Theme", color = LocalRomMCartColors.current.onMuted, fontSize = Tokens.FontSm)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ThemeMode.entries.forEach { mode ->
                            FilterChip(mode.name.lowercase().replaceFirstChar { it.uppercase() }, settings.theme == mode) {
                                app.settings.update { it.copy(theme = mode) }
                            }
                        }
                    }
                    Text("Box art style", color = LocalRomMCartColors.current.onMuted, fontSize = Tokens.FontSm)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip("Cover", settings.boxArtStyle == BoxArtStyle.COVER) { app.settings.update { it.copy(boxArtStyle = BoxArtStyle.COVER) } }
                        FilterChip("3D Box", settings.boxArtStyle == BoxArtStyle.BOX_3D) { app.settings.update { it.copy(boxArtStyle = BoxArtStyle.BOX_3D) } }
                    }
                    HighlightColorRow(app, settings.highlightColor)
                }
            }
        }
    }
}

@Composable
private fun WidgetsSection(app: AppState) {
    val colors = LocalRomMCartColors.current
    val settings by app.settingsFlow.collectAsState()
    LazyColumn(verticalArrangement = Arrangement.spacedBy(Tokens.SpaceMd)) {
        item { SectionTitle("Widgets") }
        item {
            GlassPanel(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Text("Choose which widgets appear on the Home screen.", color = colors.onMuted, fontSize = Tokens.FontSm)
                    dev.rommcart.desktop.ui.widgets.AllWidgets.forEach { w ->
                        val enabled = w.id in settings.enabledWidgetIds
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            ToggleRow(w.title, enabled) {
                                app.settings.update {
                                    val ids = it.enabledWidgetIds.toMutableList()
                                    if (w.id in ids) ids.remove(w.id) else ids.add(w.id)
                                    it.copy(enabledWidgetIds = ids)
                                }
                            }
                            Text(w.description, color = colors.onFaint, fontSize = Tokens.FontXs)
                        }
                    }
                }
            }
        }
    }
}

/** Curated preset swatches; first entry mirrors the theme's default purple. */
private val HighlightPresets = listOf(
    Tokens.Primary,
    Color(0xFF5B8DEF), // blue
    Color(0xFF3EC6C0), // teal
    Color(0xFF5BD98A), // green
    Color(0xFFE0954F), // orange
    Color(0xFFE85B7A), // rose
    Color(0xFFD65BC4), // magenta
    Color(0xFFE8C24B), // amber
)

@Composable
private fun HighlightColorRow(app: AppState, highlightColor: String?) {
    val colors = LocalRomMCartColors.current
    val selectedHex = (highlightColor?.toColorOrNull() ?: colors.primary).toHexString()
    var hexInput by remember(highlightColor) { mutableStateOf(highlightColor ?: colors.primary.toHexString()) }
    var hexError by remember(highlightColor) { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Highlight color", color = colors.onMuted, fontSize = Tokens.FontSm)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            HighlightPresets.forEach { preset ->
                ColorSwatch(preset, selected = preset.toHexString() == selectedHex) {
                    app.settings.update { it.copy(highlightColor = preset.toHexString()) }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(120.dp)) {
                SmallTextField(hexInput, "#RRGGBB") { hexInput = it; hexError = false }
            }
            FilterChip("Apply", false) {
                val parsed = hexInput.toColorOrNull()
                if (parsed != null) app.settings.update { it.copy(highlightColor = parsed.toHexString()) } else hexError = true
            }
            FilterChip("Reset to default", false) { app.settings.update { it.copy(highlightColor = null) } }
        }
        if (hexError) Text("Enter a valid hex color, e.g. #8B74E8", color = Tokens.Danger, fontSize = Tokens.FontXs)
    }
}

@Composable
private fun ColorSwatch(color: Color, selected: Boolean, onClick: () -> Unit) {
    val interaction = rememberInteraction()
    val focused = interaction.isFocused()
    Box(
        Modifier.size(28.dp)
            .clip(CircleShape)
            .background(color)
            .border(if (selected || focused) 2.dp else 0.dp, Color.White.copy(alpha = if (selected) 0.9f else 0.5f), CircleShape)
            .focusItem(interaction, onConfirm = onClick),
    )
}

@Composable
private fun EmulatorsSection(app: AppState) {
    val colors = LocalRomMCartColors.current
    val library by app.library.collectAsState()
    var selectedId by remember { mutableStateOf<String?>(null) }
    var showAdd by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<dev.rommcart.core.model.Emulator?>(null) }

    var confirmRemove by remember { mutableStateOf(false) }

    val emulators = library.emulators
    val selected = emulators.firstOrNull { it.id == selectedId } ?: emulators.firstOrNull()

    Column(Modifier.fillMaxSize()) {
        SectionTitle("Emulators")
        Spacer(Modifier.height(Tokens.SpaceSm))
        Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(Tokens.SpaceLg)) {
            // Left column: emulator list + actions.
            Column(Modifier.weight(1f).fillMaxHeight()) {
                if (emulators.isEmpty()) {
                    Text("No emulators yet. Rescan to auto-detect, or add one manually.", color = colors.onMuted, modifier = Modifier.padding(vertical = 8.dp))
                } else {
                    Text("Drag to reorder", color = colors.onFaint, fontSize = Tokens.FontXs, modifier = Modifier.padding(bottom = 6.dp))
                }
                ReorderableEmulatorColumn(
                    modifier = Modifier.weight(1f),
                    emulators = emulators,
                    selectedId = selected?.id,
                    onSelect = { selectedId = it },
                    onReordered = { app.reorderEmulators(it) },
                    onEdit = { editing = it },
                )
                Spacer(Modifier.height(Tokens.SpaceSm))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip("Add Emulator", false) { showAdd = true }
                    FilterChip("Rescan", false) { app.detectEmulators() }
                    if (selected != null) FilterChip("Remove", false) { confirmRemove = true }
                }
            }
            // Right column: platform assignments for the selected emulator.
            Column(Modifier.weight(1.3f).fillMaxHeight()) {
                if (selected == null) {
                    Text("Select an emulator to assign platforms.", color = colors.onMuted)
                } else {
                    Text("Platforms for ${selected.name}", color = colors.onBase, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(bottom = 8.dp))
                    Text("Assign platforms to this emulator. RetroArch lets you pick a core per platform.", color = colors.onFaint, fontSize = Tokens.FontXs, modifier = Modifier.padding(bottom = 8.dp))
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(Tokens.SpaceSm)) {
                        items(library.browsablePlatforms, key = { it.id }) { platform ->
                            PlatformAssignmentRow(app, platform, selected, library.platformConfigs[platform.id])
                        }
                    }
                }
            }
        }
    }

    if (showAdd) EmulatorFormDialog(app, initial = null, onDismiss = { showAdd = false })
    editing?.let { EmulatorFormDialog(app, initial = it, onDismiss = { editing = null }) }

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

@Composable
private fun ReorderableEmulatorColumn(
    modifier: Modifier,
    emulators: List<dev.rommcart.core.model.Emulator>,
    selectedId: String?,
    onSelect: (String) -> Unit,
    onReordered: (List<String>) -> Unit,
    onEdit: (dev.rommcart.core.model.Emulator) -> Unit,
) {
    val items = remember { mutableStateListOf<dev.rommcart.core.model.Emulator>() }
    var draggedId by remember { mutableStateOf<String?>(null) }
    var draggedIndex by remember { mutableStateOf(-1) }
    var offsetY by remember { mutableStateOf(0f) }
    val itemHeightPx = with(androidx.compose.ui.platform.LocalDensity.current) { 74.dp.toPx() }

    LaunchedEffect(emulators) {
        if (draggedId == null) { items.clear(); items.addAll(emulators) }
    }

    LazyColumn(modifier, verticalArrangement = Arrangement.spacedBy(Tokens.SpaceSm)) {
        itemsIndexed(items, key = { _, e -> e.id }) { _, emu ->
            val isDragged = emu.id == draggedId
            Box(
                Modifier
                    .zIndex(if (isDragged) 1f else 0f)
                    .graphicsLayer { translationY = if (isDragged) offsetY else 0f }
                    .pointerInput(emu.id) {
                        detectDragGestures(
                            onDragStart = {
                                draggedId = emu.id
                                draggedIndex = items.indexOfFirst { it.id == emu.id }
                                offsetY = 0f
                            },
                            onDragEnd = {
                                onReordered(items.map { it.id })
                                draggedId = null; draggedIndex = -1; offsetY = 0f
                            },
                            onDragCancel = { draggedId = null; draggedIndex = -1; offsetY = 0f },
                            onDrag = { change, amount ->
                                change.consume()
                                offsetY += amount.y
                                while (draggedIndex > 0 && offsetY < -itemHeightPx / 2) {
                                    val moved = items.removeAt(draggedIndex)
                                    items.add(draggedIndex - 1, moved)
                                    draggedIndex -= 1; offsetY += itemHeightPx
                                }
                                while (draggedIndex < items.size - 1 && offsetY > itemHeightPx / 2) {
                                    val moved = items.removeAt(draggedIndex)
                                    items.add(draggedIndex + 1, moved)
                                    draggedIndex += 1; offsetY -= itemHeightPx
                                }
                            },
                        )
                    },
            ) {
                EmulatorListItem(emu, selectedId == emu.id, onClick = { onSelect(emu.id) }, onEdit = { onEdit(emu) })
            }
        }
    }
}

@Composable
private fun ConfirmDialog(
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
private fun EmulatorListItem(emu: dev.rommcart.core.model.Emulator, selected: Boolean, onClick: () -> Unit, onEdit: () -> Unit) {
    val colors = LocalRomMCartColors.current
    val interaction = rememberInteraction()
    val focused = interaction.isFocused()
    val hovered = interaction.isHovered()
    Box(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(Tokens.RadiusCard))
            .background(if (selected) colors.surfaceStrong else if (focused) colors.surface else colors.panel)
            .focusItem(interaction, onConfirm = onClick, onContext = onEdit)
            .padding(14.dp),
    ) {
        Column(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(emu.name, color = if (selected) colors.primary else colors.onBase, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                if (emu.manuallyAdded) Text("manual", color = colors.onFaint, fontSize = Tokens.FontXs, modifier = Modifier.padding(end = 8.dp))
            }
            Text(emu.executablePath, color = colors.onFaint, fontSize = Tokens.FontXs, maxLines = 1)
            Text(emu.kind.name, color = colors.accent, fontSize = Tokens.FontXs, modifier = Modifier.padding(top = 2.dp))
        }
        if (hovered || focused) {
            Icon(
                Icons.Filled.Edit,
                contentDescription = "Edit ${emu.name}",
                tint = colors.onMuted,
                modifier = Modifier.align(Alignment.TopEnd)
                    .size(18.dp)
                    .clip(CircleShape)
                    .hoverButton(onClick = onEdit),
            )
        }
    }
}

@Composable
private fun PlatformAssignmentRow(
    app: AppState,
    platform: dev.rommcart.core.model.Platform,
    emulator: dev.rommcart.core.model.Emulator,
    config: dev.rommcart.core.model.EmulatorConfig?,
) {
    val colors = LocalRomMCartColors.current
    val assignedHere = config?.emulatorId == emulator.id
    val assignedElsewhere = config != null && config.emulatorId != emulator.id
    val elsewhereName = if (assignedElsewhere) app.library.value.emulators.firstOrNull { it.id == config!!.emulatorId }?.name else null

    GlassPanel(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(platform.displayName, color = colors.onBase)
                when {
                    assignedHere && emulator.kind == dev.rommcart.core.model.EmulatorKind.RETROARCH ->
                        CoreSelector(app, platform, emulator, config?.coreId)
                    assignedElsewhere ->
                        Text("Assigned to ${elsewhereName ?: "another emulator"}", color = colors.onFaint, fontSize = Tokens.FontXs)
                }
            }
            if (assignedHere) {
                FilterChip("Assigned", true) { app.clearPlatformEmulator(platform.id) }
            } else {
                FilterChip("Assign", false) {
                    val core = if (emulator.kind == dev.rommcart.core.model.EmulatorKind.RETROARCH) EmulatorRegistry.defaultCore(platform.slug) else null
                    app.setPlatformEmulator(platform.id, emulator.id, core)
                }
            }
        }
    }
}

@Composable
private fun CoreSelector(
    app: AppState,
    platform: dev.rommcart.core.model.Platform,
    emulator: dev.rommcart.core.model.Emulator,
    currentCore: String?,
) {
    val colors = LocalRomMCartColors.current
    var expanded by remember { mutableStateOf(false) }
    val installed = remember(emulator.id) { app.installedCores(emulator.id) }
    val suggested = EmulatorRegistry.defaultCore(platform.slug)
    val options = (listOfNotNull(suggested) + installed).distinct()
    val label = currentCore ?: suggested ?: "select core"

    Box {
        Row(
            Modifier.padding(top = 4.dp).clip(RoundedCornerShape(Tokens.RadiusSm)).background(colors.surface)
                .clickableSimple { expanded = true }.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Core: $label", color = colors.onMuted, fontSize = Tokens.FontXs)
        }
        androidx.compose.material3.DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            if (options.isEmpty()) {
                androidx.compose.material3.DropdownMenuItem(
                    text = { Text("No cores found in cores dir") },
                    onClick = { expanded = false },
                )
            }
            options.forEach { core ->
                androidx.compose.material3.DropdownMenuItem(
                    text = { Text(core) },
                    onClick = {
                        app.setPlatformEmulator(platform.id, emulator.id, core)
                        expanded = false
                    },
                )
            }
        }
    }
}

/** Shared form for both adding a new emulator and editing an existing one ([initial] non-null). */
@Composable
private fun EmulatorFormDialog(app: AppState, initial: dev.rommcart.core.model.Emulator?, onDismiss: () -> Unit) {
    val colors = LocalRomMCartColors.current
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var exePath by remember { mutableStateOf(initial?.executablePath ?: "") }
    var isRetroArch by remember { mutableStateOf(initial?.kind == dev.rommcart.core.model.EmulatorKind.RETROARCH) }
    var coresDir by remember { mutableStateOf(initial?.coresDir ?: "") }
    var savesDir by remember { mutableStateOf(initial?.savesDir ?: "") }
    var statesDir by remember { mutableStateOf(initial?.statesDir ?: "") }
    var systemDir by remember { mutableStateOf(initial?.systemDir ?: "") }
    var error by remember { mutableStateOf<String?>(null) }

    Box(Modifier.fillMaxSize().background(colors.scrim), contentAlignment = Alignment.Center) {
        GlassPanel(Modifier.width(520.dp)) {
            Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(if (initial == null) "Add Emulator" else "Edit ${initial.name}", color = colors.onBase, fontSize = Tokens.FontXl, fontWeight = FontWeight.Bold)

                Text("Name", color = colors.onMuted, fontSize = Tokens.FontXs)
                SmallTextField(name, "e.g. RetroArch") { name = it }

                Text("Executable", color = colors.onMuted, fontSize = Tokens.FontXs)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(exePath.ifBlank { "No file selected" }, color = colors.onFaint, fontSize = Tokens.FontXs, modifier = Modifier.weight(1f))
                    FilterChip("Browse", false) {
                        dev.rommcart.desktop.util.FilePicker.pick("Select emulator executable", exePath.ifBlank { null })?.let {
                            exePath = it
                            if (name.isBlank()) name = File(it).nameWithoutExtension
                        }
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Type", color = colors.onMuted, fontSize = Tokens.FontSm, modifier = Modifier.padding(end = 8.dp))
                    FilterChip("Standalone", !isRetroArch) { isRetroArch = false }
                    Box(Modifier.padding(start = 6.dp)) { FilterChip("RetroArch (libretro)", isRetroArch) { isRetroArch = true } }
                }

                if (isRetroArch) {
                    DirectoryFieldRow("Cores folder", coresDir, "Defaults based on the executable") { coresDir = it }
                }
                // Saves/states locations apply to every emulator kind — standalone emulators
                // (memcards, savestates, etc.) need per-emulator overrides just as much as RetroArch.
                DirectoryFieldRow("Saves folder", savesDir, "Defaults based on the emulator") { savesDir = it }
                DirectoryFieldRow("States folder", statesDir, "Defaults based on the emulator") { statesDir = it }
                if (isRetroArch) {
                    DirectoryFieldRow("System/BIOS folder", systemDir, "Defaults based on the executable") { systemDir = it }
                }

                error?.let { Text(it, color = Tokens.Danger, fontSize = Tokens.FontSm) }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 4.dp)) {
                    FilterChip(if (initial == null) "Add" else "Save", false) {
                        when {
                            name.isBlank() -> error = "Name is required"
                            exePath.isBlank() || !dev.rommcart.core.emulator.MacAppBundle.isValidExecutable(exePath) -> error = "Choose a valid executable"
                            else -> {
                                val exeFile = File(exePath)
                                val installDir = exeFile.parentFile
                                val isMacBundle = dev.rommcart.core.emulator.MacAppBundle.isBundle(exePath)
                                val macDocs = if (isMacBundle) dev.rommcart.core.emulator.MacAppBundle.retroArchDocumentsDir() else null
                                val id = initial?.id
                                    ?: ("custom-" + name.lowercase().replace(Regex("[^a-z0-9]"), "-") + "-" + (System.currentTimeMillis() % 100000))

                                val defaultCores = if (isMacBundle) {
                                    File(dev.rommcart.core.emulator.MacAppBundle.retroArchSupportDir(), "cores")
                                } else {
                                    File(installDir, "cores")
                                }
                                // Saves/states defaults differ by kind: RetroArch uses its own
                                // (mac-aware) convention; standalone emulators use a per-emulator
                                // guess (memcards, savestates, etc.) — see StandaloneSaveConventions.
                                val defaultSaves = if (isRetroArch) {
                                    macDocs?.resolve("saves") ?: File(installDir, "saves")
                                } else {
                                    dev.rommcart.core.savesync.StandaloneSaveConventions.defaultSavesDir(id, installDir)
                                }
                                val defaultStates = if (isRetroArch) {
                                    macDocs?.resolve("states") ?: File(installDir, "states")
                                } else {
                                    dev.rommcart.core.savesync.StandaloneSaveConventions.defaultStatesDir(id, installDir)
                                }

                                app.addEmulatorManually(
                                    dev.rommcart.core.model.Emulator(
                                        id = id,
                                        name = name.trim(),
                                        executablePath = exeFile.absolutePath,
                                        kind = if (isRetroArch) dev.rommcart.core.model.EmulatorKind.RETROARCH else dev.rommcart.core.model.EmulatorKind.STANDALONE,
                                        coresDir = if (isRetroArch) coresDir.ifBlank { defaultCores.absolutePath } else null,
                                        savesDir = savesDir.ifBlank { defaultSaves.absolutePath },
                                        statesDir = statesDir.ifBlank { defaultStates.absolutePath },
                                        systemDir = if (isRetroArch) systemDir.ifBlank { (macDocs?.resolve("system") ?: File(installDir, "system")).absolutePath } else null,
                                        manuallyAdded = initial?.manuallyAdded ?: true,
                                        sortOrder = initial?.sortOrder ?: 0,
                                    ),
                                )
                                onDismiss()
                            }
                        }
                    }
                    FilterChip("Cancel", false, onClick = onDismiss)
                }
            }
        }
    }
}

@Composable
private fun DirectoryFieldRow(label: String, value: String, placeholder: String, onChange: (String) -> Unit) {
    val colors = LocalRomMCartColors.current
    Column {
        Text(label, color = colors.onMuted, fontSize = Tokens.FontXs)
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

private fun Modifier.clickableSimple(onClick: () -> Unit): Modifier =
    this.hoverButton(onClick = onClick)

@Composable
private fun AppSyncSection(app: AppState) {
    val settings by app.settingsFlow.collectAsState()
    var showSyncMediaWarning by remember { mutableStateOf(false) }

    LazyColumn(verticalArrangement = Arrangement.spacedBy(Tokens.SpaceMd)) {
        item { SectionTitle("App Sync Options") }
        item {
            GlassPanel(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    ToggleRow("Save sync enabled", settings.saveSyncEnabled) { app.settings.update { it.copy(saveSyncEnabled = !it.saveSyncEnabled) } }
                    ToggleRow("Automatically sync save on game start", settings.autoSyncOnGameStart) { app.settings.update { it.copy(autoSyncOnGameStart = !it.autoSyncOnGameStart) } }
                    ToggleRow("Automatically sync save on game close", settings.saveWatcherEnabled) { app.settings.update { it.copy(saveWatcherEnabled = !it.saveWatcherEnabled) } }
                    ToggleRow("Periodic background save sync", settings.backgroundSaveSyncEnabled) { app.setBackgroundSaveSyncEnabled(!settings.backgroundSaveSyncEnabled) }
                    ToggleRow("Delete orphaned games on sync", settings.deleteOrphansOnSync) { app.settings.update { it.copy(deleteOrphansOnSync = !it.deleteOrphansOnSync) } }
                    ToggleRow("Download all Media for Downloaded Games", settings.autoDownloadMediaOnDownload) {
                        app.settings.update { it.copy(autoDownloadMediaOnDownload = !it.autoDownloadMediaOnDownload) }
                    }
                    ToggleRow("Download all Media for Sync'd Games", settings.autoDownloadMediaOnSync) {
                        // Turning ON has a real storage cost, so confirm first; turning OFF is immediate.
                        if (!settings.autoDownloadMediaOnSync) showSyncMediaWarning = true
                        else app.settings.update { it.copy(autoDownloadMediaOnSync = false) }
                    }
                }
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
private fun PlatformSyncSection(app: AppState) {
    val colors = LocalRomMCartColors.current
    val progress by app.syncProgress.collectAsState()
    val conn by app.connectionState.collectAsState()
    val connected = conn is ConnectionState.Connected

    var collections by remember { mutableStateOf<List<dev.rommcart.core.api.RomMCollection>>(emptyList()) }
    var loadingCatalog by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(Tokens.SpaceMd)) {
        SectionTitle("Platforms Sync Options")

        if (!connected) {
            Text("Connect to a server (Server tab) to choose platforms.", color = colors.onMuted)
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Toggle which platforms to keep in sync.", color = colors.onMuted, fontSize = Tokens.FontSm)
                Box(Modifier.weight(1f))
                FilterChip(if (loadingCatalog) "Loading..." else "Refresh from server", false) {
                    if (!loadingCatalog) {
                        loadingCatalog = true
                        app.scope.launch {
                            app.fetchServerCatalog().onSuccess { collections = it.collections }
                            loadingCatalog = false
                        }
                    }
                }
                Box(Modifier.padding(start = 8.dp)) {
                    FilterChip(if (progress.running) "Syncing..." else "Sync now", false) { if (!progress.running) app.syncLibrary() }
                }
            }
            // Fills the rest of the view.
            Box(Modifier.fillMaxWidth().weight(1f)) {
                dev.rommcart.desktop.ui.screens.SyncSelectionPanel(app, collections, showHeader = true)
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, color = LocalRomMCartColors.current.onBase, fontSize = Tokens.Font2xl, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 4.dp))
}

@Composable
private fun InfoField(label: String, value: String) {
    val colors = LocalRomMCartColors.current
    Column(Modifier.padding(vertical = 4.dp)) {
        Text(label, color = colors.onFaint, fontSize = Tokens.FontXs)
        Text(value, color = colors.onBase, fontSize = Tokens.FontMd)
    }
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, onToggle: () -> Unit) {
    val colors = LocalRomMCartColors.current
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = colors.onBase, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = { onToggle() })
    }
}

private fun connectionLabel(conn: ConnectionState): String = when (conn) {
    is ConnectionState.Connected -> "Connected (${conn.capabilities.rawVersion})"
    is ConnectionState.Connecting -> "Connecting..."
    is ConnectionState.Failed -> "Failed: ${conn.reason}"
    is ConnectionState.Disconnected -> "Offline"
    is ConnectionState.SessionExpired -> "Session expired — sign in again"
}
