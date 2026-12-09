package com.terravox.mobcraft.game

/**
 * Screen-space sky gradient maths.
 *
 * The previous implementation rebuilt a world-space ray per pixel from the inverse
 * view-projection. That is numerically fragile in `mediump` on mobile GPUs and produced a
 * glitched sky, so the gradient is computed in screen space instead: for a pinhole camera with
 * no roll, the horizon sits at a fixed screen height that depends only on pitch and field of
 * view. Both the Kotlin side and the shader use these formulas (kept in sync by tests).
 */
object SkyGradient {
    /** Screen-space Y (0 = bottom, 1 = top) of the horizon for the given pitch/FOV, in radians. */
    fun horizonScreenY(pitchRad: Double, fovRad: Double): Double {
        val halfTan = Math.tan(fovRad / 2.0)
        if (halfTan <= 1e-6) return 0.5
        // Looking up (pitch > 0) pushes the horizon down the screen, hence the negative sign.
        val ndc = -Math.tan(pitchRad) / halfTan
        return (ndc * 0.5) + 0.5
    }

    /** 0 at/below the horizon, 1 at the top of the screen; the shader's `up` term. */
    fun upFactor(screenY: Double, horizonY: Double): Double {
        return Math.max(0.0, Math.min(1.0, (screenY - horizonY) * 2.2))
    }

    /** Blend factor from horizon colour to zenith colour. */
    fun gradientT(screenY: Double, horizonY: Double): Double {
        return Math.pow(upFactor(screenY, horizonY), 0.65)
    }
}
