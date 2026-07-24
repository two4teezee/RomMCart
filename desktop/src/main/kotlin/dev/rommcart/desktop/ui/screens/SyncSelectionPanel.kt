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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.rommcart.core.api.RomMCollection
import dev.rommcart.core.model.Platform
import dev.rommcart.desktop.app.AppState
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
            SyncSelectionContent(app, platforms, selectableCollections, followed, showHeader, flat = true, platformChecked, onPlatformToggle)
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
                    SyncSelectionContent(app, platforms, selectableCollections, followed, showHeader, flat = false, platformChecked, onPlatformToggle)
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

    if (selectableCollections.isNotEmpty()) {
        if (flat) SyncDivider()
        Text(
            "Collections",
            color = colors.onBase,
            fontWeight = FontWeight.SemiBold,
            modifier = if (flat) Modifier.padding(horizontal = 16.dp, vertical = 12.dp) else Modifier.padding(top = 8.dp, bottom = 4.dp),
        )
        if (flat) SyncDivider()
        rowList {
            selectableCollections.forEachIndexed { i, collection ->
                val id = collection.id!!
                if (i > 0) SyncDivider()
                SyncRow(collection.name, "${collection.romCount} games", id in followed) { app.toggleFollowedCollection(id) }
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
