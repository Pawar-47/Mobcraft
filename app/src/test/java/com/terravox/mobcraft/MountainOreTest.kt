package com.terravox.mobcraft

import com.terravox.mobcraft.engine.BiomeId
import com.terravox.mobcraft.engine.CHUNK_SIZE
import com.terravox.mobcraft.engine.ColumnNeighbors
import com.terravox.mobcraft.engine.MINERAL_REGISTRY
import com.terravox.mobcraft.engine.WORLD_MIN_Y
import com.terravox.mobcraft.engine.WorldGenerator
import com.terravox.mobcraft.engine.buildColumnSubChunkMeshes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Mountain surfaces must show ore, and every mesh vertex must carry a normal for lighting. */
class MountainOreTest {
    private val gen = WorldGenerator("TERRA-409")

    private fun isOre(id: Int) = MINERAL_REGISTRY.any { it.blockId == id }

    @Test
    fun mountainSurfacesShowOre() {
        // Locate mountain columns cheaply, then generate only the chunks that contain them
        val chunks = LinkedHashSet<Pair<Int, Int>>()
        outer@ for (wz in -700 until 700 step 8) {
            for (wx in -700 until 700 step 8) {
                if (chunks.size >= 40) break@outer
                val col = gen.sampleColumn(wx, wz)
                if (col.biome == BiomeId.PEAKS && col.surfaceY in 40 until 92) {
                    chunks.add(Pair(Math.floorDiv(wx, CHUNK_SIZE), Math.floorDiv(wz, CHUNK_SIZE)))
                }
            }
        }
        assertTrue("the seed must contain mountains", chunks.isNotEmpty())

        var mountainColumns = 0
        var oreOnSurface = 0
        for ((cx, cz) in chunks) {
            val c = gen.generateColumnBuffer(cx, cz)
            for (lz in 0 until CHUNK_SIZE) {
                for (lx in 0 until CHUNK_SIZE) {
                    val col = gen.sampleColumn(cx * CHUNK_SIZE + lx, cz * CHUNK_SIZE + lz)
                    if (col.biome != BiomeId.PEAKS || col.surfaceY !in 40 until 92) continue
                    mountainColumns++
                    val yIdx = col.surfaceY - WORLD_MIN_Y
                    val id = c.voxels[(yIdx * CHUNK_SIZE + lz) * CHUNK_SIZE + lx].toInt() and 0xFF
                    if (isOre(id)) oreOnSurface++
                }
            }
        }
        assertTrue("expected mountain columns in the sampled chunks", mountainColumns > 0)
        assertTrue("mountain surfaces must show exposed ore, found $oreOnSurface", oreOnSurface > 0)
    }

    @Test
    fun meshNormalsMatchVertexCount() {
        val c = gen.generateColumnBuffer(0, 0)
        val meshes = buildColumnSubChunkMeshes(
            ColumnNeighbors(
                c.voxels, c.biomes,
                gen.generateColumnBuffer(1, 0).voxels,
                gen.generateColumnBuffer(-1, 0).voxels,
                gen.generateColumnBuffer(0, 1).voxels,
                gen.generateColumnBuffer(0, -1).voxels,
            ),
        )
        for (sub in meshes) {
            assertEquals(
                "every opaque vertex needs a normal for sunlight",
                sub.opaquePositions.size.toLong(),
                sub.opaqueNormals.size.toLong(),
            )
            assertEquals(
                "every water vertex needs a normal for sunlight",
                sub.waterPositions.size.toLong(),
                sub.waterNormals.size.toLong(),
            )
        }
    }
}
