package com.terravox.mobcraft.game

import kotlin.math.cos
import kotlin.math.sin

/**
 * Sun and moon path. The sun rises in the east, climbs to [MAX_ELEVATION] at noon and sets in the
 * west; the moon follows the opposite arc. The path never reaches the zenith, and the noon sun sits
 * in front of the default camera (which looks down -Z), so the sun is visible through the day
 * instead of hanging straight overhead out of view. Pure JVM so it can be unit-tested.
 */
object SunCycle {
    /**
     * One full day/night cycle in seconds of real time. The old 6-minute cycle raced the sun across
     * the sky (a visible jump every second); a 20-minute day matches the reference's slow drift.
     */
    const val DAY_SECONDS = 1200.0

    /** Fraction of a day that has elapsed after [seconds] of play (wrapped into 0..1). */
    fun advance(timeOfDay: Double, seconds: Double): Double {
        val next = timeOfDay + seconds / DAY_SECONDS
        val wrapped = next % 1.0
        return if (wrapped < 0.0) wrapped + 1.0 else wrapped
    }

    /** Sunrise and sunset as fractions of a day (0 = midnight). */
    const val SUNRISE = 0.25
    const val SUNSET = 0.75

    /**
     * Highest the sun gets above the horizon, in radians. Kept at 20 degrees: the default camera's
     * top edge is about 26 degrees up, so a noon sun this low is fully on screen without the player
     * having to look up (a zenith sun was simply out of view, which is why the sun seemed to vanish).
     */
    val MAX_ELEVATION: Double = Math.toRadians(20.0)

    private fun angle(timeOfDay: Double): Double = (timeOfDay - 0.25) * Math.PI * 2

    /** Unit vector pointing at the sun (the moon is its negation), written into [out]. */
    fun direction(timeOfDay: Double, out: DoubleArray) {
        val a = angle(timeOfDay)
        out[0] = cos(a)
        out[1] = sin(a) * sin(MAX_ELEVATION)
        out[2] = -sin(a) * cos(MAX_ELEVATION)
    }

    /** Sine of the sun's elevation: 0 at sunrise and sunset, peak at noon. */
    fun elevation(timeOfDay: Double): Double = sin(angle(timeOfDay)) * sin(MAX_ELEVATION)

    /**
     * Warm sunlight colour for the current elevation: deep orange at the horizon (sunrise/sunset)
     * blending to near-white at noon, so long low sun casts warm light and short high sun is neutral.
     */
    fun sunlightColor(timeOfDay: Double, out: FloatArray) {
        val e = kotlin.math.max(0.0, elevation(timeOfDay))
        val warm = (1.0 - kotlin.math.min(1.0, e / 0.34)).coerceIn(0.0, 1.0)
        out[0] = (1.00).toFloat()
        out[1] = (0.97 - 0.28 * warm).toFloat()
        out[2] = (0.92 - 0.55 * warm).toFloat()
    }
}
