package dev.rommcart.desktop.input

/**
 * Physical gamepad buttons for DISPLAY purposes (the hint bar). Dispatch still goes through the
 * abstract [InputEvent]s — this enum only names what to draw next to a hint label.
 *
 * Face buttons are positional (Xbox layout): A = bottom, B = right, X = left, Y = top.
 * [SELECT] is reserved (not currently polled by [GamepadService]). [LB_RB] / [LT_RT] render as a
 * composite pair ("LB / RB", "LT / RT") for hints like "Prev/Next" or "Tabs".
 */
enum class InputButton {
    A, B, X, Y,
    DPAD, DPAD_UP, DPAD_DOWN, DPAD_LEFT, DPAD_RIGHT, DPAD_HORIZONTAL, DPAD_VERTICAL,
    LB, RB, LB_RB,
    LT, RT, LT_RT,
    START, SELECT,
}
