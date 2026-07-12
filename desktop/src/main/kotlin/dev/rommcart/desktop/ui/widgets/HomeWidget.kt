package dev.rommcart.desktop.ui.widgets

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import dev.rommcart.desktop.app.AppState
import dev.rommcart.desktop.theme.LocalRomMCartColors
import dev.rommcart.desktop.theme.Tokens
import dev.rommcart.desktop.ui.BackdropSource
import dev.rommcart.desktop.ui.focusItem
import dev.rommcart.desktop.ui.hoverBackdrop
import dev.rommcart.desktop.ui.hoverHighlight
import dev.rommcart.desktop.ui.isFocused
import dev.rommcart.desktop.ui.isHovered
import dev.rommcart.desktop.ui.rememberInteraction

/** Widget footprint. 1U = the width of one box-art cover; all widgets are one box-art tall. */
enum class WidgetSize(val units: Int) { U1(1), U2(2), U3(3) }

/**
 * Sizing so widgets line up with the box-art rows below. [WidgetUnit] is the box-art slot pitch
 * (matches [GameCard]'s 150dp = 138dp of art + a 12dp inter-cover gap). A widget spans N box-arts
 * plus the N-1 gaps between them, so its width is `WidgetUnit * units - WidgetGap`. Height is half a
 * cover so widgets stay compact.
 */
val WidgetUnit = 150.dp
val WidgetGap = 12.dp
val WidgetHeight = 112.5.dp

/** Width of a widget of [size]: N box-arts + (N-1) gaps. */
fun widgetWidth(size: WidgetSize) = WidgetUnit * size.units - WidgetGap

/**
 * A self-contained Home-screen widget. To add one: create a file with `object MyWidget : HomeWidget`
 * and register it in [AllWidgets] — it then appears as a Settings › Widgets toggle and, when enabled,
 * on the Home screen. [Content] renders into a slot sized [size].units × 1 box-art.
 */
interface HomeWidget {
    val id: String            // stable persistence key (stored in AppSettings.enabledWidgetIds)
    val title: String         // shown in Settings › Widgets
    val description: String   // shown in Settings › Widgets
    val size: WidgetSize
    @Composable fun Content(app: AppState, modifier: Modifier)
    // Future per-widget config hook (not yet wired to persistence): @Composable fun Config(app: AppState) {}
}

/** Every known widget. Registering here is all it takes to surface a new widget. */
val AllWidgets: List<HomeWidget> = listOf(RandomRecommenderWidget, LocalFilesWidget, LatestAchievementWidget)

/**
 * Standard widget frame: a translucent glass card that (optionally) is clickable + gamepad/keyboard
 * focusable and feeds the window backdrop on hover — the common case widgets build on. Mirrors
 * [dev.rommcart.desktop.theme.GlassPanel] but layers the subtle hover veil inside the rounded corners.
 */
@Composable
fun WidgetCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    backdrop: BackdropSource? = null,
    containerColor: Color? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val colors = LocalRomMCartColors.current
    val interaction = rememberInteraction()
    val focused = interaction.isFocused()
    val hovered = interaction.isHovered()
    val shape = RoundedCornerShape(Tokens.RadiusCard)
    Box(
        modifier
            .then(if (backdrop != null) Modifier.hoverBackdrop(backdrop) else Modifier)
            .clip(shape)
            .background(containerColor ?: colors.panel)
            .hoverHighlight(hovered && !focused)
            .border(1.dp, colors.panelBorder, shape)
            .then(if (onClick != null) Modifier.focusItem(interaction, onConfirm = onClick) else Modifier),
        content = content,
    )
}

/** The Home-screen widget strip: renders the enabled widgets, wrapping to new lines when narrow. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WidgetRow(app: AppState) {
    val settings by app.settingsFlow.collectAsState()
    val active = remember(settings.enabledWidgetIds) { AllWidgets.filter { it.id in settings.enabledWidgetIds } }
    if (active.isEmpty()) return
    FlowRow(
        Modifier.fillMaxWidth().padding(start = Tokens.RowPad, end = Tokens.RowPad, bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(WidgetGap),
        verticalArrangement = Arrangement.spacedBy(WidgetGap),
    ) {
        active.forEach { w ->
            Box(Modifier.width(widgetWidth(w.size)).height(WidgetHeight)) {
                w.Content(app, Modifier.matchParentSize())
            }
        }
    }
}
