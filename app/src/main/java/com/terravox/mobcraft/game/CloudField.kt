package com.terravox.mobcraft.game

/**
 * Vanilla-Minecraft-style cloud layer, rebuilt as an organic field.
 *
 * The old implementation was a flat slab of identical square boxes, which read as cardboard joined
 * together in the middle of the sky. Clouds are now a two-octave value-noise field: large banks with
 * real gaps between them, per-cell altitude and thickness so the layer has depth, and a slow eastward
 * drift. Deterministic geometry only, so it is unit-testable on the JVM;
 * [com.terravox.mobcraft.game.GLRenderer] turns the emitted cells into shaded boxes.
 */
object CloudField {
    /** Mean cloud altitude in blocks (varied per cell by [ALTITUDE_JITTER]). */
    const val ALTITUDE = 150.0

    /** One cloud "block" is this many world units across. */
    const val CELL = 16.0

    /** Slow, natural drift in blocks per second (vanilla clouds crawl). */
    const val WIND_SPEED = 0.9

    /** Half-extent, in cells, of the grid emitted around the camera. */
    const val VIEW_CELLS = 20

    /** Base cloud slab thickness in blocks. */
    const val THICKNESS = 5.0

    /** How far a cell's thickness may grow beyond [THICKNESS], so cloud bodies are uneven. */
    const val THICKNESS_JITTER = 4.0

    /** How far a cell's altitude may rise or fall, so the layer is not one flat plane. */
    const val ALTITUDE_JITTER = 7.0

    private fun hash01(x: Int, z: Int, salt: Int): Double {
        var h = (x * 374761393) xor (z * 668265263) xor salt
        h = h xor (h ushr 13)
        h *= 1274126177
        h = h xor (h ushr 16)
        return (h.toLong() and 0xFFFFFFFFL).toDouble() / 4294967295.0
    }

    /** Smooth 2D value noise in 0..1: the shape generator behind the cloud banks. */
    private fun valueNoise(x: Double, z: Double, salt: Int): Double {
        val xi = Math.floor(x).toInt()
        val zi = Math.floor(z).toInt()
        val fx = x - xi
        val fz = z - zi
        val ux = fx * fx * (3.0 - 2.0 * fx)
        val uz = fz * fz * (3.0 - 2.0 * fz)
        val a = hash01(xi, zi, salt)
        val b = hash01(xi + 1, zi, salt)
        val c = hash01(xi, zi + 1, salt)
        val d = hash01(xi + 1, zi + 1, salt)
        val top = a + (b - a) * ux
        val bottom = c + (d - c) * ux
        return top + (bottom - top) * uz
    }

    /**
     * Deterministic per-cell presence. Two octaves give banks several cells wide with real gaps
     * between them, and a very coarse gate opens whole stretches of clear sky.
     */
    fun hasCloud(cellX: Int, cellZ: Int): Boolean {
        // Coarse weather: parts of the sky stay clear at this scale, but never a whole quadrant
        if (valueNoise(cellX / 18.0, cellZ / 18.0, 0x51ED27) < 0.30) return false
        // Bank shape: clustered, thinning out towards the edges
        val bank = valueNoise(cellX / 6.5, cellZ / 6.5, 0x1B56C4)
        val detail = valueNoise(cellX / 2.3, cellZ / 2.3, 0x7F4A7C)
        return 0.62 * bank + 0.38 * detail > 0.50
    }

    /** Top of the cloud at a cell: altitude plus a smooth undulation, never a flat plane. */
    fun cloudTop(cellX: Int, cellZ: Int): Double =
        ALTITUDE + (valueNoise(cellX / 3.5, cellZ / 3.5, 0x68E31D) * 2.0 - 1.0) * ALTITUDE_JITTER

    /** Thickness of the cloud at a cell: uneven bodies instead of one uniform slab. */
    fun cloudThickness(cellX: Int, cellZ: Int): Double =
        THICKNESS + valueNoise(cellX / 2.0, cellZ / 2.0, 0x2545F4) * THICKNESS_JITTER

    /** Continuous eastward drift offset in blocks for [timeSeconds] of elapsed time. */
    fun driftOffset(timeSeconds: Double): Double = timeSeconds * WIND_SPEED

    /**
     * True when the cloud body at ([cellX], [cellZ]) already spans [bottom]..[top], so the wall
     * shared with that neighbour is hidden inside the merged body. Drawing it anyway would draw the
     * same wall twice — once per cell — which is what made merged banks look doubled inside.
     */
    fun covers(cellX: Int, cellZ: Int, bottom: Double, top: Double): Boolean {
        if (!hasCloud(cellX, cellZ)) return false
        val neighbourTop = cloudTop(cellX, cellZ)
        val neighbourBottom = neighbourTop - cloudThickness(cellX, cellZ)
        return neighbourTop >= top - 1e-6 && neighbourBottom <= bottom + 1e-6
    }

    /**
     * Emits the visible cloud cells around the camera as
     * `[minX, minZ, maxX, maxZ, bottomY, topY, cellX, cellZ]` world-space boxes. Neighbouring
     * cells merge into the familiar blocky cloud shapes, and their own heights give the bank real
     * depth. The last two values are the cell indices, so the renderer can drop walls that a
     * neighbour already covers instead of drawing them twice.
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
                val top = cloudTop(cx, cz)
                val bottom = top - cloudThickness(cx, cz)
                out.add(doubleArrayOf(x0, z0, x0 + CELL, z0 + CELL, bottom, top, cx.toDouble(), cz.toDouble()))
            }
        }
    }
}
