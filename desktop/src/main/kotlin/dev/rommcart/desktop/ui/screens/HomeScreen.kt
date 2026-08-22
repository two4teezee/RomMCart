package dev.rommcart.desktop.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DragIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.zIndex
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.rommcart.core.model.Platform
import dev.rommcart.core.model.continuePlayingArtPath
import dev.rommcart.desktop.app.AppState
import dev.rommcart.desktop.app.Screen
import dev.rommcart.desktop.theme.ArtBackdrop
import dev.rommcart.desktop.theme.LocalRomMCartColors
import dev.rommcart.desktop.theme.Tokens
import dev.rommcart.desktop.theme.rememberLocalPainter
import dev.rommcart.desktop.ui.BackdropSource
import dev.rommcart.desktop.ui.dragScroll
import dev.rommcart.desktop.ui.focusGlow
import dev.rommcart.desktop.ui.focusItem
import dev.rommcart.desktop.ui.highlightBorder
import dev.rommcart.desktop.ui.hoverBackdrop
import dev.rommcart.desktop.ui.isFocused
import dev.rommcart.desktop.ui.isHighlighted
import dev.rommcart.desktop.ui.isHovered
import dev.rommcart.desktop.ui.rememberInteraction

@Composable
fun HomeScreen(app: AppState) {
    dev.rommcart.desktop.ui.hints.ScreenHints(
        dev.rommcart.desktop.input.InputButton.DPAD to "Navigate",
        dev.rommcart.desktop.input.InputButton.LB_RB to "Section",
        dev.rommcart.desktop.input.InputButton.Y to "Favorite",
        dev.rommcart.desktop.input.InputButton.A to "Select",
    )
    val colors = LocalRomMCartColors.current
    val library by app.library.collectAsState()
    val settings by app.settingsFlow.collectAsState()
    val listState = rememberLazyListState()
    val dragState = remember(listState) {
        SectionDragState(listState) { ordered -> app.settings.update { it.copy(homeSectionOrder = ordered) } }
    }

    Box(Modifier.fillMaxSize()) {
        // Backdrop from the first continue-playing game's art.
        val backdropPath = library.continuePlaying.firstOrNull()?.backgroundPath
            ?: library.continuePlaying.firstOrNull()?.coverPath
            ?: library.recentlyAdded.firstOrNull()?.coverPath
        dev.rommcart.desktop.ui.RegisterBackdrop(rememberLocalPainter(backdropPath))

        // The reorderable Home sections, built in their default order; each carries a drag handle beside
        // its title. Collections contribute one section apiece.
        val sections = buildList {
            if (library.continuePlaying.isNotEmpty()) add(
                HomeSection("continue") {
                    // Box art is the plain card; the in-game styles paint each game's cached title
                    // screen or screenshot instead (falling back to its cover where there is none).
                    val artStyle = settings.continuePlayingArt
                    CardRow("Continue Playing", library.continuePlaying, railKey = "home-continue",
                        onOpen = { app.openGame(it.id, library.continuePlaying.map { g -> g.id }) },
                        onSecondary = { app.toggleFavorite(it) },
                        handle = { SectionHandle(dragState, "continue") },
                        wideArtOf = if (!artStyle.isWide) null else {
                            { game -> WideCardArt(game.continuePlayingArtPath(artStyle)) }
                        })
                },
            )
            if (library.recentlyAdded.isNotEmpty()) add(
                HomeSection("recent") {
                    CardRow("Recently Added", library.recentlyAdded, railKey = "home-recent",
                        onOpen = { app.openGame(it.id, library.recentlyAdded.map { g -> g.id }) },
                        onSecondary = { app.toggleFavorite(it) },
                        handle = { SectionHandle(dragState, "recent") })
                },
            )
            if (library.browsablePlatforms.isNotEmpty()) add(
                HomeSection("platforms") {
                    PlatformRow(app, library.browsablePlatforms, handle = { SectionHandle(dragState, "platforms") })
                },
            )
            library.pinnedCollections.forEach { col ->
                val key = "coll-${col.id}"
                add(
                    HomeSection(key) {
                        val games = app.collectionById(col.id)?.gameIds?.mapNotNull { app.gameById(it) } ?: emptyList()
                        CardRow(col.name, games, railKey = "home-coll-${col.id}",
                            onOpen = { app.openGame(it.id, games.map { g -> g.id }) },
                            onSecondary = { app.toggleFavorite(it) },
                            handle = { SectionHandle(dragState, key) })
                    },
                )
            }
        }
        val byKey = remember(sections) { sections.associateBy { it.key } }
        val availableKeys = sections.map { it.key }
        val mergedOrder = remember(availableKeys, settings.homeSectionOrder) {
            mergeSectionOrder(settings.homeSectionOrder, availableKeys)
        }
        // Between drags, keep the drag state's working order aligned with the persisted + available set.
        LaunchedEffect(mergedOrder, dragState.isDragging) {
            if (!dragState.isDragging) dragState.order = mergedOrder
        }
        // Use the live working order once it's a full valid permutation (during/after a drag); otherwise
        // the freshly-merged order — avoids both a first-frame flash and a post-drop snap-back.
        val renderOrder = if (dragState.order.size == availableKeys.size && dragState.order.toSet() == availableKeys.toSet()) dragState.order else mergedOrder
        // Auto-scroll the list while a drag hovers near the top/bottom edge.
        LaunchedEffect(dragState.isDragging) {
            while (dragState.isDragging) {
                val amount = dragState.autoScroll
                if (amount != 0f) { listState.scrollBy(amount); dragState.recompute() }
                withFrameNanos { }
            }
        }

        LazyColumn(
            Modifier.fillMaxSize(),
            state = listState,
            contentPadding = PaddingValues(top = 32.dp, bottom = 48.dp),
        ) {
            if (library.browsablePlatforms.isEmpty()) {
                item(key = "empty-cta") { EmptyLibraryCta(app) }
            }
            item(key = "widgets") { dev.rommcart.desktop.ui.widgets.WidgetRow(app) }
            items(renderOrder, key = { it }) { key ->
                val section = byKey[key] ?: return@items
                val dragging = dragState.draggingKey == key
                Box(
                    Modifier.fillMaxWidth()
                        .zIndex(if (dragging) 1f else 0f)
                        .graphicsLayer { translationY = dragState.translationFor(key) },
                ) {
                    section.content()
                }
            }
        }
    }
}

/** A reorderable Home section: a stable [key] and its composable [content] (a card rail or the platforms row). */
private class HomeSection(val key: String, val content: @Composable () -> Unit)

/** Saved order filtered to what's currently available, then any available-but-unsaved keys in default order. */
private fun mergeSectionOrder(saved: List<String>, available: List<String>): List<String> =
    saved.filter { it in available } + available.filter { it !in saved }

/**
 * Drag-to-reorder state for the Home section list. Uses [LazyListState.layoutInfo] to keep the dragged
 * section pinned under the cursor and to hit-test which section its centre is over, swapping order as it
 * crosses others. Edits a working [order] live; [onCommit] persists the final order on drop.
 */
private class SectionDragState(
    private val listState: LazyListState,
    private val onCommit: (List<String>) -> Unit,
) {
    var order by mutableStateOf<List<String>>(emptyList())
    var draggingKey by mutableStateOf<String?>(null)
        private set
    private var draggedDistance by mutableStateOf(0f)
    private var initialOffset = 0
    /** Signed px/frame the list should scroll while dragging near an edge (0 = no scroll). */
    var autoScroll by mutableStateOf(0f)
        private set

    val isDragging get() = draggingKey != null

    private fun infoFor(key: Any?) = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == key }

    /** Viewport translation to keep the dragged section under the cursor as the list re-lays out. */
    fun translationFor(key: String): Float {
        if (key != draggingKey) return 0f
        val info = infoFor(key) ?: return 0f
        return (initialOffset + draggedDistance) - info.offset
    }

    fun onStart(key: String) {
        val info = infoFor(key) ?: return
        draggingKey = key
        initialOffset = info.offset
        draggedDistance = 0f
        autoScroll = 0f
    }

    fun onDrag(deltaY: Float) {
        draggedDistance += deltaY
        recompute()
    }

    /** Re-evaluates the swap target and edge auto-scroll from the current (possibly scrolled) layout. */
    fun recompute() {
        val key = draggingKey ?: return
        val info = infoFor(key) ?: return
        val top = initialOffset + draggedDistance
        val center = top + info.size / 2f
        val target = listState.layoutInfo.visibleItemsInfo.firstOrNull {
            val k = it.key
            k is String && k != key && k in order && center >= it.offset && center <= it.offset + it.size
        }
        if (target != null) {
            val from = order.indexOf(key)
            val to = order.indexOf(target.key as String)
            if (from >= 0 && to >= 0 && from != to) {
                order = order.toMutableList().also { it.add(to, it.removeAt(from)) }
            }
        }
        val vpStart = listState.layoutInfo.viewportStartOffset.toFloat()
        val vpEnd = listState.layoutInfo.viewportEndOffset.toFloat()
        val bottom = top + info.size
        autoScroll = when {
            top < vpStart + AUTOSCROLL_EDGE -> (top - (vpStart + AUTOSCROLL_EDGE)) * AUTOSCROLL_RATE
            bottom > vpEnd - AUTOSCROLL_EDGE -> (bottom - (vpEnd - AUTOSCROLL_EDGE)) * AUTOSCROLL_RATE
            else -> 0f
        }
    }

    fun onEnd() {
        val committed = draggingKey?.let { order }
        draggingKey = null
        draggedDistance = 0f
        autoScroll = 0f
        if (committed != null) onCommit(committed)
    }

    private companion object {
        const val AUTOSCROLL_EDGE = 96f
        const val AUTOSCROLL_RATE = 0.35f
    }
}

/** The grip beside a Home section title; press and drag it up/down to move the section. */
@Composable
private fun SectionHandle(dragState: SectionDragState, key: String) {
    val colors = LocalRomMCartColors.current
    dev.rommcart.desktop.ui.Tooltip("Drag to reorder section") {
        Box(
            Modifier.size(28.dp).pointerInput(key) {
                detectDragGestures(
                    onDragStart = { dragState.onStart(key) },
                    onDragEnd = { dragState.onEnd() },
                    onDragCancel = { dragState.onEnd() },
                ) { change, delta -> change.consume(); dragState.onDrag(delta.y) }
            },
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Filled.DragIndicator, "Drag to reorder section", tint = colors.onFaint, modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
private fun PlatformRow(app: AppState, platforms: List<Platform>, handle: (@Composable () -> Unit)? = null) {
    if (platforms.isEmpty()) return
    val colors = LocalRomMCartColors.current
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Row(
            Modifier.padding(start = Tokens.RowPad, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (handle != null) { handle(); Spacer(Modifier.width(6.dp)) }
            Text("Platforms", color = colors.onBase, fontSize = Tokens.FontXl)
        }
        val rowState = rememberLazyListState()
        LazyRow(
            Modifier.dragScroll(rowState),
            state = rowState,
            contentPadding = PaddingValues(horizontal = Tokens.RowPad - 6.dp),
        ) {
            items(platforms, key = { it.id }) { platform ->
                PlatformTile(platform) { app.navigate(Screen.PlatformLibrary(platform.id)) }
            }
        }
    }
}

@Composable
fun PlatformTile(platform: Platform, onClick: () -> Unit) {
    val colors = LocalRomMCartColors.current
    val interaction = rememberInteraction()
    val focused = interaction.isFocused()
    val hovered = interaction.isHovered()
    // Border/glow light up under controller focus or mouse hover (per the highlight settings), matching
    // GameCard; the zoom still follows plain focus/hover so mouse users keep the pop.
    val highlighted = interaction.isHighlighted()
    val scale by animateFloatAsState(
        targetValue = if (focused || hovered) Tokens.FocusScale else 1f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = 400f),
        label = "platformScale",
    )
    // Prefer the bundled platform icon; fall back to the RomM logo.
    val icon = dev.rommcart.desktop.theme.rememberPlatformIconPainter(platform.slug)
    val logo = rememberLocalPainter(platform.logoPath)
    val shape = RoundedCornerShape(Tokens.RadiusCard)
    Column(
        Modifier.padding(6.dp).scale(scale).size(width = 160.dp, height = 200.dp)
            .hoverBackdrop(BackdropSource(platformSlug = platform.slug, zoom = 3f))
            // Glow must precede the clip so its outward bloom isn't clipped away.
            .focusGlow(interaction, shape)
            .clip(shape)
            // Slightly translucent glass card.
            .background((if (focused) colors.surfaceStrong else colors.surface).copy(alpha = 0.05f))
            // Accent border on highlight; falls back to the faint resting hairline the card always had.
            .highlightBorder(highlighted, shape, colors.onMuted.copy(alpha = 0.05f))
            .focusItem(interaction, onConfirm = onClick)
            .padding(horizontal = 12.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
            when {
                icon != null -> androidx.compose.foundation.Image(
                    icon,
                    contentDescription = platform.displayName,
                    modifier = Modifier.size(76.dp),
                    contentScale = ContentScale.Fit,
                )
                logo != null -> androidx.compose.foundation.Image(logo, contentDescription = platform.displayName, modifier = Modifier.fillMaxWidth())
            }
        }
        Text(
            platform.displayName,
            color = colors.onBase,
            fontWeight = FontWeight.SemiBold,
            fontSize = Tokens.FontSm,
            textAlign = TextAlign.Center,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(4.dp))
        Text(
            "${platform.romCount} game${if (platform.romCount == 1) "" else "s"}",
            color = colors.onFaint,
            fontSize = Tokens.FontXs,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun EmptyLibraryCta(app: AppState) {
    val colors = LocalRomMCartColors.current
    val conn by app.connectionState.collectAsState()
    Column(Modifier.fillMaxWidth().padding(Tokens.RowPad)) {
        Text("Your library is empty", color = colors.onBase, fontSize = Tokens.Font2xl, fontWeight = FontWeight.SemiBold)
        Text(
            if (conn is dev.rommcart.core.api.ConnectionState.Connected) "Sync your RomM library to get started." else "Connect to a RomM server in Settings, then sync.",
            color = colors.onMuted,
            modifier = Modifier.padding(top = 6.dp, bottom = 12.dp),
        )
        val interaction = rememberInteraction()
        val focused = interaction.isFocused()
        val hovered = interaction.isHovered()
        Row(
            Modifier.clip(RoundedCornerShape(Tokens.RadiusPill))
                .background(if (focused || hovered) colors.primaryHover else colors.primary)
                .focusItem(interaction, onConfirm = { app.syncLibrary() })
                .padding(horizontal = 20.dp, vertical = 10.dp),
        ) {
            Text("Sync Library", color = androidx.compose.ui.graphics.Color.White, fontWeight = FontWeight.SemiBold)
        }
    }
}
