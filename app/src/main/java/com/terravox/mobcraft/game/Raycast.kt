package com.terravox.mobcraft.game

class VoxelHit(
    val bx: Int,
    val by: Int,
    val bz: Int,
    val nx: Int,
    val ny: Int,
    val nz: Int,
    val blockId: Int,
    val distance: Double,
)

/**
 * Exact 3D DDA Voxel Grid Raycaster (Amanatides & Woo).
 * Runs in O(reach) integer steps with zero mesh triangle intersection overhead.
 */
fun castVoxelRay(
    ox: Double,
    oy: Double,
    oz: Double,
    dx: Double,
    dy: Double,
    dz: Double,
    maxDistance: Double,
    getBlock: (wx: Int, wy: Int, wz: Int) -> Int,
): VoxelHit? {
    val len = Math.sqrt(dx * dx + dy * dy + dz * dz)
    if (len < 1e-6) return null
    val rx = dx / len
    val ry = dy / len
    val rz = dz / len

    var x = Math.floor(ox).toInt()
    var y = Math.floor(oy).toInt()
    var z = Math.floor(oz).toInt()

    val stepX = if (rx >= 0) 1 else -1
    val stepY = if (ry >= 0) 1 else -1
    val stepZ = if (rz >= 0) 1 else -1

    val tDeltaX = if (rx == 0.0) Double.POSITIVE_INFINITY else Math.abs(1.0 / rx)
    val tDeltaY = if (ry == 0.0) Double.POSITIVE_INFINITY else Math.abs(1.0 / ry)
    val tDeltaZ = if (rz == 0.0) Double.POSITIVE_INFINITY else Math.abs(1.0 / rz)

    var tMaxX = if (rx == 0.0) Double.POSITIVE_INFINITY else (if (stepX > 0) x + 1 - ox else ox - x) * tDeltaX
    var tMaxY = if (ry == 0.0) Double.POSITIVE_INFINITY else (if (stepY > 0) y + 1 - oy else oy - y) * tDeltaY
    var tMaxZ = if (rz == 0.0) Double.POSITIVE_INFINITY else (if (stepZ > 0) z + 1 - oz else oz - z) * tDeltaZ

    var nx = 0
    var ny = 0
    var nz = 0
    var dist = 0.0

    for (i in 0 until 64) {
        val b = getBlock(x, y, z)
        val def = com.terravox.mobcraft.engine.blockDef(b)
        if (def != null && def.isSolid) {
            return VoxelHit(x, y, z, nx, ny, nz, b, dist)
        }

        if (tMaxX < tMaxY) {
            if (tMaxX < tMaxZ) {
                dist = tMaxX
                x += stepX
                tMaxX += tDeltaX
                nx = -stepX; ny = 0; nz = 0
            } else {
                dist = tMaxZ
                z += stepZ
                tMaxZ += tDeltaZ
                nx = 0; ny = 0; nz = -stepZ
            }
        } else {
            if (tMaxY < tMaxZ) {
                dist = tMaxY
                y += stepY
                tMaxY += tDeltaY
                nx = 0; ny = -stepY; nz = 0
            } else {
                dist = tMaxZ
                z += stepZ
                tMaxZ += tDeltaZ
                nx = 0; ny = 0; nz = -stepZ
            }
        }

        if (dist > maxDistance) break
    }

    return null
}
