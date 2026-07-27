package dev.rommcart.desktop.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.TooltipArea
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import dev.rommcart.desktop.theme.LocalRomMCartColors
import dev.rommcart.desktop.theme.Tokens

/**
 * Wraps [content] so a small hover tooltip appears after a short delay. A null/blank [text] renders
 * the content unwrapped (no tooltip), so callers can pass an optional label uniformly.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Tooltip(text: String?, content: @Composable () -> Unit) {
    if (text.isNullOrBlank()) {
        content()
        return
    }
    val colors = LocalRomMCartColors.current
    TooltipArea(
        tooltip = {
            Box(
                Modifier.clip(RoundedCornerShape(Tokens.RadiusChip))
                    .background(colors.panel)
                    .border(1.dp, colors.onMuted.copy(alpha = 0.3f), RoundedCornerShape(Tokens.RadiusChip))
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            ) {
                Text(text, color = colors.onBase, fontSize = Tokens.FontSm)
            }
        },
        content = content,
    )
}
