package com.terravox.mobcraft.game

import kotlin.math.cos
import kotlin.math.sin

/**
 * Java Edition day/night cycle and celestial motion.
 *
 * One full day lasts 20 real minutes (24,000 ticks at 20 tps), exactly the Java cycle:
 * **06:00 sunrise at [SUNRISE], 12:00 noon with the sun overhead at [NOON], 18:00 sunset at
 * [SUNSET] and 00:00 midnight with the moon overhead at [MIDNIGHT]**. The sun and moon travel the
 * same great circle across the sky (east horizon, zenith, west horizon), the moon is its exact
 * opposite so it is overhead at midnight, and both are coloured by the sun's elevation. The stars are
 * a fixed field on the same celestial sphere, so they rotate once per day around the same
 * north-south axis, and the moon runs through the Java 8-phase cycle (full moon on day 0).
 *
 * Pure JVM so the whole cycle is unit-testable.
 */
object SunCycle {
    /** One full day/night cycle in seconds of real time (Java: 20 minutes). */
    const val DAY_SECONDS = 1200.0

    /** Java day ticks: one day is 24,000 ticks of 1/20 s. */
    const val DAY_TICKS = 24000

    /** Fractions of a day for the Java clock: 06:00, 12:00, 18:00 and 00:00. */
    const val SUNRISE = 0.0
    const val NOON = 0.25
    const val SUNSET = 0.5
    const val MIDNIGHT = 0.75

    /** Clock hour offset: fraction 0 is 06:00 in Java, not midnight. */
    const val SUNRISE_HOUR = 6

    /** Fraction of a day that has elapsed after [seconds] of play (wrapped into 0..1). */
    fun advance(timeOfDay: Double, seconds: Double): Double {
        val next = timeOfDay + seconds / DAY_SECONDS
        val wrapped = next % 1.0
        return if (wrapped < 0.0) wrapped + 1.0 else wrapped
    }

    private fun angle(timeOfDay: Double): Double = timeOfDay * Math.PI * 2.0

    /**
     * Unit vector pointing at the sun, written into [out]; the moon is its negation. The sun rises
     * in the east (+X), passes through the zenith at noon and sets in the west (-X), exactly the
     * Java celestial path.
     */
    fun direction(timeOfDay: Double, out: DoubleArray) {
        val a = angle(timeOfDay)
        out[0] = cos(a)
        out[1] = sin(a)
        out[2] = 0.0
    }

    /** Sine of the sun's elevation: 0 at sunrise and sunset, 1 overhead at noon, -1 at midnight. */
    fun elevation(timeOfDay: Double): Double = sin(angle(timeOfDay))

    /** Clock hour (0..23) shown to the player: fraction 0 is 06:00. */
    fun clockHour(timeOfDay: Double): Int {
        val hour = Math.floor(timeOfDay * 24.0).toInt() + SUNRISE_HOUR
        return ((hour % 24) + 24) % 24
    }

    /**
     * Warm sunlight colour for the current elevation: deep orange at the horizon (sunrise and
     * sunset) blending to near-white overhead, the Java morning and evening light.
     */
    fun sunlightColor(timeOfDay: Double, out: FloatArray) {
        val e = Math.max(0.0, elevation(timeOfDay))
        val warm = (1.0 - Math.min(1.0, e / 0.45)).coerceIn(0.0, 1.0)
        out[0] = 1.00f
        out[1] = (0.97 - 0.28 * warm).toFloat()
        out[2] = (0.92 - 0.55 * warm).toFloat()
    }

    /** Java moon phase for a day index: 0 = full moon, 4 = new moon, then it waxes back. */
    fun moonPhase(dayIndex: Long): Int {
        val phase = (dayIndex % 8L).toInt()
        return if (phase < 0) phase + 8 else phase
    }

    /** Lit fraction of the moon's disc for a phase (1 full, 0 new). */
    fun moonLitFraction(phase: Int): Double =
        cos(2.0 * Math.PI * (phase / 8.0)) * 0.5 + 0.5
}
