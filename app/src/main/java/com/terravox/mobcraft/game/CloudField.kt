package com.terravox.mobcraft.game

/**
 * Vanilla-Minecraft-style cloud layer, rebuilt from scratch (the previous billboard-puff
 * implementation is deleted).
 *
 * Vanilla clouds are a flat layer of square blocks at a fixed altitude: fully opaque white
 * squares that merge into blocky shapes, drifting slowly and continuously in one direction.
 * There is no volumetric detail and no perspective billboarding — that is what made the old
 * implementation look like deformed black squares.
 *
 * This object holds only the deterministic geometry logic so it can be unit-tested on the JVM;
 * [com.terravox.mobcraft.game.GLRenderer] turns the emitted cells into flat quads.
 */
object CloudField {
    /**
     * Cloud altitude in blocks. Vanilla clouds float far above the terrain; here they sit well above
     * the highest peak (about 100) so they read as clouds in the sky, not as a low ceiling.
     */
    const val ALTITUDE = 150.0

    /** One cloud "block" is this many world units across. */
    const val CELL = 12.0

    /** Slow, natural drift in blocks per second (vanilla clouds crawl). */
    const val WIND_SPEED = 0.9

    /** Half-extent, in cells, of the grid emitted around the camera. */
    const val VIEW_CELLS = 10

    /** Cloud slab thickness in blocks (vanilla clouds are full blocks, not paper thin). */
    const val THICKNESS = 4.0

    /** Fraction of grid cells that carry a cloud. */
    const val COVERAGE = 0.40

    /**
     * Deterministic per-cell presence. Clouds are clustered into blobs (a coarse 2x2 region has
     * to be cloudy too), which is what makes the layer read as Minecraft's cloud shapes instead
     * of evenly scattered squares.
     */
    fun hasCloud(cellX: Int, cellZ: Int): Boolean {
        // Coarse region: only some 2x2-cell regions contain clouds at all
        if (hash01(Math.floorDiv(cellX, 2), Math.floorDiv(cellZ, 2), 0x5F3759DF) > 0.55) return false
        return hash01(cellX, cellZ, 0x27D4EB2F) < 0.80
    }

    private fun hash01(a: Int, b: Int, salt: Int): Double {
        var h = (a * 73856093) xor (b * 19349663) xor salt
        h = h xor (h ushr 13)
        h *= 1274126177
        h = h xor (h ushr 16)
        return (h.toLong() and 0xFFFFFFFFL).toDouble() / 4294967295.0
    }

    /** Continuous eastward drift offset in blocks for [timeSeconds] of elapsed time. */
    fun driftOffset(timeSeconds: Double): Double = timeSeconds * WIND_SPEED

    /**
     * Emits the visible cloud cells around the camera as `[minX, minZ, maxX, maxZ]` world-space
     * rectangles. Contiguous cells merge visually into the familiar blocky cloud shapes.
     */
    fun collect(camX: Double, camZ: Double, timeSeconds: Double, out: MutableList<DoubleArray>) {
        out.clear()
        val drift = driftOffset(timeSeconds)
        val baseCellX = Math.floor((camX - drift) / CELL).toInt()
        val baseCellZ = Math.floor(camZ / CELL).toInt()
        for (dz in -VIEW_CELLS..VIEW_CELLS) {
            for (dx in -VIEW_CELLS..VIEW_CELLS) {
                val cx = baseCellX + dx
                val cz = baseCellZ + dz
                if (!hasCloud(cx, cz)) continue
                val x0 = cx * CELL + drift
                val z0 = cz * CELL
                out.add(doubleArrayOf(x0, z0, x0 + CELL, z0 + CELL))
            }
        }
    }
}
