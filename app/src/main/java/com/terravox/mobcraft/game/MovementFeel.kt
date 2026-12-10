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


/**
 * Block climbing. The body steps up a full block instantly (that is how AABB stepping works), but
 * the camera must glide up instead of snapping, and the legs need a stride impulse so the step reads
 * as a step rather than a teleport: a step adds to a lag that decays exponentially, so the view
 * rises smoothly over about a fifth of a second.
 */
object StepClimb {
    /** Height the character steps over without jumping (one block plus the collision margin). */
    const val STEP_HEIGHT = 1.02

    /** Largest lag the camera may carry after a run of steps (so a stair climb stays readable). */
    const val MAX_LAG = 0.9

    /** Time constant of the glide, in seconds (about 0.16 s to settle most of a step). */
    const val GLIDE_SECONDS = 0.16

    /** How much of the climb pose to blend in, 0 when settled and 1 right after a full step. */
    fun strideBlend(lag: Double): Double = (lag / STEP_HEIGHT).coerceIn(0.0, 1.0)

    /** Lag after stepping up [step] blocks: clamped, so a stair never outruns the camera. */
    fun afterStep(lag: Double, step: Double): Double = Math.min(MAX_LAG, lag + step)

    /** Distance the camera still has to climb this frame (positive = below the new eye height). */
    fun decay(lag: Double, dt: Double): Double {
        if (lag <= 0.0) return 0.0
        return Math.max(0.0, lag * Math.exp(-dt / GLIDE_SECONDS))
    }

    /** True while a step is still gliding, so the pose can blend in and out smoothly. */
    fun climbing(lag: Double): Boolean = lag > 0.01
}
