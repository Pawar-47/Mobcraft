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
}
