package com.terravox.mobcraft.game

/**
 * Built-in shader presets. They are deliberately chosen to look clearly different from each other
 * (the old single "Enhanced" toggle only nudged ambient light by 12%, which was invisible):
 * each pack grades the final image (exposure, contrast, saturation, warm/cool balance), tints the
 * sky, and changes water clarity, cloud brightness and how dark night gets.
 *
 * BSL-inspired, built with our own original values — no third-party shader code is used.
 */
class ShaderPack(
    val id: String,
    val label: String,
    /** Multiplier on the final image. */
    val exposure: Float,
    /** 1.0 = unchanged, >1 increases contrast. */
    val contrast: Float,
    /** 1.0 = vanilla saturation, >1 vivid, <1 muted. */
    val saturation: Float,
    /** -1 cool/blue .. +1 warm/orange. */
    val warmth: Float,
    val skyTintR: Float,
    val skyTintG: Float,
    val skyTintB: Float,
    /** Water opacity (lower = clearer). */
    val waterAlpha: Float,
    /** Cloud brightness multiplier. */
    val cloudBrightness: Float,
    /** Ambient light multiplier at midnight (vanilla is 0.30). */
    val nightLightMul: Float,
    /** 0 = no sun halo, 1 = strong halo. */
    val sunGlow: Float,
)

object ShaderPacks {
    val VANILLA = ShaderPack(
        "vanilla", "Vanilla",
        1.00f, 1.00f, 1.00f, 0.00f,
        0.00f, 0.00f, 0.00f,
        0.76f, 1.00f, 0.30f, 0.00f,
    )

    val ENHANCED = ShaderPack(
        "enhanced", "Enhanced",
        1.08f, 1.06f, 1.12f, 0.18f,
        0.03f, 0.02f, 0.01f,
        0.68f, 1.05f, 0.34f, 0.35f,
    )

    /** Warm sunlight, cool shadows, punchy colours — the BSL-inspired look. */
    val LUMEN = ShaderPack(
        "lumen", "Lumen",
        1.16f, 1.22f, 1.30f, 0.55f,
        0.07f, 0.03f, -0.02f,
        0.60f, 1.10f, 0.44f, 0.90f,
    )

    /** Cool, vivid, misty — turquoise grading with soft light. */
    val AURORA = ShaderPack(
        "aurora", "Aurora",
        1.05f, 1.14f, 1.38f, -0.45f,
        -0.03f, 0.03f, 0.07f,
        0.56f, 0.94f, 0.30f, 0.60f,
    )

    val ALL: List<ShaderPack> = listOf(VANILLA, ENHANCED, LUMEN, AURORA)

    fun byIndex(index: Int): ShaderPack = if (index in ALL.indices) ALL[index] else VANILLA

    fun indexOf(id: String): Int = ALL.indexOfFirst { it.id == id }.let { if (it < 0) 0 else it }

    /**
     * CPU mirror of the GLSL `grade()` used by the terrain/entity shaders, so the presets can be
     * verified on the JVM (keep the two in sync if the shader formula changes).
     */
    fun gradeReference(pack: ShaderPack, r: Float, g: Float, b: Float): FloatArray {
        var cr = r * pack.exposure
        var cg = g * pack.exposure
        var cb = b * pack.exposure
        val l = cr * 0.299f + cg * 0.587f + cb * 0.114f
        cr = l + (cr - l) * pack.saturation
        cg = l + (cg - l) * pack.saturation
        cb = l + (cb - l) * pack.saturation
        cr = ((cr - 0.5f) * pack.contrast + 0.5f).coerceIn(0f, 1.5f)
        cg = ((cg - 0.5f) * pack.contrast + 0.5f).coerceIn(0f, 1.5f)
        cb = ((cb - 0.5f) * pack.contrast + 0.5f).coerceIn(0f, 1.5f)
        cr *= 1f + pack.warmth * 0.12f
        cg *= 1f + pack.warmth * 0.02f
        cb *= 1f - pack.warmth * 0.12f
        return floatArrayOf(cr, cg, cb)
    }
}
