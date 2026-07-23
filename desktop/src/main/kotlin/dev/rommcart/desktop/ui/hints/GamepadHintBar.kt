package dev.rommcart.desktop.ui.hints

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.unit.dp
import dev.rommcart.desktop.input.InputButton
import dev.rommcart.desktop.theme.LocalRomMCartColors
import dev.rommcart.desktop.theme.Tokens
import dev.rommcart.desktop.ui.icons.InputIcons
import dev.rommcart.desktop.ui.icons.icon

object HintBarDefaults {
    val Height = 40.dp
}

/** Priority within the right-hand group: bumpers, then menu buttons, then face buttons (Y, X, B, A). */
private fun InputButton.rightRank(): Int = when (this) {
    InputButton.LB -> 0; InputButton.RB -> 1; InputButton.LB_RB -> 2
    InputButton.LT -> 3; InputButton.RT -> 4; InputButton.LT_RT -> 5
    InputButton.START -> 6; InputButton.SELECT -> 7
    InputButton.Y -> 8; InputButton.X -> 9; InputButton.B -> 10; InputButton.A -> 11
    else -> 12
}

private fun InputButton.isDpad(): Boolean = name.startsWith("DPAD")

/**
 * The app-root gamepad hint bar. Left group = d-pad hints, right group = bumpers/menu then face
 * buttons, split by a flexible spacer. Renders the [controller]'s top entry.
 */
@Composable
fun GamepadHintBar(controller: FooterHostController, modifier: Modifier = Modifier) {
    val colors = LocalRomMCartColors.current
    val hints = controller.top?.hints ?: return
    val left = hints.filter { it.button.isDpad() }
    val right = hints.filterNot { it.button.isDpad() }.sortedBy { it.button.rightRank() }

    Row(
        modifier
            .fillMaxWidth()
            .height(HintBarDefaults.Height)
            .background(colors.panel)
            .drawBehind {
                // Top hairline separator.
                drawRect(colors.panelBorder, size = size.copy(height = 1.dp.toPx()))
            }
            .padding(horizontal = Tokens.RowPad),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(18.dp), verticalAlignment = Alignment.CenterVertically) {
            left.forEach { Hint(it) }
        }
        Spacer(Modifier.weight(1f))
        Row(horizontalArrangement = Arrangement.spacedBy(18.dp), verticalAlignment = Alignment.CenterVertically) {
            right.forEach { Hint(it) }
        }
    }
}

@Composable
private fun Hint(item: HintItem) {
    val colors = LocalRomMCartColors.current
    val tint = if (item.enabled) colors.primary else colors.onFaint
    val labelColor = if (item.enabled) colors.onMuted else colors.onFaint
    Row(verticalAlignment = Alignment.CenterVertically) {
        HintGlyph(item.button, tint)
        Spacer(Modifier.width(5.dp))
        Text(item.label, color = labelColor, fontSize = Tokens.FontSm)
    }
}

@Composable
private fun HintGlyph(button: InputButton, tint: androidx.compose.ui.graphics.Color) {
    if (button == InputButton.LB_RB || button == InputButton.LT_RT) {
        // Composite pair: "LB / RB" (bumpers) or "LT / RT" (triggers).
        val colors = LocalRomMCartColors.current
        val (l, r) = if (button == InputButton.LB_RB) InputIcons.BumperLeft to InputIcons.BumperRight
        else InputIcons.TriggerLeft to InputIcons.TriggerRight
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            Icon(l, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
            Text("/", color = colors.onFaint, fontSize = Tokens.FontSm)
            Icon(r, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
        }
    } else {
        button.icon()?.let { Icon(it, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp)) }
            ?: Box(Modifier.size(18.dp))
    }
}
