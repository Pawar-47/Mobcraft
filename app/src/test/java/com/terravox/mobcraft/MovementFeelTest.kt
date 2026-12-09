package com.terravox.mobcraft

import com.terravox.mobcraft.game.FlightControl
import com.terravox.mobcraft.game.WalkBob
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Regression tests for the two movement faults reported from gameplay: creative flight could not
 * be stopped, and the walking bob read as continuous jumping.
 */
class MovementFeelTest {
    @Test
    fun releasingFlyUpStopsAscending() {
        assertEquals(FlightControl.SPEED, FlightControl.verticalSpeed(true, false), 1e-9)
        // The bug: after releasing the ascend control the player kept climbing
        assertEquals("released ascend must stop immediately", 0.0, FlightControl.verticalSpeed(false, false), 1e-9)
    }

    @Test
    fun descendWorksAndHoldsAltitude() {
        assertEquals(-FlightControl.SPEED, FlightControl.verticalSpeed(false, true), 1e-9)
        assertEquals("releasing descend must stop immediately", 0.0, FlightControl.verticalSpeed(false, false), 1e-9)
    }

    @Test
    fun opposingInputsCancel() {
        assertEquals(0.0, FlightControl.verticalSpeed(true, true), 1e-9)
    }

    @Test
    fun walkingBobIsSubtle() {
        var phase = 0.0
        val dt = 1.0 / 60.0
        var peakRise = 0.0
        var peakSway = 0.0
        // Simulate 4 seconds of vanilla walking speed (4.7 blocks/s)
        repeat(240) {
            phase = WalkBob.advance(phase, 4.7, dt, true)
            peakRise = maxOf(peakRise, WalkBob.eyeRise(phase, true))
            peakSway = maxOf(peakSway, Math.abs(WalkBob.eyeSway(phase, true)))
        }
        assertTrue("walk bob must stay under 4 cm", peakRise <= 0.03)
        assertTrue("walk sway must stay under 5 cm", peakSway <= 0.03)
    }

    @Test
    fun standingStillHasNoBobAndAirborneHasNoBob() {
        assertEquals(0.0, WalkBob.eyeRise(1.0, false), 1e-9)
        assertEquals(0.0, WalkBob.eyeSway(1.0, false), 1e-9)
        // Phase must not advance while airborne or standing (jumping is not walking)
        assertEquals(0.5, WalkBob.advance(0.5, 4.7, 0.016, false), 1e-9)
        assertEquals(0.5, WalkBob.advance(0.5, 0.0, 0.016, true), 1e-9)
    }

    @Test
    fun bobCyclesAboutOncePerBlockAndAHalf() {
        // Walking one full cycle: advance() must accumulate 2*pi over CYCLE_BLOCKS at any speed
        val speed = 4.7
        val dtPerCycle = WalkBob.CYCLE_BLOCKS / speed
        val phase = WalkBob.advance(0.0, speed, dtPerCycle, true)
        assertEquals(Math.PI * 2, phase, 1e-9)
    }
}
