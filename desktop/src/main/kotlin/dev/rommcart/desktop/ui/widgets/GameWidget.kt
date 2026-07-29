package dev.rommcart.desktop.ui.widgets

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import dev.rommcart.core.model.Game
import dev.rommcart.desktop.app.AppState

/**
 * A widget for the Detailed Game View. Unlike [HomeWidget], a game widget renders in the context of one
 * specific [Game] and has a fixed footprint: it fills the width of the box-art column it sits in and is
 * one Home-screen widget tall ([WidgetHeight]). To add one: create `object MyWidget : GameWidget` and
 * register it in [AllGameWidgets] — it then appears as a Settings › Widgets toggle and, when enabled, on
 * every game's detail screen.
 */
interface GameWidget {
    val id: String            // stable persistence key (stored in AppSettings.enabledGameWidgetIds)
    val title: String         // shown in Settings › Widgets
    val description: String   // shown in Settings › Widgets
    @Composable fun Content(app: AppState, game: Game, modifier: Modifier)
}

/** Every known game widget. Registering here is all it takes to surface a new one. */
val AllGameWidgets: List<GameWidget> = listOf(GameLinksWidget, RelatedGamesWidget)

/**
 * [AllGameWidgets] arranged by the user's saved [order] (a list of widget ids): listed ids first in their
 * saved order, then any not-yet-listed widget in registration order. Shared by the detail view and the
 * Settings reorder list.
 */
fun orderedGameWidgets(order: List<String>): List<GameWidget> {
    val byId = AllGameWidgets.associateBy { it.id }
    val listed = order.mapNotNull { byId[it] }
    return listed + AllGameWidgets.filter { it.id !in order }
}

/**
 * The Detailed Game View widget stack: renders the enabled game widgets stacked in a column, each sized
 * to the box-art column width by [WidgetHeight]. Emits nothing (not even the surrounding padding) when no
 * game widgets are enabled.
 */
@Composable
fun GameWidgetColumn(app: AppState, game: Game, modifier: Modifier = Modifier) {
    val settings by app.settingsFlow.collectAsState()
    val active = remember(settings.enabledGameWidgetIds, settings.gameWidgetOrder) {
        orderedGameWidgets(settings.gameWidgetOrder).filter { it.id in settings.enabledGameWidgetIds }
    }
    if (active.isEmpty()) return
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(WidgetGap)) {
        active.forEach { w ->
            Box(Modifier.fillMaxWidth().height(WidgetHeight)) {
                w.Content(app, game, Modifier.matchParentSize())
            }
        }
    }
}
