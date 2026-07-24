package dev.rommcart.desktop.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import dev.rommcart.core.prefs.ThemeMode

/** Semantic palette resolved for the active theme. */
data class RomMCartColors(
    val dark: Boolean,
    val base: Color,
    val surface: Color,
    val surfaceStrong: Color,
    val panel: Color,
    val panelBorder: Color,
    val onBase: Color,
    val onMuted: Color,
    val onFaint: Color,
    /** Resting hairline border for interactive controls (pills, chips, circle buttons) and notification
     *  cards — a muted 40%-alpha outline. Use this instead of re-deriving `onMuted.copy(alpha = 0.4f)`. */
    val outline: Color,
    val scrim: Color,
    val primary: Color,
    /** Lightened variant of [primary], for hover/focus states that previously used a fixed color. */
    val primaryHover: Color,
    val accent: Color,
    val favorite: Color,
)

/** Renders as "#RRGGBB", dropping alpha (the highlight color picker is opaque-only). */
fun Color.toHexString(): String {
    val r = (red * 255).toInt().coerceIn(0, 255)
    val g = (green * 255).toInt().coerceIn(0, 255)
    val b = (blue * 255).toInt().coerceIn(0, 255)
    return "#%02X%02X%02X".format(r, g, b)
}

/** Parses a "#RRGGBB" or "RRGGBB" string; returns null for anything else (including empty/invalid input). */
fun String.toColorOrNull(): Color? {
    val hex = trim().removePrefix("#")
    if (hex.length != 6 || hex.any { it !in "0123456789abcdefABCDEF" }) return null
    val value = hex.toLong(16)
    return Color(
        red = ((value shr 16) and 0xFF).toInt(),
        green = ((value shr 8) and 0xFF).toInt(),
        blue = (value and 0xFF).toInt(),
    )
}

private fun hoverOf(primary: Color): Color = lerp(primary, Color.White, 0.18f)

val LocalRomMCartColors = staticCompositionLocalOf {
    RomMCartColors(
        dark = true,
        base = Tokens.Dark.Base,
        surface = Tokens.Dark.Surface,
        surfaceStrong = Tokens.Dark.SurfaceStrong,
        panel = Tokens.Dark.Panel,
        panelBorder = Tokens.Dark.PanelBorder,
        onBase = Tokens.Dark.OnBase,
        onMuted = Tokens.Dark.OnMuted,
        onFaint = Tokens.Dark.OnFaint,
        outline = Tokens.Dark.OnMuted.copy(alpha = 0.4f),
        scrim = Tokens.Dark.Scrim,
        primary = Tokens.Primary,
        primaryHover = Tokens.PrimaryHover,
        accent = Tokens.Accent,
        favorite = Tokens.Favorite,
    )
}

private fun darkColors(highlight: Color?): RomMCartColors {
    val primary = highlight ?: Tokens.Primary
    return RomMCartColors(
        dark = true,
        base = Tokens.Dark.Base,
        surface = Tokens.Dark.Surface,
        surfaceStrong = Tokens.Dark.SurfaceStrong,
        panel = Tokens.Dark.Panel,
        panelBorder = Tokens.Dark.PanelBorder,
        onBase = Tokens.Dark.OnBase,
        onMuted = Tokens.Dark.OnMuted,
        onFaint = Tokens.Dark.OnFaint,
        outline = Tokens.Dark.OnMuted.copy(alpha = 0.4f),
        scrim = Tokens.Dark.Scrim,
        primary = primary,
        primaryHover = if (highlight != null) hoverOf(primary) else Tokens.PrimaryHover,
        accent = Tokens.Accent,
        favorite = Tokens.Favorite,
    )
}

private fun lightColors(highlight: Color?): RomMCartColors {
    val primary = highlight ?: Tokens.Light.PrimaryDeep
    return RomMCartColors(
        dark = false,
        base = Tokens.Light.Base,
        surface = Tokens.Light.Surface,
        surfaceStrong = Tokens.Light.SurfaceStrong,
        panel = Tokens.Light.Panel,
        panelBorder = Tokens.Light.PanelBorder,
        onBase = Tokens.Light.OnBase,
        onMuted = Tokens.Light.OnMuted,
        onFaint = Tokens.Light.OnFaint,
        outline = Tokens.Light.OnMuted.copy(alpha = 0.4f),
        scrim = Tokens.Light.Scrim,
        primary = primary,
        primaryHover = hoverOf(primary),
        accent = Tokens.Accent,
        favorite = Tokens.Favorite,
    )
}

private fun rommcartTypography(onBase: Color, onMuted: Color) = Typography(
    displayLarge = TextStyle(fontSize = Tokens.Font4xl, fontWeight = FontWeight.Bold, color = onBase),
    headlineMedium = TextStyle(fontSize = Tokens.Font2xl, fontWeight = FontWeight.SemiBold, color = onBase),
    titleLarge = TextStyle(fontSize = Tokens.FontXl, fontWeight = FontWeight.SemiBold, color = onBase),
    titleMedium = TextStyle(fontSize = Tokens.FontLg, fontWeight = FontWeight.Medium, color = onBase),
    bodyLarge = TextStyle(fontSize = Tokens.FontMd, fontWeight = FontWeight.Normal, color = onBase),
    bodyMedium = TextStyle(fontSize = Tokens.FontSm, fontWeight = FontWeight.Normal, color = onMuted),
    labelSmall = TextStyle(fontSize = Tokens.FontXs, fontWeight = FontWeight.SemiBold, color = onMuted),
)

@Composable
fun RomMCartTheme(themeMode: ThemeMode, highlightColor: Color? = null, content: @Composable () -> Unit) {
    val dark = when (themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    val colors = if (dark) darkColors(highlightColor) else lightColors(highlightColor)

    val scheme = if (dark) {
        darkColorScheme(
            primary = colors.primary,
            secondary = Tokens.Secondary,
            tertiary = colors.accent,
            background = colors.base,
            surface = colors.base,
            onPrimary = Color.White,
            onBackground = colors.onBase,
            onSurface = colors.onBase,
            error = Tokens.Danger,
        )
    } else {
        lightColorScheme(
            primary = colors.primary,
            secondary = Tokens.Secondary,
            tertiary = colors.accent,
            background = colors.base,
            surface = colors.base,
            onPrimary = Color.White,
            onBackground = colors.onBase,
            onSurface = colors.onBase,
            error = Tokens.Danger,
        )
    }

    CompositionLocalProvider(LocalRomMCartColors provides colors) {
        MaterialTheme(
            colorScheme = scheme,
            typography = rommcartTypography(colors.onBase, colors.onMuted),
            content = content,
        )
    }
}
