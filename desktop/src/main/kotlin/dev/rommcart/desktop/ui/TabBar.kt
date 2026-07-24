package dev.rommcart.desktop.ui

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.rommcart.desktop.theme.LocalRomMCartColors
import dev.rommcart.desktop.theme.Tokens

/**
 * The app's standard tab strip: a full-width hairline with a single accent underline that slides and
 * resizes beneath the selected tab. Shared by the platform-detail view and the Platforms / Collections
 * screens so they all read identically. [tabs] is an ordered list of (key, label) pairs.
 */
@Composable
fun <T> UnderlineTabBar(
    tabs: List<Pair<T, String>>,
    selected: T,
    modifier: Modifier = Modifier,
    onSelect: (T) -> Unit,
) {
    val colors = LocalRomMCartColors.current
    val tabBounds = remember { mutableStateMapOf<T, Pair<Dp, Dp>>() }
    var barCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    Box(modifier.fillMaxWidth().onGloballyPositioned { barCoords = it }) {
        // Full-width hairline under all the titles.
        Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(1.dp).background(colors.onFaint.copy(alpha = 0.25f)))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            tabs.forEach { (key, label) ->
                UnderlineTabItem(
                    label = label,
                    selected = key == selected,
                    barCoords = barCoords,
                    onBounds = { left, width -> tabBounds[key] = left to width },
                ) { onSelect(key) }
            }
        }
        // The single animated underline, translating/resizing between tabs.
        val target = tabBounds[selected]
        if (target != null) {
            val animLeft by animateDpAsState(target.first, label = "tabX")
            val animWidth by animateDpAsState(target.second, label = "tabW")
            Box(
                Modifier.align(Alignment.BottomStart).offset(x = animLeft).width(animWidth).height(2.5.dp)
                    .drawBehind {
                        val bleed = 10.dp.toPx()
                        drawRoundRect(
                            color = colors.primary,
                            topLeft = Offset(-bleed, 0f),
                            size = Size(size.width + bleed * 2f, size.height),
                            cornerRadius = CornerRadius(2.dp.toPx()),
                        )
                    },
            )
        }
    }
}

@Composable
private fun UnderlineTabItem(
    label: String,
    selected: Boolean,
    barCoords: LayoutCoordinates?,
    onBounds: (Dp, Dp) -> Unit,
    onClick: () -> Unit,
) {
    val colors = LocalRomMCartColors.current
    val density = LocalDensity.current
    val interaction = rememberInteraction()
    val hovered = interaction.isHovered()
    val focused = interaction.isHighlighted()
    val active = selected || hovered || focused
    val textColor = if (active) Color.White else colors.onMuted
    Column(
        Modifier
            .focusItem(interaction, onConfirm = onClick)
            .width(IntrinsicSize.Max)
            .onGloballyPositioned { coords ->
                val bar = barCoords ?: return@onGloballyPositioned
                val left = bar.localPositionOf(coords, Offset.Zero).x
                onBounds(with(density) { left.toDp() }, with(density) { coords.size.width.toDp() })
            },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // An invisible SemiBold copy reserves the bold width so toggling weight never reflows the tabs.
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(top = 2.dp, bottom = 10.dp)) {
            Text(label, color = Color.Transparent, fontSize = Tokens.FontMd, fontWeight = FontWeight.SemiBold, maxLines = 1)
            Text(label, color = textColor, fontSize = Tokens.FontMd, fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1)
        }
        Spacer(Modifier.height(2.5.dp))
    }
}
