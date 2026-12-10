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
}
