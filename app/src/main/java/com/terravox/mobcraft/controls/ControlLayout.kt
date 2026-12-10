package com.terravox.mobcraft.controls

/**
 * One control layout — a "profile" the player can save and switch back to.
 *
 * Buttons are placed by the fraction of the screen they sit at, so one layout works on a small
 * phone, a tablet and any aspect ratio. [spacing] is the gap kept around every button's touch
 * region, so neighbouring buttons never steal each other's touches.
 */
class ControlLayout(
    var name: String = DEFAULT_NAME,
    val buttons: MutableList<ControlButton> = ArrayList(),
    var spacing: Float = 6f,
) {
    fun button(id: String): ControlButton? = buttons.firstOrNull { it.id == id }

    /** Adds [button], or replaces the button with its id, then keeps it on screen and sane. */
    fun put(button: ControlButton): ControlButton {
        val at = buttons.indexOfFirst { it.id == button.id }
        if (at >= 0) buttons[at] = button else buttons.add(button)
        clamp(button)
        return button
    }

    /** A blank custom button in the middle of the screen, ready to be labelled and mapped. */
    fun addBlank(): ControlButton = put(
        ControlButton(
            id = uniqueId("custom"),
            label = "NEW",
            action = GameAction.NONE,
            x = 0.5f,
            y = 0.58f,
            size = 56f,
        ),
    )

    /** Copies a button beside its original, so a player can build a family of similar buttons. */
    fun duplicate(id: String): ControlButton? {
        val source = button(id) ?: return null
        val copy = source.copyAs(uniqueId("${source.id}-copy"))
        copy.x += 0.06f
        copy.y += 0.05f
        return put(copy)
    }

    fun remove(id: String): Boolean = buttons.removeAll { it.id == id }

    /** Puts one button back to its Split Controls default, or just to a sane size and opacity. */
    fun resetButton(id: String): Boolean {
        val target = button(id) ?: return false
        val original = DEFAULT_BUTTONS.firstOrNull { it.id == id }
        if (original != null) {
            target.label = original.label
            target.action = original.action
            target.glyph = original.glyph
            target.x = original.x
            target.y = original.y
            target.size = original.size
            target.alpha = original.alpha
            target.shape = original.shape
            target.visible = true
        } else {
            target.size = 52f
            target.alpha = 0.72f
            target.shape = ButtonShape.CIRCLE
        }
        clamp(target)
        return true
    }

    /** Keeps a button reachable and readable: on screen, not tiny, not solid. */
    fun clamp(button: ControlButton) {
        button.x = button.x.coerceIn(MIN_EDGE, MAX_EDGE)
        button.y = button.y.coerceIn(MIN_EDGE, MAX_EDGE)
        button.size = button.size.coerceIn(MIN_SIZE, MAX_SIZE)
        button.alpha = button.alpha.coerceIn(MIN_ALPHA, 1f)
        if (button.label.length > MAX_LABEL) button.label = button.label.substring(0, MAX_LABEL)
        if (button.glyph.length > MAX_GLYPH) button.glyph = button.glyph.substring(0, MAX_GLYPH)
    }

    fun move(id: String, x: Float, y: Float): ControlButton? {
        val button = button(id) ?: return null
        button.x = x
        button.y = y
        clamp(button)
        return button
    }

    fun resize(id: String, size: Float): ControlButton? {
        val button = button(id) ?: return null
        button.size = size.coerceIn(MIN_SIZE, MAX_SIZE)
        return button
    }

    /**
     * The button under ([px], [py]) in pixels, for a screen of [width] x [height] pixels and a
     * screen [density] in px/dp. Later buttons are drawn on top, so they are tested first.
     */
    fun hit(px: Float, py: Float, width: Int, height: Int, density: Float): ControlButton? {
        for (i in buttons.indices.reversed()) {
            val button = buttons[i]
            if (!button.visible) continue
            val cx = button.x * width
            val cy = button.y * height
            val r = (button.size * 0.5f + spacing) * density
            val dx = px - cx
            val dy = py - cy
            if (dx * dx + dy * dy <= r * r) return button
        }
        return null
    }

    /** An independent copy under another name, used by "save as" and by the default profile. */
    fun copy(newName: String = name): ControlLayout {
        val copy = ControlLayout(newName, ArrayList(), spacing)
        for (b in buttons) {
            copy.buttons.add(b.copyAs(b.id))
            copy.clamp(copy.buttons.last())
        }
        return copy
    }

    private fun uniqueId(base: String): String {
        if (buttons.none { it.id == base }) return base
        var n = 2
        while (buttons.any { it.id == "$base-$n" }) n++
        return "$base-$n"
    }

    companion object {
        const val DEFAULT_NAME = "Split Controls"
        const val MIN_SIZE = 30f
        const val MAX_SIZE = 104f
        const val MIN_ALPHA = 0.15f
        const val MIN_EDGE = 0.04f
        const val MAX_EDGE = 0.96f
        const val MAX_LABEL = 10
        const val MAX_GLYPH = 2

        /**
         * The Split Controls layout: movement stays on the stick in the bottom-left corner and the
         * camera on the drag region, while every gameplay action is a dedicated button on the right
         * of the screen — never the default Pocket Edition "tap the world for everything" layout.
         */
        private val DEFAULT_BUTTONS = listOf(
            ControlButton("attack", "ATK", GameAction.ATTACK, x = 0.85f, y = 0.42f, size = 58f),
            ControlButton("mine", "MINE", GameAction.MINE, x = 0.93f, y = 0.55f, size = 64f),
            ControlButton("place", "PLACE", GameAction.PLACE, x = 0.82f, y = 0.62f, size = 58f),
            ControlButton("interact", "USE", GameAction.INTERACT, x = 0.71f, y = 0.52f, size = 54f),
            ControlButton("jump", "JUMP", GameAction.JUMP, x = 0.89f, y = 0.82f, size = 76f),
            ControlButton("sneak", "SNEAK", GameAction.SNEAK, x = 0.75f, y = 0.90f, size = 56f),
            ControlButton("flydown", "DOWN", GameAction.FLY_DOWN, x = 0.63f, y = 0.85f, size = 52f),
            ControlButton("sprint", "RUN", GameAction.SPRINT, x = 0.61f, y = 0.68f, size = 54f),
            ControlButton("inventory", "BAG", GameAction.OPEN_INVENTORY, x = 0.40f, y = 0.64f, size = 54f),
            ControlButton("light", "LAMP", GameAction.EQUIP_LIGHT, x = 0.29f, y = 0.64f, size = 52f),
        )

        /** The default Split Controls profile, built fresh each time so edits never leak into it. */
        fun defaultLayout(name: String = DEFAULT_NAME): ControlLayout {
            val layout = ControlLayout(name)
            for (template in DEFAULT_BUTTONS) {
                layout.buttons.add(template.copy())
                layout.clamp(layout.buttons.last())
            }
            return layout
        }
    }
}
