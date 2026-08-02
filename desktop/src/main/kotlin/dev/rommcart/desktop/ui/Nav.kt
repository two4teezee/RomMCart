package dev.rommcart.desktop.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.VideogameAsset
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.outlined.Bookmarks
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.sin
import dev.rommcart.core.model.DownloadItem
import dev.rommcart.core.model.DownloadStatus
import dev.rommcart.desktop.app.AppState
import dev.rommcart.desktop.app.Screen
import androidx.compose.ui.layout.ContentScale
import dev.rommcart.desktop.theme.LocalRomMCartColors
import dev.rommcart.desktop.theme.rememberNavRailBadgePainter
import dev.rommcart.desktop.theme.Tokens

private data class NavItem(val label: String, val icon: ImageVector, val screen: Screen)

@Composable
fun NavRail(app: AppState) {
    val colors = LocalRomMCartColors.current
    val settings by app.settingsFlow.collectAsState()
    // Highlight follows the active tab (the tab a game/collection was opened under), not the raw
    // screen — so a game opened from Home keeps Home lit, from a collection keeps Collections lit.
    val activeTab by app.activeTab.collectAsState()
    val items = listOf(
        NavItem("Home", Icons.Filled.Home, Screen.Home),
        NavItem("Library", Icons.Filled.VideogameAsset, Screen.Library),
        NavItem("Collections", Icons.Outlined.Bookmarks, Screen.Collections),
        NavItem("Platforms", Icons.Filled.GridView, Screen.Platforms),
        NavItem("Downloads and Syncs", Icons.Filled.Download, Screen.Downloads),
    )
    Column(
        Modifier
            .fillMaxHeight()
            .width(84.dp)
            // Match the filter side panel's translucent glass fill (30% opacity).
            .background(colors.panel.copy(alpha = 0.3f))
            .padding(vertical = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        val appIcon = rememberNavRailBadgePainter()
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.padding(bottom = 12.dp),
        ) {
            // Banner. Shown in its native artwork by default; the "Colorize RomMCart Icon" setting opts
            // into hue-rotating it toward the accent colour instead.
            if (appIcon != null) {
                FloatingAppBadge(
                    painter = appIcon,
                    colorFilter = if (settings.colorizeAppIcon) {
                        androidx.compose.ui.graphics.ColorFilter.colorMatrix(
                            dev.rommcart.desktop.theme.appIconTintMatrix(colors.primary),
                        )
                    } else null,
                )
            }
        }
        // Back / forward through navigation history, sitting between the badge and the destinations.
        // Always present — each arrow simply disables when there's nowhere to go — so the rail's layout
        // never shifts and the controls never move out from under the pointer. Hidden entirely when the
        // user turns them off in Interface settings.
        val settings by app.settingsFlow.collectAsState()
        if (settings.navRailArrowsEnabled) {
            val arrows by app.navArrows.collectAsState()
            Row(
                // `surface` is a low-alpha overlay tint whose RGB flips per theme (white-on-dark /
                // black-on-light) — use it as-is. Forcing its alpha up amplifies it into the opposite
                // theme's look.
                Modifier.padding(bottom = 6.dp).clip(RoundedCornerShape(50)).background(colors.surface),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                NavArrowButton(Icons.Filled.ChevronLeft, "Back", arrows.canBack) { app.sectionBack() }
                NavArrowButton(Icons.Filled.ChevronRight, "Forward", arrows.canForward) { app.sectionForward() }
            }
        }
        items.forEach { item ->
            NavButton(item.label, item.icon, activeTab == item.screen) { app.goTop(item.screen) }
        }
        Spacer(Modifier.weight(1f))
        // Action button (not a destination). What it syncs is the user's choice — the "Sync button
        // behavior" toggles in Settings › App Sync Options pick any combination of the selected
        // platforms, the followed collections, and the downloaded games. Progress shows in the
        // floating dock.
        val syncRunning by app.syncRunning.collectAsState()
        NavButton(if (syncRunning) "Syncing…" else "Sync", Icons.Filled.Sync, selected = false) { app.runSyncButton() }
        NavButton("Settings", Icons.Filled.Settings, activeTab == Screen.Settings) { app.goTop(Screen.Settings) }
    }
}

/** How far the badge tips away from the cursor, in degrees, at the very edge of the artwork. */
private const val BadgeMaxTilt = 10f

/**
 * The app badge at the top of the rail, rendered as if it were hovering a few millimetres off the
 * panel: it drifts on a slow sine bob, and under the mouse it tips away from the cursor in 3D —
 * whichever corner the pointer is over sinks, as though it were being leaned on — while the badge as
 * a whole settles slightly toward the panel. The shadow underneath tightens and darkens as it sinks,
 * which is what sells the height; it is drawn as a separate (untransformed) layer so it never
 * inherits the badge's tilt.
 *
 * Pointer handling sits on the outer, untransformed [Box] on purpose — hit-testing the moving layer
 * instead would make the badge flicker in and out of hover as it slides out from under the cursor.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun FloatingAppBadge(painter: Painter, colorFilter: androidx.compose.ui.graphics.ColorFilter?) {
    val density = LocalDensity.current
    val badgePx = with(density) { 70.dp.toPx() }
    val bobPx = with(density) { 2.5.dp.toPx() }
    // Kept small on purpose: the sink is the supporting cue, the tilt is the effect.
    val sinkPx = with(density) { 3.dp.toPx() }

    var hovered by remember { mutableStateOf(false) }
    // Cursor position within the badge, normalised to [-1, 1] on each axis from the centre.
    var pointer by remember { mutableStateOf(Offset.Zero) }

    val bobPhase by rememberInfiniteTransition(label = "badgeBob").animateFloat(
        initialValue = 0f,
        targetValue = (2 * PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(3800, easing = LinearEasing)),
        label = "badgeBobPhase",
    )
    // 0 = floating free, 1 = fully pushed down. Slightly bouncy so it rebounds when the cursor leaves.
    val press by animateFloatAsState(
        targetValue = if (hovered) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = 300f),
        label = "badgePress",
    )
    // Tilt tracks the cursor continuously. Stiff and near-critically damped: loose enough to smooth the
    // gaps between pointer samples, tight enough that the badge feels stuck to the cursor rather than
    // swinging after it. The wobble belongs on the release, which [press] handles.
    val tiltSpec = spring<Float>(dampingRatio = 0.9f, stiffness = 700f)
    val tiltX by animateFloatAsState(if (hovered) -pointer.y * BadgeMaxTilt else 0f, tiltSpec, label = "badgeTiltX")
    val tiltY by animateFloatAsState(if (hovered) pointer.x * BadgeMaxTilt else 0f, tiltSpec, label = "badgeTiltY")

    // The bob fades out as the badge is pressed down — a pinned object shouldn't still be drifting.
    val bob = sin(bobPhase) * bobPx * (1f - press)
    val lift = bob + sinkPx * press

    // Enter carries a position too — track it there as well, or entering fast leaves the badge tilting
    // from dead centre until the next move sample arrives.
    val track: (PointerEvent) -> Unit = { e ->
        val p = e.changes.first().position
        pointer = Offset(
            ((p.x / badgePx) * 2f - 1f).coerceIn(-1f, 1f),
            ((p.y / badgePx) * 2f - 1f).coerceIn(-1f, 1f),
        )
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.size(70.dp)
                .onPointerEvent(PointerEventType.Enter) { hovered = true; track(it) }
                .onPointerEvent(PointerEventType.Exit) { hovered = false }
                .onPointerEvent(PointerEventType.Move) { track(it) },
        ) {
            Image(
                painter,
                contentDescription = "RomMCart",
                modifier = Modifier.fillMaxSize().graphicsLayer {
                    // Compose already scales this by density (the default is 8f), so pass a bare number.
                    // Pulling the camera nearer than the default deepens the perspective, which is what
                    // makes the tilt read as a solid object turning rather than a flat skew.
                    cameraDistance = 5f
                    rotationX = tiltX
                    rotationY = tiltY
                    translationY = lift
                    // Receding under the cursor also means getting a touch smaller.
                    val s = 1f - 0.03f * press
                    scaleX = s
                    scaleY = s
                },
                contentScale = ContentScale.Fit,
                colorFilter = colorFilter,
            )
        }
        // Contact shadow. Wide and soft while the badge hangs high, small and dark once it's pressed
        // down, and nudged toward whichever side the badge is leaning.
        val elevation = ((1f - press) * (1f - 0.2f * (bob / bobPx))).coerceIn(0f, 1f)
        val shadowScale = 0.72f + 0.28f * elevation
        val shadowAlpha = 0.30f - 0.14f * elevation
        Canvas(
            Modifier.width(46.dp).height(9.dp).graphicsLayer {
                translationX = tiltY / BadgeMaxTilt * 3.dp.toPx()
            },
        ) {
            val r = size.width / 2f * shadowScale
            val brush = androidx.compose.ui.graphics.Brush.radialGradient(
                colors = listOf(
                    androidx.compose.ui.graphics.Color.Black.copy(alpha = shadowAlpha),
                    androidx.compose.ui.graphics.Color.Transparent,
                ),
                center = center,
                radius = r.coerceAtLeast(1f),
            )
            // Squash the circle into an ellipse so it reads as a shadow cast on the panel, not a disc.
            scale(scaleX = 1f, scaleY = size.height / size.width, pivot = center) {
                drawCircle(brush, radius = r, center = center)
            }
        }
    }
}

/**
 * A history arrow in the rail. Disabled arrows stay in place (greyed, and skipped by controller focus)
 * rather than vanishing, so the pair reads as a fixed control.
 */
@Composable
private fun NavArrowButton(icon: ImageVector, desc: String, enabled: Boolean, onClick: () -> Unit) {
    val colors = LocalRomMCartColors.current
    val interaction = rememberInteraction()
    val focused = interaction.isFocused()
    val hovered = interaction.isHovered()
    Box(
        Modifier.size(34.dp)
            .clip(CircleShape)
            .background(if (enabled && focused) colors.surfaceStrong else androidx.compose.ui.graphics.Color.Transparent)
            .hoverHighlight(enabled && hovered && !focused)
            .then(if (enabled) Modifier.focusItem(interaction, onConfirm = onClick) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = desc, tint = if (enabled) colors.onBase else colors.onFaint, modifier = Modifier.size(22.dp))
    }
}

@Composable
private fun NavButton(label: String, icon: ImageVector, selected: Boolean, onClick: () -> Unit) {
    val colors = LocalRomMCartColors.current
    val interaction = rememberInteraction()
    val focused = interaction.isFocused()
    val hovered = interaction.isHovered()
    Column(
        Modifier
            .width(72.dp)
            .focusGlow(interaction, RoundedCornerShape(Tokens.RadiusCard))
            .clip(RoundedCornerShape(Tokens.RadiusCard))
            .background(if (selected || focused) colors.surfaceStrong else androidx.compose.ui.graphics.Color.Transparent)
            .hoverHighlight(hovered && !selected && !focused)
            .focusItem(interaction, onConfirm = onClick)
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Icon(
            icon,
            contentDescription = label,
            tint = if (selected) colors.primary else colors.onMuted,
            modifier = Modifier.size(22.dp),
        )
        Text(
            label,
            color = if (selected) colors.onBase else colors.onMuted,
            fontSize = Tokens.FontXs,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
    }
}

/**
 * Persistent floating dock (bottom-right overlay) showing live sync and download progress. Stays
 * visible across screens while work is in flight, and renders nothing when everything is idle.
 */
@Composable
fun ProgressDock(
    sync: dev.rommcart.core.sync.SyncProgress,
    queue: List<DownloadItem>,
    saveSync: dev.rommcart.desktop.app.SaveSyncProgress,
    conflictCount: Int,
    mediaConvert: dev.rommcart.core.cache.ImageCache.ConvertProgress,
    task: dev.rommcart.desktop.app.SyncTaskProgress,
    onResolveConflicts: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalRomMCartColors.current
    val activeDownloads = queue.filter {
        it.status == DownloadStatus.DOWNLOADING || it.status == DownloadStatus.EXTRACTING || it.status == DownloadStatus.QUEUED
    }
    if (!sync.running && activeDownloads.isEmpty() && !saveSync.running && conflictCount <= 0 && !mediaConvert.running && !task.running) return

    Column(
        modifier
            .width(320.dp)
            .clip(RoundedCornerShape(Tokens.RadiusCard))
            .background(colors.panel)
            .border(1.dp, colors.outline, RoundedCornerShape(Tokens.RadiusCard))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (sync.running) {
            ProgressRow(
                icon = Icons.Filled.Sync,
                title = sync.message.ifBlank { "Syncing library..." },
                // Show the per-platform game progress while a platform is syncing (so large platforms
                // visibly advance), falling back to the platform count.
                detail = when {
                    sync.gamesInPlatform > 0 -> "${sync.gamesDoneInPlatform}/${sync.gamesInPlatform} games"
                    sync.platformsTotal > 0 -> "${sync.platformsDone}/${sync.platformsTotal}"
                    else -> null
                },
                fraction = sync.fraction,
            )
        }
        if (saveSync.running) {
            ProgressRow(
                icon = if (saveSync.launching) Icons.Filled.PlayArrow else Icons.Filled.Sync,
                title = saveSync.message.ifBlank { "Syncing saves…" },
                detail = if (saveSync.total > 0) "${saveSync.done}/${saveSync.total}" else null,
                fraction = saveSync.fraction,
            )
        }
        // The tail phases of a sync run (media fetches, achievement refresh) — one generic line so the
        // dock keeps reporting for as long as the rail's Sync button says it is working.
        if (task.running) {
            ProgressRow(
                icon = Icons.Filled.Sync,
                title = task.message.ifBlank { "Syncing…" },
                detail = if (task.total > 0) "${task.done}/${task.total}" else null,
                fraction = task.fraction,
            )
        }
        if (mediaConvert.running) {
            ProgressRow(
                icon = Icons.Filled.PhotoLibrary,
                title = "Optimizing images…",
                detail = if (mediaConvert.total > 0) "${mediaConvert.done}/${mediaConvert.total}" else null,
                fraction = if (mediaConvert.total > 0) (mediaConvert.done.toFloat() / mediaConvert.total).coerceIn(0f, 1f) else -1f,
            )
        }
        // Persistent, tappable while any conflicts remain — takes the user to the resolution screen.
        if (conflictCount > 0) {
            ConflictCard(conflictCount, onResolveConflicts)
        }
        if (activeDownloads.isNotEmpty()) {
            val inFlight = activeDownloads.filter { it.status == DownloadStatus.DOWNLOADING || it.status == DownloadStatus.EXTRACTING }
            val totalBytes = inFlight.sumOf { it.totalBytes }
            val downloadedBytes = inFlight.sumOf { it.downloadedBytes }
            val frac = if (totalBytes > 0) (downloadedBytes.toFloat() / totalBytes).coerceIn(0f, 1f) else -1f
            val title = if (activeDownloads.size == 1) "Downloading ${activeDownloads.first().title}" else "Downloading ${activeDownloads.size} games"
            val detail = when {
                frac >= 0f -> "${(frac * 100).toInt()}%"
                else -> "${activeDownloads.size} queued"
            }
            ProgressRow(icon = Icons.Filled.Download, title = title, detail = detail, fraction = frac)
        }
    }
}

/** Post-play sync flash: green check on success, error icon on failure. See [FlashCard]. */
@Composable
fun SaveSyncFlash(state: dev.rommcart.desktop.app.SaveSyncFlashState?, modifier: Modifier = Modifier) {
    // Remember the last error flag so the icon/colour stay stable through the fade-out after [state] clears.
    var lastError by remember { mutableStateOf(false) }
    if (state != null) lastError = state.error
    FlashCard(
        message = state?.message,
        icon = if (lastError) Icons.Filled.ErrorOutline else Icons.Filled.CheckCircle,
        tint = if (lastError) Tokens.Danger else Tokens.Success,
        modifier = modifier,
    )
}

/** Standardized transient feedback card — the single style for all app notifications/toasts. */
@Composable
fun ToastFlash(message: String?, modifier: Modifier = Modifier) =
    FlashCard(message, Icons.Filled.Info, LocalRomMCartColors.current.onMuted, modifier)

/**
 * Bottom-right notification card shown while [message] is non-null, then faded out. Renders nothing
 * when idle. The one standardized surface for transient user feedback across the app.
 */
@Composable
private fun FlashCard(message: String?, icon: ImageVector, tint: androidx.compose.ui.graphics.Color, modifier: Modifier = Modifier) {
    val colors = LocalRomMCartColors.current
    // Keep the last message around so it stays rendered during the fade-out after [message] clears.
    var last by remember { mutableStateOf("") }
    if (message != null) last = message
    androidx.compose.animation.AnimatedVisibility(
        visible = message != null,
        enter = androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(200)),
        exit = androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(800)),
        modifier = modifier,
    ) {
        androidx.compose.foundation.layout.Row(
            Modifier.width(320.dp)
                .clip(RoundedCornerShape(Tokens.RadiusCard))
                .background(colors.panel)
                .border(1.dp, colors.outline, RoundedCornerShape(Tokens.RadiusCard))
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
            Text(last, color = colors.onBase, fontSize = Tokens.FontSm, modifier = Modifier.weight(1f))
        }
    }
}

/** One labelled progress line: icon + title + right-aligned detail, with a determinate/indeterminate bar. */
@Composable
private fun ProgressRow(icon: ImageVector, title: String, detail: String?, fraction: Float) {
    val colors = LocalRomMCartColors.current
    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
        androidx.compose.foundation.layout.Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(icon, contentDescription = null, tint = colors.primary, modifier = Modifier.size(16.dp))
            Text(
                title,
                color = colors.onBase,
                fontSize = Tokens.FontSm,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            detail?.let { Text(it, color = colors.onMuted, fontSize = Tokens.FontXs) }
        }
        if (fraction >= 0f) {
            androidx.compose.material3.LinearProgressIndicator(
                progress = { fraction },
                modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(Tokens.RadiusBar)),
                color = colors.primary,
                trackColor = colors.surfaceStrong,
            )
        } else {
            androidx.compose.material3.LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(Tokens.RadiusBar)),
                color = colors.primary,
                trackColor = colors.surfaceStrong,
            )
        }
    }
}

/** Persistent, tappable card shown while save-sync conflicts await a decision; opens the resolution screen. */
@Composable
private fun ConflictCard(count: Int, onClick: () -> Unit) {
    val colors = LocalRomMCartColors.current
    androidx.compose.foundation.layout.Row(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(Tokens.RadiusMd))
            .background(Tokens.Warning.copy(alpha = 0.12f))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(Icons.Filled.Warning, contentDescription = null, tint = Tokens.Warning, modifier = Modifier.size(18.dp))
        Column(Modifier.weight(1f)) {
            Text(
                "$count save ${if (count == 1) "conflict needs" else "conflicts need"} resolution",
                color = colors.onBase,
                fontSize = Tokens.FontSm,
            )
            Text("Tap to resolve", color = colors.onMuted, fontSize = Tokens.FontXs)
        }
    }
}

@Composable
fun OfflineBadge(modifier: Modifier = Modifier) {
    val colors = LocalRomMCartColors.current
    androidx.compose.foundation.layout.Row(
        modifier
            .clip(RoundedCornerShape(Tokens.RadiusPill))
            .background(colors.panel)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(Icons.Filled.CloudOff, contentDescription = null, tint = Tokens.Warning, modifier = Modifier.size(16.dp))
        Text("Offline", color = colors.onMuted, fontSize = Tokens.FontSm)
    }
}
