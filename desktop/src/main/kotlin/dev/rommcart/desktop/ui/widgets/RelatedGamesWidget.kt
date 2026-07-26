package dev.rommcart.desktop.ui.widgets

import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.rommcart.core.model.Game
import dev.rommcart.desktop.app.AppState
import dev.rommcart.desktop.theme.BoxArtTile
import dev.rommcart.desktop.theme.Eyebrow
import dev.rommcart.desktop.theme.LocalRomMCartColors
import dev.rommcart.desktop.theme.Tokens
import dev.rommcart.desktop.theme.rememberLocalPainter
import dev.rommcart.desktop.ui.focusItem
import dev.rommcart.desktop.ui.isHighlighted
import dev.rommcart.desktop.ui.isHovered
import dev.rommcart.desktop.ui.rememberInteraction

/**
 * Detailed-game-view widget showing box art of games in the user's library related to the current one.
 * "Related" is derived from the local library (no network) the way Argosy does it: games sharing an IGDB
 * series/collection, then a franchise, and — if that yields too few — same-genre games from a nearby
 * release year. Covers only (no titles); the strip scrolls horizontally when the list is long, and each
 * cover opens that game (browsing the related set as its siblings).
 */
object RelatedGamesWidget : GameWidget {
    override val id = "related-games"
    override val title = "Related Games"
    override val description = "Box art of similar games in your library, by series, franchise, and genre."

    @Composable
    override fun Content(app: AppState, game: Game, modifier: Modifier) {
        val colors = LocalRomMCartColors.current
        val library by app.library.collectAsState()
        val related = remember(library.allGames, game.id) { relatedGames(game, library.allGames) }
        WidgetCard(modifier = modifier, containerColor = colors.panel.copy(alpha = 0.4f)) {
            Column(Modifier.fillMaxSize().padding(10.dp)) {
                Eyebrow("Related Games")
                Spacer(Modifier.height(6.dp))
                if (related.isEmpty()) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.CenterStart) {
                        Text("No related games in your library.", color = colors.onFaint, fontSize = Tokens.FontXs)
                    }
                } else {
                    Row(
                        Modifier.fillMaxWidth().weight(1f).horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        related.forEach { g -> RelatedCover(app, g) }
                    }
                }
            }
        }
    }
}

/**
 * A single focusable/clickable cover in the related strip. Opens the game with no browse list, so its
 * Previous/Next Game arrows are inactive — a related game isn't part of an ordered list to step through.
 */
@Composable
private fun RelatedCover(app: AppState, game: Game) {
    val painter = rememberLocalPainter(game.coverPath)
    val interaction = rememberInteraction()
    BoxArtTile(
        painter = painter,
        title = game.title,
        focused = interaction.isHighlighted(),
        hovered = interaction.isHovered(),
        interactionSource = interaction,
        modifier = Modifier.fillMaxHeight().aspectRatio(Tokens.BoxArtRatio)
            .focusItem(interaction, onConfirm = { app.openGame(game.id) }),
    )
}

// Mirrors Argosy's GetRelatedGamesUseCase: prefer shared IGDB series/collection, then franchise, then
// (only if still sparse) same-genre games within a few years — all resolved against the local library.
private const val MIN_RESULTS = 5
private const val MAX_RESULTS = 15
private const val PER_QUERY_LIMIT = 15
private const val YEAR_WINDOW = 3

/** Games in [all] related to [game], with cached cover art, ranked by the series → franchise → genre passes. */
private fun relatedGames(game: Game, all: List<Game>): List<Game> {
    val pool = all.filter { it.id != game.id && !it.coverPath.isNullOrBlank() }
    val result = LinkedHashMap<Long, Game>()

    fun collect(tokens: List<String>, tokensOf: (Game) -> List<String>, extra: (Game) -> Boolean = { true }) {
        tokens.forEach { token ->
            pool.asSequence()
                .filter { token in tokensOf(it) && extra(it) }
                .take(PER_QUERY_LIMIT)
                .forEach { result.putIfAbsent(it.id, it) }
        }
    }

    collect(game.collectionList, tokensOf = { it.collectionList })
    collect(game.franchiseList, tokensOf = { it.franchiseList })

    val year = game.releaseYear
    if (result.size < MIN_RESULTS && year != null) {
        val window = (year - YEAR_WINDOW)..(year + YEAR_WINDOW)
        collect(game.genreList, tokensOf = { it.genreList }, extra = { g -> g.releaseYear?.let { it in window } == true })
    }

    return result.values.take(MAX_RESULTS)
}
