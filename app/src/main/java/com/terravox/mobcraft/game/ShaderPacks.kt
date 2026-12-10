package com.terravox.mobcraft.game

/**
 * Built-in shader presets. They are deliberately different from each other (the old single
 * "Enhanced" toggle only nudged ambient light by 12%, which was invisible): each pack grades the
 * final image (exposure, contrast, saturation, warm/cool balance), can apply filmic tone mapping,
 * vignette and dither, tints the sky, and changes water clarity, cloud brightness and how dark
 * night gets. [NOIR] is the showpiece preset — a fully loaded look inspired by the quality of
 * premium packs such as Unbound, built entirely from our own shader code.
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
    /** 0 = off, 1 = full filmic (ACES-like) tone mapping. */
    val filmic: Float,
    /** 0 = off, 0.35 = strong corner darkening. */
    val vignette: Float,
    /** Amplitude of the dither that removes colour banding. */
    val dither: Float,
    /** Animated flowing water surface. */
    val animatedWater: Boolean,
    /** Strength of the bloom/glow composite (0 = off). */
    val bloomStrength: Float = 0f,
    /** Unsharp-mask strength on the final image: real sharpening, not more contrast. */
    val sharpen: Float = 0f,
    /** Warm split-tone pushed into the highlights (0 = off). */
    val splitWarm: Float = 0f,
    /** Cool split-tone pushed into the shadows (0 = off). */
    val splitCool: Float = 0f,
    /** Fresnel sky reflection strength on water (0 = flat water, 1 = full mirror at grazing angles). */
    val waterFresnel: Float = 0f,
    /** Sun glint sharpness on the water surface. */
    val waterSpecular: Float = 0f,
    /** Extra surface detail (micro-variation) so large flat areas stop looking like plastic. */
    val surfaceDetail: Float = 0f,
)

object ShaderPacks {
    val VANILLA = ShaderPack(
        id = "vanilla", label = "Vanilla",
        exposure = 1.00f, contrast = 1.00f, saturation = 1.00f, warmth = 0.00f,
        skyTintR = 0.00f, skyTintG = 0.00f, skyTintB = 0.00f,
        waterAlpha = 0.76f, cloudBrightness = 1.00f, nightLightMul = 0.30f, sunGlow = 0.00f,
        filmic = 0.00f, vignette = 0.00f, dither = 0.000f, animatedWater = false,
    )

    val ENHANCED = ShaderPack(
        id = "enhanced", label = "Enhanced",
        exposure = 1.08f, contrast = 1.06f, saturation = 1.12f, warmth = 0.18f,
        skyTintR = 0.03f, skyTintG = 0.02f, skyTintB = 0.01f,
        waterAlpha = 0.68f, cloudBrightness = 1.05f, nightLightMul = 0.34f, sunGlow = 0.35f,
        filmic = 0.35f, vignette = 0.12f, dither = 0.006f, animatedWater = false,
        bloomStrength = 0.10f,
    )

    /** Warm sunlight, cool shadows, punchy colours — the BSL-inspired look. */
    val LUMEN = ShaderPack(
        id = "lumen", label = "Lumen",
        exposure = 1.16f, contrast = 1.22f, saturation = 1.30f, warmth = 0.55f,
        skyTintR = 0.07f, skyTintG = 0.03f, skyTintB = -0.02f,
        waterAlpha = 0.60f, cloudBrightness = 1.10f, nightLightMul = 0.44f, sunGlow = 0.90f,
        filmic = 0.70f, vignette = 0.22f, dither = 0.010f, animatedWater = true,
        bloomStrength = 0.22f,
    )

    /** Cool, vivid, misty — turquoise grading with soft light. */
    val AURORA = ShaderPack(
        id = "aurora", label = "Aurora",
        exposure = 1.05f, contrast = 1.14f, saturation = 1.38f, warmth = -0.45f,
        skyTintR = -0.03f, skyTintG = 0.03f, skyTintB = 0.07f,
        waterAlpha = 0.56f, cloudBrightness = 0.94f, nightLightMul = 0.30f, sunGlow = 0.60f,
        filmic = 0.50f, vignette = 0.18f, dither = 0.008f, animatedWater = true,
        bloomStrength = 0.16f,
    )

    /** Fully loaded preset: filmic tone mapping, vignette, dither, strong halo, flowing water. */
    val NOIR = ShaderPack(
        id = "noir", label = "Noir Ultra",
        exposure = 1.22f, contrast = 1.30f, saturation = 1.50f, warmth = 0.35f,
        skyTintR = 0.05f, skyTintG = 0.03f, skyTintB = 0.00f,
        waterAlpha = 0.52f, cloudBrightness = 1.15f, nightLightMul = 0.46f, sunGlow = 1.00f,
        filmic = 1.00f, vignette = 0.34f, dither = 0.012f, animatedWater = true,
        bloomStrength = 0.30f,
    )

    /**
     * Ryzen-style flagship look rebuilt from scratch: no saturation inflation. It sharpens the
     * texture, keeps colours natural, splits tones (cool shadows, warm highlights) and turns the water
     * into a real surface — fresnel sky reflection, sun glint and depth-based transparency — so the
     * whole environment gains depth instead of a colour filter.
     */
    val NOVA = ShaderPack(
        id = "nova", label = "Nova",
        exposure = 1.04f, contrast = 1.05f, saturation = 1.06f, warmth = 0.06f,
        skyTintR = 0.01f, skyTintG = 0.01f, skyTintB = 0.02f,
        waterAlpha = 0.38f, cloudBrightness = 1.04f, nightLightMul = 0.30f, sunGlow = 0.55f,
        filmic = 0.70f, vignette = 0.08f, dither = 0.006f, animatedWater = true,
        bloomStrength = 0.14f,
        sharpen = 0.45f, splitWarm = 0.10f, splitCool = 0.14f,
        waterFresnel = 1.00f, waterSpecular = 0.90f, surfaceDetail = 0.55f,
    )

    val ALL: List<ShaderPack> = listOf(VANILLA, ENHANCED, LUMEN, AURORA, NOIR, NOVA)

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

    /** CPU mirror of the GLSL `aces()` filmic curve, for tests. */
    fun filmicReference(filmic: Float, r: Float, g: Float, b: Float): FloatArray {
        fun aces(x: Float): Float {
            val n = x * (2.51f * x + 0.03f)
            val d = x * (2.43f * x + 0.59f) + 0.14f
            return (n / d).coerceIn(0f, 1f)
        }
        return floatArrayOf(
            r + (aces(r) - r) * filmic,
            g + (aces(g) - g) * filmic,
            b + (aces(b) - b) * filmic,
        )
    }
}
