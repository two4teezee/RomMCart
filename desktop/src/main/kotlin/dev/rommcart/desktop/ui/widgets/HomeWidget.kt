package dev.rommcart.desktop.ui.widgets

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.rommcart.desktop.app.AppState
import dev.rommcart.desktop.theme.LocalRomMCartColors
import dev.rommcart.desktop.theme.Tokens
import dev.rommcart.desktop.ui.BackdropSource
import dev.rommcart.desktop.ui.Tooltip
import dev.rommcart.desktop.ui.focusGlow
import dev.rommcart.desktop.ui.focusItem
import dev.rommcart.desktop.ui.highlightBorder
import dev.rommcart.desktop.ui.hoverBackdrop
import dev.rommcart.desktop.ui.hoverHighlight
import dev.rommcart.desktop.ui.isHighlighted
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
val AllWidgets: List<HomeWidget> = listOf(RandomRecommenderWidget, LocalFilesWidget, ServerStorageWidget, LatestAchievementWidget, TodayInGamingHistoryWidget)

/**
 * A widget view toggle that survives a restart, stored in `AppSettings.widgetToggles` under
 * "<widget id>.[name]" — so each widget's keys are namespaced and can't collide. Returns [default] until
 * the user has flipped it. Pair with [setToggle]; the two are separate because the value is read from the
 * settings flow (which drives recomposition) rather than held in local state.
 */
@Composable
fun HomeWidget.toggleState(app: AppState, name: String, default: Boolean = false): Boolean {
    val settings by app.settingsFlow.collectAsState()
    return settings.widgetToggles["$id.$name"] ?: default
}

/** Persists a new value for the [toggleState] named [name] on this widget. */
fun HomeWidget.setToggle(app: AppState, name: String, value: Boolean) {
    app.settings.update { it.copy(widgetToggles = it.widgetToggles + ("$id.$name" to value)) }
}

/**
 * [AllWidgets] arranged by the user's saved [order] (a list of widget ids): listed ids first in their
 * saved order, then any widget not yet in the list in its registration order. Shared by the Home strip
 * and the Settings reorder list so both agree on order.
 */
fun orderedWidgets(order: List<String>): List<HomeWidget> {
    val byId = AllWidgets.associateBy { it.id }
    val listed = order.mapNotNull { byId[it] }
    return listed + AllWidgets.filter { it.id !in order }
}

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
    // While an inset button (e.g. a widget's reroll/refresh) is hovered, suppress the card's own
    // highlight so the button is the sole highlighted target — not the whole widget frame.
    suppressHighlight: Boolean = false,
    content: @Composable BoxScope.() -> Unit,
) {
    val colors = LocalRomMCartColors.current
    val interaction = rememberInteraction()
    val focused = interaction.isHighlighted() && !suppressHighlight
    val hovered = interaction.isHovered() && !suppressHighlight
    val shape = RoundedCornerShape(Tokens.RadiusCard)
    Box(
        modifier
            .then(if (onClick != null && !suppressHighlight) Modifier.focusGlow(interaction, shape) else Modifier)
            .then(if (backdrop != null) Modifier.hoverBackdrop(backdrop) else Modifier)
            .clip(shape)
            .background(containerColor ?: colors.panel)
            .hoverHighlight(hovered && !focused)
            .highlightBorder(focused, shape, colors.panelBorder)
            .then(if (onClick != null) Modifier.focusItem(interaction, onConfirm = onClick) else Modifier),
        content = content,
    )
}

/**
 * Small circular icon button for widget insets (reroll, refresh, open-folder…). Controller/keyboard
 * focusable, with the shared border+glow highlight and a subtle mouse-hover veil — the same treatment
 * as other buttons. Pass an [interactionSource] to observe its hover (e.g. to suppress the parent card's
 * highlight while this button is hovered).
 */
@Composable
fun WidgetIconButton(
    icon: ImageVector,
    tooltip: String,
    modifier: Modifier = Modifier,
    size: Dp = 28.dp,
    iconSize: Dp = 16.dp,
    interactionSource: MutableInteractionSource = rememberInteraction(),
    onClick: () -> Unit,
) {
    val colors = LocalRomMCartColors.current
    val focused = interactionSource.isHighlighted()
    val hovered = interactionSource.isHovered()
    Tooltip(tooltip) {
        Box(
            modifier.size(size)
                .focusGlow(interactionSource, CircleShape)
                .clip(CircleShape)
                .background(if (focused) colors.surfaceStrong else colors.surface)
                .hoverHighlight(hovered && !focused)
                .highlightBorder(focused, CircleShape, colors.outline)
                .focusItem(interactionSource, onConfirm = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = tooltip, tint = if (focused) colors.primary else colors.onMuted, modifier = Modifier.size(iconSize))
        }
    }
}

/** The Home-screen widget strip: renders the enabled widgets, wrapping to new lines when narrow. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WidgetRow(app: AppState) {
    val settings by app.settingsFlow.collectAsState()
    val active = remember(settings.enabledWidgetIds, settings.widgetOrder) {
        orderedWidgets(settings.widgetOrder).filter { it.id in settings.enabledWidgetIds }
    }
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

/**
 * A label with a right-aligned value, shared by the storage widgets ([LocalFilesWidget],
 * [ServerStorageWidget]).
 */
@Composable
fun StatLine(label: String, value: String) {
    val colors = LocalRomMCartColors.current
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            label,
            color = colors.onBase,
            fontWeight = FontWeight.Bold,
            fontSize = Tokens.FontXs,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Text(value, color = colors.onMuted, fontSize = Tokens.FontXs, maxLines = 1)
    }
}

/** Byte-size variant: a null [bytes] renders as "…" while a size is still being computed. */
@Composable
fun StatLine(label: String, bytes: Long?) = StatLine(label, formatBytes(bytes))

/** Human-readable byte size (B / KB / MB / GB / TB); a null value renders as "…". */
fun formatBytes(bytes: Long?): String {
    if (bytes == null) return "…"
    if (bytes <= 0) return "0 B"
    val units = listOf("B", "KB", "MB", "GB", "TB")
    var value = bytes.toDouble(); var unit = 0
    while (value >= 1024 && unit < units.lastIndex) { value /= 1024; unit++ }
    return if (unit == 0) "$bytes B" else "%.1f %s".format(value, units[unit])
}
