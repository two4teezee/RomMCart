package dev.rommcart.desktop.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorMatrix
import kotlin.math.cos
import kotlin.math.sin

/**
 * The reference HSL the bundled app badge (`navrailbadge.png`) is re-tinted *from*: the default accent
 * [Tokens.Primary] (251.9°, 0.72, 0.68), which the artwork's own dominant purple sits close to. Every
 * channel in [appIconTintMatrix] is a ratio against these, so leaving the accent at its default yields
 * the identity matrix and the badge renders in its native artwork.
 */
const val AppIconBaseHue = 251f
const val AppIconBaseSaturation = 0.72f
const val AppIconBaseLightness = 0.68f

/** Hue in degrees (0..360) of [color]; returns 0 for greys (undefined hue). */
fun hueOf(color: Color): Float = hslOf(color).first

/**
 * HSL components of [color]: hue in degrees (0..360, 0 for greys), saturation and lightness in 0..1.
 * Saturation is reported as 0 at pure black/white, where it is undefined.
 */
fun hslOf(color: Color): Triple<Float, Float, Float> {
    val r = color.red; val g = color.green; val b = color.blue
    val max = maxOf(r, g, b); val min = minOf(r, g, b); val d = max - min
    val l = (max + min) / 2f
    val denom = 1f - kotlin.math.abs(2f * l - 1f)
    val s = if (d == 0f || denom <= 0.0001f) 0f else (d / denom).coerceIn(0f, 1f)
    if (d == 0f) return Triple(0f, s, l.coerceIn(0f, 1f))
    val h = when (max) {
        r -> ((g - b) / d) % 6f
        g -> (b - r) / d + 2f
        else -> (r - g) / d + 4f
    }
    return Triple((h * 60f % 360f + 360f) % 360f, s, l.coerceIn(0f, 1f))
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

/**
 * Colour matrix that re-tints the app badge toward [target] on all three channels the theme picker
 * exposes — Color, Saturation and Contrast — not hue alone.
 *
 * Each channel is applied as a *ratio* against the artwork's own base colour ([AppIconBaseHue] and
 * friends), because the art already carries that colour: an accent sitting at the base values must come
 * out as the identity matrix and leave the badge pixel-for-pixel untouched. So a more saturated accent
 * pushes the badge's chroma up, a washed-out one drains it toward grey, and the Contrast channel scales
 * its brightness. The scale is clamped at both ends so an extreme accent dims or blows out the artwork
 * rather than erasing it.
 */
fun appIconTintMatrix(target: Color): ColorMatrix {
    val (hue, saturation, lightness) = hslOf(target)
    val brightness = (lightness / AppIconBaseLightness).coerceIn(0.4f, 1.5f)
    val matrix = ColorMatrix().apply { setToScale(brightness, brightness, brightness, 1f) }
    matrix *= ColorMatrix().apply { setToSaturation((saturation / AppIconBaseSaturation).coerceIn(0f, 1.8f)) }
    // Rightmost factor applies first, so the order on the pixel is hue → saturation → brightness. A
    // near-grey accent has no meaningful hue, and draining the colour is the whole point there, so skip
    // the rotation rather than snapping the badge to red on the way to grey.
    if (saturation >= 0.15f) matrix *= hueRotationMatrix(hue - AppIconBaseHue)
    return matrix
}
