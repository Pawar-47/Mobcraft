package com.terravox.mobcraft.engine

/**
 * Shape and power of an ignited charge, the reference's block-destroying blast: a sphere of
 * [RADIUS] blocks whose power falls off with distance, so the centre clears completely and the rim
 * only cracks the blocks that are weak enough to give way. Hardness decides who survives, and
 * unbreakable blocks (bedrock, hardness -1) always do.
 *
 * Pure JVM logic: [com.terravox.mobcraft.game.VoxelGame] owns the burning fuse and applies the
 * blast to the world, this object only says what it touches.
 */
object Blast {
    /** Blast radius in blocks. */
    const val RADIUS = 4.0

    /** Seconds between lighting a charge and the blast. */
    const val FUSE_SECONDS = 2.5

    /** Damage taken by a player standing in the middle of the blast. */
    const val CENTRE_DAMAGE = 12

    /** Power at a block offset: 1 at the centre, 0 at the rim. */
    fun strengthAt(dx: Double, dy: Double, dz: Double): Double {
        val d = Math.sqrt(dx * dx + dy * dy + dz * dz)
        if (d >= RADIUS) return 0.0
        return 1.0 - d / RADIUS
    }

    /** Does a block of [hardness] seconds give way at this offset? Bedrock never does. */
    fun breaksAt(hardness: Double, dx: Double, dy: Double, dz: Double): Boolean {
        if (hardness < 0.0) return false
        return strengthAt(dx, dy, dz) >= 0.18 * hardness
    }

    /** Every block offset the blast touches, inside the sphere only. */
    fun offsets(out: MutableList<IntArray>) {
        out.clear()
        val r = Math.ceil(RADIUS).toInt()
        for (dy in -r..r) {
            for (dz in -r..r) {
                for (dx in -r..r) {
                    if (strengthAt(dx.toDouble(), dy.toDouble(), dz.toDouble()) <= 0.0) continue
                    out.add(intArrayOf(dx, dy, dz))
                }
            }
        }
    }

    /** Damage dealt at a player offset (0 outside the blast). */
    fun damageAt(dx: Double, dy: Double, dz: Double): Int {
        val s = strengthAt(dx, dy, dz)
        if (s <= 0.0) return 0
        return Math.max(1, Math.round(CENTRE_DAMAGE * s).toInt())
    }
}
