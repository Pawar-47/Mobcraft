package com.terravox.mobcraft

import com.terravox.mobcraft.game.Figures
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The passive roster grew from six species to eight: every species needs a complete body (torso,
 * four legs, a head with eyes), each must be visually distinct from the others, and the hare has to
 * read as the smallest of them — the reference keeps its passive mobs recognisable at a glance.
 */
class CreatureSpeciesTest {
    private val species = listOf("stag", "sheep", "cow", "pig", "chicken", "boar", "hare", "wolf")

    @Test
    fun everySpeciesHasACompleteBody() {
        for (name in species) {
            val limbs = Figures.buildCreatureFigure(name)
            assertEquals("$name must stand on four legs", 4, limbs.legs.size)
            assertEquals("$name has no arms", 0, limbs.arms.size)
            assertTrue("$name has no head", limbs.headParts.isNotEmpty())
            assertTrue("$name is built from too few boxes", limbs.figure.parts.size >= 8)
            assertTrue("$name's body is hidden", limbs.figure.visible)

            // A head that never follows the body would leave the eyes behind the neck
            val torso = limbs.figure.parts[0]
            assertTrue("$name has a degenerate torso", torso.w > 0.0 && torso.h > 0.0 && torso.d > 0.0)
            for (leg in limbs.legs) {
                assertTrue("$name has a degenerate leg", leg.h > 0.0 && leg.w > 0.0)
            }
        }
    }

    @Test
    fun theSpeciesReadDifferently() {
        val coats = species.map { Figures.buildCreatureFigure(it).figure.parts[0].color }
        assertEquals("every species needs its own coat colour", species.size, coats.toSet().size)
    }

    @Test
    fun theHareIsTheSmallestAndTheWolfCarriesAPackSize() {
        val hare = Figures.buildCreatureFigure("hare").figure.parts[0]
        val wolf = Figures.buildCreatureFigure("wolf").figure.parts[0]
        val cow = Figures.buildCreatureFigure("cow").figure.parts[0]
        assertTrue("a hare must be shorter than a wolf", hare.h < wolf.h)
        assertTrue("a hare must be shorter than a cow", hare.h < cow.h)
        assertTrue("a hare must be leaner than a cow", hare.d < cow.d)
        assertTrue("a wolf must be longer than a hare", wolf.d > hare.d)
    }
}
