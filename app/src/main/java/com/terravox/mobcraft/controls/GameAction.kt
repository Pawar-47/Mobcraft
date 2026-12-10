package com.terravox.mobcraft.controls

/**
 * Every gameplay action a control button can be bound to — the Mobcraft take on the Java Edition
 * key-binding list.
 *
 * Buttons never carry behaviour of their own: a button only names an action, and
 * [ActionDispatcher] runs it. That is what lets the built-in Split Controls buttons and any custom
 * button the player creates share one dispatcher, with no button hardcoded into the UI.
 *
 * [hold] actions stay active while the button is held (mining, jumping, sneaking), [repeats] actions
 * fire again on a timer while held (attack, interact).
 */
enum class GameAction(val label: String, val hold: Boolean, val repeats: Boolean) {
    /** Swing at whatever is in the crosshair. */
    ATTACK("Attack", false, true),

    /** Break the targeted block (hold to keep mining). */
    MINE("Mine", true, false),

    /** Place the held block or use the held item. */
    PLACE("Place Block", false, false),

    /** Talk to a settler, or place/use when nobody is in reach. */
    INTERACT("Interact", false, true),

    JUMP("Jump", true, false),

    /** Descend while flying; creative only. */
    FLY_DOWN("Fly Down", true, false),

    SNEAK("Sneak", true, false),

    SPRINT("Sprint", true, false),

    OPEN_INVENTORY("Inventory", false, false),

    EAT("Eat Food", false, false),

    DROP("Drop Item", false, false),

    NEXT_ITEM("Next Item", false, false),

    PREVIOUS_ITEM("Previous Item", false, false),

    SWITCH_ITEM("Switch Item", false, false),

    /** Take the Aether Lantern out of the hotbar, the game's own light source. */
    EQUIP_LIGHT("Equip Lantern", false, false),

    CAMERA("Camera Mode", false, false),

    SLEEP("Sleep", false, false),

    PAUSE("Pause", false, false),

    /** A button with nothing bound yet. */
    NONE("Not Assigned", false, false),
    ;

    companion object {
        /** Everything a player can bind: every action except [NONE]. */
        fun bindable(): List<GameAction> = values().filter { it != NONE }

        /** Parses a stored name, falling back to [NONE] for an unknown one. */
        fun byName(name: String): GameAction = values().firstOrNull { it.name == name } ?: NONE
    }
}
