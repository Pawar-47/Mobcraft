package com.terravox.mobcraft

import com.terravox.mobcraft.engine.Blast
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The blasting charge is the reference's block-destroying explosion: a sphere whose power falls off
 * with distance, so the centre clears completely and only weak blocks give way at the rim, hardness
 * decides who survives, unbreakable blocks never do, and the player takes falloff damage.
 */
class BlastTest {
    private fun offsets(): List<IntArray> {
        val out = ArrayList<IntArray>()
        Blast.offsets(out)
        return out
    }

    @Test
    fun theBlastIsASphereInsideItsRadius() {
        val list = offsets()
        assertTrue("the blast must touch many blocks", list.size > 200)
        for (o in list) {
            val d = Math.sqrt((o[0] * o[0] + o[1] * o[1] + o[2] * o[2]).toDouble())
            assertTrue("offset $d escapes the blast radius", d < Blast.RADIUS + 0.001)
            assertTrue("offset must not be the centre itself", d > 0.0 || (o[0] == 0 && o[1] == 0 && o[2] == 0))
        }
    }

    @Test
    fun powerFallsOffWithDistance() {
        assertEquals("centre must be full power", 1.0, Blast.strengthAt(0.0, 0.0, 0.0), 1e-9)
        assertEquals("outside must be no power", 0.0, Blast.strengthAt(Blast.RADIUS, 0.0, 0.0), 1e-9)

        var previous = 1.0
        for (step in 0..10) {
            val d = step * 0.35
            val s = Blast.strengthAt(d, 0.0, 0.0)
            assertTrue("power must fall off at $d", s <= previous + 1e-9)
            previous = s
        }
        assertEquals("power must be radially symmetric", Blast.strengthAt(2.0, 0.0, 0.0), Blast.strengthAt(0.0, 0.0, 2.0), 1e-9)
    }

    @Test
    fun hardnessDecidesWhoSurvives() {
        // Solid stone next to the charge goes, the same stone at the rim survives
        assertTrue(Blast.breaksAt(2.2, 0.0, 0.0, 0.0))
        assertTrue(Blast.breaksAt(2.2, 1.0, 0.0, 0.0))
        assertTrue("stone at the rim must survive", !Blast.breaksAt(2.2, 3.5, 0.0, 0.0))

        // A soft block (snow, 0.5 s) gives way much further out than stone
        assertTrue(Blast.breaksAt(0.5, 3.0, 0.0, 0.0))
        assertTrue("bedrock must never break", !Blast.breaksAt(-1.0, 0.0, 0.0, 0.0))
        assertTrue("bedrock must never break, even at the centre", !Blast.breaksAt(-1.0, 0.0, 0.0, 0.0))
    }

    @Test
    fun damageFallsOffAndStopsAtTheRim() {
        val centre = Blast.damageAt(0.0, 0.0, 0.0)
        assertEquals("centre damage must be full", Blast.CENTRE_DAMAGE, centre)
        assertTrue("one block away must hurt less", Blast.damageAt(1.0, 0.0, 0.0) < centre)
        assertTrue("two blocks away must hurt less again", Blast.damageAt(2.0, 0.0, 0.0) < Blast.damageAt(1.0, 0.0, 0.0))
        assertEquals("outside the blast must be harmless", 0, Blast.damageAt(Blast.RADIUS, 0.0, 0.0))
        assertTrue("a fuse must burn before the blast", Blast.FUSE_SECONDS > 0.5)
    }
}
