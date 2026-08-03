package dev.rommcart.desktop.ui.screens

import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.ArrowDropUp
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.rommcart.core.model.Game
import dev.rommcart.desktop.app.AppState
import dev.rommcart.desktop.theme.LocalRomMCartColors
import dev.rommcart.desktop.theme.Tokens
import dev.rommcart.desktop.theme.rememberLocalPainter
import dev.rommcart.desktop.theme.rememberPlatformIconPainter
import dev.rommcart.desktop.ui.AlphabetIndexBar
import dev.rommcart.desktop.ui.BackdropSource
import dev.rommcart.desktop.ui.dragScroll
import dev.rommcart.desktop.ui.hoverBackdrop
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val COL_THUMB = 40.dp
private val COL_PLATFORM = 190.dp
private val COL_SIZE = 78.dp
private val COL_ADDED = 116.dp
private val COL_RELEASED = 92.dp
private val COL_RATING = 72.dp
private val COL_LANG = 120.dp
private val COL_REGION = 150.dp
private val COL_FAV = 44.dp

/** Table-style library view (cover, title, platform, size, dates, rating, languages, regions, favorite). */
@Composable
fun LibraryListView(
    app: AppState,
    games: List<Game>,
    listState: LazyListState,
    onOpen: (Game) -> Unit,
    onFavorite: (Game) -> Unit,
    modifier: Modifier = Modifier,
    showAlphabet: Boolean = false,
    sortColumn: LibraryListColumn = LibraryListColumn.TITLE,
    ascending: Boolean = true,
    onSort: (LibraryListColumn) -> Unit = {},
) {
    val colors = LocalRomMCartColors.current
    // The header lives inside the same weighted column as the list so their widths match exactly; the
    // header's trailing padding mirrors the list's 14dp scrollbar gutter, keeping columns aligned.
    Row(modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Column(Modifier.weight(1f).fillMaxHeight()) {
            Row(
                Modifier.fillMaxWidth().padding(start = Tokens.RowPad, end = Tokens.RowPad + 14.dp).padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Spacer(Modifier.width(COL_THUMB + 12.dp))
                HeaderCell("TITLE", Modifier.weight(1f), LibraryListColumn.TITLE, sortColumn, ascending, onSort)
                HeaderCell("PLATFORM", Modifier.width(COL_PLATFORM), LibraryListColumn.PLATFORM, sortColumn, ascending, onSort)
                HeaderCell("SIZE", Modifier.width(COL_SIZE), LibraryListColumn.SIZE, sortColumn, ascending, onSort)
                HeaderCell("ADDED", Modifier.width(COL_ADDED), LibraryListColumn.ADDED, sortColumn, ascending, onSort)
                HeaderCell("RELEASED", Modifier.width(COL_RELEASED), LibraryListColumn.RELEASED, sortColumn, ascending, onSort)
                HeaderCell("RATING", Modifier.width(COL_RATING), LibraryListColumn.RATING, sortColumn, ascending, onSort)
                HeaderCell("LANGUAGES", Modifier.width(COL_LANG), LibraryListColumn.LANGUAGES, sortColumn, ascending, onSort)
                HeaderCell("REGIONS", Modifier.width(COL_REGION), LibraryListColumn.REGIONS, sortColumn, ascending, onSort)
                Spacer(Modifier.width(COL_FAV))
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(colors.onFaint.copy(alpha = 0.2f)))
            Box(Modifier.weight(1f).fillMaxWidth()) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize().padding(end = 14.dp)
                        .dragScroll(listState, Orientation.Vertical),
                ) {
                    items(games, key = { it.id }) { game ->
                        LibraryListRow(app, game, onOpen, onFavorite)
                        Box(Modifier.fillMaxWidth().height(1.dp).background(colors.onFaint.copy(alpha = 0.08f)))
                    }
                }
                VerticalScrollbar(
                    adapter = rememberScrollbarAdapter(listState),
                    modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight(),
                )
            }
        }
        // Always reserve the bar's width so toggling it (e.g. switching sort column) never reflows the
        // table columns — only its contents appear/disappear.
        Box(Modifier.width(30.dp).fillMaxHeight()) {
            if (showAlphabet) AlphabetIndexBar(listState, games.map { it.sortTitle }, descending = !ascending)
        }
    }
}

@Composable
private fun HeaderCell(
    text: String,
    modifier: Modifier,
    column: LibraryListColumn,
    sortColumn: LibraryListColumn,
    ascending: Boolean,
    onSort: (LibraryListColumn) -> Unit,
) {
    val colors = LocalRomMCartColors.current
    val active = column == sortColumn
    Row(
        modifier.clickable { onSort(column) }.padding(end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text,
            color = if (active) colors.onBase else colors.onMuted,
            fontSize = Tokens.FontXs,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        if (active) {
            Icon(
                if (ascending) Icons.Filled.ArrowDropUp else Icons.Filled.ArrowDropDown,
                contentDescription = if (ascending) "Sorted ascending" else "Sorted descending",
                tint = colors.onBase,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

@Composable
private fun LibraryListRow(app: AppState, game: Game, onOpen: (Game) -> Unit, onFavorite: (Game) -> Unit) {
    val colors = LocalRomMCartColors.current
    val cover = rememberLocalPainter(game.coverPath)
    val platformIcon = rememberPlatformIconPainter(game.platformSlug)
    val platformName = remember(game.platformId) { app.platformById(game.platformId)?.displayName ?: game.platformSlug }
    Row(
        Modifier.fillMaxWidth()
            .hoverBackdrop((game.backgroundPath ?: game.coverPath)?.let { BackdropSource(coverPath = it) })
            .clickable { onOpen(game) }.padding(horizontal = Tokens.RowPad, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(COL_THUMB).clip(RoundedCornerShape(Tokens.RadiusChip)).background(colors.surfaceStrong),
            contentAlignment = Alignment.Center,
        ) {
            if (cover != null) {
                androidx.compose.foundation.Image(cover, contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(game.title, color = colors.onBase, fontSize = Tokens.FontMd, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (game.fileName.isNotBlank()) {
                Text(game.fileName, color = colors.onFaint, fontSize = Tokens.FontXs, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Row(Modifier.width(COL_PLATFORM).padding(end = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (platformIcon != null) {
                androidx.compose.foundation.Image(platformIcon, contentDescription = null, modifier = Modifier.size(20.dp), contentScale = ContentScale.Fit)
            }
            Text(platformName, color = colors.onMuted, fontSize = Tokens.FontSm, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Cell(game.fileSizeBytes?.let { formatBytes(it) } ?: "—", COL_SIZE)
        Cell(formatDate(game.addedAt), COL_ADDED)
        Cell(game.releaseYear?.toString() ?: "—", COL_RELEASED)
        Cell(game.rating?.let { "%.0f".format(it) } ?: "—", COL_RATING)
        Cell(game.languageList.take(2).joinToString(", ").ifBlank { "—" }, COL_LANG)
        Row(Modifier.width(COL_REGION), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            val regions = game.regionList
            if (regions.isEmpty()) Text("—", color = colors.onMuted, fontSize = Tokens.FontSm)
            else regions.take(2).forEach { ListPill(it) }
        }
        Box(Modifier.width(COL_FAV), contentAlignment = Alignment.Center) {
            Icon(
                if (game.isFavorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                contentDescription = "Favorite",
                tint = if (game.isFavorite) colors.favorite else colors.onMuted,
                modifier = Modifier.size(18.dp).clickable { onFavorite(game) },
            )
        }
    }
}

@Composable
private fun Cell(text: String, width: Dp) {
    Text(text, color = LocalRomMCartColors.current.onMuted, fontSize = Tokens.FontSm, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.width(width).padding(end = 8.dp))
}

@Composable
private fun ListPill(text: String) {
    val colors = LocalRomMCartColors.current
    Box(Modifier.clip(RoundedCornerShape(Tokens.RadiusPill)).background(colors.surface).padding(horizontal = 8.dp, vertical = 2.dp)) {
        Text(text, color = colors.onMuted, fontSize = Tokens.FontXs, maxLines = 1)
    }
}

private val DATE_FMT = DateTimeFormatter.ofPattern("MMM d, yyyy")
private fun formatDate(ms: Long): String =
    runCatching { Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalDate().format(DATE_FMT) }.getOrDefault("—")

private fun formatBytes(bytes: Long): String {
    if (bytes <= 0) return "—"
    val units = listOf("B", "KB", "MB", "GB")
    var value = bytes.toDouble(); var unit = 0
    while (value >= 1024 && unit < units.size - 1) { value /= 1024; unit++ }
    return "%.1f %s".format(value, units[unit])
}

/** Sortable columns of the list view. [ascendingByDefault] is the direction a first click applies. */
enum class LibraryListColumn(val ascendingByDefault: Boolean) {
    TITLE(true), PLATFORM(true), SIZE(false), ADDED(false),
    RELEASED(false), RATING(false), LANGUAGES(true), REGIONS(true),
}

data class ListSortState(
    val column: LibraryListColumn = LibraryListColumn.TITLE,
    val ascending: Boolean = true,
)

val ListSortStateSaver: Saver<ListSortState, Any> = listSaver(
    save = { listOf(it.column.name, it.ascending) },
    restore = { ListSortState(LibraryListColumn.valueOf(it[0] as String), it[1] as Boolean) },
)

/** Reorders games for the list view per [state], resolving platform display names via [platformName]. */
fun List<Game>.sortedForList(state: ListSortState, platformName: (Long) -> String): List<Game> {
    val cmp: Comparator<Game> = when (state.column) {
        LibraryListColumn.TITLE -> compareBy { it.sortTitle }
        LibraryListColumn.PLATFORM -> compareBy(String.CASE_INSENSITIVE_ORDER) { platformName(it.platformId) }
        LibraryListColumn.SIZE -> compareBy { it.fileSizeBytes ?: -1L }
        LibraryListColumn.ADDED -> compareBy { it.addedAt }
        LibraryListColumn.RELEASED -> compareBy { it.releaseYear ?: -1 }
        LibraryListColumn.RATING -> compareBy { it.rating ?: -1.0 }
        LibraryListColumn.LANGUAGES -> compareBy(String.CASE_INSENSITIVE_ORDER) { it.languageList.firstOrNull() ?: "" }
        LibraryListColumn.REGIONS -> compareBy(String.CASE_INSENSITIVE_ORDER) { it.regionList.firstOrNull() ?: "" }
    }
    return sortedWith(if (state.ascending) cmp else cmp.reversed())
}
