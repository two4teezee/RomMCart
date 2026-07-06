package dev.argosy.desktop.ui

import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.argosy.desktop.theme.LocalArgosyColors
import dev.argosy.desktop.theme.Tokens
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** The fast-scroll index bucket for a sort key: its uppercase leading letter, or "0" for non-letters. */
fun indexLetterOf(sortKey: String): String {
    val c = sortKey.trimStart().firstOrNull()?.uppercaseChar() ?: '#'
    return if (c in 'A'..'Z') c.toString() else "0"
}

/**
 * A [LazyVerticalGrid] with a scrollbar and (when [showAlphabet]) an A–Z fast-scroll index built
 * dynamically from the items' [sortKeys] (aligned 1:1 with the grid items, which must be sorted for
 * the index to be meaningful). Tapping a letter jumps to the first matching item.
 */
@Composable
fun IndexedGrid(
    gridState: LazyGridState,
    sortKeys: List<String>,
    columns: GridCells,
    modifier: Modifier = Modifier,
    showAlphabet: Boolean = true,
    contentPadding: PaddingValues = PaddingValues(bottom = 48.dp),
    content: LazyGridScope.() -> Unit,
) {
    // Buffer between the scrollbar and the letter column.
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.weight(1f).fillMaxHeight()) {
            LazyVerticalGrid(
                columns = columns,
                state = gridState,
                modifier = Modifier.fillMaxSize().padding(end = 14.dp),
                contentPadding = contentPadding,
                content = content,
            )
            VerticalScrollbar(
                adapter = rememberScrollbarAdapter(gridState),
                modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight(),
            )
        }
        if (showAlphabet) AlphabetIndexBar(gridState, sortKeys)
    }
}

@Composable
private fun AlphabetIndexBar(gridState: LazyGridState, sortKeys: List<String>) {
    val colors = LocalArgosyColors.current
    val scope = rememberCoroutineScope()
    // Only the letters actually present, ordered ("0" first, then A–Z), plus each letter's first index.
    val letters = remember(sortKeys) { sortKeys.map { indexLetterOf(it) }.distinct().sorted() }
    val firstIndexByLetter = remember(sortKeys) {
        HashMap<String, Int>().apply { sortKeys.forEachIndexed { i, k -> putIfAbsent(indexLetterOf(k), i) } }
    }
    if (letters.size <= 1) return
    // Highlight the letter whose section begins in the top visible row. A multi-column grid row can
    // straddle two letters (a letter's first item often sits mid-row after the previous letter), and
    // short (filtered) sections may not reach the viewport center — so neither firstVisibleItemIndex
    // nor the center item is reliable. Detecting the section-start in the top row is: scroll to B and
    // B's first game lands in the top row → B highlights, regardless of how many games B has.
    val derived by remember(sortKeys) {
        derivedStateOf {
            val visible = gridState.layoutInfo.visibleItemsInfo
            if (visible.isEmpty()) return@derivedStateOf null
            val topY = visible.first().offset.y
            val topRow = visible.filter { it.offset.y == topY }
            val starter = topRow.firstOrNull { item ->
                val letter = sortKeys.getOrNull(item.index)?.let { indexLetterOf(it) }
                letter != null && firstIndexByLetter[letter] == item.index
            } ?: topRow.first()
            sortKeys.getOrNull(starter.index)?.let { indexLetterOf(it) }
        }
    }

    // Tapping a letter pins it as the highlight. Near the end of the list the grid can't scroll a
    // sparse letter all the way to the top row (it clamps against the bottom), so the top-row
    // detection alone would light up an earlier letter. The pin guarantees the tapped letter shows;
    // it's released once the user scrolls to a different section themselves.
    var pinned by remember(sortKeys) { mutableStateOf<String?>(null) }
    var clickId by remember(sortKeys) { mutableStateOf(0) }
    LaunchedEffect(clickId) {
        if (pinned == null) return@LaunchedEffect
        // Wait for the tap-triggered scroll to settle (capped, in case it doesn't move).
        withTimeoutOrNull(1500) {
            snapshotFlow { gridState.isScrollInProgress }.first { it }
            snapshotFlow { gridState.isScrollInProgress }.first { !it }
        }
        val settled = derived
        snapshotFlow { derived }.first { it != settled }
        pinned = null
    }
    val current = pinned ?: derived

    Column(
        Modifier.fillMaxHeight().width(30.dp).padding(end = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        letters.forEach { letter ->
            val active = letter == current
            Box(
                Modifier.weight(1f).fillMaxWidth().clickable {
                    val idx = firstIndexByLetter[letter] ?: return@clickable
                    pinned = letter
                    clickId++
                    scope.launch { gridState.animateScrollToItem(idx) }
                },
                contentAlignment = Alignment.Center,
            ) {
                if (active) {
                    Box(
                        Modifier.align(Alignment.CenterStart).width(2.5.dp).height(14.dp)
                            .clip(RoundedCornerShape(2.dp)).background(colors.primary),
                    )
                }
                Text(
                    letter,
                    color = if (active) colors.onBase else colors.onMuted,
                    fontSize = Tokens.FontXs,
                    fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                )
            }
        }
    }
}
