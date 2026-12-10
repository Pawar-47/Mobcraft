package com.terravox.mobcraft

import com.terravox.mobcraft.engine.BIOME_REGISTRY
import com.terravox.mobcraft.engine.BiomeId
import com.terravox.mobcraft.engine.CHUNK_SIZE
import com.terravox.mobcraft.engine.ColumnNeighbors
import com.terravox.mobcraft.engine.WorldGenerator
import com.terravox.mobcraft.engine.buildColumnSubChunkMeshes
import com.terravox.mobcraft.engine.waterTintFor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Ported from the data-driven biome-tint concept (per-biome water colors): every biome must have
 * a tint in range, the tints must read differently (ocean deep blue vs swamp murky green), and
 * the mesher must bake exactly that tint into water vertices.
 */
class WaterTintTest {
    @Test
    fun everyBiomeHasATintInRange() {
        assertEquals(BIOME_REGISTRY.size, 12)
        for (biome in BIOME_REGISTRY) {
            val tint = waterTintFor(biome.id)
            for (c in 0 until 3) {
                assertTrue(
                    "biome ${biome.name} water channel $c out of range: ${tint[c]}",
                    tint[c] > 0.01f && tint[c] < 1f,
                )
            }
        }
    }

    @Test
    fun unknownBiomeFallsBackToPlains() {
        val plains = waterTintFor(BiomeId.PLAINS)
        for (c in 0 until 3) assertEquals(plains[c], waterTintFor(999)[c], 1e-9f)
    }

    @Test
    fun oceanIsBlueSwampIsMurkyGreen() {
        val ocean = waterTintFor(BiomeId.OCEAN)
        val swamp = waterTintFor(BiomeId.SWAMP)
        assertTrue("ocean must be blue-dominant", ocean[2] > ocean[0] && ocean[2] > ocean[1])
        assertTrue("swamp must be green-dominant", swamp[1] > swamp[2] && swamp[1] > swamp[0] * 1.15f)
        // And they must not read as the same water
        val delta = Math.abs(ocean[0] - swamp[0]) + Math.abs(ocean[1] - swamp[1]) + Math.abs(ocean[2] - swamp[2])
        assertTrue("ocean and swamp water must look different", delta > 0.25f)
    }

    @Test
    fun mesherBakesTheBiomeTintIntoWaterVertices() {
        val gen = WorldGenerator("TERRA-409")
        // Find a chunk that contains water
        var chunk: Pair<Int, Int>? = null
        outer@ for (wz in -600 until 600 step 16) {
            for (wx in -600 until 600 step 16) {
                val col = gen.sampleColumn(wx, wz)
                if (col.biome == BiomeId.OCEAN && col.surfaceY < 32) {
                    chunk = Pair(Math.floorDiv(wx, CHUNK_SIZE), Math.floorDiv(wz, CHUNK_SIZE))
                    break@outer
                }
            }
        }
        val (cx, cz) = chunk ?: return

        val center = gen.generateColumnBuffer(cx, cz)
        val meshes = buildColumnSubChunkMeshes(
            ColumnNeighbors(
                center.voxels, center.biomes,
                gen.generateColumnBuffer(cx + 1, cz).voxels,
                gen.generateColumnBuffer(cx - 1, cz).voxels,
                gen.generateColumnBuffer(cx, cz + 1).voxels,
                gen.generateColumnBuffer(cx, cz - 1).voxels,
            ),
        )
        val waterColors = meshes.flatMap { it.waterColors.toList() }
        assertTrue("ocean chunk must emit water vertices", waterColors.size >= 3)

        // Every water vertex is tint * k for the same k (shade * light), so the channel ratios
        // must match the biome tint exactly.
        val tint = waterTintFor(BiomeId.OCEAN)
        val r = waterColors[0]
        val g = waterColors[1]
        val b = waterColors[2]
        assertTrue("water vertex must not be black", r > 0f || g > 0f || b > 0f)
        val expectedG = if (tint[0] == 0f) 0f else g * tint[0] / tint[1]
        val expectedB = if (tint[0] == 0f) 0f else b * tint[0] / tint[2]
        assertEquals(r, expectedG, 0.02f)
        assertEquals(r, expectedB, 0.02f)
    }
}
