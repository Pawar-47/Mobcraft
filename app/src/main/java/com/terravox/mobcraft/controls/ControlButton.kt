package com.terravox.mobcraft.controls

/** Shape an on-screen control button is drawn with. */
enum class ButtonShape { CIRCLE, ROUNDED, SQUARE }

/**
 * One on-screen control button.
 *
 * The position is a fraction of the screen ([x] across, [y] down) so a layout built on one phone
 * still lands in the same place on a tablet or a different aspect ratio. Everything else — label,
 * optional [glyph], size in dp, opacity, shape and the [action] it fires — is the player's.
 */
data class ControlButton(
    val id: String,
    var label: String,
    var action: GameAction,
    var glyph: String = "",
    var x: Float = 0.5f,
    var y: Float = 0.5f,
    var size: Float = 52f,
    var alpha: Float = 0.72f,
    var shape: ButtonShape = ButtonShape.CIRCLE,
    var visible: Boolean = true,
) {
    /** A copy under a new [newId], used by duplicate. */
    fun copyAs(newId: String): ControlButton = copy(id = newId)
}
