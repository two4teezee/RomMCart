package dev.rommcart.desktop.ui.widgets

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.rommcart.core.model.Achievement
import dev.rommcart.core.model.Game
import dev.rommcart.desktop.app.AppState
import dev.rommcart.desktop.theme.Eyebrow
import dev.rommcart.desktop.theme.LocalRomMCartColors
import dev.rommcart.desktop.theme.Tokens
import dev.rommcart.desktop.theme.rememberLocalPainter
import dev.rommcart.desktop.ui.BackdropSource
import dev.rommcart.desktop.ui.hoverButton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Shows the most recently earned RetroAchievement: its badge and name, plus the game it belongs to.
 * Clicking opens that game. Off by default (opt in via Settings › Widgets).
 */
object LatestAchievementWidget : HomeWidget {
    override val id = "latest-achievement"
    override val title = "Latest Achievement"
    override val description = "Your most recently earned achievement, with a link back to the game."
    override val size = WidgetSize.U2

    @Composable
    override fun Content(app: AppState, modifier: Modifier) {
        val colors = LocalRomMCartColors.current
        val library by app.library.collectAsState()

        var achievement by remember { mutableStateOf<Achievement?>(null) }
        var game by remember { mutableStateOf<Game?>(null) }
        var refreshKey by remember { mutableStateOf(0) }
        // Achievements aren't part of the reactive library flow, so read the latest off-thread.
        // Re-run when the library changes (e.g. after a sync earns new achievements) or on manual refresh.
        androidx.compose.runtime.LaunchedEffect(library.allGames.size, refreshKey) {
            val latest = withContext(Dispatchers.IO) { app.achievementService.latestEarned() }
            achievement = latest
            game = latest?.let { app.gameById(it.gameId) }
        }

        val badge = rememberLocalPainter(achievement?.badgePath)
        WidgetCard(
            modifier = modifier,
            onClick = game?.let { g -> { app.openGame(g.id) } },
            backdrop = game?.let { BackdropSource(coverPath = it.backgroundPath ?: it.coverPath) },
            containerColor = colors.panel.copy(alpha = 0.4f),
        ) {
            Column(Modifier.fillMaxSize().padding(10.dp)) {
                Eyebrow("Latest Achievement")
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(
                        Modifier.width(40.dp).aspectRatio(1f).clip(RoundedCornerShape(8.dp)).background(colors.surfaceStrong),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (badge != null) {
                            Image(badge, contentDescription = null, modifier = Modifier.fillMaxSize())
                        } else {
                            Icon(Icons.Filled.EmojiEvents, contentDescription = null, tint = colors.onMuted, modifier = Modifier.width(20.dp).aspectRatio(1f))
                        }
                    }
                    Column(Modifier.weight(1f)) {
                        Text(
                            achievement?.title ?: "No achievements yet",
                            color = colors.onBase,
                            fontSize = Tokens.FontSm,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        achievement?.description?.let {
                            Text(
                                it,
                                color = colors.onFaint,
                                fontSize = Tokens.FontXs,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        game?.let {
                            Text(
                                it.title,
                                color = colors.onMuted,
                                fontSize = Tokens.FontXs,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
            // Re-read the latest achievement — lower-right refresh button.
            Box(Modifier.align(Alignment.BottomEnd).padding(8.dp)) {
                dev.rommcart.desktop.ui.Tooltip("Refresh") {
                    Box(
                        Modifier.width(28.dp).aspectRatio(1f).clip(CircleShape)
                            .background(colors.surface)
                            .border(1.dp, colors.onMuted.copy(alpha = 0.4f), CircleShape)
                            .hoverButton { refreshKey++ },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Filled.Refresh, contentDescription = "Refresh", tint = colors.onMuted, modifier = Modifier.width(16.dp).aspectRatio(1f))
                    }
                }
            }
        }
    }
}
