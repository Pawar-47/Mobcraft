package com.terravox.mobcraft.game

import com.terravox.mobcraft.engine.BiomeId

/** What the sky is doing: clear, raining, or a thunderstorm. */
enum class WeatherKind { CLEAR, RAIN, THUNDER }

/** What actually falls out of the sky where the player stands. */
enum class Precipitation { NONE, RAIN, SNOW }

/**
 * Minecraft-style weather, built from scratch: long clear stretches broken by a wet window once in
 * a while, the occasional thunderstorm with lightning, rain over temperate biomes and snow over the
 * cold ones — and no precipitation at all over deserts and mesas.
 *
 * The cycle is derived from the elapsed game time alone, so it needs no save state and replays
 * identically after a reload. This is pure JVM logic: [VoxelGame] owns the state, dims the sky and
 * fires the thunder, [GLRenderer] turns the emitted drops into streaks.
 */
object Weather {
    /** One in-game day in seconds of elapsed game time (the sky cycle is 20 real minutes). */
    const val DAY_SECONDS = 1200.0

    /** Days that roll below this stay dry: roughly half of them. */
    const val DRY_THRESHOLD = 0.52

    /** Part of a day over which a storm fades in and out, so weather never pops. */
    const val RAMP_FRACTION = 24.0 / DAY_SECONDS

    /** Spacing of the precipitation grid, in blocks. */
    const val DROP_CELL = 1.6

    /** The grid reaches this many cells around the camera. */
    const val DROP_SPAN = 9

    /** Height of the falling band, in blocks: drops wrap from the top back to the bottom. */
    const val DROP_HEIGHT = 20.0

    /** Fall speed in blocks per second — rain rushes down, snow drifts. */
    const val RAIN_FALL_SPEED = 19.0
    const val SNOW_FALL_SPEED = 2.2

    /** Visible length of a drop, in blocks. */
    const val RAIN_STREAK = 0.85
    const val SNOW_STREAK = 0.16

    /** Rain is blown sideways; snow sways slowly with the wind. */
    const val RAIN_SLANT = 0.16
    const val SNOW_SWAY = 0.55

    /** Hard cap on the drops emitted in one frame. */
    const val MAX_DROPS = 700

    private const val STRIKE_INTERVAL = 9.5
    private const val STRIKE_JITTER = 3.0
    private const val FLASH_SECONDS = 0.42
    private const val MAX_STRIKES = 48

    private class DayPlan(val kind: WeatherKind, val start: Double, val end: Double)

    /** Precipitation is a property of the biome, exactly as it decides the tint elsewhere. */
    fun precipitationFor(biomeId: Int): Precipitation = when (biomeId) {
        BiomeId.DESERT, BiomeId.MESA, BiomeId.SAVANNA -> Precipitation.NONE
        BiomeId.TUNDRA, BiomeId.TAIGA, BiomeId.PEAKS -> Precipitation.SNOW
        else -> Precipitation.RAIN
    }

    fun fallSpeed(precipitation: Precipitation): Double =
        if (precipitation == Precipitation.SNOW) SNOW_FALL_SPEED else RAIN_FALL_SPEED

    fun streakLength(precipitation: Precipitation): Double =
        if (precipitation == Precipitation.SNOW) SNOW_STREAK else RAIN_STREAK

    /** Weather at [timeSeconds] of elapsed game time, including the fade in and out. */
    fun kindAt(timeSeconds: Double): WeatherKind {
        if (timeSeconds < 0) return WeatherKind.CLEAR
        val day = Math.floor(timeSeconds / DAY_SECONDS).toLong()
        val plan = planFor(day)
        if (plan.kind == WeatherKind.CLEAR) return WeatherKind.CLEAR
        val f = (timeSeconds - day * DAY_SECONDS) / DAY_SECONDS
        val ramp = RAMP_FRACTION
        return if (f >= plan.start - ramp && f <= plan.end + ramp) plan.kind else WeatherKind.CLEAR
    }

    /** How hard it is precipitating (0 = dry, 1 = a full storm). */
    fun intensityAt(timeSeconds: Double): Double {
        if (timeSeconds < 0) return 0.0
        val day = Math.floor(timeSeconds / DAY_SECONDS).toLong()
        val plan = planFor(day)
        if (plan.kind == WeatherKind.CLEAR) return 0.0
        val f = (timeSeconds - day * DAY_SECONDS) / DAY_SECONDS
        val ramp = RAMP_FRACTION
        val rising = ((f - (plan.start - ramp)) / ramp).coerceIn(0.0, 1.0)
        val falling = (((plan.end + ramp) - f) / ramp).coerceIn(0.0, 1.0)
        return Math.min(rising, falling)
    }

    /**
     * Identifier of the most recent lightning strike inside a thunderstorm, or -1 when nothing has
     * struck yet: [VoxelGame] plays the thunder once per new value.
     */
    fun thunderStamp(timeSeconds: Double): Int {
        if (timeSeconds < 0) return -1
        val day = Math.floor(timeSeconds / DAY_SECONDS).toLong()
        val plan = planFor(day)
        if (plan.kind != WeatherKind.THUNDER) return -1
        val start = day * DAY_SECONDS + plan.start * DAY_SECONDS
        val end = day * DAY_SECONDS + plan.end * DAY_SECONDS
        if (timeSeconds < start || timeSeconds > end) return -1
        var last = -1
        for (k in 0 until MAX_STRIKES) {
            if (strikeTime(day, start, k) > timeSeconds) break
            last = k
        }
        if (last < 0) return -1
        return (day * MAX_STRIKES).toInt() + last
    }

    /** Brightness of a lightning flash (0 = none, 1 = the instant of the strike). */
    fun flashAt(timeSeconds: Double): Double {
        if (timeSeconds < 0) return 0.0
        val day = Math.floor(timeSeconds / DAY_SECONDS).toLong()
        val plan = planFor(day)
        if (plan.kind != WeatherKind.THUNDER) return 0.0
        val start = day * DAY_SECONDS + plan.start * DAY_SECONDS
        val end = day * DAY_SECONDS + plan.end * DAY_SECONDS
        if (timeSeconds < start || timeSeconds > end + FLASH_SECONDS) return 0.0
        var last = -1.0
        for (k in 0 until MAX_STRIKES) {
            val ts = strikeTime(day, start, k)
            if (ts > timeSeconds) break
            last = ts
        }
        if (last < 0) return 0.0
        val since = timeSeconds - last
        if (since < 0 || since > FLASH_SECONDS) return 0.0
        return 1.0 - since / FLASH_SECONDS
    }

    /**
     * Emits the visible drops around the camera as line segments
     * `[x0, y0, z0, x1, y1, z1]` in world space. Cells are anchored to the world grid (not the
     * camera), so the field stays put while the player walks through it.
     */
    fun collectDrops(
        camX: Double,
        camY: Double,
        camZ: Double,
        timeSeconds: Double,
        intensity: Double,
        precipitation: Precipitation,
        out: MutableList<DoubleArray>,
    ) {
        out.clear()
        if (precipitation == Precipitation.NONE || timeSeconds < 0) return
        val strength = intensity.coerceIn(0.0, 1.0)
        if (strength <= 0.02) return

        val speed = fallSpeed(precipitation)
        val streak = streakLength(precipitation)
        val snow = precipitation == Precipitation.SNOW
        val top = camY + DROP_HEIGHT * 0.8
        val baseX = Math.floor(camX / DROP_CELL).toLong()
        val baseZ = Math.floor(camZ / DROP_CELL).toLong()
        // Snow flakes are sparser than rain drops at the same storm strength
        val coverage = (0.12 + 0.88 * strength) * if (snow) 0.70 else 1.0

        for (dz in -DROP_SPAN..DROP_SPAN) {
            for (dx in -DROP_SPAN..DROP_SPAN) {
                if (out.size >= MAX_DROPS) return
                val cx = baseX + dx
                val cz = baseZ + dz
                if (hash01(cx * 73856093L xor (cz * 19349663L), 0x51ED270BL) > coverage) continue
                val jitterX = hash01(cx * 83492791L xor (cz * 31415926L), 0x1B56C4E9L)
                val jitterZ = hash01(cx * 29712150L xor (cz * 63641362L), 0x68E31DA4L)
                val phase = hash01(cx * 15485863L xor (cz * 32452843L), 0x2545F491L)
                val x = (cx + jitterX) * DROP_CELL
                val z = (cz + jitterZ) * DROP_CELL
                val fallen = (timeSeconds * speed + phase * DROP_HEIGHT) % DROP_HEIGHT
                val y = top - fallen
                val lean = if (snow) {
                    SNOW_SWAY * Math.sin(timeSeconds * 1.7 + phase * Math.PI * 2.0)
                } else {
                    RAIN_SLANT
                }
                out.add(
                    doubleArrayOf(
                        x, y, z,
                        x - lean * streak, y - streak, z + lean * streak * 0.5,
                    ),
                )
            }
        }
    }

    /**
     * Whether [day] is wet, and when the wet window runs: a full plan per day keeps the cycle
     * readable and lets every part of it be tested.
     */
    private fun planFor(day: Long): DayPlan {
        if (hash01(day, 0x2545F4914F6CDD1DL) < DRY_THRESHOLD) {
            return DayPlan(WeatherKind.CLEAR, 0.0, 0.0)
        }
        val start = 0.18 + hash01(day, 0x1B56C4E9F17D3A55L) * 0.45
        val length = 0.20 + hash01(day, 0x68E31DA4B2C1F5E7L) * 0.25
        val kind = if (hash01(day, 0x7F4A7C15E9B5D2A3L) > 0.78) {
            WeatherKind.THUNDER
        } else {
            WeatherKind.RAIN
        }
        return DayPlan(kind, start, Math.min(1.0, start + length))
    }

    private fun strikeTime(day: Long, stormStartSeconds: Double, k: Int): Double =
        stormStartSeconds + k * STRIKE_INTERVAL + hash01(day * 4099L + k, 0x3C6EF372FE94F82BL) * STRIKE_JITTER

    /** Deterministic 0..1 hash of a world cell and a salt. */
    private fun hash01(value: Long, salt: Long): Double {
        var h = value * -7046029254386353131L + salt
        h = h xor (h ushr 33)
        h *= -4658895280553007687L
        h = h xor (h ushr 29)
        h *= -7723592293110705685L
        h = h xor (h ushr 32)
        return (h ushr 11).toDouble() / 9007199254740992.0
    }
}
