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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.ArrowDropDown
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
                Spacer(Modifier.height(16.dp))
                ActionButtons(app, game)
            }

            // Detail column
            Column(Modifier.weight(1f)) {
                Text(game.title, color = colors.onBase, fontSize = Tokens.Font3xl, fontWeight = FontWeight.Bold)
                MetaLine(game)
                Spacer(Modifier.height(12.dp))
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
    }
}

@Composable
private fun MetaLine(game: Game) {
    val colors = LocalArgosyColors.current
    val parts = buildList {
        game.releaseYear?.let { add(it.toString()) }
        game.companies?.split("|")?.firstOrNull()?.let { add(it) }
        game.genreList.firstOrNull()?.let { add(it) }
        game.rating?.let { add("★ ${"%.1f".format(it)}") }
    }
    Text(parts.joinToString("  •  "), color = colors.onMuted, fontSize = Tokens.FontMd, modifier = Modifier.padding(top = 6.dp))
}

@Composable
private fun ActionButtons(app: AppState, game: Game) {
    val hasManual = remember(game.id) { app.hasManual(game) }
    val hasVariants = remember(game.id) { app.hasVariants(game) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (hasVariants) {
            MultiFileAction(app, game)
        } else if (game.isDownloaded) {
            PrimaryAction("Play", Icons.Filled.PlayArrow, color = Tokens.Success) { app.launch(game) }
        } else {
            PrimaryAction("Download", Icons.Filled.Download) { app.download(game) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SecondaryAction(
                if (game.isFavorite) "Unfavorite" else "Favorite",
                if (game.isFavorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
            ) { app.toggleFavorite(game) }
            SecondaryAction(
                if (game.isHidden) "Unhide" else "Hide",
                if (game.isHidden) Icons.Filled.Visibility else Icons.Filled.VisibilityOff,
            ) { app.toggleHidden(game) }
        }
        if (hasManual) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SecondaryAction("Manual", Icons.Filled.Description) { app.openManual(game) }
            }
        }
        RatingStars(game) { app.setUserRating(game, it) }
    }
}

/**
 * Split action button for multi-file games (base ROM + translation/hack/… variants). The down-arrow
 * only *selects* a file; the main button then acts on it — Download if the selection isn't on disk,
 * or Play if it is. Re-reads file state as the download queue changes.
 */
@Composable
private fun MultiFileAction(app: AppState, game: Game) {
    val colors = LocalArgosyColors.current
    val downloadQueue by app.downloadQueue.collectAsState()
    val files = remember(game.id, game.localPath, downloadQueue) {
        app.gameFiles(game).filter { it.isPlayable }.sortedBy { it.isVariant }
    }
    val activeFile = files.firstOrNull { it.isDownloaded && it.localPath == game.localPath }
    var menuOpen by remember { mutableStateOf(false) }
    // The dropdown's chosen file, tracked by id so it survives list refreshes. Defaults to the
    // active (playing) file, else the base ROM.
    var selectedId by remember(game.id) { mutableStateOf<Long?>(null) }
    val selected = files.firstOrNull { it.rommFileId == selectedId }
        ?: activeFile
        ?: files.firstOrNull { !it.isVariant }
        ?: files.firstOrNull()

    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.weight(1f)) {
            val suffix = selected?.takeIf { it.isVariant }?.let { " · ${it.variantLabel}" } ?: ""
            if (selected?.isDownloaded == true) {
                PrimaryAction("Play$suffix", Icons.Filled.PlayArrow, color = Tokens.Success) { app.launchFile(game, selected) }
            } else {
                PrimaryAction("Download$suffix", Icons.Filled.Download) { selected?.let { app.downloadFile(game, it) } }
            }
        }
        Box {
            // Down-arrow: fixed-width button matching the primary action's height.
            Row(
                Modifier.clip(RoundedCornerShape(Tokens.RadiusPill))
                    .background(colors.surfaceStrong)
                    .clickable { menuOpen = true }
                    .padding(vertical = 12.dp, horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Filled.ArrowDropDown, contentDescription = "Choose file", tint = colors.onBase)
            }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                files.forEach { file ->
                    val isSelected = file.rommFileId == selected?.rommFileId
                    val state = when {
                        file.isDownloaded && file.localPath == game.localPath -> "Downloaded · currently active"
                        file.isDownloaded -> "Downloaded"
                        else -> "Not downloaded"
                    }
                    DropdownMenuItem(
                        text = {
                            Column {
                                Text(
                                    file.variantLabel + if (isSelected) "  ●" else "",
                                    color = if (isSelected) Tokens.Success else colors.onBase,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    "$state  ·  ${file.fileName}",
                                    color = colors.onFaint,
                                    fontSize = Tokens.FontXs,
                                )
                            }
                        },
                        // Selection only — the main button performs the download/launch.
                        onClick = { selectedId = file.rommFileId; menuOpen = false },
                    )
                }
            }
        }
    }
}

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
private fun RatingStars(game: Game, onRate: (Int) -> Unit) {
    Row {
        (1..5).forEach { star ->
            val interaction = rememberInteraction()
            Icon(
                Icons.Filled.Star,
                contentDescription = "Rate $star",
                tint = if (star <= game.userRating) Tokens.RatingGold else LocalArgosyColors.current.onFaint,
                modifier = Modifier.width(28.dp).focusItem(interaction, onConfirm = { onRate(star) }).padding(2.dp),
            )
        }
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
