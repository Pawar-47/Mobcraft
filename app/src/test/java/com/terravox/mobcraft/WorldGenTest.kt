package com.terravox.mobcraft

import com.terravox.mobcraft.engine.BIOME_REGISTRY
import com.terravox.mobcraft.engine.BiomeId
import com.terravox.mobcraft.engine.BlockId
import com.terravox.mobcraft.engine.CHUNK_SIZE
import com.terravox.mobcraft.engine.CRAFTING_RECIPES
import com.terravox.mobcraft.engine.MINERAL_REGISTRY
import com.terravox.mobcraft.engine.WORLD_HEIGHT
import com.terravox.mobcraft.engine.WORLD_MIN_Y
import com.terravox.mobcraft.engine.WorldGenerator
import com.terravox.mobcraft.engine.buildColumnSubChunkMeshes
import com.terravox.mobcraft.engine.worldToChunk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Port of src/tests/worldGen.test.ts: seed determinism, chunk-boundary continuity,
 * mineral depth rules, settlement stamping, delta-edit persistence, mesh integrity.
 */
class WorldGenTest {
    @Test
    fun runWorldGenTests() {
        // 1. Seed Determinism
        val genA = WorldGenerator("TERRA-409")
        val genB = WorldGenerator("TERRA-409")
        val genC = WorldGenerator("OTHER-SEED-99")

        val colA = genA.generateColumnBuffer(2, -3)
        val colB = genB.generateColumnBuffer(2, -3)
        val colC = genC.generateColumnBuffer(2, -3)

        assertEquals(CHUNK_SIZE * WORLD_HEIGHT * CHUNK_SIZE, colA.voxels.size)
        assertArrayEquals("Same seed must produce bit-identical chunks", colA.voxels, colB.voxels)
        assertArrayEquals("Same seed must produce identical biome arrays", colA.biomes, colB.biomes)
        assertNotEquals(
            "Different seeds must produce distinct terrain",
            colA.voxels.contentHashCode().toLong(),
            colC.voxels.contentHashCode().toLong(),
        )

        // 2. Chunk Boundary Continuity (second-difference smoothness across cx=0|1 seam)
        for (wz in -32..32) {
            val prev = genA.sampleColumn(14, wz)
            val left = genA.sampleColumn(15, wz)
            val right = genA.sampleColumn(16, wz)
            val slopeLeft = left.surfaceY - prev.surfaceY
            val slopeSeam = right.surfaceY - left.surfaceY
            assertTrue(
                "Unexpected chunk-border slope discontinuity at z=$wz: prev=${prev.surfaceY}, left=${left.surfaceY}, right=${right.surfaceY}",
                Math.abs(slopeSeam - slopeLeft) <= 7,
            )
            // Cave function depends strictly on world coordinates
            val caveLeft = genA.isCaveCarved(15, 22, wz, left.surfaceY)
            val caveCheck = genB.isCaveCarved(15, 22, wz, left.surfaceY)
            assertEquals(caveLeft, caveCheck)
        }

        // 3. Multi-Biome & Mineral Depth Rule Stress Check
        val biomesSeen = HashSet<Int>()
        val mineralCounts = HashMap<Int, Int>()

        var cz = -12
        while (cz < 12) {
            var cx = -12
            while (cx < 12) {
                val col = genA.generateColumnBuffer(cx, cz)
                for (i in col.biomes.indices) biomesSeen.add(col.biomes[i].toInt() and 0xFF)

                for (yIdx in 0 until WORLD_HEIGHT) {
                    val wy = WORLD_MIN_Y + yIdx
                    for (lz in 0 until CHUNK_SIZE) {
                        for (lx in 0 until CHUNK_SIZE) {
                            val b = col.voxels[(yIdx * CHUNK_SIZE + lz) * CHUNK_SIZE + lx].toInt() and 0xFF
                            val rule = MINERAL_REGISTRY.firstOrNull { it.blockId == b }
                            if (rule != null) {
                                assertTrue(
                                    "${rule.name} spawned outside depth bounds [${rule.minY}, ${rule.maxY}] at y=$wy",
                                    wy >= rule.minY && wy <= rule.maxY,
                                )
                                mineralCounts[b] = (mineralCounts[b] ?: 0) + 1
                            }
                        }
                    }
                }
                cx += 4
            }
            cz += 4
        }

        assertTrue(
            "Expected >=4 distinct biomes across stress sweep, saw ${biomesSeen.size}",
            biomesSeen.size >= 4,
        )
        assertTrue("Expected 12 distinct biomes in BIOME_REGISTRY", BIOME_REGISTRY.size >= 12)
        assertTrue("CoalOre should generate", (mineralCounts[BlockId.COAL_ORE] ?: 0) > 0)
        assertTrue("IronOre should generate", (mineralCounts[BlockId.IRON_ORE] ?: 0) > 0)
        assertTrue("AetheriteOre should generate", (mineralCounts[BlockId.AETHERITE_ORE] ?: 0) > 0)
        assertTrue(
            "EmeraldOre should be registered as highland/mountain ore",
            MINERAL_REGISTRY.any { it.blockId == BlockId.EMERALD_ORE && it.onlyMountains },
        )
        assertTrue(
            "Smelting recipes should be registered in CRAFTING_RECIPES",
            CRAFTING_RECIPES.any { it.requiresSmelter },
        )

        // 4. Procedural Settlement Determinism & Structure Stamping
        val originPlan = genA.getSettlementForRegion(0, 0)
        assertTrue("Origin region (0,0) should deterministically generate a starter settlement", originPlan != null)
        val plan = originPlan!!
        assertEquals("Settlement should spawn 4 profession settlers", 4, plan.settlers.size)

        val centerCx = worldToChunk(plan.centerX)
        val centerCz = worldToChunk(plan.centerZ)
        var foundVillageBlock = false
        outer@ for (dz in -1..1) {
            for (dx in -1..1) {
                val col = genA.generateColumnBuffer(centerCx + dx, centerCz + dz)
                for (i in col.voxels.indices) {
                    val b = col.voxels[i].toInt() and 0xFF
                    if (b == BlockId.VILLAGE_PATH || b == BlockId.THATCH_ROOF || b == BlockId.SMELTER || b == BlockId.GRAIN_CROP) {
                        foundVillageBlock = true
                        break@outer
                    }
                }
            }
        }
        assertTrue("Generated settlement chunks must contain stamped settlement blocks", foundVillageBlock)

        // 5. Delta Edit Persistence & Regeneration Consistency
        val edits = listOf(
            com.terravox.mobcraft.engine.VoxelEdit(4, 50, 7, BlockId.AETHER_LANTERN),
            com.terravox.mobcraft.engine.VoxelEdit(4, 49, 7, BlockId.RUIN_BRICK),
        )
        val edited = genA.generateColumnBuffer(0, 0, edits)
        val idxLantern = ((50 - WORLD_MIN_Y) * CHUNK_SIZE + 7) * CHUNK_SIZE + 4
        val idxBrick = ((49 - WORLD_MIN_Y) * CHUNK_SIZE + 7) * CHUNK_SIZE + 4
        assertEquals(BlockId.AETHER_LANTERN, edited.voxels[idxLantern].toInt() and 0xFF)
        assertEquals(BlockId.RUIN_BRICK, edited.voxels[idxBrick].toInt() and 0xFF)

        // 6. Mesher Geometry Integrity
        val center = genA.generateColumnBuffer(centerCx, centerCz)
        val px = genA.generateColumnBuffer(centerCx + 1, centerCz).voxels
        val nx = genA.generateColumnBuffer(centerCx - 1, centerCz).voxels
        val pz = genA.generateColumnBuffer(centerCx, centerCz + 1).voxels
        val nz = genA.generateColumnBuffer(centerCx, centerCz - 1).voxels

        val meshes = buildColumnSubChunkMeshes(
            com.terravox.mobcraft.engine.ColumnNeighbors(center.voxels, center.biomes, px, nx, pz, nz),
        )
        assertTrue("Mesher must emit at least one sub-chunk mesh", meshes.isNotEmpty())
        for (sub in meshes) {
            val vertCount = sub.opaquePositions.size / 3
            for (i in sub.opaqueIndices.indices) {
                assertTrue("Opaque index out of bounds", sub.opaqueIndices[i] < vertCount)
            }
        }

        // Ensure Mesa & Jungle biome defs are valid
        assertTrue(BIOME_REGISTRY[BiomeId.MESA].name.isNotEmpty())
        assertTrue(BIOME_REGISTRY[BiomeId.JUNGLE].name.isNotEmpty())
    }

    private fun assertArrayEquals(message: String, a: ByteArray, b: ByteArray) {
        org.junit.Assert.assertArrayEquals(message, a, b)
    }
}
