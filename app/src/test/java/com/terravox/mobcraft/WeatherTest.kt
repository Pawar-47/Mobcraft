package com.terravox.mobcraft

import com.terravox.mobcraft.engine.BiomeId
import com.terravox.mobcraft.game.Precipitation
import com.terravox.mobcraft.game.Weather
import com.terravox.mobcraft.game.WeatherKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Regression tests for the weather cycle: long clear stretches, storms that fade in and out instead
 * of popping, thunder that strikes repeatedly during a thunderstorm (and never during plain rain),
 * snow over the cold biomes, no precipitation over the deserts, and drops that are anchored to the
 * world grid so they stay put while the camera moves.
 */
class WeatherTest {
    private fun dropsAt(
        time: Double,
        intensity: Double,
        precipitation: Precipitation,
        camX: Double = 24.0,
        camY: Double = 70.0,
        camZ: Double = -12.0,
    ): List<DoubleArray> {
        val out = ArrayList<DoubleArray>()
        Weather.collectDrops(camX, camY, camZ, time, intensity, precipitation, out)
        return out
    }

    /** First moment of a thunderstorm within 400 days (there always is one). */
    private fun findThunderstorm(): Double? {
        for (day in 0 until 400) {
            val dayStart = day * Weather.DAY_SECONDS
            for (step in 0 until 12) {
                val t = dayStart + step * (Weather.DAY_SECONDS / 12.0)
                if (Weather.kindAt(t) == WeatherKind.THUNDER) return t
            }
        }
        return null
    }

    @Test
    fun theSkyIsClearMostOfTheTimeAndWetsSometimes() {
        var clear = 0
        var wet = 0
        var t = 0.0
        while (t < 60 * Weather.DAY_SECONDS) {
            if (Weather.kindAt(t) == WeatherKind.CLEAR) clear++ else wet++
            t += 5.0
        }
        assertTrue("it has to rain sometimes", wet > 0)
        assertTrue("the sky must be clear most of the time", clear > wet * 2)
    }

    @Test
    fun intensityAgreesWithTheKind() {
        var t = 0.0
        while (t < 60 * Weather.DAY_SECONDS) {
            val kind = Weather.kindAt(t)
            val intensity = Weather.intensityAt(t)
            assertTrue("intensity must be normalised at $t", intensity >= 0.0 && intensity <= 1.0)
            if (kind == WeatherKind.CLEAR) {
                assertEquals("a clear sky must not precipitate at $t", 0.0, intensity, 1e-9)
            } else {
                assertTrue("a storm must have some strength at $t", intensity >= 0.0)
            }
            if (intensity > 1e-9) {
                assertTrue("precipitation needs a storm at $t", kind != WeatherKind.CLEAR)
            }
            t += 7.0
        }
    }

    @Test
    fun stormsFadeInAndOutInsteadOfPopping() {
        var sawPartial = false
        var sawFull = false
        var transitions = 0
        var previous = Weather.kindAt(0.0)
        var t = 0.0
        while (t < 60 * Weather.DAY_SECONDS) {
            val intensity = Weather.intensityAt(t)
            if (intensity > 0.0 && intensity < 0.95) sawPartial = true
            if (intensity >= 1.0 - 1e-9) sawFull = true
            val kind = Weather.kindAt(t)
            if (kind != previous) transitions++
            previous = kind
            t += 2.0
        }
        assertTrue("weather must fade in and out", sawPartial)
        assertTrue("a storm must reach full strength", sawFull)
        assertTrue("the weather must change from time to time", transitions > 4)
    }

    @Test
    fun coldBiomesGetSnowAndDesertsStayDry() {
        assertEquals(Precipitation.SNOW, Weather.precipitationFor(BiomeId.TUNDRA))
        assertEquals(Precipitation.SNOW, Weather.precipitationFor(BiomeId.TAIGA))
        assertEquals(Precipitation.SNOW, Weather.precipitationFor(BiomeId.PEAKS))
        assertEquals(Precipitation.NONE, Weather.precipitationFor(BiomeId.DESERT))
        assertEquals(Precipitation.NONE, Weather.precipitationFor(BiomeId.MESA))
        assertEquals(Precipitation.NONE, Weather.precipitationFor(BiomeId.SAVANNA))
        assertEquals(Precipitation.RAIN, Weather.precipitationFor(BiomeId.PLAINS))
        assertEquals(Precipitation.RAIN, Weather.precipitationFor(BiomeId.OCEAN))
        assertEquals(Precipitation.RAIN, Weather.precipitationFor(BiomeId.FOREST))
    }

    @Test
    fun snowFallsSlowerAndSmearsLessThanRain() {
        assertTrue(
            "snow must drift down far slower than rain",
            Weather.fallSpeed(Precipitation.SNOW) < Weather.fallSpeed(Precipitation.RAIN) * 0.25,
        )
        assertTrue(
            "a snow flake must be a speck, not a long streak",
            Weather.streakLength(Precipitation.SNOW) < Weather.streakLength(Precipitation.RAIN) * 0.4,
        )
    }

    @Test
    fun aStormFillsTheAirAroundTheCamera() {
        val drops = dropsAt(700.0, 1.0, Precipitation.RAIN)
        assertTrue("a full storm must have drops", drops.size > 60)
        assertTrue("drops must stay under the cap", drops.size <= Weather.MAX_DROPS)

        val reach = Weather.DROP_CELL * (Weather.DROP_SPAN + 1)
        var tilted = 0
        for (d in drops) {
            assertTrue("drop must surround the camera", Math.abs(d[0] - 24.0) <= reach)
            assertTrue("drop must surround the camera", Math.abs(d[2] + 12.0) <= reach)
            assertTrue(
                "drop must sit in the band above and below the camera",
                d[1] >= 70.0 - Weather.DROP_HEIGHT && d[1] <= 70.0 + Weather.DROP_HEIGHT,
            )
            assertEquals("the streak must be a falling segment", Weather.RAIN_STREAK, d[1] - d[4], 1e-9)
            if (Math.abs(d[0] - d[3]) > 1e-6) tilted++
        }
        assertTrue("rain must be blown sideways, not fall straight down", tilted > 0)
    }

    @Test
    fun aDrySkyAndADesertEmitNoDrop() {
        assertTrue("no intensity, no drop", dropsAt(700.0, 0.0, Precipitation.RAIN).isEmpty())
        assertTrue("a desert never rains", dropsAt(700.0, 1.0, Precipitation.NONE).isEmpty())
    }

    @Test
    fun heavierWeatherIsDenser() {
        val light = dropsAt(700.0, 0.3, Precipitation.RAIN).size
        val heavy = dropsAt(700.0, 1.0, Precipitation.RAIN).size
        assertTrue("a stronger storm must be denser", heavy > light)
    }

    @Test
    fun theFieldIsDeterministicAndFalls() {
        val a = dropsAt(700.0, 0.8, Precipitation.RAIN)
        val b = dropsAt(700.0, 0.8, Precipitation.RAIN)
        assertEquals("the same moment must give the same drops", a.size, b.size)
        for (i in a.indices) {
            assertTrue("drop $i must be identical", a[i].contentEquals(b[i]))
        }

        // A tenth of a second later at 19 blocks/s every drop is well over a block lower
        val later = dropsAt(700.1, 0.8, Precipitation.RAIN)
        var fallen = 0
        for (i in a.indices) {
            if (later[i][1] < a[i][1] - 1e-6) fallen++
        }
        assertTrue("drops must fall, not hover", fallen > a.size / 2)
    }

    @Test
    fun thunderstormsStrikeRepeatedly() {
        val storm = findThunderstorm()
        assertTrue("a thunderstorm must occur within 400 days", storm != null)
        val dayStart = Math.floor(storm!! / Weather.DAY_SECONDS) * Weather.DAY_SECONDS

        var flashPeak = 0.0
        val stamps = HashSet<Int>()
        var stampChanges = 0
        var previous = -1
        var t = dayStart
        while (t < dayStart + Weather.DAY_SECONDS) {
            if (Weather.kindAt(t) == WeatherKind.THUNDER) {
                val stamp = Weather.thunderStamp(t)
                if (stamp >= 0) stamps.add(stamp)
                if (previous >= 0 && stamp != previous) stampChanges++
                previous = stamp
                flashPeak = Math.max(flashPeak, Weather.flashAt(t))
            }
            t += 0.2
        }
        assertTrue("a lightning flash must be visible", flashPeak > 0.5)
        assertTrue("lightning must strike more than once per storm", stamps.size > 1)
        assertTrue("the strike must be announced again after it repeats", stampChanges > 0)
    }

    @Test
    fun plainRainNeverFlashes() {
        var t = 0.0
        while (t < 60 * Weather.DAY_SECONDS) {
            if (Weather.kindAt(t) == WeatherKind.RAIN) {
                assertEquals("only a thunderstorm may flash at $t", 0.0, Weather.flashAt(t), 1e-9)
                assertEquals("only a thunderstorm may rumble at $t", -1, Weather.thunderStamp(t))
            }
            t += 1.0
        }
    }
}
