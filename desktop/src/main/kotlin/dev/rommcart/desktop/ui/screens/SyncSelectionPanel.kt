package dev.rommcart.desktop.ui.screens

import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.rommcart.core.api.RomMCollection
import dev.rommcart.desktop.app.AppState
import dev.rommcart.desktop.theme.GlassPanel
import dev.rommcart.desktop.theme.LocalRomMCartColors
import dev.rommcart.desktop.theme.Tokens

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
) {
    val colors = LocalRomMCartColors.current
    val library by app.library.collectAsState()
    val settings by app.settingsFlow.collectAsState()
    val followed = settings.followedCollectionRommIds.toSet()

    val platforms = library.platforms.filter { it.romCount > 0 }
    val selectableCollections = collections.filter { it.id != null && it.romCount > 0 }
    val listState = rememberLazyListState()

    Box(modifier.fillMaxWidth()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(end = 14.dp),
            state = listState,
            verticalArrangement = Arrangement.spacedBy(Tokens.SpaceSm),
        ) {
            if (showHeader) {
                item {
                    val enabledCount = platforms.count { it.syncEnabled }
                    Row(Modifier.fillMaxWidth().padding(bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Platforms ($enabledCount/${platforms.size})", color = colors.onBase, fontWeight = FontWeight.SemiBold)
                        Box(Modifier.weight(1f))
                        FilterChip("All", false) { app.setAllPlatformsSyncEnabled(true) }
                        Box(Modifier.padding(start = 6.dp)) { FilterChip("None", false) { app.setAllPlatformsSyncEnabled(false) } }
                    }
                }
            }

            if (platforms.isEmpty()) {
                item { Text("No platforms with games found on the server.", color = colors.onMuted) }
            }

            items(platforms, key = { "p-${it.id}" }) { platform ->
                GlassPanel(Modifier.fillMaxWidth()) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(platform.displayName, color = colors.onBase)
                            Text("${platform.romCount} games", color = colors.onFaint, fontSize = Tokens.FontXs)
                        }
                        Switch(checked = platform.syncEnabled, onCheckedChange = { app.setPlatformSyncEnabled(platform.id, it) })
                    }
                }
            }

            if (selectableCollections.isNotEmpty()) {
                item {
                    Text(
                        "Collections",
                        color = colors.onBase,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(top = 12.dp, bottom = 4.dp),
                    )
                }
                items(selectableCollections, key = { "c-${it.id}" }) { collection ->
                    val id = collection.id!!
                    GlassPanel(Modifier.fillMaxWidth()) {
                        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(collection.name, color = colors.onBase)
                                Text("${collection.romCount} games", color = colors.onFaint, fontSize = Tokens.FontXs)
                            }
                            Switch(checked = id in followed, onCheckedChange = { app.toggleFollowedCollection(id) })
                        }
                    }
                }
            }
        }

        VerticalScrollbar(
            adapter = rememberScrollbarAdapter(listState),
            modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight(),
        )
    }
}
