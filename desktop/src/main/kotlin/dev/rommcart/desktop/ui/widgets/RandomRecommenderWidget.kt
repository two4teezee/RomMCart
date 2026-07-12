package dev.rommcart.desktop.ui.widgets

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Casino
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.rommcart.core.model.Game
import dev.rommcart.desktop.app.AppState
import dev.rommcart.desktop.theme.BoxArtTile
import dev.rommcart.desktop.theme.Eyebrow
import dev.rommcart.desktop.theme.LocalRomMCartColors
import dev.rommcart.desktop.theme.Tokens
import dev.rommcart.desktop.theme.rememberLocalPainter
import dev.rommcart.desktop.ui.BackdropSource
import dev.rommcart.desktop.ui.hoverButton
import java.time.LocalDate
import java.time.ZoneId
import kotlin.random.Random

/**
 * A different random game to try each day: seeded by the calendar day so the pick is stable within a
 * day and rolls over the next. Shows box art + title + platform; clicking opens the game.
 */
object RandomRecommenderWidget : HomeWidget {
    override val id = "random-recommender"
    override val title = "Today's Random Pick"
    override val description = "A different random game to try each day."
    override val size = WidgetSize.U2

    @Composable
    override fun Content(app: AppState, modifier: Modifier) {
        val colors = LocalRomMCartColors.current
        val library by app.library.collectAsState()
        val pool = remember(library.allGames) { library.allGames.filter { !it.coverPath.isNullOrBlank() } }
        val daily = rememberDailyGame(library.allGames)
        // A session reroll overrides the daily pick; -1 = show today's default recommendation.
        var rerolledId by rememberSaveable { mutableStateOf(-1L) }
        val game = remember(pool, rerolledId, daily) { pool.firstOrNull { it.id == rerolledId } ?: daily }
        val cover = rememberLocalPainter(game?.coverPath)
        val platformName = game?.let { app.platformById(it.platformId)?.displayName ?: it.platformSlug }
        WidgetCard(
            modifier = modifier,
            onClick = game?.let { g -> { app.openGame(g.id) } },
            backdrop = game?.let { BackdropSource(coverPath = it.backgroundPath ?: it.coverPath) },
            containerColor = colors.panel.copy(alpha = 0.4f),
        ) {
            Row(Modifier.fillMaxSize().padding(10.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                BoxArtTile(
                    painter = cover,
                    title = game?.title ?: "",
                    focused = false,
                    modifier = Modifier.fillMaxHeight().aspectRatio(Tokens.BoxArtRatio),
                )
                Column(Modifier.weight(1f).fillMaxHeight()) {
                    Eyebrow("Today's Random Pick")
                    Spacer(Modifier.height(12.dp))
                    Text(
                        game?.title ?: "No games yet",
                        color = colors.onBase,
                        fontSize = Tokens.FontLg,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (platformName != null) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            platformName,
                            color = colors.onMuted,
                            fontSize = Tokens.FontSm,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            // Reroll to another random game — lower-right dice button.
            if (pool.size > 1) {
                Box(Modifier.align(Alignment.BottomEnd).padding(8.dp)) {
                    dev.rommcart.desktop.ui.Tooltip("Reroll") {
                        Box(
                            Modifier.size(28.dp).clip(CircleShape)
                                .background(colors.surface)
                                .border(1.dp, colors.onMuted.copy(alpha = 0.4f), CircleShape)
                                .hoverButton { rerolledId = pool.filter { it.id != game?.id }.randomOrNull()?.id ?: rerolledId },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Filled.Casino, contentDescription = "Recommend another game", tint = colors.onMuted, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }
        }
    }
}

/** Picks a stable-per-day random game (with cover art) from [games], seeded by the calendar day. */
@Composable
fun rememberDailyGame(games: List<Game>): Game? {
    val today = remember { LocalDate.now(ZoneId.systemDefault()).toEpochDay() }
    return remember(games, today) {
        val pool = games.filter { !it.coverPath.isNullOrBlank() }
        if (pool.isEmpty()) null else pool[Random(today).nextInt(pool.size)]
    }
}
