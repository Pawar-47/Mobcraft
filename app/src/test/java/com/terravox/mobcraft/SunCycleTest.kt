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
        val rise = dir(0.25)
        assertEquals(1.0, rise[0], 1e-9)
        assertEquals(0.0, rise[1], 1e-9)
        val set = dir(0.75)
        assertEquals(-1.0, set[0], 1e-9)
        assertEquals(0.0, set[1], 1e-9)
    }

    @Test
    fun noonSunFacesTheDefaultCameraBelowTheZenith() {
        val noon = dir(0.5)
        assertEquals(Math.sin(SunCycle.MAX_ELEVATION), noon[1], 1e-9)
        assertTrue("the noon sun faces the default camera (looks down -Z)", noon[2] < 0.0)
    }

    @Test
    fun noonSunIsInsideTheDefaultView() {
        // Default camera: pitch -0.15 rad, vertical FOV 70 degrees, sun disc about 4.4 degrees in radius
        val topEdgeDeg = 35.0 + Math.toDegrees(-0.15)
        assertTrue(
            "the noon sun must be on screen without looking up",
            Math.toDegrees(SunCycle.MAX_ELEVATION) + 4.4 < topEdgeDeg,
        )
    }

    @Test
    fun sunIsUpInDaylightAndMoonIsUpAtNight() {
        assertTrue(dir(0.5)[1] > 0.3)
        assertTrue(dir(0.0)[1] < -0.3)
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
        SunCycle.sunlightColor(0.5, noon)

        assertEquals("sunlight must stay red-led at noon", 1.0f, noon[0], 1e-6f)
        assertTrue("a low sun must be warm (low blue)", dawn[2] < noon[2] - 0.2f)
        assertTrue("a low sun must be warmer than yellow-white", dawn[1] < noon[1])
        assertTrue("the sun must never go negative", dawn[2] > 0.3f)
    }
}
