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
    /** Cloud altitude in blocks (vanilla clouds sit well above the terrain, below the sky). */
    const val ALTITUDE = 96.0

    /** One cloud "block" is this many world units across. */
    const val CELL = 12.0

    /** Slow, natural drift in blocks per second (vanilla clouds crawl). */
    const val WIND_SPEED = 0.9

    /** Half-extent, in cells, of the grid emitted around the camera. */
    const val VIEW_CELLS = 10

    /** Fraction of grid cells that carry a cloud. */
    const val COVERAGE = 0.40

    /** Deterministic per-cell presence: same world position always yields the same cloud. */
    fun hasCloud(cellX: Int, cellZ: Int): Boolean {
        var h = (cellX * 73856093) xor (cellZ * 19349663) xor 0x5F3759DF
        h = h xor (h ushr 13)
        h *= 1274126177
        h = h xor (h ushr 16)
        val u = (h.toLong() and 0xFFFFFFFFL).toDouble() / 4294967295.0
        return u < COVERAGE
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
