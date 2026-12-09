package com.terravox.mobcraft.engine

import com.terravox.mobcraft.noise.SeededRandom
import com.terravox.mobcraft.noise.mixHash

enum class SettlementStyle { FRONTIER, DESERT, TAIGA }

enum class SettlerProfession(val label: String) {
    FARMER("Farmer"),
    STONEWRIGHT("Stonewright"),
    AETHER_TINKER("Aether Tinker"),
    WAYFARER("Wayfarer");

    companion object {
        fun fromLabel(label: String): SettlerProfession =
            entries.firstOrNull { it.label == label } ?: FARMER
    }
}

class SettlerSpawnSpec(
    val id: String,
    val name: String,
    val profession: SettlerProfession,
    val x: Double,
    val y: Double,
    val z: Double,
)

class SettlementPlan(
    val regionKey: String,
    val centerX: Int,
    val centerZ: Int,
    val baseY: Int,
    val radius: Int,
    val style: SettlementStyle,
    val settlers: List<SettlerSpawnSpec>,
)

class TerrainSampleLite(val biome: Int, val surfaceY: Int, val riverDepth: Double)

private val SETTLER_NAMES = arrayOf(
    "Rowan", "Kael", "Lyra", "Bram", "Mira", "Orin", "Talia", "Soren", "Elowen", "Darian",
)

const val SETTLEMENT_GRID_CHUNKS = 8 // 128 x 128 block macro grid

/**
 * Computes deterministic settlement metadata for a macro-region cell if terrain & biome are suitable.
 */
fun resolveSettlementForRegion(
    numericSeed: Int,
    rx: Int,
    rz: Int,
    sampleTerrain: (wx: Int, wz: Int) -> TerrainSampleLite,
): SettlementPlan? {
    val rng = SeededRandom(mixHash(numericSeed, 1103, rx, rz))
    // Guarantee a settlement near the starting region (rx=0, rz=0) so exploration
    // discovers settlers early; ~32% skip rate elsewhere.
    val isOriginRegion = rx == 0 && rz == 0
    if (!isOriginRegion && rng.next() > 0.68) return null

    val regionSizeBlocks = SETTLEMENT_GRID_CHUNKS * 16
    val baseWx = rx * regionSizeBlocks
    val baseWz = rz * regionSizeBlocks

    // Try deterministic random candidate plots inside this macro-region, with a
    // grid fallback for origin
    val candidates = ArrayList<Pair<Int, Int>>()
    for (attempt in 0 until 16) {
        candidates.add(
            Pair(
                baseWx + 28 + rng.int(0, regionSizeBlocks - 56),
                baseWz + 28 + rng.int(0, regionSizeBlocks - 56),
            ),
        )
    }
    if (isOriginRegion) {
        var gz = 28
        while (gz <= regionSizeBlocks - 28) {
            var gx = 28
            while (gx <= regionSizeBlocks - 28) {
                candidates.add(Pair(baseWx + gx, baseWz + gz))
                gx += 18
            }
            gz += 18
        }
    }

    for (attempt in candidates.indices) {
        val (cx, cz) = candidates[attempt]
        val center = sampleTerrain(cx, cz)

        if (
            center.biome == BiomeId.OCEAN ||
            center.biome == BiomeId.PEAKS ||
            center.biome == BiomeId.SWAMP ||
            center.surfaceY < 33 ||
            center.surfaceY > 68 ||
            center.riverDepth > 0.35
        ) {
            continue
        }

        // Slope suitability check across settlement plaza corners
        val s1 = sampleTerrain(cx + 12, cz)
        val s2 = sampleTerrain(cx - 12, cz)
        val s3 = sampleTerrain(cx, cz + 12)
        val s4 = sampleTerrain(cx, cz - 12)
        val minY = minOf(center.surfaceY, s1.surfaceY, s2.surfaceY, s3.surfaceY, s4.surfaceY)
        val maxY = maxOf(center.surfaceY, s1.surfaceY, s2.surfaceY, s3.surfaceY, s4.surfaceY)
        if (maxY - minY > 8 && attempt < 14) continue

        val style = when {
            center.biome == BiomeId.DESERT || center.biome == BiomeId.MESA || center.biome == BiomeId.SAVANNA -> SettlementStyle.DESERT
            center.biome == BiomeId.TAIGA || center.biome == BiomeId.TUNDRA -> SettlementStyle.TAIGA
            else -> SettlementStyle.FRONTIER
        }

        val professions = listOf(SettlerProfession.FARMER, SettlerProfession.STONEWRIGHT, SettlerProfession.AETHER_TINKER, SettlerProfession.WAYFARER)
        val settlers = listOf(
            SettlerSpawnSpec(
                "${rx}_${rz}_0",
                SETTLER_NAMES[rng.int(0, SETTLER_NAMES.size - 1)],
                professions[0],
                cx - 5 + 0.5,
                center.surfaceY + 1.0,
                cz + 3 + 0.5,
            ),
            SettlerSpawnSpec(
                "${rx}_${rz}_1",
                SETTLER_NAMES[rng.int(0, SETTLER_NAMES.size - 1)],
                professions[1],
                cx + 6 + 0.5,
                center.surfaceY + 1.0,
                cz - 4 + 0.5,
            ),
            SettlerSpawnSpec(
                "${rx}_${rz}_2",
                SETTLER_NAMES[rng.int(0, SETTLER_NAMES.size - 1)],
                professions[2],
                cx + 2 + 0.5,
                center.surfaceY + 1.0,
                cz + 7 + 0.5,
            ),
            SettlerSpawnSpec(
                "${rx}_${rz}_3",
                SETTLER_NAMES[rng.int(0, SETTLER_NAMES.size - 1)],
                professions[3],
                cx - 7 + 0.5,
                center.surfaceY + 1.0,
                cz - 6 + 0.5,
            ),
        )

        return SettlementPlan(
            "$rx,$rz",
            cx,
            cz,
            center.surfaceY,
            20,
            style,
            settlers,
        )
    }

    return null
}

/**
 * Stamps deterministic village plazas, wells, roads, cottages, farms, and smithies
 * into any chunk column overlapping a settlement footprint.
 */
fun stampSettlementIntoColumn(
    plan: SettlementPlan,
    baseX: Int,
    baseZ: Int,
    chunkSize: Int,
    setBlock: (lx: Int, wy: Int, lz: Int, id: Int) -> Unit,
    sampleSurfaceY: (wx: Int, wz: Int) -> Int,
) {
    val vx = plan.centerX
    val vz = plan.centerZ
    val baseY = plan.baseY
    val style = plan.style
    val wallMat = when (style) {
        SettlementStyle.DESERT -> BlockId.SANDSTONE
        SettlementStyle.TAIGA -> BlockId.PINE_TIMBER
        else -> BlockId.PLANKS
    }
    val frameMat = when (style) {
        SettlementStyle.DESERT -> BlockId.TERRACOTTA
        SettlementStyle.TAIGA -> BlockId.PINE_TIMBER
        else -> BlockId.OAK_TIMBER
    }
    val roofMat = if (style == SettlementStyle.DESERT) BlockId.RED_TERRACOTTA else BlockId.THATCH_ROOF
    val foundationMat = if (style == SettlementStyle.DESERT) BlockId.SANDSTONE else BlockId.COBBLESTONE

    val trySetWorld = fun(wx: Int, wy: Int, wz: Int, id: Int) {
        val lx = wx - baseX
        val lz = wz - baseZ
        if (lx >= 0 && lx < chunkSize && lz >= 0 && lz < chunkSize) {
            setBlock(lx, wy, lz, id)
        }
    }

    // 1. Crossroads gravel/paver paths (following terrain height)
    for (d in -16..16) {
        for (w in -1..1) {
            // North-South road
            val rx1 = vx + w
            val rz1 = vz + d
            if (rx1 >= baseX && rx1 < baseX + chunkSize && rz1 >= baseZ && rz1 < baseZ + chunkSize) {
                val sy = if (Math.abs(d) <= 4) baseY else sampleSurfaceY(rx1, rz1)
                trySetWorld(rx1, sy, rz1, BlockId.VILLAGE_PATH)
                trySetWorld(rx1, sy + 1, rz1, BlockId.AIR)
                trySetWorld(rx1, sy + 2, rz1, BlockId.AIR)
            }
            // East-West road
            val rx2 = vx + d
            val rz2 = vz + w
            if (rx2 >= baseX && rx2 < baseX + chunkSize && rz2 >= baseZ && rz2 < baseZ + chunkSize) {
                val sy = if (Math.abs(d) <= 4) baseY else sampleSurfaceY(rx2, rz2)
                trySetWorld(rx2, sy, rz2, BlockId.VILLAGE_PATH)
                trySetWorld(rx2, sy + 1, rz2, BlockId.AIR)
                trySetWorld(rx2, sy + 2, rz2, BlockId.AIR)
            }
        }
    }

    // 2. Central Plaza Well + Aether Lantern posts
    for (dz in -2..2) {
        for (dx in -2..2) {
            val wx = vx + dx
            val wz = vz + dz
            if (wx < baseX || wx >= baseX + chunkSize || wz < baseZ || wz >= baseZ + chunkSize) continue
            for (fy in baseY - 3..baseY) {
                trySetWorld(wx, fy, wz, foundationMat)
            }
            val isCenter = dx == 0 && dz == 0
            val isRim = Math.abs(dx) <= 1 && Math.abs(dz) <= 1 && !isCenter
            when {
                isCenter -> {
                    trySetWorld(wx, baseY, wz, BlockId.WATER)
                    trySetWorld(wx, baseY + 1, wz, BlockId.AIR)
                    trySetWorld(wx, baseY + 3, wz, roofMat)
                }
                isRim -> {
                    trySetWorld(wx, baseY + 1, wz, BlockId.RUIN_BRICK)
                    if (Math.abs(dx) == 1 && Math.abs(dz) == 1) {
                        trySetWorld(wx, baseY + 2, wz, frameMat)
                        trySetWorld(wx, baseY + 3, wz, roofMat)
                    }
                }
                else -> {
                    trySetWorld(wx, baseY, wz, BlockId.VILLAGE_PATH)
                    trySetWorld(wx, baseY + 1, wz, BlockId.AIR)
                }
            }
        }
    }
    // Plaza lantern corners
    trySetWorld(vx + 3, baseY + 1, vz + 3, frameMat)
    trySetWorld(vx + 3, baseY + 2, vz + 3, BlockId.AETHER_LANTERN)
    trySetWorld(vx - 3, baseY + 1, vz - 3, frameMat)
    trySetWorld(vx - 3, baseY + 2, vz - 3, BlockId.AETHER_LANTERN)

    // 3. Helper to stamp a terrain-fitted Settler Cottage or Artisan Smithy
    val stampBuilding = fun(
        bx: Int,
        bz: Int,
        w: Int,
        d: Int,
        doorSide: String, // south | north | east | west
        kind: String, // cottage | smithy
    ) {
        val floorY = maxOf(33, sampleSurfaceY(bx + w / 2, bz + d / 2))
        for (dz in 0 until d) {
            for (dx in 0 until w) {
                val wx = bx + dx
                val wz = bz + dz
                if (wx < baseX || wx >= baseX + chunkSize || wz < baseZ || wz >= baseZ + chunkSize) continue

                // Ground foundation down to solid earth
                for (fy in floorY - 5..floorY) {
                    trySetWorld(wx, fy, wz, foundationMat)
                }
                // Clear interior air up to roof
                for (cy in floorY + 1..floorY + 6) {
                    trySetWorld(wx, cy, wz, BlockId.AIR)
                }

                val isCorner = (dx == 0 || dx == w - 1) && (dz == 0 || dz == d - 1)
                val isEdge = dx == 0 || dx == w - 1 || dz == 0 || dz == d - 1
                val isDoorCol =
                    (doorSide == "south" && dz == d - 1 && dx == w / 2) ||
                        (doorSide == "north" && dz == 0 && dx == w / 2) ||
                        (doorSide == "east" && dx == w - 1 && dz == d / 2) ||
                        (doorSide == "west" && dx == 0 && dz == d / 2)

                val isWindow =
                    !isCorner &&
                        !isDoorCol &&
                        isEdge &&
                        ((dx == w / 2 && (dz == 0 || dz == d - 1)) ||
                            (dz == d / 2 && (dx == 0 || dx == w - 1)))

                if (isEdge) {
                    for (wy in 1..3) {
                        if (isDoorCol && wy <= 2) continue
                        if (isWindow && wy == 2) {
                            trySetWorld(wx, floorY + wy, wz, BlockId.CLEAR_GLASS)
                        } else {
                            trySetWorld(wx, floorY + wy, wz, if (isCorner) frameMat else wallMat)
                        }
                    }
                }

                // Pitched gable roof
                val distFromMid = Math.abs(dx - w / 2)
                val roofH = floorY + 4 + maxOf(0, 1 - distFromMid / 2)
                trySetWorld(wx, roofH, wz, roofMat)
                if (distFromMid <= 1) {
                    trySetWorld(wx, floorY + 4, wz, if (isEdge) wallMat else BlockId.AIR)
                }
            }
        }

        // Interior workstations & lighting
        if (kind == "smithy") {
            trySetWorld(bx + 1, floorY + 1, bz + 1, BlockId.SMELTER)
            trySetWorld(bx + 2, floorY + 1, bz + 1, BlockId.CRAFT_BENCH)
        } else {
            trySetWorld(bx + 1, floorY + 1, bz + 1, BlockId.CRAFT_BENCH)
        }
        trySetWorld(bx + w - 2, floorY + 1, bz + d - 2, BlockId.AETHER_LANTERN)
    }

    // Place 3 cottages + 1 smithy around the crossroads
    stampBuilding(vx - 11, vz - 10, 6, 6, "south", "cottage")
    stampBuilding(vx + 5, vz - 10, 6, 6, "south", "smithy")
    stampBuilding(vx + 5, vz + 4, 6, 6, "north", "cottage")

    // 4. Irrigated Village Farm Plot in the SW quadrant
    val farmX = vx - 11
    val farmZ = vz + 4
    val farmY = maxOf(33, sampleSurfaceY(farmX + 3, farmZ + 3))
    for (dz in 0 until 6) {
        for (dx in 0 until 7) {
            val wx = farmX + dx
            val wz = farmZ + dz
            if (wx < baseX || wx >= baseX + chunkSize || wz < baseZ || wz >= baseZ + chunkSize) continue
            for (fy in farmY - 4 until farmY) {
                trySetWorld(wx, fy, wz, BlockId.DIRT)
            }
            val isBorder = dx == 0 || dz == 0 || dx == 6 || dz == 5
            val isChannel = dx == 3 && !isBorder
            when {
                isBorder -> {
                    trySetWorld(wx, farmY, wz, frameMat)
                    trySetWorld(wx, farmY + 1, wz, BlockId.AIR)
                }
                isChannel -> {
                    trySetWorld(wx, farmY, wz, BlockId.WATER)
                    trySetWorld(wx, farmY + 1, wz, BlockId.AIR)
                }
                else -> {
                    trySetWorld(wx, farmY, wz, BlockId.DIRT)
                    trySetWorld(wx, farmY + 1, wz, BlockId.GRAIN_CROP)
                }
            }
            trySetWorld(wx, farmY + 2, wz, BlockId.AIR)
        }
    }
}
