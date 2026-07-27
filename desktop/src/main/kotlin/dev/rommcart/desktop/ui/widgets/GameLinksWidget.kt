package dev.rommcart.desktop.ui.widgets

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.TravelExplore
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.rommcart.core.model.Game
import dev.rommcart.desktop.app.AppState
import dev.rommcart.desktop.theme.Eyebrow
import dev.rommcart.desktop.theme.LocalRomMCartColors
import dev.rommcart.desktop.theme.Tokens
import dev.rommcart.desktop.ui.focusGlow
import dev.rommcart.desktop.ui.focusItem
import dev.rommcart.desktop.ui.highlightBorder
import dev.rommcart.desktop.ui.hoverHighlight
import dev.rommcart.desktop.ui.isHighlighted
import dev.rommcart.desktop.ui.isHovered
import dev.rommcart.desktop.ui.rememberInteraction

/**
 * Detailed-game-view widget with quick links to the game's GameFAQs, Wikipedia and MobyGames pages. RomM
 * carries no external website links in its metadata, so these are built as searches from the game title:
 * GameFAQs' and MobyGames' game searches, and Wikipedia's [Special:Search] with `go=Go` (which jumps
 * straight to the article on an exact title match, otherwise lands on the results page). Each link is a
 * button with the source icon above its name, and the buttons sit side by side across the widget.
 */
object GameLinksWidget : GameWidget {
    override val id = "game-links"
    override val title = "Game Links"
    override val description = "Quick links to the game's GameFAQs, Wikipedia and MobyGames pages."

    @Composable
    override fun Content(app: AppState, game: Game, modifier: Modifier) {
        val colors = LocalRomMCartColors.current
        val gamefaqs = remember(game.title) { gameFaqsSearchUrl(game.title) }
        val wikipedia = remember(game.title) { wikipediaSearchUrl(game.title) }
        val mobygames = remember(game.title) { mobyGamesSearchUrl(game.title) }
        WidgetCard(modifier = modifier, containerColor = colors.panel.copy(alpha = 0.4f)) {
            Column(Modifier.fillMaxSize().padding(10.dp)) {
                Eyebrow("Links")
                Spacer(Modifier.height(6.dp))
                Row(
                    Modifier.fillMaxWidth().weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    LinkButton(Icons.Filled.Description, "GameFAQs", Modifier.weight(1f)) { app.openUrl(gamefaqs) }
                    LinkButton(Icons.Filled.Public, "Wikipedia", Modifier.weight(1f)) { app.openUrl(wikipedia) }
                    LinkButton(Icons.Filled.TravelExplore, "MobyGames", Modifier.weight(1f)) { app.openUrl(mobygames) }
                }
            }
        }
    }
}

/** A single focusable/clickable link tile: source icon stacked above its name, filling its share of the row. */
@Composable
private fun RowScope.LinkButton(icon: ImageVector, label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val colors = LocalRomMCartColors.current
    val interaction = rememberInteraction()
    val focused = interaction.isHighlighted()
    val hovered = interaction.isHovered()
    val shape = RoundedCornerShape(Tokens.RadiusCard)
    Column(
        modifier.fillMaxHeight()
            .focusGlow(interaction, shape)
            .clip(shape)
            .background(if (focused) colors.surfaceStrong else colors.surface)
            .hoverHighlight(hovered && !focused)
            .highlightBorder(focused, shape, colors.outline)
            .focusItem(interaction, onConfirm = onClick)
            .padding(horizontal = 4.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(icon, null, tint = if (focused) colors.primary else colors.onMuted, modifier = Modifier.size(22.dp))
        Spacer(Modifier.height(6.dp))
        Text(
            label,
            color = colors.onBase,
            fontSize = Tokens.FontXs,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private fun urlEncode(s: String) = java.net.URLEncoder.encode(s, Charsets.UTF_8)

/** GameFAQs game search for [title] (GameFAQs exposes no stable per-game id in RomM's metadata). */
private fun gameFaqsSearchUrl(title: String) =
    "https://gamefaqs.gamespot.com/search?game=${urlEncode(title)}"

/** Wikipedia [Special:Search] with `go=Go`: jumps to the article on an exact match, else the results page. */
private fun wikipediaSearchUrl(title: String) =
    "https://en.wikipedia.org/wiki/Special:Search?go=Go&search=${urlEncode(title)}"

/** MobyGames game search for [title] (RomM's metadata carries no MobyGames link, only an id we don't sync). */
private fun mobyGamesSearchUrl(title: String) =
    "https://www.mobygames.com/search/?q=${urlEncode(title)}"
