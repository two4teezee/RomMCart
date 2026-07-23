package dev.rommcart.desktop.ui.screens

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Casino
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.rommcart.core.model.Firmware
import dev.rommcart.core.model.Platform
import dev.rommcart.desktop.app.AppState
import dev.rommcart.desktop.theme.GlassCard
import dev.rommcart.desktop.theme.GlassPanel
import dev.rommcart.desktop.theme.LocalRomMCartColors
import dev.rommcart.desktop.theme.Tokens
import dev.rommcart.desktop.theme.rememberPlatformIconPainter
import dev.rommcart.desktop.theme.rememberLocalPainter
import dev.rommcart.desktop.ui.focusItem
import dev.rommcart.desktop.ui.highlightBorder
import dev.rommcart.desktop.ui.hoverHighlight
import dev.rommcart.desktop.ui.isHighlighted
import dev.rommcart.desktop.ui.isHovered
import dev.rommcart.desktop.ui.rememberInteraction

private enum class PlatformTab { LIBRARY, FIRMWARE, SETTINGS }

private val PlatformTabOrder = listOf(PlatformTab.LIBRARY, PlatformTab.FIRMWARE, PlatformTab.SETTINGS)

private fun PlatformTab.step(delta: Int): PlatformTab {
    val i = PlatformTabOrder.indexOf(this)
    return PlatformTabOrder[(i + delta).coerceIn(0, PlatformTabOrder.lastIndex)]
}

/**
 * The platform detail view, mirroring the game detail layout: a header with the platform icon, name,
 * a stat row, and a set of circular action buttons, followed by a tabbed body. The Library tab reuses
 * [LibraryBrowser] (search/sort/filter/grid-list) for this platform's games; Firmware/BIOS and Settings
 * are placeholders for now.
 */
@Composable
fun PlatformDetailScreen(app: AppState, platformId: Long) {
    dev.rommcart.desktop.ui.hints.ScreenHints(
        dev.rommcart.desktop.input.InputButton.DPAD to "Navigate",
        dev.rommcart.desktop.input.InputButton.LT_RT to "Tabs",
        dev.rommcart.desktop.input.InputButton.Y to "Favorite",
        dev.rommcart.desktop.input.InputButton.X to "Filters",
        dev.rommcart.desktop.input.InputButton.B to "Back",
        dev.rommcart.desktop.input.InputButton.A to "Open",
    )
    val colors = LocalRomMCartColors.current
    val library by app.library.collectAsState()
    val platform = remember(library, platformId) { app.platformById(platformId) } ?: run {
        Text("Platform not found", color = colors.onMuted, modifier = Modifier.padding(Tokens.RowPad)); return
    }

    val visibleGames = remember(library, platformId) { app.gamesForPlatform(platformId) }
    val onDiskBytes = remember(visibleGames) { visibleGames.sumOf { it.fileSizeBytes ?: 0L } }
    val firmwareCount = remember(library, platformId) { app.firmwareForPlatform(platformId).size }

    // Opens on the Settings tab when arrived via a game's "Open Platform Settings" link, else Library.
    var tab by remember(platformId) {
        mutableStateOf(if (app.takePlatformSettingsRequest(platformId)) PlatformTab.SETTINGS else PlatformTab.LIBRARY)
    }
    var confirmDownloadAll by remember(platformId) { mutableStateOf(false) }
    // Triggers step between tabs (matching the game detail view); left/right clamps at the ends.
    dev.rommcart.desktop.input.ScreenInputHandler {
        when (it) {
            dev.rommcart.desktop.input.InputEvent.TRIGGER_LEFT -> { tab = tab.step(-1); true }
            dev.rommcart.desktop.input.InputEvent.TRIGGER_RIGHT -> { tab = tab.step(1); true }
            else -> false
        }
    }

    val icon = rememberPlatformIconPainter(platform.slug)
    val logo = rememberLocalPainter(platform.logoPath)

    Box(Modifier.fillMaxSize()) {
        // A zoomed platform icon backdrop, matching the Platforms grid screen.
        dev.rommcart.desktop.ui.RegisterBackdrop(icon, zoom = 3f)
        Column(Modifier.fillMaxSize()) {
            // Header: the icon + name with the stats and circular actions inline, then the tab bar
            // spanning full width from the left edge (aligned under the icon).
            Column(Modifier.fillMaxWidth().padding(start = Tokens.RowPad, end = Tokens.RowPad, top = 18.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    when {
                        icon != null -> Image(icon, platform.displayName, modifier = Modifier.size(72.dp), contentScale = ContentScale.Fit)
                        logo != null -> Image(logo, platform.displayName, modifier = Modifier.size(72.dp), contentScale = ContentScale.Fit)
                    }
                    Spacer(Modifier.width(20.dp))
                    Text(
                        platform.displayName,
                        color = colors.onBase,
                        fontSize = Tokens.Font4xl,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    Spacer(Modifier.width(32.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(32.dp)) {
                        StatItem("${platform.romCount}", "IN LIBRARY")
                        StatItem(formatBytesShort(onDiskBytes), "ON DISK")
                        StatItem("$firmwareCount", "FIRMWARE")
                    }
                    Spacer(Modifier.weight(1f))
                    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        PlatformCircleButton(Icons.Filled.Casino, "Random", enabled = visibleGames.isNotEmpty(), tooltip = "Random") {
                            visibleGames.randomOrNull()?.let { app.openGame(it.id, visibleGames.map { g -> g.id }) }
                        }
                        PlatformCircleButton(Icons.Filled.Download, "Download All", enabled = visibleGames.isNotEmpty(), tooltip = "Download All") {
                            confirmDownloadAll = true
                        }
                        PlatformCircleButton(Icons.Filled.MoreHoriz, "More", enabled = false) {}
                    }
                }
                Spacer(Modifier.height(12.dp))
                PlatformTabBar(tab) { tab = it }
            }

            Box(Modifier.weight(1f).fillMaxWidth()) {
                when (tab) {
                    PlatformTab.LIBRARY -> LibraryBrowser(
                        app = app,
                        title = platform.displayName,
                        visibleGames = visibleGames,
                        showPlatformFacet = false,
                        showBackdrop = false,
                        showHeaderTitle = false,
                        hiddenGames = { app.hiddenGames(platformId) },
                        modifier = Modifier.fillMaxSize(),
                    )
                    PlatformTab.FIRMWARE -> FirmwareTab(app, platform)
                    PlatformTab.SETTINGS -> PlatformSettingsPanel(
                        app,
                        platform,
                        library,
                        Modifier.fillMaxSize().padding(start = Tokens.RowPad, end = Tokens.RowPad, top = 14.dp, bottom = Tokens.RowPad),
                    )
                }
            }
        }

        if (confirmDownloadAll) {
            val pending = remember(visibleGames) { visibleGames.count { !it.isDownloaded } }
            ConfirmDownloadDialog(
                platformName = platform.displayName,
                pendingCount = pending,
                totalCount = visibleGames.size,
                onConfirm = { app.downloadPlatform(platformId); confirmDownloadAll = false },
                onCancel = { confirmDownloadAll = false },
            )
        }
    }
}

/** Confirmation modal for the "Download All" action, guarding a bulk download of a platform's games. */
@Composable
private fun ConfirmDownloadDialog(
    platformName: String,
    pendingCount: Int,
    totalCount: Int,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
) {
    val colors = LocalRomMCartColors.current
    // Trap BACK to cancel and swallow paging/menu input while the modal is up.
    dev.rommcart.desktop.ui.hints.ScreenHints(
        dev.rommcart.desktop.input.InputButton.A to "Confirm",
        dev.rommcart.desktop.input.InputButton.B to "Cancel",
    )
    dev.rommcart.desktop.input.ScreenInputHandler(dev.rommcart.desktop.input.InputDispatcher.PRIORITY_MODAL) { e ->
        when (e) {
            dev.rommcart.desktop.input.InputEvent.BACK -> { onCancel(); true }
            dev.rommcart.desktop.input.InputEvent.QUICK_MENU, dev.rommcart.desktop.input.InputEvent.START,
            dev.rommcart.desktop.input.InputEvent.PAGE_LEFT, dev.rommcart.desktop.input.InputEvent.PAGE_RIGHT,
            dev.rommcart.desktop.input.InputEvent.TRIGGER_LEFT, dev.rommcart.desktop.input.InputEvent.TRIGGER_RIGHT -> true
            else -> false
        }
    }
    val message = if (pendingCount == 0) {
        "Every game in $platformName is already downloaded."
    } else {
        "This will queue $pendingCount game${if (pendingCount == 1) "" else "s"} from $platformName for download" +
            (if (pendingCount < totalCount) " (the rest are already downloaded)." else ".")
    }
    Box(Modifier.fillMaxSize().background(colors.scrim), contentAlignment = Alignment.Center) {
        GlassPanel(Modifier.width(440.dp)) {
            Column(Modifier.padding(24.dp)) {
                Text("Download all games?", color = colors.onBase, fontSize = Tokens.FontXl, fontWeight = FontWeight.Bold)
                Text(message, color = colors.onMuted, modifier = Modifier.padding(top = 8.dp, bottom = 16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip("Download All", active = false, enabled = pendingCount > 0, onClick = onConfirm)
                    FilterChip("Cancel", active = false, onClick = onCancel)
                }
            }
        }
    }
}

/** A single header statistic: a value over a small uppercase caption. */
@Composable
private fun StatItem(value: String, label: String) {
    val colors = LocalRomMCartColors.current
    Column {
        Text(value, color = colors.onBase, fontSize = Tokens.FontXl, fontWeight = FontWeight.Bold)
        Text(label, color = colors.onMuted, fontSize = Tokens.FontXs, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 1.dp))
    }
}

/** A 44dp circular icon button — the platform header's action affordance. [desc] is the a11y label. */
@Composable
private fun PlatformCircleButton(icon: ImageVector, desc: String, enabled: Boolean, tooltip: String? = null, onClick: () -> Unit) {
    val colors = LocalRomMCartColors.current
    val interaction = rememberInteraction()
    val focused = enabled && interaction.isHighlighted()
    val hovered = enabled && interaction.isHovered()
    dev.rommcart.desktop.ui.Tooltip(tooltip) {
        Box(
            Modifier.size(44.dp)
                .clip(CircleShape)
                .background(if (focused) colors.surfaceStrong else colors.surface)
                .hoverHighlight(hovered && !focused)
                .highlightBorder(focused, CircleShape, colors.onMuted.copy(alpha = 0.4f))
                .then(if (enabled) Modifier.focusItem(interaction, onConfirm = onClick) else Modifier),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, desc, tint = if (enabled) colors.onMuted else colors.onFaint, modifier = Modifier.size(20.dp))
        }
    }
}

/** The tab strip: a hairline with a single animated underline sliding beneath the selected tab. */
@Composable
private fun PlatformTabBar(selected: PlatformTab, modifier: Modifier = Modifier, onSelect: (PlatformTab) -> Unit) {
    val colors = LocalRomMCartColors.current
    val specs = listOf(
        PlatformTab.LIBRARY to "Library",
        PlatformTab.FIRMWARE to "Firmware / BIOS",
        PlatformTab.SETTINGS to "Settings",
    )
    val tabBounds = remember { mutableStateMapOf<PlatformTab, Pair<Dp, Dp>>() }
    var barCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    Box(modifier.fillMaxWidth().onGloballyPositioned { barCoords = it }) {
        // Full-width hairline under all the titles.
        Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(1.dp).background(colors.onFaint.copy(alpha = 0.25f)))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            specs.forEach { (t, label) ->
                PlatformTabItem(
                    label = label,
                    selected = t == selected,
                    barCoords = barCoords,
                    onBounds = { left, width -> tabBounds[t] = left to width },
                ) { onSelect(t) }
            }
        }
        // The single animated underline, translating/resizing between tabs.
        val target = tabBounds[selected]
        if (target != null) {
            val animLeft by animateDpAsState(target.first, label = "platformTabX")
            val animWidth by animateDpAsState(target.second, label = "platformTabW")
            Box(
                Modifier.align(Alignment.BottomStart).offset(x = animLeft).width(animWidth).height(2.5.dp)
                    .drawBehind {
                        val bleed = 10.dp.toPx()
                        drawRoundRect(
                            color = colors.primary,
                            topLeft = androidx.compose.ui.geometry.Offset(-bleed, 0f),
                            size = androidx.compose.ui.geometry.Size(size.width + bleed * 2f, size.height),
                            cornerRadius = androidx.compose.ui.geometry.CornerRadius(2.dp.toPx()),
                        )
                    },
            )
        }
    }
}

@Composable
private fun PlatformTabItem(
    label: String,
    selected: Boolean,
    barCoords: LayoutCoordinates?,
    onBounds: (Dp, Dp) -> Unit,
    onClick: () -> Unit,
) {
    val colors = LocalRomMCartColors.current
    val density = LocalDensity.current
    val interaction = rememberInteraction()
    val hovered = interaction.isHovered()
    val focused = interaction.isHighlighted()
    val active = selected || hovered || focused
    val textColor = if (active) Color.White else colors.onMuted
    Column(
        Modifier
            .focusItem(interaction, onConfirm = onClick)
            .width(androidx.compose.foundation.layout.IntrinsicSize.Max)
            .onGloballyPositioned { coords ->
                val bar = barCoords ?: return@onGloballyPositioned
                val left = bar.localPositionOf(coords, androidx.compose.ui.geometry.Offset.Zero).x
                onBounds(with(density) { left.toDp() }, with(density) { coords.size.width.toDp() })
            },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // An invisible SemiBold copy reserves the bold width so toggling weight never reflows the tabs.
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(top = 2.dp, bottom = 10.dp)) {
            Text(label, color = Color.Transparent, fontSize = Tokens.FontMd, fontWeight = FontWeight.SemiBold, maxLines = 1)
            Text(label, color = textColor, fontSize = Tokens.FontMd, fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1)
        }
        Spacer(Modifier.height(2.5.dp))
    }
}

/**
 * The platform's firmware/BIOS files as synced from the server — one row each, in the same shape the
 * game detail view uses for saves. Rows carry a trailing checkbox so several can be queued at once.
 */
@Composable
private fun FirmwareTab(app: AppState, platform: Platform) {
    val colors = LocalRomMCartColors.current
    val library by app.library.collectAsState()
    // The queue is a key so a completed download re-reads localPath and the row flips to "On disk".
    val downloadQueue by app.downloadQueue.collectAsState()
    val firmware = remember(library, platform.id, downloadQueue) { app.firmwareForPlatform(platform.id) }
    var selected by remember(platform.id) { mutableStateOf(emptySet<Long>()) }
    // Drop selections whose rows vanished on a re-sync, so the count never over-reports.
    val selectedIds = remember(selected, firmware) { selected intersect firmware.map { it.id }.toSet() }

    if (firmware.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("No firmware or BIOS files on the server for this platform.", color = colors.onMuted, fontSize = Tokens.FontMd)
        }
        return
    }

    val listState = rememberLazyListState()
    // Top pad matches the Library tab's toolbar, so the first card clears the tab underline by the same gap.
    Column(Modifier.fillMaxSize().padding(start = Tokens.RowPad, end = Tokens.RowPad, top = 14.dp)) {
        // Select-all header: its checkbox reflects all/none and toggles the whole list, and the Download
        // action applies to the current selection.
        val allSelected = selectedIds.size == firmware.size
        // The same 14dp end inset the row list reserves for its scrollbar, so every card is one width.
        GlassCard(Modifier.fillMaxWidth().padding(end = 14.dp, bottom = 10.dp)) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(
                    checked = allSelected,
                    onCheckedChange = { selected = if (allSelected) emptySet() else firmware.map { it.id }.toSet() },
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    if (selectedIds.isEmpty()) "${firmware.size} file${if (firmware.size == 1) "" else "s"}"
                    else "${selectedIds.size} selected",
                    color = colors.onBase,
                    fontSize = Tokens.FontMd,
                )
                Spacer(Modifier.weight(1f))
                FilterChip("Download All", false, enabled = selectedIds.isNotEmpty(), outlined = true) {
                    app.downloadFirmware(firmware.filter { it.id in selectedIds }, platform.slug)
                    selected = emptySet()
                }
            }
        }

        Box(Modifier.weight(1f).fillMaxWidth()) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize().padding(end = 14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items(firmware, key = { it.id }) { fw ->
                    FirmwareRow(
                        fw,
                        checked = fw.id in selectedIds,
                        onToggle = { selected = if (fw.id in selectedIds) selectedIds - fw.id else selectedIds + fw.id },
                        onDownload = { app.downloadFirmware(listOf(fw), platform.slug) },
                    )
                }
            }
            androidx.compose.foundation.VerticalScrollbar(
                adapter = androidx.compose.foundation.rememberScrollbarAdapter(listState),
                modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight(),
            )
        }
    }
}

/**
 * One firmware/BIOS file: a leading selection checkbox, the file name over a row of size/hash/verified
 * badges, and a trailing per-file download button.
 */
@Composable
private fun FirmwareRow(fw: Firmware, checked: Boolean, onToggle: () -> Unit, onDownload: () -> Unit) {
    val colors = LocalRomMCartColors.current
    val interaction = rememberInteraction()
    val focused = interaction.isHighlighted()
    val hovered = interaction.isHovered()
    GlassCard(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth()
                .hoverHighlight(hovered && !focused)
                .highlightBorder(focused, RoundedCornerShape(Tokens.RadiusCard), Color.Transparent, 0.dp)
                .focusItem(interaction, onConfirm = onToggle)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(checked = checked, onCheckedChange = { onToggle() })
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text(fw.fileName, color = colors.onBase, fontSize = Tokens.FontMd, fontWeight = FontWeight.SemiBold)
                Row(
                    Modifier.padding(top = 5.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (fw.fileSizeBytes > 0) FirmwareBadge(formatBytesShort(fw.fileSizeBytes), colors.onMuted)
                    fw.md5Hash?.takeIf { it.isNotBlank() }?.let { FirmwareBadge(it, colors.primary) }
                    if (fw.isVerified) FirmwareBadge("Verified", Tokens.Success, icon = Icons.Filled.CheckCircle)
                    if (fw.localPath != null) FirmwareBadge("On disk", Tokens.Success)
                }
            }
            FilterChip("Download", false, outlined = true, onClick = onDownload)
        }
    }
}

/** Small rounded pill used for a firmware row's size / hash / verified markers. */
@Composable
private fun FirmwareBadge(text: String, tint: Color, icon: ImageVector? = null) {
    val colors = LocalRomMCartColors.current
    Row(
        Modifier.clip(RoundedCornerShape(Tokens.RadiusPill)).background(colors.surface).padding(horizontal = 8.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (icon != null) Icon(icon, null, tint = tint, modifier = Modifier.size(12.dp))
        Text(text, color = tint, fontSize = Tokens.FontXs)
    }
}

private fun formatBytesShort(bytes: Long): String {
    if (bytes <= 0) return "0 B"
    val units = listOf("B", "KB", "MB", "GB", "TB")
    var value = bytes.toDouble(); var unit = 0
    while (value >= 1024 && unit < units.size - 1) { value /= 1024; unit++ }
    return "%.2f %s".format(value, units[unit])
}
