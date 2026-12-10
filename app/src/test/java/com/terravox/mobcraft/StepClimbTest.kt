package com.terravox.mobcraft

import com.terravox.mobcraft.game.StepClimb
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Climbing a block lip must not snap the camera up a full block. The body still steps instantly
 * (AABB collision is exact), the view glides out the step over a fraction of a second, and the legs
 * get a stride impulse so the step reads as a step.
 */
class StepClimbTest {
    @Test
    fun aStepGlidesInsteadOfSnapping() {
        val lag = StepClimb.afterStep(0.0, StepClimb.STEP_HEIGHT)
        assertEquals("a step must be carried as camera lag", StepClimb.STEP_HEIGHT, lag, 1e-9)
        assertTrue("right after a step the pose must blend", StepClimb.climbing(lag))
        assertEquals("a full step must use the whole stride blend", 1.0, StepClimb.strideBlend(lag), 1e-9)

        // One 60 Hz frame later the camera still has most of the step to climb: no pop
        val oneFrame = StepClimb.decay(lag, 1.0 / 60.0)
        assertTrue("the camera must not snap up in one frame", oneFrame > lag * 0.8)
        assertTrue("the camera must already be moving", oneFrame < lag)

        // Within a second the glide has settled, so there is no permanent offset
        var remaining = lag
        var t = 0.0
        while (t < 1.0) {
            remaining = StepClimb.decay(remaining, 1.0 / 60.0)
            t += 1.0 / 60.0
        }
        assertTrue("the glide must settle within a second", remaining < 0.02)
        assertEquals("a settled camera must not drift", 0.0, StepClimb.decay(0.0, 0.016), 1e-9)
    }

    @Test
    fun aStaircaseCannotOutrunTheCamera() {
        var lag = 0.0
        repeat(12) { lag = StepClimb.afterStep(lag, StepClimb.STEP_HEIGHT) }
        assertTrue("a run of steps must clamp the lag", lag <= StepClimb.MAX_LAG + 1e-9)
        assertTrue("a single step must fit under the clamp", StepClimb.MAX_LAG >= StepClimb.STEP_HEIGHT)
        assertTrue("the clamp must still read as a climb", StepClimb.MAX_LAG > 0.5)
        assertTrue("the stride blend must stay normalised", StepClimb.strideBlend(lag) in 0.0..1.0)
        assertTrue("the glide must be quick enough to feel responsive", StepClimb.GLIDE_SECONDS < 0.4)
    }
}
