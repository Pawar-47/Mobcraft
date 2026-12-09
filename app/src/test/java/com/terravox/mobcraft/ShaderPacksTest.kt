package com.terravox.mobcraft

import com.terravox.mobcraft.game.ShaderPacks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Regression tests for the shader packs. The previous implementation had a single "Enhanced"
 * toggle that only raised ambient light by 12%, so switching it looked like nothing happened and
 * there was nothing to choose from.
 */
class ShaderPacksTest {
    @Test
    fun severalPacksExistWithDistinctLooks() {
        assertTrue("at least three shader packs must be offered", ShaderPacks.ALL.size >= 3)
        val ids = ShaderPacks.ALL.map { it.id }.toSet()
        assertEquals("pack ids must be unique", ShaderPacks.ALL.size, ids.size)
        for (pack in ShaderPacks.ALL) {
            assertTrue("pack ${pack.id} needs a label", pack.label.isNotBlank())
        }
    }

    @Test
    fun vanillaIsANeutralReference() {
        val vanilla = ShaderPacks.VANILLA
        assertEquals(1.0, vanilla.exposure.toDouble(), 1e-6)
        assertEquals(1.0, vanilla.contrast.toDouble(), 1e-6)
        assertEquals(1.0, vanilla.saturation.toDouble(), 1e-6)
        assertEquals(0.0, vanilla.warmth.toDouble(), 1e-6)
        assertEquals(0.0, vanilla.skyTintR.toDouble(), 1e-6)
        assertEquals(0.0, vanilla.skyTintG.toDouble(), 1e-6)
        assertEquals(0.0, vanilla.skyTintB.toDouble(), 1e-6)
    }

    @Test
    fun enhancedPackVisiblyChangesTheImage() {
        // A mid grey grass/stone pixel must look clearly different, not 1% different
        val grey = floatArrayOf(0.45f, 0.50f, 0.42f)
        val base = ShaderPacks.gradeReference(ShaderPacks.VANILLA, grey[0], grey[1], grey[2])
        var maxDelta = 0f
        for (pack in ShaderPacks.ALL) {
            if (pack.id == ShaderPacks.VANILLA.id) continue
            val out = ShaderPacks.gradeReference(pack, grey[0], grey[1], grey[2])
            for (c in 0 until 3) {
                maxDelta = maxOf(maxDelta, Math.abs(out[c] - base[c]))
            }
        }
        assertTrue("at least one pack must change the image by > 0.06", maxDelta > 0.06f)
    }

    @Test
    fun packsDifferFromEachOther() {
        // Neutral grey, so only the grading can introduce a colour cast
        val a = ShaderPacks.gradeReference(ShaderPacks.LUMEN, 0.5f, 0.5f, 0.5f)
        val b = ShaderPacks.gradeReference(ShaderPacks.AURORA, 0.5f, 0.5f, 0.5f)
        val delta = Math.abs(a[0] - b[0]) + Math.abs(a[1] - b[1]) + Math.abs(a[2] - b[2])
        assertTrue("Lumen (warm) and Aurora (cool) must look different", delta > 0.08f)
        // Warm pack pushes red above blue, cool pack the opposite
        assertTrue("Lumen must be warm", a[0] > a[2])
        assertTrue("Aurora must be cool", b[2] > b[0])
    }

    @Test
    fun waterClarityAndNightDarknessDiffer() {
        assertTrue("some pack must clear up the water", ShaderPacks.ALL.any { it.waterAlpha < 0.72f })
        assertTrue("night must be reachable in every pack", ShaderPacks.ALL.all { it.nightLightMul in 0.2f..0.5f })
        assertNotEquals(
            "packs must not all share one night level",
            ShaderPacks.VANILLA.nightLightMul,
            ShaderPacks.LUMEN.nightLightMul,
        )
    }

    @Test
    fun byIndexIsSafe() {
        assertEquals(ShaderPacks.VANILLA.id, ShaderPacks.byIndex(-1).id)
        assertEquals(ShaderPacks.VANILLA.id, ShaderPacks.byIndex(99).id)
        assertEquals(ShaderPacks.ALL.last().id, ShaderPacks.byIndex(ShaderPacks.ALL.size - 1).id)
    }

    @Test
    fun premiumPackIsFullyLoaded() {
        val premium = ShaderPacks.ALL.maxByOrNull { it.filmic + it.vignette + it.dither }!!
        assertTrue("a premium pack must exist", premium.filmic >= 0.9f)
        assertTrue("premium pack must use vignette", premium.vignette > 0.25f)
        assertTrue("premium pack must dither", premium.dither > 0.005f)
        assertTrue("premium pack must animate water", premium.animatedWater)
        assertTrue("premium pack must have a strong sun halo", premium.sunGlow >= 0.9f)
        assertTrue("premium pack must be vivid", premium.saturation > 1.3f)
    }

    @Test
    fun filmicCurveCompressesHighlightsAndKeepsZero() {
        // ACES-like curve: 0 stays 0, mid grey brightens, white is compressed below 1
        val black = ShaderPacks.filmicReference(1f, 0f, 0f, 0f)
        assertEquals(0.0, black[0].toDouble(), 1e-6)
        val mid = ShaderPacks.filmicReference(1f, 0.5f, 0.5f, 0.5f)
        assertTrue("mid grey must be lifted by the filmic curve", mid[0] > 0.55f)
        val white = ShaderPacks.filmicReference(1f, 1f, 1f, 1f)
        assertTrue("white must be compressed, not blown out", white[0] < 1f && white[0] > 0.6f)
        // Vanilla (0 filmic) must be untouched
        val untouched = ShaderPacks.filmicReference(0f, 0.3f, 0.4f, 0.5f)
        assertEquals(0.3, untouched[0].toDouble(), 1e-6)
    }
}
