package dev.argosy.desktop.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import dev.argosy.core.prefs.ThemeMode

/** Semantic palette resolved for the active theme. */
data class ArgosyColors(
    val dark: Boolean,
    val base: Color,
    val surface: Color,
    val surfaceStrong: Color,
    val panel: Color,
    val panelBorder: Color,
    val onBase: Color,
    val onMuted: Color,
    val onFaint: Color,
    val scrim: Color,
    val primary: Color,
    val accent: Color,
    val favorite: Color,
)

val LocalArgosyColors = staticCompositionLocalOf {
    ArgosyColors(
        dark = true,
        base = Tokens.Dark.Base,
        surface = Tokens.Dark.Surface,
        surfaceStrong = Tokens.Dark.SurfaceStrong,
        panel = Tokens.Dark.Panel,
        panelBorder = Tokens.Dark.PanelBorder,
        onBase = Tokens.Dark.OnBase,
        onMuted = Tokens.Dark.OnMuted,
        onFaint = Tokens.Dark.OnFaint,
        scrim = Tokens.Dark.Scrim,
        primary = Tokens.Primary,
        accent = Tokens.Accent,
        favorite = Tokens.Favorite,
    )
}

private fun darkColors() = ArgosyColors(
    dark = true,
    base = Tokens.Dark.Base,
    surface = Tokens.Dark.Surface,
    surfaceStrong = Tokens.Dark.SurfaceStrong,
    panel = Tokens.Dark.Panel,
    panelBorder = Tokens.Dark.PanelBorder,
    onBase = Tokens.Dark.OnBase,
    onMuted = Tokens.Dark.OnMuted,
    onFaint = Tokens.Dark.OnFaint,
    scrim = Tokens.Dark.Scrim,
    primary = Tokens.Primary,
    accent = Tokens.Accent,
    favorite = Tokens.Favorite,
)

private fun lightColors() = ArgosyColors(
    dark = false,
    base = Tokens.Light.Base,
    surface = Tokens.Light.Surface,
    surfaceStrong = Tokens.Light.SurfaceStrong,
    panel = Tokens.Light.Panel,
    panelBorder = Tokens.Light.PanelBorder,
    onBase = Tokens.Light.OnBase,
    onMuted = Tokens.Light.OnMuted,
    onFaint = Tokens.Light.OnFaint,
    scrim = Tokens.Light.Scrim,
    primary = Tokens.Light.PrimaryDeep,
    accent = Tokens.Accent,
    favorite = Tokens.Favorite,
)

private fun argosyTypography(onBase: Color, onMuted: Color) = Typography(
    displayLarge = TextStyle(fontSize = Tokens.Font4xl, fontWeight = FontWeight.Bold, color = onBase),
    headlineMedium = TextStyle(fontSize = Tokens.Font2xl, fontWeight = FontWeight.SemiBold, color = onBase),
    titleLarge = TextStyle(fontSize = Tokens.FontXl, fontWeight = FontWeight.SemiBold, color = onBase),
    titleMedium = TextStyle(fontSize = Tokens.FontLg, fontWeight = FontWeight.Medium, color = onBase),
    bodyLarge = TextStyle(fontSize = Tokens.FontMd, fontWeight = FontWeight.Normal, color = onBase),
    bodyMedium = TextStyle(fontSize = Tokens.FontSm, fontWeight = FontWeight.Normal, color = onMuted),
    labelSmall = TextStyle(fontSize = Tokens.FontXs, fontWeight = FontWeight.SemiBold, color = onMuted),
)

@Composable
fun ArgosyTheme(themeMode: ThemeMode, content: @Composable () -> Unit) {
    val dark = when (themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    val colors = if (dark) darkColors() else lightColors()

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

    CompositionLocalProvider(LocalArgosyColors provides colors) {
        MaterialTheme(
            colorScheme = scheme,
            typography = argosyTypography(colors.onBase, colors.onMuted),
            content = content,
        )
    }
}
