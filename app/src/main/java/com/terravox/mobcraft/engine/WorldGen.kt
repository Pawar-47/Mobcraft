package com.terravox.mobcraft.engine

import com.terravox.mobcraft.noise.SeededRandom
import com.terravox.mobcraft.noise.SimplexNoise
import com.terravox.mobcraft.noise.hashStringToSeed
import com.terravox.mobcraft.noise.mixHash
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

const val CHUNK_SIZE = 16
const val WORLD_MIN_Y = -16
const val WORLD_MAX_Y = 112 // exclusive
const val WORLD_HEIGHT = WORLD_MAX_Y - WORLD_MIN_Y // 128
const val SUBCHUNKS_Y = WORLD_HEIGHT / CHUNK_SIZE // 8
const val SEA_LEVEL = 32
const val GENERATOR_VERSION = 4

/** Share of exposed mountain columns that show a mineral outcrop on their surface. */
private const val OUTCROP_CHANCE = 0.06

class ColumnSample(
    val biome: Int,
    val surfaceY: Int,
    val riverDepth: Double,
    val continentalness: Double,
    val erosion: Double,
    val peaks: Double,
    val temp: Double,
    val humidity: Double,
)

class VoxelEdit(val x: Int, val y: Int, val z: Int, val blockId: Int)

class ColumnBuffer(val voxels: ByteArray, val biomes: ByteArray)

fun columnKey(cx: Int, cz: Int): String = "$cx,$cz"

fun subChunkKey(cx: Int, cy: Int, cz: Int): String = "$cx,$cy,$cz"

fun worldToChunk(v: Int): Int = floor(v.toDouble() / CHUNK_SIZE).toInt()

fun worldToLocal(v: Int): Int = ((v % CHUNK_SIZE) + CHUNK_SIZE) % CHUNK_SIZE

/** Voxel edit list keyed by chunk column, kept sorted-free like the prototype's delta map. */
typealias DeltaMap = LinkedHashMap<String, MutableList<VoxelEdit>>

/**
 * Piecewise spline interpolation for natural multi-noise elevation shaping.
 */
private fun evalSpline(t: Double, pts: List<Pair<Double, Double>>): Double {
    if (t <= pts[0].first) return pts[0].second
    for (i in 1 until pts.size) {
        val (x1, y1) = pts[i]
        if (t <= x1) {
            val (x0, y0) = pts[i - 1]
            val u = (t - x0) / (x1 - x0)
            val smooth = u * u * (3.0 - 2.0 * u)
            return y0 + (y1 - y0) * smooth
        }
    }
    return pts[pts.size - 1].second
}

private val CONTINENT_SPLINE: List<Pair<Double, Double>> = listOf(
    Pair(-1.0, 14.0),
    Pair(-0.45, 20.0),
    Pair(-0.20, 29.0),
    Pair(-0.08, 33.0),
    Pair(0.08, 38.0),
    Pair(0.35, 45.0),
    Pair(0.65, 56.0),
    Pair(1.0, 68.0),
)

private val PEAKS_SPLINE: List<Pair<Double, Double>> = listOf(
    Pair(0.0, -4.0),
    Pair(0.35, 2.0),
    Pair(0.65, 14.0),
    Pair(0.85, 34.0),
    Pair(1.0, 50.0),
)

class WorldGenerator(seed: String) {
    val numericSeed: Int = hashStringToSeed(seed)

    private val warpX: SimplexNoise
    private val warpZ: SimplexNoise
    private val continental: SimplexNoise
    private val erosion: SimplexNoise
    private val peaks: SimplexNoise
    private val temp: SimplexNoise
    private val humidity: SimplexNoise
    private val riverA: SimplexNoise
    private val caveA: SimplexNoise
    private val caveB: SimplexNoise
    private val cavern: SimplexNoise
    private val detail: SimplexNoise
    private val settlementCache = HashMap<String, SettlementPlan?>()

    init {
        // Independent noise streams so vegetation/structures never mutate geology/biomes
        warpX = SimplexNoise(mixHash(numericSeed, 101))
        warpZ = SimplexNoise(mixHash(numericSeed, 102))
        continental = SimplexNoise(mixHash(numericSeed, 201))
        erosion = SimplexNoise(mixHash(numericSeed, 202))
        peaks = SimplexNoise(mixHash(numericSeed, 203))
        temp = SimplexNoise(mixHash(numericSeed, 301))
        humidity = SimplexNoise(mixHash(numericSeed, 302))
        riverA = SimplexNoise(mixHash(numericSeed, 401))
        caveA = SimplexNoise(mixHash(numericSeed, 501))
        caveB = SimplexNoise(mixHash(numericSeed, 502))
        cavern = SimplexNoise(mixHash(numericSeed, 503))
        detail = SimplexNoise(mixHash(numericSeed, 601))
    }

    fun getSettlementForRegion(rx: Int, rz: Int): SettlementPlan? {
        val key = "$rx,$rz"
        if (settlementCache.containsKey(key)) return settlementCache[key]
        val plan = resolveSettlementForRegion(numericSeed, rx, rz) { wx, wz ->
            val col = sampleColumn(wx, wz)
            TerrainSampleLite(col.biome, col.surfaceY, col.riverDepth)
        }
        settlementCache[key] = plan
        return plan
    }

    fun sampleColumn(wx: Int, wz: Int): ColumnSample {
        val warpAmt = 24.0
        val sx = wx + warpX.noise2D(wx * 0.0045, wz * 0.0045) * warpAmt
        val sz = wz + warpZ.noise2D(wx * 0.0045, wz * 0.0045) * warpAmt

        val cont = continental.fbm2D(sx * 0.0018, sz * 0.0018, 4, 2.05, 0.5)
        val eros = erosion.fbm2D(sx * 0.0026, sz * 0.0026, 3, 2.0, 0.5)
        val peakVal = peaks.ridged2D(sx * 0.0028, sz * 0.0028, 4, 2.05, 0.5)
        val tempVal = temp.fbm2D(wx * 0.0013, wz * 0.0013, 3)
        val humVal = humidity.fbm2D(wx * 0.0015, wz * 0.0015, 3)

        val baseHeight = evalSpline(cont, CONTINENT_SPLINE)
        val mountainFactor = max(0.0, 0.55 - eros) * 1.45
        val ridgeLift = evalSpline(peakVal, PEAKS_SPLINE) * mountainFactor
        val microDetail = detail.noise2D(wx * 0.035, wz * 0.035) * 1.8

        var rawY = baseHeight + ridgeLift + microDetail

        // Continuous drainage river channels with smooth coastal/altitude fade
        var riverDepth = 0.0
        val contFade = min(1.0, max(0.0, (cont + 0.14) / 0.14))
        val elevFade = min(1.0, max(0.0, (60.0 - rawY) / 26.0))
        if (contFade > 0 && elevFade > 0) {
            val rField = abs(riverA.fbm2D(sx * 0.0022, sz * 0.0022, 3))
            val riverBand = 0.068
            if (rField < riverBand) {
                val t = 1.0 - rField / riverBand
                val smooth = t * t * (3.0 - 2.0 * t)
                val targetRiverFloor = SEA_LEVEL - 4.0
                val blend = smooth * contFade * elevFade
                val carved = rawY + (targetRiverFloor - rawY) * blend
                riverDepth = max(0.0, rawY - carved)
                rawY = carved
            }
        }

        val surfaceY = max(WORLD_MIN_Y + 6, min(WORLD_MAX_Y - 12, rawY.roundToInt()))

        // 12-Biome Climate + Landform Classification
        val biome: Int = when {
            cont < -0.18 && surfaceY < SEA_LEVEL + 1 -> BiomeId.OCEAN
            cont < -0.08 && surfaceY <= SEA_LEVEL + 3 -> BiomeId.BEACH
            surfaceY >= 64 || (cont > 0.25 && mountainFactor > 0.72 && peakVal > 0.65) -> BiomeId.PEAKS
            tempVal < -0.42 -> BiomeId.TUNDRA
            tempVal < -0.12 -> if (humVal > -0.1) BiomeId.TAIGA else BiomeId.PLAINS
            tempVal > 0.42 -> {
                when {
                    humVal < -0.25 -> BiomeId.DESERT
                    humVal < 0.05 && surfaceY > 42 -> BiomeId.MESA
                    humVal > 0.35 -> BiomeId.JUNGLE
                    else -> BiomeId.SAVANNA
                }
            }
            humVal > 0.45 && surfaceY <= SEA_LEVEL + 6 -> BiomeId.SWAMP
            humVal > 0.35 && tempVal > 0.15 -> BiomeId.JUNGLE
            humVal > 0.20 -> BiomeId.FOREST
            else -> BiomeId.PLAINS
        }

        return ColumnSample(biome, surfaceY, riverDepth, cont, eros, peakVal, tempVal, humVal)
    }

    fun isCaveCarved(wx: Int, wy: Int, wz: Int, surfaceY: Int): Boolean {
        if (wy <= WORLD_MIN_Y + 2 || wy >= surfaceY - 1) return false

        val c = cavern.noise3D(wx * 0.022, wy * 0.032, wz * 0.022)
        if (wy < 34 && c > 0.56) {
            return true
        }

        val a = caveA.noise3D(wx * 0.034, wy * 0.044, wz * 0.034)
        val b = caveB.noise3D(wx * 0.034 + 19.3, wy * 0.044, wz * 0.034 - 7.1)
        val tunnelDist = a * a + b * b
        val surfaceFade = if (wy > surfaceY - 5) 0.009 else 0.017
        return tunnelDist < surfaceFade
    }

    fun generateColumnBuffer(
        cx: Int,
        cz: Int,
        edits: List<VoxelEdit>? = null,
    ): ColumnBuffer {
        val voxels = ByteArray(CHUNK_SIZE * WORLD_HEIGHT * CHUNK_SIZE)
        val biomes = ByteArray(CHUNK_SIZE * CHUNK_SIZE)

        val baseX = cx * CHUNK_SIZE
        val baseZ = cz * CHUNK_SIZE

        fun setAt(lx: Int, wy: Int, lz: Int, id: Int) {
            if (lx < 0 || lx >= CHUNK_SIZE || lz < 0 || lz >= CHUNK_SIZE) return
            if (wy < WORLD_MIN_Y || wy >= WORLD_MAX_Y) return
            val yIdx = wy - WORLD_MIN_Y
            voxels[(yIdx * CHUNK_SIZE + lz) * CHUNK_SIZE + lx] = id.toByte()
        }

        fun getAt(lx: Int, wy: Int, lz: Int): Int {
            if (lx < 0 || lx >= CHUNK_SIZE || lz < 0 || lz >= CHUNK_SIZE) return BlockId.AIR
            if (wy < WORLD_MIN_Y || wy >= WORLD_MAX_Y) return BlockId.AIR
            val yIdx = wy - WORLD_MIN_Y
            return voxels[(yIdx * CHUNK_SIZE + lz) * CHUNK_SIZE + lx].toInt() and 0xFF
        }

        // 1. Base terrain, biomes, water, strata, and 3D caves
        var mountainCount = 0
        val surfaceAt = IntArray(CHUNK_SIZE * CHUNK_SIZE)
        for (lz in 0 until CHUNK_SIZE) {
            for (lx in 0 until CHUNK_SIZE) {
                val wx = baseX + lx
                val wz = baseZ + lz
                val col = sampleColumn(wx, wz)
                val idx2D = lz * CHUNK_SIZE + lx
                biomes[idx2D] = col.biome.toByte()
                surfaceAt[idx2D] = col.surfaceY
                if (col.biome == BiomeId.PEAKS || col.biome == BiomeId.MESA) mountainCount++

                val bDef = biomeDef(col.biome)
                val isUnderwater = col.surfaceY < SEA_LEVEL

                for (wy in WORLD_MIN_Y..max(col.surfaceY, SEA_LEVEL)) {
                    if (wy == WORLD_MIN_Y) {
                        setAt(lx, wy, lz, BlockId.BEDROCK)
                        continue
                    }

                    if (wy > col.surfaceY) {
                        if (wy <= SEA_LEVEL) {
                            setAt(
                                lx, wy, lz,
                                if (col.biome == BiomeId.TUNDRA && wy == SEA_LEVEL) BlockId.GLACIAL_ICE else BlockId.WATER,
                            )
                        }
                        continue
                    }

                    if (isCaveCarved(wx, wy, wz, col.surfaceY)) {
                        if (wy < WORLD_MIN_Y + 4) {
                            setAt(lx, wy, lz, BlockId.WATER)
                        }
                        continue
                    }

                    if (wy == col.surfaceY) {
                        if (col.biome == BiomeId.PEAKS && wy >= 72) {
                            setAt(lx, wy, lz, BlockId.SNOWPACK)
                        } else if (isUnderwater) {
                            setAt(lx, wy, lz, if (col.riverDepth > 0.6) BlockId.CLAY else BlockId.GRAVEL)
                        } else {
                            setAt(lx, wy, lz, bDef.surfaceBlock)
                        }
                    } else if (wy >= col.surfaceY - 3) {
                        if (col.biome == BiomeId.MESA) {
                            setAt(lx, wy, lz, if (wy % 3 == 0) BlockId.RED_TERRACOTTA else BlockId.TERRACOTTA)
                        } else {
                            setAt(lx, wy, lz, if (isUnderwater) BlockId.DRY_SAND else bDef.subsurfaceBlock)
                        }
                    } else if (wy < 8) {
                        setAt(lx, wy, lz, BlockId.DEEP_SLATE)
                    } else {
                        setAt(lx, wy, lz, BlockId.STONE)
                    }
                }
            }
        }

        // 1b. Exposed outcrops: some mountain surfaces show a mineral through the rock (or through
        // the snow cap), so mountains read as ore-bearing from outside, not only inside the stone.
        for (lz in 0 until CHUNK_SIZE) {
            for (lx in 0 until CHUNK_SIZE) {
                val idx2D = lz * CHUNK_SIZE + lx
                if (biomes[idx2D].toInt() != BiomeId.PEAKS) continue
                val sy = surfaceAt[idx2D]
                if (sy < 40 || sy >= 92) continue
                val top = getAt(lx, sy, lz)
                if (top != BlockId.STONE && top != BlockId.SNOWPACK) continue
                val h = mixHash(numericSeed, 1101, baseX + lx, baseZ + lz)
                if ((h.toLong() and 0xFFFFFFFFL).toDouble() / 4294967296.0 > OUTCROP_CHANCE) continue
                val options = MINERAL_REGISTRY.filter { sy >= it.minY && sy <= it.maxY && it.hostBlock == BlockId.STONE }
                if (options.isEmpty()) continue
                setAt(lx, sy, lz, options[((h ushr 8) and 0x7FFFFFFF) % options.size].blockId)
            }
        }

        // 2. Deterministic Mineral Vein Deposits
        for (ncz in cz - 1..cz + 1) {
            for (ncx in cx - 1..cx + 1) {
                val oreRng = SeededRandom(mixHash(numericSeed, 701, ncx, ncz))
                val nBaseX = ncx * CHUNK_SIZE
                val nBaseZ = ncz * CHUNK_SIZE

                for (rule in MINERAL_REGISTRY) {
                    val attempts = rule.veinsPerColumn +
                        (if (mountainCount > 64 && rule.mountainBonus != 0) rule.mountainBonus else 0)
                    for (v in 0 until attempts) {
                        val ox = nBaseX + oreRng.next() * CHUNK_SIZE
                        val oy = rule.minY + floor(oreRng.next() * (rule.maxY - rule.minY + 1)).toInt()
                        val oz = nBaseZ + oreRng.next() * CHUNK_SIZE

                        if (
                            (rule.onlyMountains && mountainCount < 32) ||
                            ox < baseX - 3 ||
                            ox >= baseX + CHUNK_SIZE + 3 ||
                            oz < baseZ - 3 ||
                            oz >= baseZ + CHUNK_SIZE + 3
                        ) {
                            for (s in 0 until rule.veinSize) {
                                oreRng.next(); oreRng.next(); oreRng.next()
                            }
                            continue
                        }

                        var vx = ox
                        var vy = oy.toDouble()
                        var vz = oz
                        for (s in 0 until rule.veinSize) {
                            val bx = (vx + 0.5).toInt() - baseX // Math.round in TS is half-away-from-zero
                            val by = (vy + 0.5).toInt()
                            val bz = (vz + 0.5).toInt() - baseZ
                            if (bx in 0 until CHUNK_SIZE && bz in 0 until CHUNK_SIZE && by >= rule.minY && by <= rule.maxY) {
                                val cur = getAt(bx, by, bz)
                                if (cur == rule.hostBlock || (rule.hostBlock == BlockId.DEEP_SLATE && cur == BlockId.STONE && by < 16)) {
                                    setAt(bx, by, bz, rule.blockId)
                                }
                            }
                            vx += (oreRng.next() - 0.5) * 1.6
                            vy += (oreRng.next() - 0.5) * 1.4
                            vz += (oreRng.next() - 0.5) * 1.6
                        }
                    }
                }
            }
        }

        // 3. Deterministic Biome Trees (Oak, Pine, Acacia, Tall Rainforest Jungle)
        for (ncz in cz - 1..cz + 1) {
            for (ncx in cx - 1..cx + 1) {
                val vegRng = SeededRandom(mixHash(numericSeed, 801, ncx, ncz))
                val nBaseX = ncx * CHUNK_SIZE
                val nBaseZ = ncz * CHUNK_SIZE

                for (t in 0 until 14) {
                    val tx = nBaseX + floor(vegRng.next() * CHUNK_SIZE).toInt()
                    val tz = nBaseZ + floor(vegRng.next() * CHUNK_SIZE).toInt()
                    val roll = vegRng.next()
                    val treeHeight = 4 + floor(vegRng.next() * 3).toInt()

                    if (tx < baseX - 3 || tx >= baseX + CHUNK_SIZE + 3 || tz < baseZ - 3 || tz >= baseZ + CHUNK_SIZE + 3) {
                        continue
                    }

                    val col = sampleColumn(tx, tz)
                    val bDef = biomeDef(col.biome)
                    if (bDef.treeKind == "none" || col.surfaceY <= SEA_LEVEL || col.riverDepth > 0.2) continue
                    if (roll > bDef.treeDensity * 14) continue
                    if (isCaveCarved(tx, col.surfaceY - 1, tz, col.surfaceY)) continue

                    // Mixed woodland: a forest of oaks also grows birches and the odd umbra oak,
                    // so one biome holds several timber species exactly like the reference.
                    val speciesRoll = vegRng.next()
                    val kind = when {
                        bDef.treeKind == "oak" && speciesRoll > 0.70 ->
                            if (speciesRoll > 0.87) "dark" else "birch"
                        bDef.treeKind == "pine" && speciesRoll > 0.82 -> "spruce"
                        else -> bDef.treeKind
                    }

                    val trunkBlock = when (kind) {
                        "pine" -> BlockId.PINE_TIMBER
                        "birch" -> BlockId.BIRCH_TIMBER
                        "spruce" -> BlockId.SPRUCE_TIMBER
                        "dark" -> BlockId.DARK_TIMBER
                        "acacia" -> BlockId.ACACIA_TIMBER
                        "jungle" -> BlockId.JUNGLE_TIMBER
                        else -> BlockId.OAK_TIMBER
                    }
                    val leafBlock = when (kind) {
                        "pine" -> BlockId.PINE_LEAVES
                        "birch" -> BlockId.BIRCH_LEAVES
                        "spruce" -> BlockId.SPRUCE_LEAVES
                        "dark" -> BlockId.DARK_LEAVES
                        "acacia" -> BlockId.ACACIA_LEAVES
                        "jungle" -> BlockId.JUNGLE_LEAVES
                        else -> BlockId.OAK_LEAVES
                    }

                    val finalH = when (kind) {
                        "jungle" -> treeHeight + 3
                        "dark" -> treeHeight + 1
                        else -> treeHeight
                    }
                    val baseY = col.surfaceY + 1
                    for (h in 0 until finalH) {
                        setAt(tx - baseX, baseY + h, tz - baseZ, trunkBlock)
                    }

                    if (kind == "pine") {
                        for (dy in 2..finalH + 1) {
                            val r = if (dy >= finalH) 1 else if (dy <= 3) 2 else 1
                            for (dz in -r..r) {
                                for (dx in -r..r) {
                                    if (abs(dx) == r && abs(dz) == r && dy > 2) continue
                                    if (dx == 0 && dz == 0 && dy < finalH) continue
                                    val lx = tx + dx - baseX
                                    val lz = tz + dz - baseZ
                                    if (getAt(lx, baseY + dy, lz) == BlockId.AIR) setAt(lx, baseY + dy, lz, leafBlock)
                                }
                            }
                        }
                    } else if (kind == "acacia") {
                        val topY = baseY + finalH
                        for (dz in -2..2) {
                            for (dx in -2..2) {
                                if (abs(dx) == 2 && abs(dz) == 2) continue
                                val lx = tx + dx - baseX
                                val lz = tz + dz - baseZ
                                if (getAt(lx, topY, lz) == BlockId.AIR) setAt(lx, topY, lz, leafBlock)
                                if (abs(dx) <= 1 && abs(dz) <= 1 && getAt(lx, topY + 1, lz) == BlockId.AIR) {
                                    setAt(lx, topY + 1, lz, leafBlock)
                                }
                            }
                        }
                    } else {
                        for (dy in finalH - 2..finalH + 1) {
                            val r = if (dy == finalH + 1) 1 else 2
                            for (dz in -r..r) {
                                for (dx in -r..r) {
                                    if (abs(dx) == 2 && abs(dz) == 2 && dy == finalH - 2) continue
                                    if (dx == 0 && dz == 0 && dy < finalH) continue
                                    val lx = tx + dx - baseX
                                    val lz = tz + dz - baseZ
                                    if (getAt(lx, baseY + dy, lz) == BlockId.AIR) setAt(lx, baseY + dy, lz, leafBlock)
                                }
                            }
                        }
                    }
                }
            }
        }

        // 4. Procedural Villages & Settlements (check macro-regions overlapping this chunk)
        val minRx = floorDiv((cx - 2).toDouble(), SETTLEMENT_GRID_CHUNKS.toDouble()).toInt()
        val maxRx = floorDiv((cx + 2).toDouble(), SETTLEMENT_GRID_CHUNKS.toDouble()).toInt()
        val minRz = floorDiv((cz - 2).toDouble(), SETTLEMENT_GRID_CHUNKS.toDouble()).toInt()
        val maxRz = floorDiv((cz + 2).toDouble(), SETTLEMENT_GRID_CHUNKS.toDouble()).toInt()

        for (rz in minRz..maxRz) {
            for (rx in minRx..maxRx) {
                val plan = getSettlementForRegion(rx, rz) ?: continue
                if (
                    baseX + CHUNK_SIZE >= plan.centerX - plan.radius &&
                    baseX <= plan.centerX + plan.radius &&
                    baseZ + CHUNK_SIZE >= plan.centerZ - plan.radius &&
                    baseZ <= plan.centerZ + plan.radius
                ) {
                    stampSettlementIntoColumn(
                        plan,
                        baseX,
                        baseZ,
                        CHUNK_SIZE,
                        { lx, wy, lz, id -> setAt(lx, wy, lz, id) },
                    ) { wx, wz -> sampleColumn(wx, wz).surfaceY }
                }
            }
        }

        // 5. Standalone Ancient Ruins (non-settlement chunks)
        val ruinRx = floorDiv(cx.toDouble(), 6.0).toInt()
        val ruinRz = floorDiv(cz.toDouble(), 6.0).toInt()
        val structRng = SeededRandom(mixHash(numericSeed, 901, ruinRx, ruinRz))
        val targetCx = ruinRx * 6 + structRng.int(1, 4)
        val targetCz = ruinRz * 6 + structRng.int(1, 4)
        if (cx == targetCx && cz == targetCz) {
            val centerCol = sampleColumn(baseX + 8, baseZ + 8)
            if (centerCol.biome != BiomeId.OCEAN && centerCol.biome != BiomeId.PEAKS && centerCol.surfaceY > SEA_LEVEL + 1) {
                val floorY = centerCol.surfaceY
                val size = 5
                for (dz in 0 until size) {
                    for (dx in 0 until size) {
                        val lx = 6 + dx
                        val lz = 6 + dz
                        for (fy in floorY - 3..floorY) setAt(lx, fy, lz, BlockId.RUIN_BRICK)
                        for (cy in floorY + 1..floorY + 5) setAt(lx, cy, lz, BlockId.AIR)
                        val isEdge = dx == 0 || dz == 0 || dx == size - 1 || dz == size - 1
                        if (isEdge && !(dz == 0 && dx == 2)) {
                            val wallH = if ((dx == 0 || dx == size - 1) && (dz == 0 || dz == size - 1)) 4 else 3
                            for (wy in 1..wallH) {
                                if (wy == 4 && structRng.next() < 0.35) continue
                                setAt(lx, floorY + wy, lz, BlockId.RUIN_BRICK)
                            }
                        }
                    }
                }
                setAt(8, floorY + 1, 8, BlockId.CRAFT_BENCH)
                setAt(8, floorY + 2, 8, BlockId.AETHER_LANTERN)
            }
        }

        // 6. Apply persistent player voxel edits
        if (edits != null && edits.isNotEmpty()) {
            for (e in edits) {
                setAt(e.x, e.y, e.z, e.blockId)
            }
        }

        return ColumnBuffer(voxels, biomes)
    }

    private fun floorDiv(a: Double, b: Double): Double = floor(a / b)
}
