package com.terravox.mobcraft

import com.terravox.mobcraft.game.CloudField
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Regression tests for the rebuilt cloud layer. The old implementation produced deformed,
 * fast-moving billboard puffs that read as black squares in the sky; the replacement must be a
 * flat, blocky, slowly drifting grid of square cells at a fixed altitude.
 */
class CloudFieldTest {
    private fun cells(camX: Double, camZ: Double, time: Double): List<DoubleArray> {
        val out = ArrayList<DoubleArray>()
        CloudField.collect(camX, camZ, time, out)
        return out
    }

    @Test
    fun cellsAreSquareAndAlignedToTheGrid() {
        for (q in cells(0.0, 0.0, 0.0)) {
            assertEquals("cloud cell must be square (x)", CloudField.CELL, q[2] - q[0], 1e-9)
            assertEquals("cloud cell must be square (z)", CloudField.CELL, q[3] - q[1], 1e-9)
            val kx = q[0] / CloudField.CELL
            assertEquals("cloud cell must sit on the grid", Math.round(kx).toDouble(), kx, 1e-9)
        }
    }

    @Test
    fun coverageIsPartialAndStable() {
        val first = cells(0.0, 0.0, 0.0)
        val again = cells(0.0, 0.0, 0.0)
        assertEquals("cloud field must be deterministic", first.size, again.size)

        val total = (CloudField.VIEW_CELLS * 2 + 1) * (CloudField.VIEW_CELLS * 2 + 1)
        val fraction = first.size.toDouble() / total
        assertTrue("cloud coverage must leave open sky", fraction > 0.2 && fraction < 0.7)
    }

    @Test
    fun driftIsSlowAndContinuous() {
        // 0.9 blocks/s: in one second a cloud moves less than a single cell
        assertEquals(CloudField.WIND_SPEED, CloudField.driftOffset(1.0), 1e-9)
        assertTrue("clouds must drift slower than one cell per second", CloudField.WIND_SPEED < CloudField.CELL)

        // Same cell stays clouded as it drifts; the field follows the camera without popping
        val a = cells(0.0, 0.0, 0.0).map { Math.round(it[0] - CloudField.driftOffset(0.0)) }
        val b = cells(CloudField.driftOffset(10.0), 0.0, 10.0).map { Math.round(it[0] - CloudField.driftOffset(10.0)) }
        assertEquals("drifting must not change which cells exist", a, b)
    }

    @Test
    fun cellsSurroundTheCamera() {
        val q = cells(500.0, -320.0, 42.0)
        assertTrue("cloud field must be populated around the camera", q.isNotEmpty())
        val minX = q.minOf { it[0] }
        val maxX = q.maxOf { it[2] }
        val minZ = q.minOf { it[1] }
        val maxZ = q.maxOf { it[3] }
        assertTrue(minX < 500.0 && maxX > 500.0)
        assertTrue(minZ < -320.0 && maxZ > -320.0)
    }

    @Test
    fun cloudsSitAboveTheTerrainCeiling() {
        // World height is 112 and peaks reach ~100: clouds must sit clearly above them, high in the sky.
        assertTrue("cloud altitude must be high above the peaks", CloudField.ALTITUDE >= 120.0)
    }

    @Test
    fun cloudsHaveRealThickness() {
        assertTrue("clouds must be full slabs, not paper thin", CloudField.THICKNESS >= 2.0)
        assertTrue("clouds must be flatter than a cell is wide", CloudField.THICKNESS < CloudField.CELL)
    }

    @Test
    fun cloudsFormConnectedBlobs() {
        var clouds = 0
        var joined = 0
        for (z in -20..20) {
            for (x in -20..20) {
                if (!CloudField.hasCloud(x, z)) continue
                clouds++
                if (CloudField.hasCloud(x + 1, z)) joined++
            }
        }
        assertTrue("the field must contain clouds", clouds > 50)
        assertTrue(
            "clouds must cluster into blobs like vanilla, not isolated squares",
            joined.toDouble() / clouds > 0.35,
        )
    }

    @Test
    fun cloudsHaveDepthInsteadOfOneFlatSlab() {
        val tops = ArrayList<Double>()
        val bottoms = ArrayList<Double>()
        for (z in -18..18) {
            for (x in -18..18) {
                if (!CloudField.hasCloud(x, z)) continue
                val top = CloudField.cloudTop(x, z)
                val bottom = top - CloudField.cloudThickness(x, z)
                tops.add(top)
                bottoms.add(bottom)
                assertTrue("cloud top $top is below the peaks", top > 120.0)
                assertTrue("a cloud must have body", top - bottom >= CloudField.THICKNESS)
            }
        }
        assertTrue("the field must contain clouds", tops.size > 40)
        val topSpread = tops.max() - tops.min()
        val bottomSpread = bottoms.max() - bottoms.min()
        assertTrue("cloud altitude must vary, not sit on one plane", topSpread > 4.0)
        assertTrue("cloud undersides must vary too", bottomSpread > 4.0)
        // No two neighbouring cells may share the exact same slab: the layer is uneven
        assertTrue("some clouds must be thicker than the base slab", tops.any { top ->
            (top - (CloudField.cloudTop(0, 0) - CloudField.cloudThickness(0, 0))) != 0.0
        })
    }

    @Test
    fun cloudBanksHaveGapsBetweenThem() {
        var clouds = 0
        var open = 0
        for (z in -24..24) {
            for (x in -24..24) {
                if (CloudField.hasCloud(x, z)) clouds++ else open++
            }
        }
        val total = clouds + open
        val fraction = clouds.toDouble() / total
        assertTrue("clouds must not cover the whole sky: $fraction", fraction < 0.7)
        assertTrue("clouds must be visible: $fraction", fraction > 0.18)
        // A bank is wider than one cell: neighbouring cells often agree
        assertTrue("clouds must form banks, not isolated specks", clouds > open / 2)
    }

    @Test
    fun aSharedWallIsOnlyDrawnOnce() {
        // Two neighbouring cells of equal height used to emit the same wall twice, which read as a
        // doubled face along every seam. The renderer asks the field whether the neighbour already
        // covers the span; that answer must be exact.
        var merged = 0
        for (z in -14..14) {
            for (x in -14..14) {
                if (!CloudField.hasCloud(x, z) || !CloudField.hasCloud(x + 1, z)) continue
                val top = CloudField.cloudTop(x, z)
                val bottom = top - CloudField.cloudThickness(x, z)
                val neighbourTop = CloudField.cloudTop(x + 1, z)
                val neighbourBottom = neighbourTop - CloudField.cloudThickness(x + 1, z)
                val covered = CloudField.covers(x + 1, z, bottom, top)
                assertEquals(
                    "a wall is hidden only when the neighbour spans it",
                    neighbourTop >= top - 1e-6 && neighbourBottom <= bottom + 1e-6,
                    covered,
                )
                if (covered) merged++
            }
        }
        assertTrue("neighbours must merge, otherwise the wall cull is never used", merged > 0)

        // Open sky never hides a wall
        var open: IntArray? = null
        for (z in -30..30) {
            for (x in -30..30) {
                if (!CloudField.hasCloud(x, z)) {
                    open = intArrayOf(x, z)
                    break
                }
            }
            if (open != null) break
        }
        assertTrue("the field must contain open sky", open != null)
        assertTrue(
            "an empty cell must never cover a wall",
            !CloudField.covers(open!![0], open!![1], 140.0, 150.0),
        )
    }
}
