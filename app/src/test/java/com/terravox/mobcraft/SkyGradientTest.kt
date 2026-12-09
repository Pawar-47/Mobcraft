package com.terravox.mobcraft

import com.terravox.mobcraft.game.SkyGradient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Regression tests for the sky gradient. The old inverse-matrix sky produced a glitched image on
 * device; the replacement is plain screen-space maths, pinned here.
 */
class SkyGradientTest {
    private val fov = Math.toRadians(70.0)

    @Test
    fun levelCameraPutsHorizonAtScreenCentre() {
        assertEquals(0.5, SkyGradient.horizonScreenY(0.0, fov), 1e-6)
    }

    @Test
    fun lookingUpMovesHorizonDown() {
        val up = SkyGradient.horizonScreenY(Math.toRadians(30.0), fov)
        val down = SkyGradient.horizonScreenY(Math.toRadians(-30.0), fov)
        assertTrue("looking up must put the horizon lower on screen, got $up", up < 0.5)
        assertTrue("looking down must put the horizon higher on screen, got $down", down > 0.5)
    }

    @Test
    fun topOfScreenIsSkyAndBottomIsGround() {
        val horizon = SkyGradient.horizonScreenY(0.0, fov)
        assertEquals("top of the screen is full sky", 1.0, SkyGradient.upFactor(1.0, horizon), 1e-6)
        assertEquals("bottom of the screen is below the horizon", 0.0, SkyGradient.upFactor(0.0, horizon), 1e-6)
        assertEquals("at the horizon the gradient is zero", 0.0, SkyGradient.upFactor(horizon, horizon), 1e-6)
    }

    @Test
    fun gradientIsMonotonicAndBounded() {
        val horizon = SkyGradient.horizonScreenY(Math.toRadians(-10.0), fov)
        var previous = -1.0
        var y = 0.0
        while (y <= 1.0) {
            val t = SkyGradient.gradientT(y, horizon)
            assertTrue("gradient must stay in 0..1", t >= 0.0 && t <= 1.0)
            assertTrue("gradient must never decrease as we look up", t >= previous - 1e-9)
            previous = t
            y += 0.05
        }
        // With the horizon low on screen the top is nearly, but not necessarily fully, zenith
        assertTrue("top of the screen must be close to the zenith colour, got $previous", previous > 0.8)
    }

    @Test
    fun extremePitchStaysFinite() {
        val straightUp = SkyGradient.horizonScreenY(Math.toRadians(89.0), fov)
        val straightDown = SkyGradient.horizonScreenY(Math.toRadians(-89.0), fov)
        assertTrue(straightUp.isFinite() && straightDown.isFinite())
        assertTrue("straight up pushes the horizon far below the screen", straightUp < 0.0)
        assertTrue("straight down pushes the horizon far above the screen", straightDown > 1.0)
    }
}
