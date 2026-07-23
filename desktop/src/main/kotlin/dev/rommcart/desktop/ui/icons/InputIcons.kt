package dev.rommcart.desktop.ui.icons

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp
import dev.rommcart.desktop.input.InputButton

/**
 * Gamepad button glyphs, ported 1:1 from Argosy Launcher's `res/drawable/ic_input_*.xml` vector
 * drawables (GPL-3.0, same license as this project). Face buttons are POSITIONAL — no A/B/X/Y
 * lettering — so the same four glyphs serve any controller layout. Drawn in white so `Icon(tint=…)`
 * colours them to the theme accent.
 */
object InputIcons {
    // Face-button circles (24×24 viewport): top / left / right / bottom.
    private const val C_TOP = "M12,2a3,3 0,1 1,0 6a3,3 0,1 1,0 -6z"
    private const val C_LEFT = "M5,9a3,3 0,1 1,0 6a3,3 0,1 1,0 -6z"
    private const val C_RIGHT = "M19,9a3,3 0,1 1,0 6a3,3 0,1 1,0 -6z"
    private const val C_BOTTOM = "M12,16a3,3 0,1 1,0 6a3,3 0,1 1,0 -6z"

    // D-pad wedges.
    private const val D_UP = "M15,7.5V2H9V7.5L12,10.5L15,7.5Z"
    private const val D_DOWN = "M9,16.5V22H15V16.5L12,13.5L9,16.5Z"
    private const val D_LEFT = "M7.5,9H2V15H7.5L10.5,12L7.5,9Z"
    private const val D_RIGHT = "M16.5,9H22V15H16.5L13.5,12L16.5,9Z"

    val FaceBottom by lazy { icon("FaceBottom") { stroked(C_TOP); stroked(C_LEFT); stroked(C_RIGHT); filled(C_BOTTOM) } }
    val FaceTop by lazy { icon("FaceTop") { filled(C_TOP); stroked(C_LEFT); stroked(C_RIGHT); stroked(C_BOTTOM) } }
    val FaceLeft by lazy { icon("FaceLeft") { stroked(C_TOP); filled(C_LEFT); stroked(C_RIGHT); stroked(C_BOTTOM) } }
    val FaceRight by lazy { icon("FaceRight") { stroked(C_TOP); stroked(C_LEFT); filled(C_RIGHT); stroked(C_BOTTOM) } }

    val Dpad by lazy { icon("Dpad") { filled(D_UP); filled(D_DOWN); filled(D_LEFT); filled(D_RIGHT) } }
    val DpadUp by lazy { icon("DpadUp") { filled(D_UP); stroked(D_DOWN); stroked(D_LEFT); stroked(D_RIGHT) } }
    val DpadDown by lazy { icon("DpadDown") { stroked(D_UP); filled(D_DOWN); stroked(D_LEFT); stroked(D_RIGHT) } }
    val DpadLeft by lazy { icon("DpadLeft") { stroked(D_UP); stroked(D_DOWN); filled(D_LEFT); stroked(D_RIGHT) } }
    val DpadRight by lazy { icon("DpadRight") { stroked(D_UP); stroked(D_DOWN); stroked(D_LEFT); filled(D_RIGHT) } }
    val DpadHorizontal by lazy { icon("DpadHorizontal") { stroked(D_UP); stroked(D_DOWN); filled(D_LEFT); filled(D_RIGHT) } }
    val DpadVertical by lazy { icon("DpadVertical") { filled(D_UP); filled(D_DOWN); stroked(D_LEFT); stroked(D_RIGHT) } }

    val BumperLeft by lazy {
        icon("BumperLeft") {
            filled(
                "M4,7h16a4,4 0,0 1,0 10H4a4,4 0,0 1,0 -10z M7,9v6h3.5v-1.5H9V9z M12,9v6h2.5c1.4,0 2.5,-0.8 2.5,-2c0,-0.7 -0.4,-1.3 -1,-1.6c0.4,-0.3 0.7,-0.8 0.7,-1.4c0,-1 -0.9,-1 -2.2,-1z M13.5,10.2h0.8c0.4,0 0.7,0.2 0.7,0.6s-0.3,0.6 -0.7,0.6h-0.8z M13.5,12.7h1c0.5,0 0.8,0.2 0.8,0.7s-0.3,0.7 -0.8,0.7h-1z",
                evenOdd = true,
            )
        }
    }
    val BumperRight by lazy {
        icon("BumperRight") {
            filled(
                "M4,7h16a4,4 0,0 1,0 10H4a4,4 0,0 1,0 -10z M7,9v6h1.5v-2h0.5l1,2h2l-1.3,-2.5c0.8,-0.4 1.3,-1.1 1.3,-2c0,-1.4 -1,-1.5 -2.5,-1.5z M8.5,10.5h1c0.5,0 0.8,0.2 0.8,0.7s-0.3,0.7 -0.8,0.7h-1z M13,9v6h2.5c1.4,0 2.5,-0.8 2.5,-2c0,-0.7 -0.4,-1.3 -1,-1.6c0.4,-0.3 0.7,-0.8 0.7,-1.4c0,-1 -0.9,-1 -2.2,-1z M14.5,10.2h0.8c0.4,0 0.7,0.2 0.7,0.6s-0.3,0.6 -0.7,0.6h-0.8z M14.5,12.7h1c0.5,0 0.8,0.2 0.8,0.7s-0.3,0.7 -0.8,0.7h-1z",
                evenOdd = true,
            )
        }
    }
    val TriggerLeft by lazy {
        icon("TriggerLeft") {
            filled(
                "M4,4c-2,0 -3,1 -3,3v10c0,2 1,3 3,3h10c1,0 2,-0.5 2.5,-1.5L19,12L16.5,5.5C16,4.5 15,4 14,4H4z M4.5,8v8h4v-2h-2V8z M10,8v2h1.5v6h2v-6H15V8z",
                evenOdd = true,
            )
        }
    }
    val TriggerRight by lazy {
        icon("TriggerRight") {
            filled(
                "M20,4c2,0 3,1 3,3v10c0,2 -1,3 -3,3H10c-1,0 -2,-0.5 -2.5,-1.5L5,12L7.5,5.5C8,4.5 9,4 10,4H20z M9,8v8h1.5v-3h0.5l1,3h2l-1.3,-3.3c0.8,-0.4 1.3,-1.1 1.3,-2.2c0,-1.5 -1,-2.5 -2.5,-2.5z M10.5,10h1c0.6,0 1,0.3 1,0.85s-0.4,0.85 -1,0.85h-1z M15,8v2h1v6h1.5v-6H19V8z",
                evenOdd = true,
            )
        }
    }
    val Menu by lazy { icon("Menu") { filled("M3,6h18v2H3zM3,11h18v2H3zM3,16h18v2H3z") } }
    val Options by lazy { icon("Options") { filled("M3,7h4v4H3zM9,8h12v2H9zM3,13h4v4H3zM9,14h12v2H9z") } }
}

/** The glyph for a hint button, or null for composites like [InputButton.LB_RB] (rendered as a pair). */
fun InputButton.icon(): ImageVector? = when (this) {
    InputButton.A -> InputIcons.FaceBottom
    InputButton.B -> InputIcons.FaceRight
    InputButton.X -> InputIcons.FaceLeft
    InputButton.Y -> InputIcons.FaceTop
    InputButton.DPAD -> InputIcons.Dpad
    InputButton.DPAD_UP -> InputIcons.DpadUp
    InputButton.DPAD_DOWN -> InputIcons.DpadDown
    InputButton.DPAD_LEFT -> InputIcons.DpadLeft
    InputButton.DPAD_RIGHT -> InputIcons.DpadRight
    InputButton.DPAD_HORIZONTAL -> InputIcons.DpadHorizontal
    InputButton.DPAD_VERTICAL -> InputIcons.DpadVertical
    InputButton.LB -> InputIcons.BumperLeft
    InputButton.RB -> InputIcons.BumperRight
    InputButton.LB_RB -> null
    InputButton.LT -> InputIcons.TriggerLeft
    InputButton.RT -> InputIcons.TriggerRight
    InputButton.LT_RT -> null
    InputButton.START -> InputIcons.Menu
    InputButton.SELECT -> InputIcons.Options
}

private fun icon(name: String, build: ImageVector.Builder.() -> Unit): ImageVector =
    ImageVector.Builder(name = name, defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f)
        .apply(build).build()

private fun ImageVector.Builder.filled(pathData: String, evenOdd: Boolean = false) {
    addPath(
        pathData = addPathNodes(pathData),
        fill = SolidColor(Color.White),
        pathFillType = if (evenOdd) PathFillType.EvenOdd else PathFillType.NonZero,
    )
}

private fun ImageVector.Builder.stroked(pathData: String) {
    addPath(
        pathData = addPathNodes(pathData),
        stroke = SolidColor(Color.White),
        strokeLineWidth = 1.5f,
    )
}
