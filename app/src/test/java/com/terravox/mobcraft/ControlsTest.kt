package com.terravox.mobcraft

import com.terravox.mobcraft.controls.ActionDispatcher
import com.terravox.mobcraft.controls.ButtonShape
import com.terravox.mobcraft.controls.ControlButton
import com.terravox.mobcraft.controls.ControlLayout
import com.terravox.mobcraft.controls.ControlProfileSet
import com.terravox.mobcraft.controls.ControlSink
import com.terravox.mobcraft.controls.GameAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Records every action the dispatcher fires, so the binding can be checked without the game. */
private class RecordingSink : ControlSink {
    val calls = ArrayList<String>()

    override fun tapWorld() { calls.add("tap") }
    override fun attack() { calls.add("attack") }
    override fun mine(held: Boolean) { calls.add("mine:$held") }
    override fun place() { calls.add("place") }
    override fun interact() { calls.add("interact") }
    override fun jump(held: Boolean) { calls.add("jump:$held") }
    override fun flyDown(held: Boolean) { calls.add("fly:$held") }
    override fun sneak(held: Boolean) { calls.add("sneak:$held") }
    override fun sprint(held: Boolean) { calls.add("sprint:$held") }
    override fun openInventory() { calls.add("inventory") }
    override fun eat() { calls.add("eat") }
    override fun dropItem() { calls.add("drop") }
    override fun stepItem(step: Int) { calls.add("step:$step") }
    override fun switchItem() { calls.add("switch") }
    override fun equipLight() { calls.add("lantern") }
    override fun cycleCamera() { calls.add("camera") }
    override fun sleep() { calls.add("sleep") }
    override fun pause() { calls.add("pause") }
}

/** The default Split Controls layout must be a playable, editable starting point. */
class ControlLayoutTest {
    @Test
    fun theDefaultLayoutBindsDedicatedButtonsToActions() {
        val layout = ControlLayout.defaultLayout()
        assertTrue("the default layout needs its buttons", layout.buttons.size >= 8)
        // Split Controls: every gameplay action is its own button, not one "use the world" tap
        val actions = layout.buttons.map { it.action }
        for (action in listOf(
            GameAction.ATTACK,
            GameAction.MINE,
            GameAction.PLACE,
            GameAction.JUMP,
            GameAction.SNEAK,
            GameAction.OPEN_INVENTORY,
        )) {
            assertTrue("the default layout must offer $action", actions.contains(action))
        }
        assertEquals("a button is bound once", actions.size, actions.toSet().size)
    }

    @Test
    fun everyDefaultButtonIsOnScreenAndReadable() {
        val layout = ControlLayout.defaultLayout()
        for (b in layout.buttons) {
            assertTrue("${b.id} must be on screen", b.x in ControlLayout.MIN_EDGE..ControlLayout.MAX_EDGE)
            assertTrue("${b.id} must be on screen", b.y in ControlLayout.MIN_EDGE..ControlLayout.MAX_EDGE)
            assertTrue("${b.id} must be tappable", b.size >= ControlLayout.MIN_SIZE)
            assertTrue("${b.id} must be visible", b.alpha >= ControlLayout.MIN_ALPHA)
            assertTrue("${b.id} needs a label", b.label.isNotEmpty())
        }
    }

    @Test
    fun theStickAreaStaysFreeForMovement() {
        // The bottom-left corner belongs to the movement stick, so no button may sit on it
        for (b in ControlLayout.defaultLayout().buttons) {
            assertTrue("${b.id} would block the stick", !(b.x < 0.25f && b.y > 0.72f))
        }
    }

    @Test
    fun aButtonIsFoundUnderTheFinger() {
        val layout = ControlLayout.defaultLayout()
        val button = layout.button("jump")!!
        val width = 1080
        val height = 1920
        val px = button.x * width
        val py = button.y * height
        assertEquals("the button under the finger wins", button.id, layout.hit(px, py, width, height, 3f)?.id)
        assertNull("empty sky must not hit a button", layout.hit(width * 0.1f, height * 0.2f, width, height, 3f))
    }

    @Test
    fun draggingKeepsAButtonOnScreenAndResizingIsClamped() {
        val layout = ControlLayout.defaultLayout()
        layout.move("mine", 2f, -3f)
        val moved = layout.button("mine")!!
        assertEquals(ControlLayout.MAX_EDGE, moved.x, 1e-6f)
        assertEquals(ControlLayout.MIN_EDGE, moved.y, 1e-6f)
        layout.resize("mine", 400f)
        assertEquals(ControlLayout.MAX_SIZE, layout.button("mine")!!.size, 1e-6f)
        layout.resize("mine", 1f)
        assertEquals(ControlLayout.MIN_SIZE, layout.button("mine")!!.size, 1e-6f)
    }

    @Test
    fun aCustomButtonCanBeAddedDuplicatedAndRemoved() {
        val layout = ControlLayout.defaultLayout()
        val blank = layout.addBlank()
        assertEquals("a new button starts unbound", GameAction.NONE, blank.action)
        assertEquals(blank.id, layout.button(blank.id)?.id)
        assertTrue("a button can be removed", layout.remove(blank.id))
        assertNull(layout.button(blank.id))

        val copy = layout.duplicate("mine")!!
        assertTrue("a duplicate must get its own id", copy.id != "mine")
        assertEquals("a duplicate keeps the action", GameAction.MINE, copy.action)
        assertEquals("both buttons exist", 2, layout.buttons.count { it.action == GameAction.MINE })

        // Every button with a custom label keeps it, so TORCH stays TORCH
        val custom = layout.put(
            ControlButton("torch", "TORCH", GameAction.EQUIP_LIGHT, x = 0.5f, y = 0.4f),
        )
        assertEquals("TORCH", custom.label)
        assertEquals(GameAction.EQUIP_LIGHT, layout.button("torch")!!.action)
    }

    @Test
    fun aButtonCanBeResetToOneOfTheDefaults() {
        val layout = ControlLayout.defaultLayout()
        val jump = layout.button("jump")!!
        val originalSize = jump.size
        jump.size = 96f
        jump.label = "BOING"
        jump.shape = ButtonShape.SQUARE
        assertTrue(layout.resetButton("jump"))
        assertEquals(originalSize, layout.button("jump")!!.size, 1e-6f)
        assertEquals("JUMP", layout.button("jump")!!.label)
        assertEquals(ButtonShape.CIRCLE, layout.button("jump")!!.shape)
    }
}

/** Profiles are what the player saves and switches between; the text must survive a round trip. */
class ControlProfileSetTest {
    @Test
    fun aSavedSetSurvivesTheRoundTrip() {
        val set = ControlProfileSet.defaults()
        set.active.buttons.first { it.id == "mine" }.label = "BREAK"
        set.active.spacing = 7f
        set.add(ControlLayout.defaultLayout("Thumbs"))
        set.activeIndex = 1
        set.active.buttons.first().alpha = 0.4f

        val decoded = ControlProfileSet.decode(ControlProfileSet.encode(set))
        assertNotNull("stored controls must decode", decoded)
        assertEquals(2, decoded!!.layouts.size)
        assertEquals(1, decoded.activeIndex)
        assertEquals("Thumbs", decoded.layouts[1].name)
        assertEquals(0.4f, decoded.layouts[1].buttons.first().alpha, 1e-4f)
        val original = decoded.layouts[0]
        assertEquals("BREAK", original.button("mine")!!.label)
        assertEquals(7f, original.spacing, 1e-4f)
    }

    @Test
    fun aLabelWithASeparatorOrNewlineIsStoredSafely() {
        val set = ControlProfileSet.defaults()
        set.active.buttons.first().label = "A|B"
        set.active.buttons.first().glyph = "+"
        val decoded = ControlProfileSet.decode(ControlProfileSet.encode(set))!!
        assertEquals("A|B", decoded.active.buttons.first().label)
        assertEquals("+", decoded.active.buttons.first().glyph)
    }

    @Test
    fun anUnreadableDocumentIsRejected() {
        assertNull(ControlProfileSet.decode(""))
        assertNull(ControlProfileSet.decode("something else\n1|2|3"))
        assertNull(ControlProfileSet.decode("mobcraft-controls 1\nactive|0\n"))
    }

    @Test
    fun profilesCanBeRemovedButOneAlwaysRemains() {
        val set = ControlProfileSet.defaults()
        set.add(ControlLayout.defaultLayout("Second"))
        assertTrue(set.removeAt(1))
        assertEquals(1, set.layouts.size)
        assertFalse("the last profile must stay", set.removeAt(0))
        assertEquals(ControlLayout.DEFAULT_NAME, set.active.name)
    }
}

/** Any button bound to an action must fire it; that is what makes buttons interchangeable. */
class ActionDispatcherTest {
    private val sink = RecordingSink()
    private val dispatcher = ActionDispatcher(sink, repeatSeconds = 0.4)

    @Test
    fun aHeldActionStaysDownUntilItIsReleased() {
        assertTrue(dispatcher.press(GameAction.MINE, 0.0))
        assertEquals(listOf("mine:true"), sink.calls)
        assertTrue(dispatcher.isHeld(GameAction.MINE))
        dispatcher.release(GameAction.MINE)
        assertEquals(listOf("mine:true", "mine:false"), sink.calls)
        assertFalse(dispatcher.isHeld(GameAction.MINE))
    }

    @Test
    fun aOneShotActionFiresOnceAndRepeatsWhileHeld() {
        dispatcher.press(GameAction.ATTACK, 0.0)
        assertEquals(listOf("attack"), sink.calls)
        // Holding a repeating action keeps it firing, one tick at a time
        dispatcher.tick(0.2)
        assertEquals("nothing is due yet", 1, sink.calls.size)
        dispatcher.tick(0.4)
        assertEquals(listOf("attack", "attack"), sink.calls)
        dispatcher.release(GameAction.ATTACK)
        assertEquals("releasing never fires a one-shot again", 2, sink.calls.size)
    }

    @Test
    fun theSameButtonCannotPressTwice() {
        dispatcher.press(GameAction.PLACE, 0.0)
        dispatcher.press(GameAction.PLACE, 0.0)
        assertEquals(listOf("place"), sink.calls)
    }

    @Test
    fun anUnassignedButtonDoesNothing() {
        assertFalse(dispatcher.press(GameAction.NONE, 0.0))
        assertTrue(sink.calls.isEmpty())
    }

    @Test
    fun everyBindableActionReachesTheGame() {
        val expected = mapOf(
            GameAction.ATTACK to "attack",
            GameAction.MINE to "mine:true",
            GameAction.PLACE to "place",
            GameAction.INTERACT to "interact",
            GameAction.JUMP to "jump:true",
            GameAction.FLY_DOWN to "fly:true",
            GameAction.SNEAK to "sneak:true",
            GameAction.SPRINT to "sprint:true",
            GameAction.OPEN_INVENTORY to "inventory",
            GameAction.EAT to "eat",
            GameAction.DROP to "drop",
            GameAction.NEXT_ITEM to "step:1",
            GameAction.PREVIOUS_ITEM to "step:-1",
            GameAction.SWITCH_ITEM to "switch",
            GameAction.EQUIP_LIGHT to "lantern",
            GameAction.CAMERA to "camera",
            GameAction.SLEEP to "sleep",
            GameAction.PAUSE to "pause",
        )
        for ((action, call) in expected) {
            sink.calls.clear()
            ActionDispatcher(sink).press(action, 0.0)
            assertTrue("$action must reach the game as $call", sink.calls.contains(call))
        }
        assertEquals("every action is covered", GameAction.bindable().size, expected.size)
    }

    @Test
    fun lettingGoOfEverythingReleasesEveryHeldAction() {
        dispatcher.press(GameAction.MINE, 0.0)
        dispatcher.press(GameAction.SNEAK, 0.0)
        dispatcher.releaseAll()
        assertTrue(sink.calls.contains("mine:false"))
        assertTrue(sink.calls.contains("sneak:false"))
        assertFalse(dispatcher.isHeld(GameAction.MINE))
    }
}
