package dev.rommcart.desktop.ui.screens

import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.rommcart.core.api.ConnectionState
import dev.rommcart.core.api.RomMCollection
import dev.rommcart.core.model.Platform
import dev.rommcart.desktop.app.AppState
import kotlinx.coroutines.launch
import dev.rommcart.desktop.theme.GlassCard
import dev.rommcart.desktop.theme.LocalRomMCartColors
import dev.rommcart.desktop.theme.Tokens
import dev.rommcart.desktop.ui.focusGlow
import dev.rommcart.desktop.ui.focusItem
import dev.rommcart.desktop.ui.highlightBorder
import dev.rommcart.desktop.ui.isHighlighted
import dev.rommcart.desktop.ui.rememberInteraction

/**
 * Reusable selective-sync picker: choose which platforms and collections to sync.
 * Platform choices persist to each platform's syncEnabled flag; collection
 * choices persist to followedCollectionRommIds. Shared by first-run and settings.
 *
 * Only platforms with at least one game are shown. A vertical scrollbar is drawn
 * on the right so long lists are obviously scrollable.
 */
@Composable
fun SyncSelectionPanel(
    app: AppState,
    collections: List<RomMCollection>,
    modifier: Modifier = Modifier,
    showHeader: Boolean = true,
    // Flat mode renders the rows directly (no GlassCard wrapper, no internal scroll) so they sit inside
    // an existing settings group/card and an outer scroll drives the page. The default is a
    // self-contained scrollable card list (first-run).
    flat: Boolean = false,
    // Which sections to render. Split so the settings screen can host platforms and collections in
    // separate panels; the default renders both (first-run).
    showPlatforms: Boolean = true,
    showCollections: Boolean = true,
    // Staged-selection hooks. When both are provided, platform checkboxes reflect [platformChecked]
    // (a caller-held pending selection) and toggling calls [onPlatformToggle] instead of persisting
    // immediately. When null, toggles apply straight to each platform's saved syncEnabled flag.
    platformChecked: ((Platform) -> Boolean)? = null,
    onPlatformToggle: ((Long, Boolean) -> Unit)? = null,
) {
    val library by app.library.collectAsState()
    val settings by app.settingsFlow.collectAsState()
    val followed = settings.followedCollectionRommIds.toSet()

    val platforms = library.platforms.filter { it.romCount > 0 }
    val selectableCollections = collections.filter { it.id != null && it.romCount > 0 }

    if (flat) {
        Column(modifier.fillMaxWidth()) {
            SyncSelectionContent(app, platforms, selectableCollections, followed, showHeader, flat = true, showPlatforms, showCollections, platformChecked, onPlatformToggle)
        }
        return
    }

    val listState = rememberLazyListState()
    Box(modifier.fillMaxWidth()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(end = 14.dp),
            state = listState,
            verticalArrangement = Arrangement.spacedBy(Tokens.SpaceMd),
        ) {
            item {
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Tokens.SpaceMd)) {
                    SyncSelectionContent(app, platforms, selectableCollections, followed, showHeader, flat = false, showPlatforms, showCollections, platformChecked, onPlatformToggle)
                }
            }
        }
        VerticalScrollbar(
            adapter = rememberScrollbarAdapter(listState),
            modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight(),
        )
    }
}

/**
 * The platform + collection selection rows. In card mode ([flat] = false) each list sits in its own
 * [GlassCard]; in flat mode the rows are emitted directly (with dividers) to sit inside a caller's card,
 * with the section headers padded to line up with [SyncRow]'s content.
 */
@Composable
private fun SyncSelectionContent(
    app: AppState,
    platforms: List<Platform>,
    selectableCollections: List<RomMCollection>,
    followed: Set<Long>,
    showHeader: Boolean,
    flat: Boolean,
    showPlatforms: Boolean,
    showCollections: Boolean,
    platformChecked: ((Platform) -> Boolean)?,
    onPlatformToggle: ((Long, Boolean) -> Unit)?,
) {
    val colors = LocalRomMCartColors.current

    fun isEnabled(platform: Platform) = platformChecked?.invoke(platform) ?: platform.syncEnabled

    // Wraps a list of rows in a GlassCard (card mode) or emits them as-is (flat mode).
    @Composable
    fun rowList(rows: @Composable () -> Unit) {
        if (flat) rows() else GlassCard(Modifier.fillMaxWidth()) { Column(Modifier.fillMaxWidth()) { rows() } }
    }

    if (showPlatforms) {
        if (showHeader) {
            val enabledCount = platforms.count { isEnabled(it) }
            Row(
                Modifier.fillMaxWidth().padding(
                    horizontal = if (flat) 16.dp else 0.dp,
                    vertical = if (flat) 12.dp else 0.dp,
                ).padding(bottom = if (flat) 0.dp else 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Platforms ($enabledCount/${platforms.size})", color = colors.onBase, fontWeight = FontWeight.SemiBold)
                Box(Modifier.weight(1f))
                FilterChip("All", false) { app.setAllPlatformsSyncEnabled(true) }
                Box(Modifier.padding(start = 6.dp)) { FilterChip("None", false) { app.setAllPlatformsSyncEnabled(false) } }
            }
            if (flat) SyncDivider()
        }

        if (platforms.isEmpty()) {
            Text("No platforms with games found on the server.", color = colors.onMuted, modifier = if (flat) Modifier.padding(16.dp) else Modifier)
        } else {
            rowList {
                platforms.forEachIndexed { i, platform ->
                    if (i > 0) SyncDivider()
                    SyncRow(platform.displayName, "${platform.romCount} games", isEnabled(platform)) { enabled ->
                        if (onPlatformToggle != null) onPlatformToggle(platform.id, enabled) else app.setPlatformSyncEnabled(platform.id, enabled)
                    }
                }
            }
        }
    }

    if (showCollections) {
        if (selectableCollections.isEmpty()) {
            // Standalone collections panel with nothing loaded yet — prompt a refresh. When platforms
            // share the panel (first-run), stay silent so an empty collection set just shows nothing.
            if (!showPlatforms) {
                Text("No collections loaded — hit Refresh to fetch your collections.", color = colors.onMuted, modifier = if (flat) Modifier.padding(16.dp) else Modifier)
            }
        } else {
            // A "Collections" separator label only when platforms share the same panel (first-run);
            // standalone panels get their heading from the enclosing settings group.
            if (showPlatforms) {
                if (flat) SyncDivider()
                Text(
                    "Collections",
                    color = colors.onBase,
                    fontWeight = FontWeight.SemiBold,
                    modifier = if (flat) Modifier.padding(horizontal = 16.dp, vertical = 12.dp) else Modifier.padding(top = 8.dp, bottom = 4.dp),
                )
                if (flat) SyncDivider()
            }
            rowList {
                selectableCollections.forEachIndexed { i, collection ->
                    val id = collection.id!!
                    if (i > 0) SyncDivider()
                    SyncRow(collection.name, "${collection.romCount} games", id in followed) { app.toggleFollowedCollection(id) }
                }
            }
        }
    }
}

/** One platform/collection row: name + game count on the left, a sync toggle on the right. */
@Composable
private fun SyncRow(title: String, subtitle: String, checked: Boolean, onToggle: (Boolean) -> Unit) {
    val colors = LocalRomMCartColors.current
    val interaction = rememberInteraction()
    val focused = interaction.isHighlighted()
    val shape = RoundedCornerShape(Tokens.RadiusPill)
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 16.dp)) {
            Text(title, color = colors.onBase, fontSize = Tokens.FontMd)
            Text(subtitle, color = colors.onFaint, fontSize = Tokens.FontXs, modifier = Modifier.padding(top = 3.dp))
        }
        // Same focusable pill treatment as SettingToggle: resting border + accent/glow on focus, and a
        // display-only Switch so the pill owns the click/confirm (no double-toggle). Fixed height hugs
        // the track and defeats the Switch's 48dp min touch target.
        Box(
            Modifier
                .height(34.dp)
                .focusGlow(interaction, shape)
                .clip(shape)
                .highlightBorder(focused, shape, colors.outline)
                .focusItem(interaction, onConfirm = { onToggle(!checked) }),
            contentAlignment = Alignment.Center,
        ) {
            Switch(checked = checked, onCheckedChange = null)
        }
    }
}

/** Hairline between two rows within a sync panel. */
@Composable
private fun SyncDivider() {
    Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(1.dp).background(LocalRomMCartColors.current.onFaint.copy(alpha = 0.15f)))
}

// ————————————————————————————————————————————————————————————————————————————————————————————————
// Full "Sync Settings" bodies. These bundle the action header (Refresh / Select All / Select None /
// [Reset] / Sync Now) with the matching selection list, so the Platforms and Collections screens can
// host the same sync controls that live in Settings › Server, in a tab.
// ————————————————————————————————————————————————————————————————————————————————————————————————

/**
 * Platform selection + sync controls. Platform toggles are staged locally and only committed by
 * "Sync Now" (turning a platform off deletes its synced games), mirroring the Settings screen.
 */
@Composable
fun PlatformSyncSettings(app: AppState, modifier: Modifier = Modifier) {
    val conn by app.connectionState.collectAsState()
    val progress by app.syncProgress.collectAsState()
    val library by app.library.collectAsState()
    val connected = conn is ConnectionState.Connected
    val syncPlatforms = library.platforms.filter { it.romCount > 0 }

    var loadingCatalog by remember { mutableStateOf(false) }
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
    val enabledCount = syncPlatforms.count { pendingEnabled(it.id, it.syncEnabled) }

    fun refresh() {
        if (loadingCatalog) return
        loadingCatalog = true
        app.scope.launch { app.fetchServerCatalog(); loadingCatalog = false }
    }

    if (!connected) {
        SyncNotConnected("Connect to a server to choose which platforms to keep in sync.", modifier)
        return
    }
    Column(modifier.fillMaxWidth()) {
        SyncActionHeader(
            title = "Sync $enabledCount/${syncPlatforms.size} Platforms from Server",
            loading = loadingCatalog,
            syncing = progress.running,
            onRefresh = { refresh() },
            onSelectAll = { syncPlatforms.forEach { pending[it.id] = true } },
            onSelectNone = { syncPlatforms.forEach { pending[it.id] = false } },
            onReset = { initialSelection?.let { pending.clear(); pending.putAll(it) } },
            onSyncNow = {
                app.setPlatformsSyncSelection(pending.toMap())
                initialSelection = pending.toMap()
                app.syncLibrary()
            },
        )
        Spacer(Modifier.height(12.dp))
        SyncSelectionPanel(
            app,
            collections = emptyList(),
            modifier = Modifier.weight(1f).fillMaxWidth(),
            showHeader = false,
            flat = false,
            showPlatforms = true,
            showCollections = false,
            platformChecked = { p -> pendingEnabled(p.id, p.syncEnabled) },
            onPlatformToggle = { id, enabled -> pending[id] = enabled },
        )
    }
}

/**
 * Collection selection + sync controls. Follows persist immediately (non-destructive); "Sync Now"
 * pulls the followed collections' games in. Loads the server catalog on first open.
 */
@Composable
fun CollectionSyncSettings(app: AppState, modifier: Modifier = Modifier) {
    val conn by app.connectionState.collectAsState()
    val progress by app.syncProgress.collectAsState()
    val settings by app.settingsFlow.collectAsState()
    val connected = conn is ConnectionState.Connected

    var collections by remember { mutableStateOf<List<RomMCollection>>(emptyList()) }
    var loadingCatalog by remember { mutableStateOf(false) }
    val selectable = collections.filter { it.id != null && it.romCount > 0 }
    val followedCount = selectable.count { it.id in settings.followedCollectionRommIds }

    fun refresh() {
        if (loadingCatalog) return
        loadingCatalog = true
        app.scope.launch {
            app.fetchServerCatalog().onSuccess { collections = it.collections }
            loadingCatalog = false
        }
    }
    // Populate the list on first open so it isn't empty until the user hits Refresh.
    LaunchedEffect(connected) { if (connected && collections.isEmpty()) refresh() }

    if (!connected) {
        SyncNotConnected("Connect to a server to choose which collections to keep in sync.", modifier)
        return
    }
    Column(modifier.fillMaxWidth()) {
        GlassCard(Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth()) {
                SyncRow(
                    "Show all games in Collection regardless of platform sync status",
                    "View and download every game in a followed collection, even from platforms you aren't syncing",
                    settings.showAllCollectionGames,
                ) { app.setShowAllCollectionGames(it) }
            }
        }
        Spacer(Modifier.height(12.dp))
        SyncActionHeader(
            title = "Sync $followedCount/${selectable.size} Collections from Server",
            loading = loadingCatalog,
            syncing = progress.running,
            onRefresh = { refresh() },
            onSelectAll = { app.setCollectionsFollowed(selectable.mapNotNull { it.id }, true) },
            onSelectNone = { app.setCollectionsFollowed(selectable.mapNotNull { it.id }, false) },
            onReset = null,
            onSyncNow = { app.syncCollections() },
        )
        Spacer(Modifier.height(12.dp))
        SyncSelectionPanel(
            app,
            collections = collections,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            showHeader = false,
            flat = false,
            showPlatforms = false,
            showCollections = true,
        )
    }
}

/** The count label + action chips shared by the two sync-settings bodies. [onReset] is optional. */
@Composable
private fun SyncActionHeader(
    title: String,
    loading: Boolean,
    syncing: Boolean,
    onRefresh: () -> Unit,
    onSelectAll: () -> Unit,
    onSelectNone: () -> Unit,
    onReset: (() -> Unit)?,
    onSyncNow: () -> Unit,
) {
    val colors = LocalRomMCartColors.current
    Row(
        Modifier.fillMaxWidth().padding(end = 14.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, color = colors.onBase, fontSize = Tokens.FontMd, modifier = Modifier.weight(1f).padding(end = 16.dp))
        FilterChip(if (loading) "Loading..." else "Refresh", false, outlined = true) { onRefresh() }
        FilterChip("Select All", false) { onSelectAll() }
        FilterChip("Select None", false) { onSelectNone() }
        if (onReset != null) FilterChip("Reset", false) { onReset() }
        FilterChip(if (syncing) "Syncing..." else "Sync Now", false) { if (!syncing) onSyncNow() }
    }
}

/** Centered hint shown in a sync-settings tab while the app is offline. */
@Composable
private fun SyncNotConnected(message: String, modifier: Modifier) {
    val colors = LocalRomMCartColors.current
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(message, color = colors.onMuted, fontSize = Tokens.FontMd)
    }
}
