package com.terravox.mobcraft.game

/**
 * Creative-flight vertical control. The previous implementation only reacted to a jump press and
 * left the player climbing with no way to stop; vertical speed must follow the *held* input every
 * frame so releasing either control stops the movement immediately.
 */
object FlightControl {
    /** Vertical flight speed in blocks per second (vanilla-ish, gentle). */
    const val SPEED = 7.5

    fun verticalSpeed(flyUpHeld: Boolean, flyDownHeld: Boolean): Double = when {
        flyUpHeld && !flyDownHeld -> SPEED
        flyDownHeld && !flyUpHeld -> -SPEED
        // Neither held (or both): hold altitude exactly
        else -> 0.0
    }
}

/**
 * Vanilla walking camera bob: a gentle sway proportional to distance walked. It must stay very
 * small — the old fixed-frequency sine lifted the camera enough to read as continuous jumping.
 */
object WalkBob {
    /** One bob cycle per this many blocks walked. */
    const val CYCLE_BLOCKS = 1.4

    /** Peak vertical eye rise (blocks). Vanilla is ~0.05 with head bob; keep it subtle. */
    const val PEAK_RISE = 0.025

    /** Peak side-to-side sway (blocks). */
    const val PEAK_SWAY = 0.028

    /** Phase advance for this frame; zero while standing still. */
    fun advance(phase: Double, horizSpeed: Double, dt: Double, onGround: Boolean): Double {
        if (!onGround || horizSpeed <= 0.4) return phase
        return phase + (horizSpeed / CYCLE_BLOCKS) * dt * Math.PI * 2
    }

    /** Vertical eye offset for the current phase (never more than [PEAK_RISE] + sway). */
    fun eyeRise(phase: Double, walking: Boolean): Double =
        if (walking) Math.abs(Math.sin(phase)) * PEAK_RISE else 0.0

    /** Side sway for the current phase. */
    fun eyeSway(phase: Double, walking: Boolean): Double =
        if (walking) Math.sin(phase) * PEAK_SWAY else 0.0
}
