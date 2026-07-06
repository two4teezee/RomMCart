package dev.argosy.desktop.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Adjust
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.argosy.core.model.Achievement
import dev.argosy.core.model.Game
import dev.argosy.desktop.app.AppState
import kotlinx.coroutines.launch
import dev.argosy.desktop.input.LocalFocusActions
import dev.argosy.desktop.theme.ArtBackdrop
import dev.argosy.desktop.theme.BoxArtTile
import dev.argosy.desktop.theme.GlassPanel
import dev.argosy.desktop.theme.LocalArgosyColors
import dev.argosy.desktop.theme.Tokens
import dev.argosy.desktop.theme.rememberLocalPainter
import dev.argosy.desktop.ui.focusItem
import dev.argosy.desktop.ui.isFocused
import dev.argosy.desktop.ui.rememberInteraction

private enum class DetailTab { OVERVIEW, ACHIEVEMENTS, SAVES, PERSONAL }

@Composable
fun GameDetailScreen(app: AppState, gameId: Long) {
    val colors = LocalArgosyColors.current
    val library by app.library.collectAsState()
    // Re-read the game so state updates (favorite/download) reflect.
    val game = remember(library, gameId) { app.gameById(gameId) } ?: run {
        Text("Game not found", color = colors.onMuted, modifier = Modifier.padding(Tokens.RowPad)); return
    }

    var tab by remember { mutableStateOf(DetailTab.OVERVIEW) }
    var achievements by remember { mutableStateOf<List<Achievement>>(emptyList()) }
    var showCollections by remember { mutableStateOf(false) }

    LaunchedEffect(gameId) {
        if (game.raId != null) {
            achievements = app.achievementService.fetchForGame(game)
        }
    }

    Box(Modifier.fillMaxSize()) {
        ArtBackdrop(rememberLocalPainter(game.backgroundPath ?: game.coverPath))

        Row(Modifier.fillMaxSize().padding(Tokens.RowPad), horizontalArrangement = Arrangement.spacedBy(28.dp)) {
            // Cover column
            Column(Modifier.width(280.dp)) {
                BoxArtTile(rememberLocalPainter(game.coverPath), game.title, focused = false, modifier = Modifier.fillMaxWidth())
            }

            // Detail column
            Column(Modifier.weight(1f)) {
                Text(game.title, color = colors.onBase, fontSize = Tokens.Font3xl, fontWeight = FontWeight.Bold)
                GameInfoRow(app, game)
                Spacer(Modifier.height(16.dp))
                ActionRow(app, game, onAddToCollection = { showCollections = true })
                Spacer(Modifier.height(20.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TabButton("Overview", tab == DetailTab.OVERVIEW) { tab = DetailTab.OVERVIEW }
                    if (game.raId != null) TabButton("Achievements", tab == DetailTab.ACHIEVEMENTS) { tab = DetailTab.ACHIEVEMENTS }
                    TabButton("Saves", tab == DetailTab.SAVES) { tab = DetailTab.SAVES }
                    TabButton("Personal", tab == DetailTab.PERSONAL) { tab = DetailTab.PERSONAL }
                }
                Spacer(Modifier.height(12.dp))
                when (tab) {
                    DetailTab.OVERVIEW -> OverviewTab(app, game)
                    DetailTab.ACHIEVEMENTS -> AchievementsTab(achievements)
                    DetailTab.SAVES -> SavesTab(app, game)
                    DetailTab.PERSONAL -> PersonalTab(app, game)
                }
            }
        }

        if (showCollections) {
            CollectionPickerPanel(app, game, onDismiss = { showCollections = false })
        }
    }
}

/**
 * Right-side panel (like Quick Settings) for editing the game's collection membership. Each checkbox
 * reflects desired membership; checking adds, unchecking removes. Add applies the diff, Cancel dismisses.
 */
@Composable
private fun CollectionPickerPanel(app: AppState, game: Game, onDismiss: () -> Unit) {
    val colors = LocalArgosyColors.current
    val library by app.library.collectAsState()
    val collections = remember(library.collections) {
        library.collections.filter { it.type == dev.argosy.core.model.CollectionType.USER && !it.isHidden }
    }
    // Collections the game is currently in — the baseline the checkboxes start from.
    val initial = remember(collections, game.id) { collections.filter { game.id in it.gameIds }.map { it.id }.toSet() }
    var checked by remember(initial) { mutableStateOf(initial) }
    val dirty = checked != initial
    val blocker = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }

    Box(Modifier.fillMaxSize().background(colors.scrim).clickable(onClick = onDismiss)) {
        GlassPanel(
            Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(360.dp)
                // Consume clicks so tapping the panel doesn't dismiss it.
                .clickable(interactionSource = blocker, indication = null) {},
            cornerRadius = 0.dp,
        ) {
            Column(Modifier.fillMaxHeight().padding(20.dp)) {
                Text("Collections", color = colors.onBase, fontSize = Tokens.FontXl, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(12.dp))
                if (collections.isEmpty()) {
                    Text("No collections yet. Create one in the Collections tab first.", color = colors.onFaint, fontSize = Tokens.FontSm, modifier = Modifier.weight(1f))
                } else {
                    LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        items(collections, key = { it.id }) { col ->
                            val isChecked = col.id in checked
                            Row(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(Tokens.RadiusCard))
                                    .clickable {
                                        checked = if (isChecked) checked - col.id else checked + col.id
                                    }
                                    .padding(vertical = 8.dp, horizontal = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                androidx.compose.material3.Checkbox(checked = isChecked, onCheckedChange = null)
                                Spacer(Modifier.width(8.dp))
                                Text(col.name, color = colors.onBase, fontSize = Tokens.FontMd, modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    FilterChip("Add", active = dirty, enabled = dirty) {
                        val byId = collections.associateBy { it.id }
                        val toAdd = (checked - initial).mapNotNull { byId[it] }
                        val toRemove = (initial - checked).mapNotNull { byId[it] }
                        app.updateGameCollections(game, toAdd, toRemove)
                        onDismiss()
                    }
                    Spacer(Modifier.weight(1f))
                    FilterChip("Cancel", false, onClick = onDismiss)
                }
            }
        }
    }
}

/** System icon + name · year · downloaded ✓/✗ · region badges. */
@Composable
private fun GameInfoRow(app: AppState, game: Game) {
    val colors = LocalArgosyColors.current
    val platformName = remember(game.platformId) { app.platformById(game.platformId)?.displayName ?: game.platformSlug }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.padding(top = 10.dp),
    ) {
        // Generic system icon for now; per-platform icons can be swapped in later.
        Icon(Icons.Filled.SportsEsports, null, tint = colors.onMuted, modifier = Modifier.size(18.dp))
        Text(platformName, color = colors.onBase, fontSize = Tokens.FontMd)
        game.releaseYear?.let {
            Dot()
            Text(it.toString(), color = colors.onMuted, fontSize = Tokens.FontMd)
        }
        Dot()
        Icon(
            if (game.isDownloaded) Icons.Filled.CheckCircle else Icons.Filled.Cancel,
            if (game.isDownloaded) "Downloaded" else "Not downloaded",
            tint = if (game.isDownloaded) Tokens.Success else colors.onFaint,
            modifier = Modifier.size(18.dp),
        )
        game.regionList.take(3).forEach { PillBadge(it) }
    }
}

@Composable
private fun Dot() {
    Text("•", color = LocalArgosyColors.current.onFaint, fontSize = Tokens.FontMd)
}

@Composable
private fun PillBadge(text: String) {
    val colors = LocalArgosyColors.current
    Box(
        Modifier.clip(RoundedCornerShape(Tokens.RadiusPill)).background(colors.surface)
            .padding(horizontal = 10.dp, vertical = 3.dp),
    ) {
        Text(text, color = colors.onMuted, fontSize = Tokens.FontXs)
    }
}

/** Play + Download(picker) + secondary circle actions, with rating/difficulty pickers pushed right. */
@Composable
private fun ActionRow(app: AppState, game: Game, onAddToCollection: () -> Unit) {
    val downloadQueue by app.downloadQueue.collectAsState()
    val hasVariants = remember(game.id) { app.hasVariants(game) }
    val files = remember(game.id, game.localPath, downloadQueue) {
        if (hasVariants) app.gameFiles(game).filter { it.isPlayable }.sortedBy { it.isVariant } else emptyList()
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PlayPill(enabled = game.isDownloaded) { app.launch(game) }
        DownloadControl(app, game, files)
        CircleAction(Icons.Filled.Share, "Share", enabled = false) {}
        CircleAction(
            if (game.isFavorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
            "Favorite", active = game.isFavorite,
        ) { app.toggleFavorite(game) }
        CircleAction(Icons.Filled.BookmarkBorder, "Add to collection") { onAddToCollection() }
        CircleAction(Icons.Filled.Adjust, "Status", enabled = false) {}
        Spacer(Modifier.weight(1f))
        CircleAction(Icons.Filled.Adjust, "Status", enabled = false) {}
        ValuePicker(Icons.Filled.Star, "Rating", game.userRating, Tokens.RatingGold) { app.setUserRating(game, it) }
        ValuePicker(Icons.Filled.LocalFireDepartment, "Difficulty", game.userDifficulty, Tokens.Warning) { app.setUserDifficulty(game, it) }
    }
}

@Composable
private fun PlayPill(enabled: Boolean, onClick: () -> Unit) {
    val colors = LocalArgosyColors.current
    val interaction = rememberInteraction()
    val focused = interaction.isFocused()
    Row(
        Modifier.clip(RoundedCornerShape(Tokens.RadiusPill))
            .background(if (!enabled) colors.surface else if (focused) Tokens.OverlayEmphasis else colors.primary)
            .then(if (enabled) Modifier.focusItem(interaction, onConfirm = onClick) else Modifier)
            .padding(horizontal = 24.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val fg = if (!enabled) colors.onFaint else if (focused) Tokens.OverlayEmphasisText else Color.White
        Icon(Icons.Filled.PlayArrow, null, tint = fg, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(6.dp))
        Text("Play", color = fg, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun CircleAction(icon: ImageVector, desc: String, enabled: Boolean = true, active: Boolean = false, onClick: () -> Unit) {
    val colors = LocalArgosyColors.current
    val interaction = rememberInteraction()
    val focused = interaction.isFocused()
    Box(
        Modifier.size(44.dp).clip(CircleShape)
            .background(if (focused) colors.surfaceStrong else colors.surface)
            .then(if (enabled) Modifier.focusItem(interaction, onConfirm = onClick) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon, desc,
            tint = when {
                !enabled -> colors.onFaint
                active -> colors.primary
                else -> colors.onMuted
            },
            modifier = Modifier.size(20.dp),
        )
    }
}

/** Download action: a circle button that downloads directly, or opens a file picker for multi-file games. */
@Composable
private fun DownloadControl(app: AppState, game: Game, files: List<dev.argosy.core.model.GameFile>) {
    val colors = LocalArgosyColors.current
    var menuOpen by remember { mutableStateOf(false) }
    Box {
        CircleAction(Icons.Filled.Download, "Download") {
            if (files.isEmpty()) app.download(game) else menuOpen = true
        }
        if (files.isNotEmpty()) {
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                files.forEach { file ->
                    val isActive = file.isDownloaded && file.localPath == game.localPath
                    val state = when {
                        isActive -> "Active · press Play to launch"
                        file.isDownloaded -> "Downloaded · tap to set active"
                        else -> "Not downloaded · tap to download"
                    }
                    DropdownMenuItem(
                        text = {
                            Column {
                                Text(
                                    file.variantLabel + if (isActive) "  ●" else "",
                                    color = if (isActive) Tokens.Success else colors.onBase,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text("$state  ·  ${file.fileName}", color = colors.onFaint, fontSize = Tokens.FontXs)
                            }
                        },
                        onClick = {
                            menuOpen = false
                            if (file.isDownloaded) app.setActiveFile(game, file) else app.downloadFile(game, file)
                        },
                    )
                }
            }
        }
    }
}

/** Pill showing a 1–10 value (rating/difficulty); tap to pick a new value or clear. */
@Composable
private fun ValuePicker(icon: ImageVector, desc: String, value: Int, tint: Color, onSet: (Int) -> Unit) {
    val colors = LocalArgosyColors.current
    var open by remember { mutableStateOf(false) }
    Box {
        Row(
            Modifier.clip(RoundedCornerShape(Tokens.RadiusPill)).background(colors.surface)
                .clickable { open = true }.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Icon(icon, desc, tint = if (value > 0) tint else colors.onFaint, modifier = Modifier.size(18.dp))
            Text(if (value > 0) "$value" else "—", color = colors.onMuted, fontSize = Tokens.FontSm)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            (1..10).forEach { n ->
                DropdownMenuItem(text = { Text("$n / 10", color = colors.onBase) }, onClick = { open = false; onSet(n) })
            }
            DropdownMenuItem(text = { Text("Clear", color = colors.onFaint) }, onClick = { open = false; onSet(0) })
        }
    }
}

/**
 * Split action button for multi-file games (base ROM + translation/hack/… variants). The down-arrow
 * only *selects* a file; the main button then acts on it — Download if the selection isn't on disk,
 * or Play if it is. Re-reads file state as the download queue changes.
 */
@Composable
fun PrimaryAction(label: String, icon: ImageVector, color: Color? = null, onClick: () -> Unit) {
    val colors = LocalArgosyColors.current
    val interaction = rememberInteraction()
    val focused = interaction.isFocused()
    Row(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(Tokens.RadiusPill))
            .background(if (focused) Tokens.OverlayEmphasis else color ?: colors.primary)
            .focusItem(interaction, onConfirm = onClick)
            .padding(vertical = 12.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = if (focused) Tokens.OverlayEmphasisText else Color.White)
        Spacer(Modifier.width(8.dp))
        Text(label, color = if (focused) Tokens.OverlayEmphasisText else Color.White, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun androidx.compose.foundation.layout.RowScope.SecondaryAction(label: String, icon: ImageVector, onClick: () -> Unit) {
    val colors = LocalArgosyColors.current
    val interaction = rememberInteraction()
    val focused = interaction.isFocused()
    Row(
        Modifier.weight(1f)
            .clip(RoundedCornerShape(Tokens.RadiusPill))
            .background(if (focused) colors.surfaceStrong else colors.surface)
            .focusItem(interaction, onConfirm = onClick)
            .padding(vertical = 10.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = colors.onMuted, modifier = Modifier.width(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(label, color = colors.onMuted, fontSize = Tokens.FontSm)
    }
}

@Composable
private fun TabButton(label: String, active: Boolean, onClick: () -> Unit) = FilterChip(label, active, onClick = onClick)

@Composable
private fun OverviewTab(app: AppState, game: Game) {
    val colors = LocalArgosyColors.current
    // User collections this game belongs to (distinct from IGDB series/collections).
    val memberCollections = remember(game.id) {
        app.library.value.collections.filter { game.id in it.gameIds }.map { it.name }
    }
    LazyColumn {
        item {
            Text(game.summary ?: "No description available.", color = colors.onMuted, fontSize = Tokens.FontMd)
            Spacer(Modifier.height(16.dp))
            InfoGrid(game, memberCollections)
        }
    }
}

@Composable
private fun InfoGrid(game: Game, memberCollections: List<String>) {
    val platform = game.platformSlug
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        InfoRow("Platform", platform.ifBlank { "-" })
        InfoRowList("Genres", game.genreList)
        InfoRowList("Franchises", game.franchiseList)
        InfoRowList("Companies", game.companyList)
        InfoRowList("Collections", game.collectionList)
        InfoRowList("In collections", memberCollections)
        game.players?.let { InfoRow("Players", it) }
        InfoRowList("Game modes", game.gameModeList)
        InfoRowList("Regions", game.regionList)
        InfoRowList("Languages", game.languageList)
        game.releaseYear?.let { InfoRow("Release year", it.toString()) }
        game.rating?.let { InfoRow("Rating", "%.1f".format(it)) }
        if (game.playTimeMinutes > 0) InfoRow("Play time", formatPlayTime(game.playTimeMinutes))
        if (game.achievementCount > 0) InfoRow("Achievements", "${game.earnedAchievementCount} / ${game.achievementCount}")
    }
}

private fun formatPlayTime(minutes: Int): String {
    if (minutes < 60) return "$minutes min"
    val h = minutes / 60
    val m = minutes % 60
    return if (m == 0) "${h}h" else "${h}h ${m}m"
}

@Composable
private fun InfoRowList(label: String, values: List<String>) {
    if (values.isEmpty()) return
    InfoRow(label, values.joinToString(", "))
}

@Composable
private fun InfoRow(label: String, value: String) {
    val colors = LocalArgosyColors.current
    Row {
        Text(label, color = colors.onFaint, fontSize = Tokens.FontSm, modifier = Modifier.width(130.dp))
        Text(value, color = colors.onMuted, fontSize = Tokens.FontSm, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun AchievementsTab(achievements: List<Achievement>) {
    val colors = LocalArgosyColors.current
    if (achievements.isEmpty()) {
        Text("No achievements found.", color = colors.onMuted)
        return
    }
    val earned = achievements.count { it.earned }
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    Column(Modifier.fillMaxSize()) {
        Text(
            "$earned / ${achievements.size} unlocked",
            color = colors.onMuted,
            fontSize = Tokens.FontSm,
            modifier = Modifier.padding(bottom = 8.dp),
        )
        Box(Modifier.weight(1f).fillMaxWidth()) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize().padding(end = 14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(achievements, key = { it.id }) { a ->
                    GlassPanel(Modifier.fillMaxWidth()) {
                        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            val badge = rememberLocalPainter(a.badgePath)
                            Box(Modifier.width(48.dp).aspectRatio(1f).clip(RoundedCornerShape(8.dp)).background(colors.surfaceStrong)) {
                                if (badge != null) androidx.compose.foundation.Image(badge, contentDescription = null, modifier = Modifier.fillMaxSize())
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(a.title, color = if (a.earned) colors.onBase else colors.onMuted, fontWeight = FontWeight.SemiBold)
                                a.description?.let { Text(it, color = colors.onFaint, fontSize = Tokens.FontSm) }
                            }
                            Text("${a.points}", color = Tokens.TrophyAmber, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
            androidx.compose.foundation.VerticalScrollbar(
                adapter = androidx.compose.foundation.rememberScrollbarAdapter(listState),
                modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight(),
            )
        }
    }
}

@Composable
private fun SavesTab(app: AppState, game: Game) {
    val colors = LocalArgosyColors.current
    var snapshot by remember(game.id) { mutableStateOf<dev.argosy.core.savesync.SaveSyncEngine.SavesSnapshot?>(null) }
    var refresh by remember(game.id) { mutableStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var refreshing by remember { mutableStateOf(false) }
    var kind by remember(game.id) { mutableStateOf(dev.argosy.core.model.SaveKind.SAVE) }
    val connectionState by app.connectionState.collectAsState()
    val sessionExpired = connectionState is dev.argosy.core.api.ConnectionState.SessionExpired

    LaunchedEffect(game.id, refresh) {
        snapshot = app.saveSyncEngine.snapshot(game)
    }

    val snap = snapshot

    Column(Modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 8.dp)) {
            Text("Save data", color = colors.onBase, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            // snapshot() already rescans local saves+states and re-fetches both from the server, so
            // a plain re-trigger covers "refresh everything" — works offline too (local rescan only).
            FilterChip(if (refreshing) "Refreshing..." else "Refresh", false) {
                if (!refreshing) {
                    refreshing = true
                    app.scope.launch {
                        snapshot = app.saveSyncEngine.snapshot(game)
                        refreshing = false
                    }
                }
            }
            if (snap?.connected == true && game.rommId != null) {
                FilterChip(if (busy) "Working..." else "Sync now", false) {
                    if (!busy) {
                        busy = true
                        app.scope.launch {
                            val outcome = app.saveSyncEngine.syncGame(game)
                            refresh++; busy = false
                            app.showToast(
                                outcome.getOrNull()?.summary()
                                    ?: "Sync failed: ${outcome.exceptionOrNull()?.message ?: "unknown error"}",
                            )
                        }
                    }
                }
            }
        }

        if (snap == null) {
            Text("Loading saves...", color = colors.onMuted)
            return
        }

        if (!snap.hasEmulator) {
            Text(
                "Assign an emulator to ${game.platformSlug} (Settings > Emulators) so Argosy knows where this game's local saves live.",
                color = Tokens.Warning,
                fontSize = Tokens.FontSm,
                modifier = Modifier.padding(bottom = 8.dp),
            )
        } else if (!snap.emulatorAssigned) {
            Text(
                "No emulator assigned to ${game.platformSlug} — using ${snap.emulatorName} (auto-selected) for local saves/states. " +
                    "Assign one explicitly in Settings > Emulators if that's not the one you actually play this on.",
                color = Tokens.Warning,
                fontSize = Tokens.FontSm,
                modifier = Modifier.padding(bottom = 8.dp),
            )
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 10.dp)) {
            FilterChip("Saves", kind == dev.argosy.core.model.SaveKind.SAVE) { kind = dev.argosy.core.model.SaveKind.SAVE }
            FilterChip("States", kind == dev.argosy.core.model.SaveKind.STATE) { kind = dev.argosy.core.model.SaveKind.STATE }
        }

        Text(
            if (kind == dev.argosy.core.model.SaveKind.SAVE) {
                "\"Sync now\" reconciles saves both ways: it uploads local changes and downloads anything newer on the server."
            } else {
                "\"Sync now\" only reconciles saves. Save-states are managed per item — use Download / Upload on each state below."
            },
            color = colors.onFaint,
            fontSize = Tokens.FontXs,
            modifier = Modifier.padding(bottom = 10.dp),
        )

        val localRecords = if (kind == dev.argosy.core.model.SaveKind.SAVE) snap.local else snap.localStates
        val label = if (kind == dev.argosy.core.model.SaveKind.SAVE) "saves" else "states"

        Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            // Server column
            Column(Modifier.weight(1f).fillMaxHeight()) {
                Text("Server", color = colors.onMuted, fontSize = Tokens.FontXs, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(bottom = 6.dp))
                val serverListState = androidx.compose.foundation.lazy.rememberLazyListState()
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    val serverError = if (kind == dev.argosy.core.model.SaveKind.SAVE) snap.serverError else snap.serverStatesError
                    LazyColumn(state = serverListState, modifier = Modifier.fillMaxSize().padding(end = 14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        when {
                            snap.localOnly ->
                                item { Text("This game isn't linked to the server, so there are no server $label to sync.", color = colors.onFaint, fontSize = Tokens.FontSm) }
                            sessionExpired ->
                                item { Text("Your session expired. Re-enter your credentials in Settings > Server to load server $label.", color = Tokens.Warning, fontSize = Tokens.FontSm) }
                            serverError != null ->
                                item { Text("Couldn't load server $label. Tap Refresh to retry.\n$serverError", color = Tokens.Warning, fontSize = Tokens.FontSm) }
                            !snap.connected ->
                                item { Text("Offline — connect to view and download server $label.", color = colors.onFaint, fontSize = Tokens.FontSm) }
                            kind == dev.argosy.core.model.SaveKind.SAVE && snap.server.isEmpty() ->
                                item { Text("No saves on the server for this game.", color = colors.onFaint, fontSize = Tokens.FontSm) }
                            kind == dev.argosy.core.model.SaveKind.STATE && snap.serverStates.isEmpty() ->
                                item { Text("No states on the server for this game.", color = colors.onFaint, fontSize = Tokens.FontSm) }
                            kind == dev.argosy.core.model.SaveKind.SAVE ->
                                items(snap.server, key = { "s-${it.id}" }) { save ->
                                    val local = localRecords.firstOrNull { it.serverSaveId == save.id || it.serverFileName == save.fileName || it.fileName == save.fileName }
                                    ServerAssetRow(
                                        fileName = save.fileName,
                                        emulator = save.emulator,
                                        slot = save.slot,
                                        fileSizeBytes = save.fileSizeBytes,
                                        updatedAt = save.updatedAt,
                                        badge = syncBadgeFor(local, save.contentHash),
                                        enabled = snap.hasEmulator && !busy,
                                    ) {
                                        busy = true
                                        app.scope.launch {
                                            app.saveSyncEngine.downloadServerSave(game, save.id)
                                                .onSuccess { app.showToast("Downloaded ${save.fileName}") }
                                                .onFailure { app.showToast("Download failed: ${it.message}") }
                                            refresh++; busy = false
                                        }
                                    }
                                }
                            else ->
                                items(snap.serverStates, key = { "st-${it.id}" }) { state ->
                                    val local = localRecords.firstOrNull { it.serverSaveId == state.id || it.fileName == state.fileName }
                                    ServerAssetRow(
                                        fileName = state.fileName,
                                        emulator = state.emulator,
                                        slot = null,
                                        fileSizeBytes = state.fileSizeBytes,
                                        updatedAt = state.updatedAt,
                                        // States carry no server content_hash, so this leans on the local
                                        // baseline: local hash != last-synced hash => you saved over it locally.
                                        badge = syncBadgeFor(local, state.contentHash),
                                        enabled = snap.hasEmulator && !busy,
                                    ) {
                                        busy = true
                                        app.scope.launch {
                                            app.saveSyncEngine.downloadServerState(game, state.id)
                                                .onSuccess { app.showToast("Downloaded ${state.fileName}") }
                                                .onFailure { app.showToast("Download failed: ${it.message}") }
                                            refresh++; busy = false
                                        }
                                    }
                                }
                        }
                    }
                    androidx.compose.foundation.VerticalScrollbar(
                        adapter = androidx.compose.foundation.rememberScrollbarAdapter(serverListState),
                        modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight(),
                    )
                }
            }

            // Local column
            Column(Modifier.weight(1f).fillMaxHeight()) {
                Text("Local", color = colors.onMuted, fontSize = Tokens.FontXs, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(bottom = 6.dp))
                val localListState = androidx.compose.foundation.lazy.rememberLazyListState()
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    LazyColumn(state = localListState, modifier = Modifier.fillMaxSize().padding(end = 14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (localRecords.isEmpty()) {
                            item { Text(if (snap.hasEmulator) "No local $label found yet." else "No emulator assigned.", color = colors.onFaint, fontSize = Tokens.FontSm) }
                        } else {
                            items(localRecords, key = { "l-${it.id}" }) { record ->
                                LocalSaveRow(record, canUpload = snap.connected && game.rommId != null && !busy) {
                                    busy = true
                                    app.scope.launch {
                                        val result = if (kind == dev.argosy.core.model.SaveKind.SAVE) {
                                            app.saveSyncEngine.uploadLocalSave(game, record)
                                        } else {
                                            app.saveSyncEngine.uploadLocalState(game, record)
                                        }
                                        result
                                            .onSuccess { app.showToast("Uploaded ${record.fileName}") }
                                            .onFailure { app.showToast("Upload failed: ${it.message}") }
                                        refresh++; busy = false
                                    }
                                }
                            }
                        }
                    }
                    androidx.compose.foundation.VerticalScrollbar(
                        adapter = androidx.compose.foundation.rememberScrollbarAdapter(localListState),
                        modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight(),
                    )
                }
            }
        }
    }
}

@Composable
private fun PersonalTab(app: AppState, game: Game) {
    val colors = LocalArgosyColors.current

    if (game.rommId == null) {
        Text("Notes require this game to be synced from a RomM server.", color = colors.onMuted)
        return
    }

    var notes by remember(game.id) { mutableStateOf<List<dev.argosy.core.api.RomMNote>?>(null) }
    var error by remember(game.id) { mutableStateOf<String?>(null) }
    var reloadKey by remember(game.id) { mutableStateOf(0) }
    var editing by remember(game.id) { mutableStateOf<dev.argosy.core.api.RomMNote?>(null) }
    var creating by remember(game.id) { mutableStateOf(false) }

    LaunchedEffect(game.id, reloadKey) {
        app.loadNotes(game)
            .onSuccess { notes = it; error = null }
            .onFailure { error = it.message ?: "Failed to load notes" }
    }

    val userId = app.currentUserId()
    val allNotes = notes
    val mine = allNotes?.filter { it.userId == userId } ?: emptyList()
    val othersPublic = allNotes?.filter { it.userId != userId && it.isPublic } ?: emptyList()

    Column(Modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 8.dp)) {
            Text("Notes", color = colors.onBase, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            FilterChip("Add note", false) { creating = true }
        }

        error?.let { Text(it, color = Tokens.Danger, fontSize = Tokens.FontSm, modifier = Modifier.padding(bottom = 8.dp)) }

        if (allNotes == null) {
            Text("Loading notes...", color = colors.onMuted)
        } else {
            val listState = androidx.compose.foundation.lazy.rememberLazyListState()
            Box(Modifier.weight(1f).fillMaxWidth()) {
                LazyColumn(state = listState, modifier = Modifier.fillMaxSize().padding(end = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (mine.isEmpty() && othersPublic.isEmpty()) {
                        item { Text("No notes yet.", color = colors.onFaint, fontSize = Tokens.FontSm) }
                    }
                    if (mine.isNotEmpty()) {
                        item { Text("My notes", color = colors.onMuted, fontSize = Tokens.FontXs, modifier = Modifier.padding(bottom = 4.dp)) }
                        items(mine, key = { "mine-${it.id}" }) { note ->
                            NoteRow(
                                note,
                                editable = true,
                                onEdit = { editing = note },
                                onDelete = {
                                    app.scope.launch {
                                        app.deleteNote(game, note.id)
                                            .onSuccess { reloadKey++ }
                                            .onFailure { app.showToast("Delete failed: ${it.message}") }
                                    }
                                },
                            )
                        }
                    }
                    if (othersPublic.isNotEmpty()) {
                        item {
                            Text(
                                "Public notes from others",
                                color = colors.onMuted,
                                fontSize = Tokens.FontXs,
                                modifier = Modifier.padding(top = 12.dp, bottom = 4.dp),
                            )
                        }
                        items(othersPublic, key = { "pub-${it.id}" }) { note ->
                            NoteRow(note, editable = false, onEdit = {}, onDelete = {})
                        }
                    }
                }
                androidx.compose.foundation.VerticalScrollbar(
                    adapter = androidx.compose.foundation.rememberScrollbarAdapter(listState),
                    modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight(),
                )
            }
        }
    }

    if (creating || editing != null) {
        NoteEditorDialog(
            initial = editing,
            onDismiss = { creating = false; editing = null },
            onSave = { title, content, isPublic ->
                app.scope.launch {
                    val current = editing
                    val result = if (current != null) app.updateNote(game, current.id, title, content, isPublic, current.tags)
                    else app.createNote(game, title, content, isPublic)
                    result
                        .onSuccess { creating = false; editing = null; reloadKey++ }
                        .onFailure { app.showToast("Save failed: ${it.message}") }
                }
            },
        )
    }
}

@Composable
private fun NoteRow(note: dev.argosy.core.api.RomMNote, editable: Boolean, onEdit: () -> Unit, onDelete: () -> Unit) {
    val colors = LocalArgosyColors.current
    GlassPanel(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(note.title.ifBlank { "Untitled" }, color = colors.onBase, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                if (note.isPublic) Text("Public", color = colors.onFaint, fontSize = Tokens.FontXs, modifier = Modifier.padding(end = 8.dp))
                if (!editable) note.username?.let { Text(it, color = colors.onFaint, fontSize = Tokens.FontXs) }
            }
            if (note.content.isNotBlank()) {
                Text(note.content, color = colors.onMuted, fontSize = Tokens.FontSm, modifier = Modifier.padding(top = 4.dp))
            }
            if (editable) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                    FilterChip("Edit", false, onClick = onEdit)
                    FilterChip("Delete", false, onClick = onDelete)
                }
            }
        }
    }
}

@Composable
private fun NoteEditorDialog(initial: dev.argosy.core.api.RomMNote?, onDismiss: () -> Unit, onSave: (String, String, Boolean) -> Unit) {
    val colors = LocalArgosyColors.current
    val focusActions = LocalFocusActions.current
    var title by remember { mutableStateOf(initial?.title ?: "") }
    var content by remember { mutableStateOf(initial?.content ?: "") }
    var isPublic by remember { mutableStateOf(initial?.isPublic ?: false) }

    Box(Modifier.fillMaxSize().background(colors.scrim).clickable(onClick = onDismiss)) {
        GlassPanel(Modifier.align(Alignment.Center).width(480.dp)) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(if (initial == null) "New note" else "Edit note", color = colors.onBase, fontSize = Tokens.FontXl, fontWeight = FontWeight.Bold)

                Text("Title", color = colors.onMuted, fontSize = Tokens.FontXs)
                Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(Tokens.RadiusCard)).background(colors.surface).padding(horizontal = 12.dp, vertical = 10.dp)) {
                    if (title.isEmpty()) Text("Note title", color = colors.onFaint, fontSize = Tokens.FontSm)
                    BasicTextField(
                        value = title,
                        onValueChange = { title = it },
                        singleLine = true,
                        textStyle = TextStyle(color = colors.onBase, fontSize = Tokens.FontMd),
                        cursorBrush = SolidColor(colors.primary),
                        modifier = Modifier.fillMaxWidth().onFocusChanged { fs -> focusActions.textInputFocused = fs.isFocused },
                    )
                }

                Text("Content", color = colors.onMuted, fontSize = Tokens.FontXs)
                Box(
                    Modifier.fillMaxWidth().height(160.dp).clip(RoundedCornerShape(Tokens.RadiusCard)).background(colors.surface).padding(12.dp),
                ) {
                    if (content.isEmpty()) Text("Write your note...", color = colors.onFaint, fontSize = Tokens.FontSm)
                    BasicTextField(
                        value = content,
                        onValueChange = { content = it },
                        textStyle = TextStyle(color = colors.onBase, fontSize = Tokens.FontMd),
                        cursorBrush = SolidColor(colors.primary),
                        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                            .onFocusChanged { fs -> focusActions.textInputFocused = fs.isFocused },
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Public", color = colors.onBase, modifier = Modifier.weight(1f))
                    androidx.compose.material3.Switch(checked = isPublic, onCheckedChange = { isPublic = it })
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 4.dp)) {
                    FilterChip("Save", false) { if (title.isNotBlank()) onSave(title, content, isPublic) }
                    FilterChip("Cancel", false, onClick = onDismiss)
                }
            }
        }
    }
}

/**
 * Sync state of a server asset relative to the local copy. Determined by comparing the local
 * record's current content hash against the server's hash (saves) and against the last-synced
 * baseline hash we recorded at upload/download time (works for states too, which have no server
 * hash) — not just "a file with this name exists".
 */
private enum class SyncBadge(val label: String) {
    NONE(""),
    ON_DEVICE("On device"),
    IN_SYNC("In sync"),
    LOCAL_NEWER("Local changed"),
    SERVER_NEWER("Server newer"),
}

private fun syncBadgeFor(local: dev.argosy.core.model.SaveSyncRecord?, serverHash: String?): SyncBadge {
    if (local?.localPath == null) return SyncBadge.NONE
    val localHash = local.localHash
    val baseline = local.lastUploadedHash
    return when {
        serverHash != null && localHash != null && localHash == serverHash -> SyncBadge.IN_SYNC
        // Local hasn't changed since our last sync, but the server's copy has (another device).
        serverHash != null && baseline != null && localHash == baseline && serverHash != baseline -> SyncBadge.SERVER_NEWER
        // Local content differs from what we last uploaded/downloaded -> you've saved over it locally.
        localHash != null && baseline != null && localHash != baseline -> SyncBadge.LOCAL_NEWER
        localHash != null && baseline != null && localHash == baseline -> SyncBadge.IN_SYNC
        else -> SyncBadge.ON_DEVICE
    }
}

/** Server-side row for either a save or a state — same shape once the type-specific fields are extracted. */
@Composable
private fun ServerAssetRow(
    fileName: String,
    emulator: String?,
    slot: String?,
    fileSizeBytes: Long,
    updatedAt: String?,
    badge: SyncBadge,
    enabled: Boolean,
    onDownload: () -> Unit,
) {
    val colors = LocalArgosyColors.current
    GlassPanel(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(fileName, color = colors.onBase, fontSize = Tokens.FontMd)
                val meta = buildList {
                    slot?.takeIf { it.isNotBlank() }?.let { add(it) }
                    emulator?.let { add(it) }
                    if (fileSizeBytes > 0) add(formatSaveBytes(fileSizeBytes))
                    updatedAt?.let { add(shortDate(it)) }
                }.joinToString("  •  ")
                if (meta.isNotBlank()) Text(meta, color = colors.onFaint, fontSize = Tokens.FontXs)
            }
            val badgeColor = when (badge) {
                SyncBadge.IN_SYNC, SyncBadge.ON_DEVICE -> Tokens.Success
                SyncBadge.LOCAL_NEWER, SyncBadge.SERVER_NEWER -> Tokens.Warning
                SyncBadge.NONE -> Tokens.Success
            }
            if (badge != SyncBadge.NONE) {
                Text(badge.label, color = badgeColor, fontSize = Tokens.FontXs, modifier = Modifier.padding(end = 8.dp))
            }
            FilterChip(if (badge == SyncBadge.NONE) "Download" else "Re-download", false) { if (enabled) onDownload() }
        }
    }
}

@Composable
private fun LocalSaveRow(
    record: dev.argosy.core.model.SaveSyncRecord,
    canUpload: Boolean,
    onUpload: () -> Unit,
) {
    val colors = LocalArgosyColors.current
    GlassPanel(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(record.fileName, color = colors.onBase, fontSize = Tokens.FontMd)
                val meta = buildList {
                    record.slot?.takeIf { it.isNotBlank() }?.let { add(it) }
                    record.emulator?.let { add(it) }
                    if (record.localModified > 0) add(shortDate(java.time.Instant.ofEpochMilli(record.localModified).toString()))
                }.joinToString("  •  ")
                if (meta.isNotBlank()) Text(meta, color = colors.onFaint, fontSize = Tokens.FontXs)
            }
            if (canUpload) FilterChip("Upload", false, onClick = onUpload)
        }
    }
}

private fun formatSaveBytes(bytes: Long): String {
    if (bytes <= 0) return ""
    val units = listOf("B", "KB", "MB")
    var v = bytes.toDouble(); var u = 0
    while (v >= 1024 && u < units.size - 1) { v /= 1024; u++ }
    return "%.0f %s".format(v, units[u])
}

private fun shortDate(iso: String): String =
    iso.substringBefore('T').ifBlank { iso }.take(10)
