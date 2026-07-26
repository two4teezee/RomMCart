package dev.rommcart.desktop.ui.widgets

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.rommcart.core.gaming.GamingHistoryEntry
import dev.rommcart.core.gaming.ThisDayInGamingService
import dev.rommcart.desktop.app.AppState
import dev.rommcart.desktop.theme.Eyebrow
import dev.rommcart.desktop.theme.LocalRomMCartColors
import dev.rommcart.desktop.theme.Tokens

/**
 * Home-screen widget listing games/events from MobyGames' "This Day in Gaming" feed. The feed is behind a
 * Cloudflare challenge that a non-browser client usually can't pass, so on a failed/empty fetch the widget
 * degrades to a prompt; clicking the card always opens the this-day page in the system browser (which can
 * load it). A 2U card so entry headlines have room to read.
 */
object TodayInGamingHistoryWidget : HomeWidget {
    override val id = "today-in-gaming-history"
    override val title = "Today In Gaming History"
    override val description = "Games and events from this day in gaming history, via MobyGames."
    override val size = WidgetSize.U2

    @Composable
    override fun Content(app: AppState, modifier: Modifier) {
        val colors = LocalRomMCartColors.current
        var state by remember { mutableStateOf<HistoryState>(HistoryState.Loading) }
        LaunchedEffect(Unit) {
            state = app.fetchGamingHistory().fold(
                onSuccess = { if (it.isEmpty()) HistoryState.Empty else HistoryState.Data(it) },
                onFailure = { HistoryState.Error },
            )
        }
        WidgetCard(
            modifier = modifier,
            onClick = { app.openUrl(ThisDayInGamingService.THIS_DAY_URL) },
            containerColor = colors.panel.copy(alpha = 0.4f),
        ) {
            Column(Modifier.fillMaxSize().padding(10.dp)) {
                Eyebrow("Today in Gaming History")
                Spacer(Modifier.height(6.dp))
                when (val s = state) {
                    HistoryState.Loading -> Message("Loading…")
                    HistoryState.Error -> Message("Couldn't load — click to view on MobyGames")
                    HistoryState.Empty -> Message("Nothing listed for today — click to view on MobyGames")
                    is HistoryState.Data -> Column(
                        Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        s.entries.forEach { EntryRow(it) }
                    }
                }
            }
        }
    }
}

/** A centered, muted status line filling the card body (loading / error / empty states). */
@Composable
private fun ColumnScope.Message(text: String) {
    val colors = LocalRomMCartColors.current
    Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.CenterStart) {
        Text(text, color = colors.onFaint, fontSize = Tokens.FontXs)
    }
}

/** One feed headline: a dot bullet and the entry title. */
@Composable
private fun EntryRow(entry: GamingHistoryEntry) {
    val colors = LocalRomMCartColors.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("•", color = colors.onFaint, fontSize = Tokens.FontSm)
        Spacer(Modifier.width(6.dp))
        Text(
            entry.title,
            color = colors.onBase,
            fontSize = Tokens.FontSm,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private sealed interface HistoryState {
    data object Loading : HistoryState
    data object Error : HistoryState
    data object Empty : HistoryState
    data class Data(val entries: List<GamingHistoryEntry>) : HistoryState
}
