package dev.rommcart.desktop.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorMatrix
import kotlin.math.cos
import kotlin.math.sin

/**
 * The dominant hue of the bundled app badge (`navrailbadge.png`), ~251° (its purple). The nav-rail icon is
 * hue-rotated from this toward the user's accent, so a purple accent leaves it unchanged and other
 * hues re-tint it while preserving its shading. See [hueRotationMatrix] / [hueRotationToward].
 */
const val AppIconBaseHue = 251f

/** Hue in degrees (0..360) of [color]; returns 0 for greys (undefined hue). */
fun hueOf(color: Color): Float {
    val r = color.red; val g = color.green; val b = color.blue
    val max = maxOf(r, g, b); val min = minOf(r, g, b); val d = max - min
    if (d == 0f) return 0f
    val h = when (max) {
        r -> ((g - b) / d) % 6f
        g -> (b - r) / d + 2f
        else -> (r - g) / d + 4f
    }
    return (h * 60f % 360f + 360f) % 360f
}

/**
 * SVG-spec `feColorMatrix type="hueRotate"` matrix for [degrees]. Rotates every colour's hue by the
 * same angle while preserving luminance, so multi-tone art keeps its light/dark shading.
 */
fun hueRotationMatrix(degrees: Float): ColorMatrix {
    val a = Math.toRadians(degrees.toDouble())
    val c = cos(a).toFloat(); val s = sin(a).toFloat()
    return ColorMatrix(
        floatArrayOf(
            0.213f + c * 0.787f - s * 0.213f, 0.715f - c * 0.715f - s * 0.715f, 0.072f - c * 0.072f + s * 0.928f, 0f, 0f,
            0.213f - c * 0.213f + s * 0.143f, 0.715f + c * 0.285f + s * 0.140f, 0.072f - c * 0.072f - s * 0.283f, 0f, 0f,
            0.213f - c * 0.213f - s * 0.787f, 0.715f - c * 0.715f + s * 0.715f, 0.072f + c * 0.928f + s * 0.072f, 0f, 0f,
            0f, 0f, 0f, 1f, 0f,
        ),
    )
}

/** Hue-rotation matrix that shifts the app badge's base hue onto [target]'s hue. */
fun hueRotationToward(target: Color): ColorMatrix {
    val max = maxOf(target.red, target.green, target.blue)
    val min = minOf(target.red, target.green, target.blue)
    val saturation = if (max <= 0f) 0f else (max - min) / max
    // A near-grey accent has no meaningful hue — leave the badge its native purple instead of snapping to red.
    if (saturation < 0.15f) return hueRotationMatrix(0f)
    return hueRotationMatrix(hueOf(target) - AppIconBaseHue)
}
