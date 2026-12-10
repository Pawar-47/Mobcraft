package com.terravox.mobcraft.controls

/**
 * Everything a bound action can do to the game. It is implemented once, in the activity, so a
 * button — built-in or custom — never touches the game directly.
 */
interface ControlSink {
    /** Quick tap on the world: the context-sensitive settler / attack / place action. */
    fun tapWorld()
    fun attack()
    fun mine(held: Boolean)
    fun place()
    fun interact()
    fun jump(held: Boolean)
    fun flyDown(held: Boolean)
    fun sneak(held: Boolean)
    fun sprint(held: Boolean)
    fun openInventory()
    fun eat()
    fun dropItem()
    fun stepItem(step: Int)
    fun switchItem()
    fun equipLight()
    fun cycleCamera()
    fun sleep()
    fun pause()
}

/**
 * The one place an action is turned into gameplay, the Mobcraft take on the Java Edition key
 * bindings: any button bound to [GameAction.ATTACK] attacks, whether it is the built-in ATK button
 * or a custom one the player labelled something else.
 *
 * Hold actions stay active until released, repeat actions fire again every [repeatSeconds] while
 * held, and one-shot actions fire once on press.
 */
class ActionDispatcher(
    private val sink: ControlSink,
    var repeatSeconds: Double = 0.35,
) {
    private val held = LinkedHashSet<GameAction>()
    private val due = HashMap<GameAction, Double>()

    /** Presses [action]; false when it cannot be bound. Pressing a held action does nothing. */
    fun press(action: GameAction, now: Double): Boolean {
        if (action == GameAction.NONE) return false
        if (!held.add(action)) return true
        fire(action, true)
        if (action.repeats) due[action] = now + repeatSeconds
        return true
    }

    fun release(action: GameAction) {
        if (!held.remove(action)) return
        due.remove(action)
        fire(action, false)
    }

    /** Fires repeated actions that are due; called once per frame. */
    fun tick(now: Double) {
        if (due.isEmpty()) return
        val it = due.entries.iterator()
        while (it.hasNext()) {
            val entry = it.next()
            if (now < entry.value) continue
            entry.setValue(now + repeatSeconds)
            fire(entry.key, true)
        }
    }

    fun isHeld(action: GameAction): Boolean = held.contains(action)

    /** Lets go of everything — used when the game pauses or a modal opens. */
    fun releaseAll() {
        for (action in held.toList()) release(action)
    }

    private fun fire(action: GameAction, down: Boolean) {
        // One-shot actions only happen on press; holding them changes nothing
        if (!down && !action.hold) return
        when (action) {
            GameAction.ATTACK -> sink.attack()
            GameAction.MINE -> sink.mine(down)
            GameAction.PLACE -> sink.place()
            GameAction.INTERACT -> sink.interact()
            GameAction.JUMP -> sink.jump(down)
            GameAction.FLY_DOWN -> sink.flyDown(down)
            GameAction.SNEAK -> sink.sneak(down)
            GameAction.SPRINT -> sink.sprint(down)
            GameAction.OPEN_INVENTORY -> sink.openInventory()
            GameAction.EAT -> sink.eat()
            GameAction.DROP -> sink.dropItem()
            GameAction.NEXT_ITEM -> sink.stepItem(1)
            GameAction.PREVIOUS_ITEM -> sink.stepItem(-1)
            GameAction.SWITCH_ITEM -> sink.switchItem()
            GameAction.EQUIP_LIGHT -> sink.equipLight()
            GameAction.CAMERA -> sink.cycleCamera()
            GameAction.SLEEP -> sink.sleep()
            GameAction.PAUSE -> sink.pause()
            GameAction.NONE -> return
        }
    }
}
