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
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.outlined.PushPin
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
import dev.rommcart.core.model.Collection
import dev.rommcart.core.model.CollectionType
import dev.rommcart.desktop.theme.LocalRomMCartColors
import dev.rommcart.desktop.theme.Tokens
import dev.rommcart.desktop.theme.rememberLocalPainter
import dev.rommcart.desktop.ui.AlphabetIndexBar
import dev.rommcart.desktop.ui.BackdropSource
import dev.rommcart.desktop.ui.dragScroll
import dev.rommcart.desktop.ui.hoverBackdrop
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val COL_THUMB = 40.dp
private val COL_GAMES = 90.dp
private val COL_TYPE = 110.dp
private val COL_ADDED = 120.dp
private val COL_PIN = 44.dp

/** Sortable columns of the collections list view. [ascendingByDefault] is the direction a first click applies. */
enum class CollectionListColumn(val ascendingByDefault: Boolean) {
    NAME(true), GAMES(false), TYPE(true), ADDED(false),
}

data class CollectionListSort(
    val column: CollectionListColumn = CollectionListColumn.NAME,
    val ascending: Boolean = true,
)

val CollectionListSortSaver: Saver<CollectionListSort, Any> = listSaver(
    save = { listOf(it.column.name, it.ascending) },
    restore = { CollectionListSort(CollectionListColumn.valueOf(it[0] as String), it[1] as Boolean) },
)

/** Reorders collections for the list view per [sort]; pinned collections always sort to the top. */
fun List<Collection>.sortedForList(sort: CollectionListSort): List<Collection> {
    val cmp: Comparator<Collection> = when (sort.column) {
        CollectionListColumn.NAME -> compareBy(String.CASE_INSENSITIVE_ORDER) { it.name }
        CollectionListColumn.GAMES -> compareBy { it.gameIds.size }
        CollectionListColumn.TYPE -> compareBy(String.CASE_INSENSITIVE_ORDER) { collectionTypeLabel(it.type) }
        CollectionListColumn.ADDED -> compareBy { it.addedAt }
    }
    val directional = if (sort.ascending) cmp else cmp.reversed()
    return sortedWith(compareByDescending<Collection> { it.isPinned }.then(directional))
}

fun collectionTypeLabel(type: CollectionType): String = when (type) {
    CollectionType.VIRTUAL -> "Auto"
    CollectionType.SMART -> "Smart"
    CollectionType.FAVORITE -> "Favorites"
    CollectionType.USER -> "Custom"
    CollectionType.GENRE -> "Genre"
    CollectionType.GAME_MODE -> "Game Mode"
    CollectionType.FRANCHISE -> "Series"
}

/** Table-style collections view (cover, name, game count, type, added date, pin). */
@Composable
fun CollectionListView(
    collections: List<Collection>,
    listState: LazyListState,
    onOpen: (Collection) -> Unit,
    onPin: (Collection) -> Unit,
    sortColumn: CollectionListColumn,
    ascending: Boolean,
    onSort: (CollectionListColumn) -> Unit,
    modifier: Modifier = Modifier,
    showAlphabet: Boolean = false,
) {
    val colors = LocalRomMCartColors.current
    Row(modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Column(Modifier.weight(1f).fillMaxHeight()) {
            Row(
                Modifier.fillMaxWidth().padding(start = Tokens.RowPad, end = Tokens.RowPad + 14.dp).padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Spacer(Modifier.width(COL_THUMB + 12.dp))
                HeaderCell("COLLECTION", Modifier.weight(1f), CollectionListColumn.NAME, sortColumn, ascending, onSort)
                HeaderCell("GAMES", Modifier.width(COL_GAMES), CollectionListColumn.GAMES, sortColumn, ascending, onSort)
                HeaderCell("TYPE", Modifier.width(COL_TYPE), CollectionListColumn.TYPE, sortColumn, ascending, onSort)
                HeaderCell("ADDED", Modifier.width(COL_ADDED), CollectionListColumn.ADDED, sortColumn, ascending, onSort)
                Spacer(Modifier.width(COL_PIN))
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(colors.onFaint.copy(alpha = 0.2f)))
            Box(Modifier.weight(1f).fillMaxWidth()) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize().padding(end = 14.dp)
                        .dragScroll(listState, Orientation.Vertical),
                ) {
                    items(collections, key = { "${it.type}-${it.id}" }) { col ->
                        CollectionListRow(col, onOpen, onPin)
                        Box(Modifier.fillMaxWidth().height(1.dp).background(colors.onFaint.copy(alpha = 0.08f)))
                    }
                }
                VerticalScrollbar(
                    adapter = rememberScrollbarAdapter(listState),
                    modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight(),
                )
            }
        }
        // Reserve the A–Z bar's width so toggling it doesn't reflow the columns.
        Box(Modifier.width(30.dp).fillMaxHeight()) {
            if (showAlphabet) AlphabetIndexBar(listState, collections.map { it.name }, descending = !ascending)
        }
    }
}

@Composable
private fun HeaderCell(
    text: String,
    modifier: Modifier,
    column: CollectionListColumn,
    sortColumn: CollectionListColumn,
    ascending: Boolean,
    onSort: (CollectionListColumn) -> Unit,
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
private fun CollectionListRow(col: Collection, onOpen: (Collection) -> Unit, onPin: (Collection) -> Unit) {
    val colors = LocalRomMCartColors.current
    val cover = rememberLocalPainter(col.coverPath)
    Row(
        Modifier.fillMaxWidth()
            .hoverBackdrop(col.coverPath?.let { BackdropSource(coverPath = it) })
            .clickable { onOpen(col) }.padding(horizontal = Tokens.RowPad, vertical = 8.dp),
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
            Text(col.name, color = colors.onBase, fontSize = Tokens.FontMd, maxLines = 1, overflow = TextOverflow.Ellipsis)
            col.description?.takeIf { it.isNotBlank() }?.let {
                Text(it, color = colors.onFaint, fontSize = Tokens.FontXs, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Cell("${col.gameIds.size}", COL_GAMES)
        Cell(collectionTypeLabel(col.type), COL_TYPE, color = colors.accent)
        Cell(formatDate(col.addedAt), COL_ADDED)
        Box(Modifier.width(COL_PIN), contentAlignment = Alignment.Center) {
            Icon(
                if (col.isPinned) Icons.Filled.PushPin else Icons.Outlined.PushPin,
                contentDescription = if (col.isPinned) "Unpin" else "Pin",
                tint = if (col.isPinned) colors.primary else colors.onMuted,
                modifier = Modifier.size(18.dp).clickable { onPin(col) },
            )
        }
    }
}

@Composable
private fun Cell(text: String, width: Dp, color: androidx.compose.ui.graphics.Color = LocalRomMCartColors.current.onMuted) {
    Text(text, color = color, fontSize = Tokens.FontSm, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.width(width).padding(end = 8.dp))
}

private val DATE_FMT = DateTimeFormatter.ofPattern("MMM d, yyyy")
private fun formatDate(ms: Long): String =
    runCatching { Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalDate().format(DATE_FMT) }.getOrDefault("—")
