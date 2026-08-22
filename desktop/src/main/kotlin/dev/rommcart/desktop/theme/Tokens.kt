package dev.rommcart.desktop.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Design tokens hand-translated from RomM v2 (romm/frontend/src/v2/tokens/index.ts):
 * "glass over dark artwork" — near-black base, translucent white surfaces, purple
 * primary and salmon accent.
 */
object Tokens {
    // Brand
    val Primary = Color(0xFF8B74E8)
    val PrimaryHover = Color(0xFFA18FFF)
    val PrimaryPressed = Color(0xFF6043C8)
    val Secondary = Color(0xFF9E8CD6)
    val Accent = Color(0xFFE1A38D)
    val Favorite = Color(0xFFFF4F6B)

    // Status
    val Success = Color(0xFF5BD98A)
    val Warning = Color(0xFFF2C14E)
    val Danger = Color(0xFFF2555A)
    val Info = Color(0xFF5AB0FF)

    // Ratings / trophies
    val RatingGold = Color(0xFFFFC857)
    val TrophyAmber = Color(0xFFFFB020)
    /** Deep blue marking progression achievements — distinct from the violet primary. */
    val ProgressionBlue = Color(0xFF5B7CFA)

    object Dark {
        val Base = Color(0xFF07070F)
        val Surface = Color(0x12FFFFFF) // rgba(255,255,255,0.07)
        val SurfaceStrong = Color(0x1FFFFFFF)
        val Panel = Color(0xCC12121C)
        val PanelBorder = Color(0x1FFFFFFF)
        val OnBase = Color(0xFFF3F2FA)
        val OnMuted = Color(0xFFA9A7BC)
        val OnFaint = Color(0xFF6E6C82)
        val Scrim = Color(0xB3000000)
    }

    object Light {
        val Base = Color(0xFFF5F5FA)
        val Surface = Color(0x0A000000)
        val SurfaceStrong = Color(0x14000000)
        val Panel = Color(0xF2FFFFFF)
        val PanelBorder = Color(0x14000000)
        val OnBase = Color(0xFF1A1926)
        val OnMuted = Color(0xFF55536A)
        val OnFaint = Color(0xFF8A8899)
        val Scrim = Color(0x66000000)
        val PrimaryDeep = Color(0xFF553E98)
    }

    // Cover-overlay tokens (fixed, never theme-flip)
    val OverlayScrim = Color(0xB3000000)
    val OverlayEmphasis = Color(0xF2FFFFFF)
    val OverlayEmphasisText = Color(0xFF0A0A12)

    // Radii. One scale for every rounded corner in the app — prefer these over ad-hoc `*.dp` literals so
    // "a medium corner" is defined once. Art < Chip < Card by intent, not just size.
    val RadiusArt = 8.dp // box-art tiles / cover images
    val RadiusCard = 14.dp // panels, dialogs, the floating dock, notification cards
    val RadiusMd = 10.dp // dropdown menus, inset sub-cards inside a panel
    val RadiusChip = 6.dp // chips, tooltips, compact/segmented buttons
    val RadiusBar = 3.dp // progress-bar and thin track fills
    val RadiusPill = 100.dp // fully-rounded pills (Play button, filter pills)
    val RadiusSm = 4.dp

    // Spacing (4px grid)
    val SpaceXs = 4.dp
    val SpaceSm = 8.dp
    val SpaceMd = 12.dp
    val SpaceLg = 16.dp
    val SpaceXl = 24.dp
    val SpaceXxl = 36.dp
    val RowPad = 36.dp
    val NavHeight = 58.dp

    /**
     * Top inset for a top-level screen's header, so the Library, Platforms, Collections, and Settings
     * titles all sit on the same line as you switch between them. Tied to [RowPad] so the header's
     * distance from the top matches the body gutter's distance from the sides.
     */
    val ScreenHeaderTop = RowPad

    // Type scale (dense; 13px body)
    val FontXs = 10.5.sp
    val FontSm = 12.sp
    val FontMd = 13.sp
    val FontLg = 15.sp
    val FontXl = 18.sp
    val Font2xl = 24.sp
    val Font3xl = 30.sp
    val Font4xl = 38.sp

    // Box art
    const val BoxArtRatio = 2f / 3f // width / height
    // In-game art (title screens, screenshots) — 4:3, the native shape of most of the consoles here.
    // A wide card is sized to the box-art *height* so a rail of them lines up with the rails around it.
    const val SceneArtRatio = 4f / 3f

    // Focus (from Argosy tokens.json)
    const val FocusScale = 1.08f
    const val UnfocusedSaturation = 0.6f
    const val GlowAlphaFocused = 0.45f
}
