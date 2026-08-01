package dev.rommcart.desktop.ui.widgets

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.VideogameAsset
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.rommcart.core.gaming.GamingHistoryEntry
import dev.rommcart.core.gaming.GamingHistoryMatcher
import dev.rommcart.core.gaming.ThisDayInGamingService
import dev.rommcart.core.model.Game
import dev.rommcart.desktop.app.AppState
import dev.rommcart.desktop.theme.Eyebrow
import dev.rommcart.desktop.theme.LocalRomMCartColors
import dev.rommcart.desktop.theme.Tokens
import dev.rommcart.desktop.ui.Tooltip
import dev.rommcart.desktop.ui.focusGlow
import dev.rommcart.desktop.ui.focusItem
import dev.rommcart.desktop.ui.highlightBorder
import dev.rommcart.desktop.ui.hoverHighlight
import dev.rommcart.desktop.ui.isHighlighted
import dev.rommcart.desktop.ui.isHovered
import dev.rommcart.desktop.ui.rememberInteraction

/**
 * Home-screen widget listing games released on today's calendar day, oldest first, sourced from Wikidata
 * (see [ThisDayInGamingService] for why not MobyGames/GameFAQs).
 *
 * Entries are matched against the synced library by [GamingHistoryMatcher], and the lower-right button
 * toggles between two views: **all** of today's releases, and only the ones **in your library**. A title
 * you own is drawn in the accent colour and is clickable in either view, opening that game; the rest are
 * plain text. Clicking the card itself opens a browsable this-day page. A 2U card so year + title have
 * room to read.
 */
object TodayInGamingHistoryWidget : HomeWidget {
    override val id = "today-in-gaming-history"
    override val title = "Today In Gaming History"
    override val description = "Games released on this day in history, via Wikidata."
    override val size = WidgetSize.U2

    /** Sticky view toggle: false = all of today's releases, true = only the ones in your library. */
    private const val TOGGLE_LIBRARY_ONLY = "library-only"

    @Composable
    override fun Content(app: AppState, modifier: Modifier) {
        val colors = LocalRomMCartColors.current
        var state by remember { mutableStateOf<HistoryState>(HistoryState.Loading) }
        val libraryOnly = toggleState(app, TOGGLE_LIBRARY_ONLY)
        LaunchedEffect(Unit) {
            state = app.fetchGamingHistory().fold(
                onSuccess = { if (it.isEmpty()) HistoryState.Empty else HistoryState.Data(it) },
                onFailure = { HistoryState.Error },
            )
        }
        val library by app.library.collectAsState()
        val entries = (state as? HistoryState.Data)?.entries.orEmpty()
        val matches = remember(entries, library.allGames) {
            GamingHistoryMatcher.match(entries, library.allGames)
        }
        val rows = remember(entries, matches, libraryOnly) { buildRows(entries, matches, libraryOnly) }
        // From the already-collected library state rather than AppState.platformById, which is a DB read
        // and would run once per row on every recomposition.
        val platformNames = remember(library.platforms) {
            library.platforms.associate { it.id to it.displayName }
        }

        // Hoisted so the card can drop its own highlight while the toggle button is hovered.
        val toggleInteraction = rememberInteraction()
        val toggleHovered = toggleInteraction.isHovered()

        WidgetCard(
            modifier = modifier,
            onClick = { app.openUrl(ThisDayInGamingService.THIS_DAY_URL) },
            containerColor = colors.panel.copy(alpha = 0.4f),
            suppressHighlight = toggleHovered,
        ) {
            Column(Modifier.fillMaxSize().padding(10.dp)) {
                Eyebrow(if (libraryOnly) "Today in History · In Library" else "Today in Gaming History")
                Spacer(Modifier.height(6.dp))
                when {
                    state is HistoryState.Loading -> Message("Loading…")
                    state is HistoryState.Error -> Message("Couldn't load — click to view in browser")
                    state is HistoryState.Empty -> Message("Nothing listed for today — click to view in browser")
                    rows.isEmpty() -> Message("None of today's releases are in your library")
                    else -> Column(
                        // Right inset keeps the longest row clear of the floating toggle button below.
                        Modifier.fillMaxWidth().weight(1f).padding(end = 26.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        rows.forEach { row ->
                            EntryRow(
                                row = row,
                                platformName = row.game?.let {
                                    platformNames[it.platformId] ?: it.platformSlug
                                },
                                showPlatform = libraryOnly,
                                // Only rows you own are actionable. Making every row focusable would put
                                // ~100 gamepad stops inside one small widget for little gain; the accent
                                // colour already marks which rows the library view will keep.
                                onClick = row.game?.let { game -> { app.openGame(game.id) } },
                            )
                        }
                    }
                }
            }
            if (state is HistoryState.Data) {
                Box(Modifier.align(Alignment.BottomEnd).padding(6.dp)) {
                    WidgetIconButton(
                        icon = if (libraryOnly) Icons.Filled.Public else Icons.Filled.VideogameAsset,
                        tooltip = if (libraryOnly) {
                            "Showing games in your library — switch to all of today's releases"
                        } else {
                            "Showing all of today's releases — switch to games in your library"
                        },
                        size = 24.dp,
                        iconSize = 14.dp,
                        interactionSource = toggleInteraction,
                    ) { setToggle(app, TOGGLE_LIBRARY_ONLY, !libraryOnly) }
                }
            }
        }
    }
}

/**
 * One line of the list: a history entry, and the library game it opens — null when you don't own it, which
 * also makes the row non-interactive.
 */
private data class HistoryRow(val entry: GamingHistoryEntry, val game: Game?)

/**
 * The rows for the current view. The two views differ in more than a filter: showing **all** releases lists
 * one row per entry (collapsing an entry you own on several platforms into a single line, which opens the
 * first), while the **library** view lists one row per matched game, so a title you own twice is offered
 * once per platform and each row opens the right one.
 */
private fun buildRows(
    entries: List<GamingHistoryEntry>,
    matches: Map<GamingHistoryEntry, List<Game>>,
    libraryOnly: Boolean,
): List<HistoryRow> = if (libraryOnly) {
    entries.flatMap { entry -> matches[entry].orEmpty().map { HistoryRow(entry, it) } }
} else {
    entries.map { entry -> HistoryRow(entry, matches[entry]?.firstOrNull()) }
}

/** A centered, muted status line filling the card body (loading / error / empty / no-matches states). */
@Composable
private fun ColumnScope.Message(text: String) {
    val colors = LocalRomMCartColors.current
    Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.CenterStart) {
        Text(text, color = colors.onFaint, fontSize = Tokens.FontXs)
    }
}

/**
 * One release: the year in a fixed-width gutter so titles line up, then the title, then (in the library
 * view, where one entry can appear once per platform) the platform that disambiguates the row. A title you
 * own is drawn in the accent colour so the two kinds of row are tellable apart at a glance. Titles are
 * routinely too long for a 2U card, so the tooltip carries the full text.
 *
 * A null [onClick] renders the row as plain, non-focusable text — that's every row you don't own.
 */
@Composable
private fun EntryRow(
    row: HistoryRow,
    platformName: String?,
    showPlatform: Boolean,
    onClick: (() -> Unit)?,
) {
    val colors = LocalRomMCartColors.current
    val interaction = rememberInteraction()
    val focused = onClick != null && interaction.isHighlighted()
    val hovered = onClick != null && interaction.isHovered()
    val shape = RoundedCornerShape(Tokens.RadiusSm)
    val owned = row.game != null
    val tooltip = if (owned) {
        listOfNotNull(row.entry.title, platformName).joinToString(" · ") + " — open in library"
    } else {
        row.entry.detail
    }
    Tooltip(tooltip) {
        Row(
            // Same order as WidgetCard/LinkButton: the hover veil layers over the background, not under it.
            Modifier.fillMaxWidth()
                .focusGlow(interaction, shape)
                .clip(shape)
                .then(if (focused) Modifier.background(colors.surface) else Modifier)
                .hoverHighlight(hovered && !focused)
                .highlightBorder(focused, shape, colors.outline)
                .then(if (onClick != null) Modifier.focusItem(interaction, onConfirm = onClick) else Modifier)
                // Vertical inset keeps the title off the highlight border when a row is focused/hovered.
                .padding(horizontal = 2.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                row.entry.year.toString(),
                color = colors.onFaint,
                fontSize = Tokens.FontSm,
                maxLines = 1,
                softWrap = false,
                // Wide enough for four wide digits: the system font is proportional, so "2008" is
                // noticeably wider than "1984" (a narrow '1'), and a snug gutter clips only the 2000s.
                modifier = Modifier.width(38.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                row.entry.title,
                color = if (owned) colors.primary else colors.onBase,
                fontSize = Tokens.FontSm,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            if (showPlatform && platformName != null) {
                Spacer(Modifier.width(6.dp))
                Text(
                    platformName,
                    color = colors.onFaint,
                    fontSize = Tokens.FontXs,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 82.dp),
                )
            }
        }
    }
}

private sealed interface HistoryState {
    data object Loading : HistoryState
    data object Error : HistoryState
    data object Empty : HistoryState
    data class Data(val entries: List<GamingHistoryEntry>) : HistoryState
}
