package com.terravox.mobcraft

import com.terravox.mobcraft.game.SunCycle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The sun must rise in the east, be visible through the day and set; the moon takes the night. */
class SunCycleTest {
    private fun dir(t: Double): DoubleArray = DoubleArray(3).also { SunCycle.direction(t, it) }

    @Test
    fun directionIsUnitLength() {
        for (i in 0 until 200) {
            val d = dir(i / 200.0)
            assertEquals(1.0, Math.sqrt(d[0] * d[0] + d[1] * d[1] + d[2] * d[2]), 1e-9)
        }
    }

    @Test
    fun sunRisesInTheEastAndSetsInTheWest() {
        val rise = dir(SunCycle.SUNRISE)
        assertEquals(1.0, rise[0], 1e-9)
        assertEquals(0.0, rise[1], 1e-9)
        val set = dir(SunCycle.SUNSET)
        assertEquals(-1.0, set[0], 1e-9)
        assertEquals(0.0, set[1], 1e-9)
    }

    @Test
    fun theSunPassesThroughTheZenithAtNoon() {
        // Java: the sun is directly overhead at 12:00, so its direction is straight up
        val noon = dir(SunCycle.NOON)
        assertEquals(0.0, noon[0], 1e-9)
        assertEquals(1.0, noon[1], 1e-9)
        assertEquals(1.0, SunCycle.elevation(SunCycle.NOON), 1e-9)
        // and the moon is its exact opposite, so it is overhead at midnight
        val midnight = dir(SunCycle.MIDNIGHT)
        assertEquals(0.0, midnight[0], 1e-9)
        assertEquals(-1.0, midnight[1], 1e-9)
    }

    @Test
    fun sunIsUpInDaylightAndMoonIsUpAtNight() {
        assertTrue(dir(SunCycle.NOON)[1] > 0.3)
        assertTrue(dir(SunCycle.MIDNIGHT)[1] < -0.3)
    }

    @Test
    fun theClockRunsFromJavaDawn() {
        assertEquals(6, SunCycle.clockHour(SunCycle.SUNRISE))
        assertEquals(12, SunCycle.clockHour(SunCycle.NOON))
        assertEquals(18, SunCycle.clockHour(SunCycle.SUNSET))
        assertEquals(0, SunCycle.clockHour(SunCycle.MIDNIGHT))
    }

    @Test
    fun theMoonCyclesThroughEightPhases() {
        assertEquals(0, SunCycle.moonPhase(0))
        assertEquals(0, SunCycle.moonPhase(8))
        assertEquals(4, SunCycle.moonPhase(4))
        assertEquals(7, SunCycle.moonPhase(-1))
        assertEquals(1.0, SunCycle.moonLitFraction(0), 1e-9)
        assertEquals(0.0, SunCycle.moonLitFraction(4), 1e-9)
        assertTrue("a quarter moon must be half lit", SunCycle.moonLitFraction(2) in 0.4..0.6)
    }

    @Test
    fun elevationMatchesTheDirection() {
        for (i in 0 until 50) {
            val t = i / 50.0
            assertEquals(dir(t)[1], SunCycle.elevation(t), 1e-12)
        }
    }

    @Test
    fun aDayLastsAboutTwentyMinutes() {
        assertTrue("a day must not race by", SunCycle.DAY_SECONDS >= 900.0)
        assertTrue("a day must still change within a session", SunCycle.DAY_SECONDS <= 2400.0)
        // Ten seconds of play must move the sun by a fraction of a percent of the sky
        val moved = SunCycle.advance(SunCycle.SUNRISE, 10.0) - SunCycle.SUNRISE
        assertTrue("the sun must drift slowly: $moved", moved > 0.0 && moved < 0.02)
        // A full day returns to the same point, and the cycle wraps through midnight
        assertEquals(SunCycle.SUNRISE, SunCycle.advance(SunCycle.SUNRISE, SunCycle.DAY_SECONDS), 1e-9)
        assertEquals(0.5, SunCycle.advance(0.9, SunCycle.DAY_SECONDS * 0.6), 1e-9)
        assertEquals(0.0, SunCycle.advance(0.0, 0.0), 1e-9)
    }

    @Test
    fun sunlightIsWarmAtTheHorizonAndWhiteAtNoon() {
        val dawn = FloatArray(3)
        SunCycle.sunlightColor(SunCycle.SUNRISE + 0.005, dawn)
        val noon = FloatArray(3)
        SunCycle.sunlightColor(SunCycle.NOON, noon)

        assertTrue("noon sunlight must be red-led", noon[0] == 1.0f)
        assertTrue("noon sunlight must be almost white", noon[2] > 0.9f)
        assertTrue("a low sun must be warm (low blue)", dawn[2] < noon[2] - 0.2f)
        assertTrue("a low sun must be warmer than white", dawn[1] < noon[1])
        assertTrue("the sun must never go negative", dawn[2] > 0.3f)
    }
}
