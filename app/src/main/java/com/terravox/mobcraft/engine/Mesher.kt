package com.terravox.mobcraft.engine

import kotlin.math.floor

class SubChunkMesh {
    val subY: Int
    val opaquePositions: FloatArray
    val opaqueUvs: FloatArray
    val opaqueColors: FloatArray
    val opaqueNormals: FloatArray
    val opaqueIndices: IntArray
    val waterPositions: FloatArray
    val waterUvs: FloatArray
    val waterColors: FloatArray
    val waterNormals: FloatArray
    val waterIndices: IntArray

    constructor(
        subY: Int,
        opaquePositions: FloatArray,
        opaqueUvs: FloatArray,
        opaqueColors: FloatArray,
        opaqueNormals: FloatArray,
        opaqueIndices: IntArray,
        waterPositions: FloatArray,
        waterUvs: FloatArray,
        waterColors: FloatArray,
        waterNormals: FloatArray,
        waterIndices: IntArray,
    ) {
        this.subY = subY
        this.opaquePositions = opaquePositions
        this.opaqueUvs = opaqueUvs
        this.opaqueColors = opaqueColors
        this.opaqueNormals = opaqueNormals
        this.opaqueIndices = opaqueIndices
        this.waterPositions = waterPositions
        this.waterUvs = waterUvs
        this.waterColors = waterColors
        this.waterNormals = waterNormals
        this.waterIndices = waterIndices
    }

    fun isEmpty(): Boolean = opaqueIndices.isEmpty() && waterIndices.isEmpty()
}

class ColumnNeighbors(
    val center: ByteArray,
    val biomes: ByteArray,
    val px: ByteArray?, // +X column
    val nx: ByteArray?, // -X column
    val pz: ByteArray?, // +Z column
    val nz: ByteArray?, // -Z column
)

private class FaceSpec(
    val dirX: Int,
    val dirY: Int,
    val dirZ: Int,
    val corners: List<Triple<Int, Int, Int>>,
    val uvs: List<Pair<Int, Int>>,
    val side: String, // top | bottom | side
    val shade: Double,
)

// Corner triples are (cx, cy, cz) offsets in {0,1}
private val CORNERS_TOP = listOf(
    Triple(0, 1, 1), Triple(1, 1, 1), Triple(1, 1, 0), Triple(0, 1, 0),
)
private val CORNERS_BOTTOM = listOf(
    Triple(0, 0, 0), Triple(1, 0, 0), Triple(1, 0, 1), Triple(0, 0, 1),
)
private val CORNERS_PX = listOf(
    Triple(1, 0, 1), Triple(1, 0, 0), Triple(1, 1, 0), Triple(1, 1, 1),
)
private val CORNERS_NX = listOf(
    Triple(0, 0, 0), Triple(0, 0, 1), Triple(0, 1, 1), Triple(0, 1, 0),
)
private val CORNERS_PZ = listOf(
    Triple(0, 0, 1), Triple(1, 0, 1), Triple(1, 1, 1), Triple(0, 1, 1),
)
private val CORNERS_NZ = listOf(
    Triple(1, 0, 0), Triple(0, 0, 0), Triple(0, 1, 0), Triple(1, 1, 0),
)
private val UVS = listOf(Pair(0, 0), Pair(1, 0), Pair(1, 1), Pair(0, 1))

private val FACES: List<FaceSpec> = listOf(
    // +Y Top
    FaceSpec(0, 1, 0, CORNERS_TOP, UVS, "top", 1.0),
    // -Y Bottom
    FaceSpec(0, -1, 0, CORNERS_BOTTOM, UVS, "bottom", 0.58),
    // +X East
    FaceSpec(1, 0, 0, CORNERS_PX, UVS, "side", 0.86),
    // -X West
    FaceSpec(-1, 0, 0, CORNERS_NX, UVS, "side", 0.80),
    // +Z South
    FaceSpec(0, 0, 1, CORNERS_PZ, UVS, "side", 0.92),
    // -Z North
    FaceSpec(0, 0, -1, CORNERS_NZ, UVS, "side", 0.74),
)

private val AO_CURVE = doubleArrayOf(0.46, 0.67, 0.85, 1.0)

// --- Voxel lighting (Minecraft-style): vertical sky light + radial emissive light ---

private const val SKY_FALLOFF = 0.085f
private const val MIN_SKY_LIGHT = 0.04f
private const val LANTERN_RADIUS = 9.0

/**
 * Per-column lighting environment: sky light comes from an unobstructed vertical
 * descent (Minecraft sun columns) with depth falloff below the first opaque block;
 * block light radiates from emissive blocks (lanterns, smelters, aetherite) found
 * in this column and its 4 loaded neighbors.
 */
private class Lighting(private val cols: ColumnNeighbors) {
    private val centerSky = FloatArray(CHUNK_SIZE * WORLD_HEIGHT * CHUNK_SIZE)
    private val sources = ArrayList<FloatArray>() // local x, world y, local z (center-local space)

    init {
        // 1. Sky light for the center column (cached: top-down walk per vertical stripe)
        for (lz in 0 until CHUNK_SIZE) {
            for (lx in 0 until CHUNK_SIZE) {
                var blockedY = -1
                for (y in WORLD_HEIGHT - 1 downTo 0) {
                    val id = cols.center[(y * CHUNK_SIZE + lz) * CHUNK_SIZE + lx].toInt() and 0xFF
                    if (blockedY < 0 && (blockDef(id)?.isOpaque ?: false)) {
                        blockedY = y
                    }
                    val light = if (blockedY < 0) {
                        1f
                    } else {
                        maxOf(MIN_SKY_LIGHT, 1f - SKY_FALLOFF * (blockedY - y))
                    }
                    centerSky[(y * CHUNK_SIZE + lz) * CHUNK_SIZE + lx] = light
                }
            }
        }

        // 2. Emissive sources in center + neighbors
        val columns = arrayOf(cols.center, cols.px, cols.nx, cols.pz, cols.nz)
        val offsets = arrayOf(intArrayOf(0, 0), intArrayOf(CHUNK_SIZE, 0), intArrayOf(-CHUNK_SIZE, 0), intArrayOf(0, CHUNK_SIZE), intArrayOf(0, -CHUNK_SIZE))
        for (c in columns.indices) {
            val arr = columns[c] ?: continue
            val (ox, oz) = offsets[c]
            for (y in 0 until WORLD_HEIGHT) {
                for (lz in 0 until CHUNK_SIZE) {
                    for (lx in 0 until CHUNK_SIZE) {
                        val id = arr[(y * CHUNK_SIZE + lz) * CHUNK_SIZE + lx].toInt() and 0xFF
                        val def = blockDef(id)
                        if (def != null && def.emissive) {
                            sources.add(
                                floatArrayOf(
                                    (ox + lx).toFloat(),
                                    (WORLD_MIN_Y + y).toFloat(),
                                    (oz + lz).toFloat(),
                                ),
                            )
                        }
                    }
                }
            }
        }
    }

    /** Sky light of a cell in the given column array (on-the-fly for neighbors). */
    private fun skyOfColumn(arr: ByteArray, lx: Int, lz: Int, yIdx: Int): Float {
        for (y in WORLD_HEIGHT - 1 downTo yIdx) {
            val id = arr[(y * CHUNK_SIZE + lz) * CHUNK_SIZE + lx].toInt() and 0xFF
            if (blockDef(id)?.isOpaque ?: false) {
                return maxOf(MIN_SKY_LIGHT, 1f - SKY_FALLOFF * (y - yIdx))
            }
        }
        return 1f
    }

    /** Combined light 0..1 at a mesher-space cell (lx may be -1..CHUNK_SIZE). */
    fun cellLight(lx: Int, yIdx: Int, lz: Int): Float {
        // Faces at the world's vertical bounds sample outside the array: treat as air/void
        if (yIdx < 0 || yIdx >= WORLD_HEIGHT) return MIN_SKY_LIGHT
        var sky: Float
        if (lx in 0 until CHUNK_SIZE && lz in 0 until CHUNK_SIZE) {
            sky = centerSky[(yIdx * CHUNK_SIZE + lz) * CHUNK_SIZE + lx]
        } else {
            val arr = when {
                lx < 0 && lz in 0 until CHUNK_SIZE -> cols.nx
                lx >= CHUNK_SIZE && lz in 0 until CHUNK_SIZE -> cols.px
                lz < 0 && lx in 0 until CHUNK_SIZE -> cols.nz
                lz >= CHUNK_SIZE && lx in 0 until CHUNK_SIZE -> cols.pz
                else -> null
            }
            sky = if (arr != null) {
                skyOfColumn(arr, (lx + CHUNK_SIZE) % CHUNK_SIZE, (lz + CHUNK_SIZE) % CHUNK_SIZE, yIdx)
            } else {
                MIN_SKY_LIGHT
            }
        }

        var block = 0f
        if (sources.isNotEmpty()) {
            val wx = lx.toFloat()
            val wy = (WORLD_MIN_Y + yIdx).toFloat()
            val wz = lz.toFloat()
            for (s in sources) {
                val dx = wx - s[0]
                val dy = wy - s[1]
                val dz = wz - s[2]
                val d = Math.sqrt((dx * dx + dy * dy + dz * dz).toDouble())
                val l = (1.0 - d / LANTERN_RADIUS)
                if (l > block) block = l.toFloat()
            }
        }

        return maxOf(sky, block)
    }
}

private fun sampleBlock(cols: ColumnNeighbors, lx: Int, yIdx: Int, lz: Int): Int {
    if (yIdx < 0 || yIdx >= WORLD_HEIGHT) return BlockId.AIR
    if (lx >= 0 && lx < CHUNK_SIZE && lz >= 0 && lz < CHUNK_SIZE) {
        return cols.center[(yIdx * CHUNK_SIZE + lz) * CHUNK_SIZE + lx].toInt() and 0xFF
    }
    if (lx < 0 && lz >= 0 && lz < CHUNK_SIZE && cols.nx != null) {
        return cols.nx[(yIdx * CHUNK_SIZE + lz) * CHUNK_SIZE + (lx + CHUNK_SIZE)].toInt() and 0xFF
    }
    if (lx >= CHUNK_SIZE && lz >= 0 && lz < CHUNK_SIZE && cols.px != null) {
        return cols.px[(yIdx * CHUNK_SIZE + lz) * CHUNK_SIZE + (lx - CHUNK_SIZE)].toInt() and 0xFF
    }
    if (lz < 0 && lx >= 0 && lx < CHUNK_SIZE && cols.nz != null) {
        return cols.nz[(yIdx * CHUNK_SIZE + (lz + CHUNK_SIZE)) * CHUNK_SIZE + lx].toInt() and 0xFF
    }
    if (lz >= CHUNK_SIZE && lx >= 0 && lx < CHUNK_SIZE && cols.pz != null) {
        return cols.pz[(yIdx * CHUNK_SIZE + (lz - CHUNK_SIZE)) * CHUNK_SIZE + lx].toInt() and 0xFF
    }
    return BlockId.AIR
}

private fun isOpaqueAt(cols: ColumnNeighbors, lx: Int, yIdx: Int, lz: Int): Boolean {
    val b = sampleBlock(cols, lx, yIdx, lz)
    return blockDef(b)?.isOpaque ?: false
}

private fun vertexAO(side1: Boolean, side2: Boolean, corner: Boolean): Double {
    if (side1 && side2) return AO_CURVE[0]
    val occluders = (if (side1) 1 else 0) + (if (side2) 1 else 0) + (if (corner) 1 else 0)
    return AO_CURVE[3 - occluders]
}

/**
 * Computes 4-corner ambient occlusion for a voxel face by sampling the 3 adjacent blocks
 * around each corner in the plane normal to the face.
 */
private fun computeFaceAO(
    cols: ColumnNeighbors,
    lx: Int,
    yIdx: Int,
    lz: Int,
    face: FaceSpec,
): DoubleArray {
    val nx = face.dirX
    val ny = face.dirY
    val nz = face.dirZ
    val out = DoubleArray(4)

    for (c in 0 until 4) {
        val (cx, cy, cz) = face.corners[c]
        val sx = if (cx == 1) 1 else -1
        val sy = if (cy == 1) 1 else -1
        val sz = if (cz == 1) 1 else -1

        out[c] = when {
            ny != 0 -> vertexAO(
                isOpaqueAt(cols, lx + sx, yIdx + ny, lz),
                isOpaqueAt(cols, lx, yIdx + ny, lz + sz),
                isOpaqueAt(cols, lx + sx, yIdx + ny, lz + sz),
            )
            nx != 0 -> vertexAO(
                isOpaqueAt(cols, lx + nx, yIdx + sy, lz),
                isOpaqueAt(cols, lx + nx, yIdx, lz + sz),
                isOpaqueAt(cols, lx + nx, yIdx + sy, lz + sz),
            )
            else -> vertexAO(
                isOpaqueAt(cols, lx + sx, yIdx, lz + nz),
                isOpaqueAt(cols, lx, yIdx + sy, lz + nz),
                isOpaqueAt(cols, lx + sx, yIdx + sy, lz + nz),
            )
        }
    }
    return out
}

private class SubChunkBuilder {
    val oPos = ArrayList<Float>(4096)
    val oUv = ArrayList<Float>(2048)
    val oCol = ArrayList<Float>(4096)
    val oNrm = ArrayList<Float>(4096)
    val oIdx = ArrayList<Int>(4096)
    val wPos = ArrayList<Float>(512)
    val wUv = ArrayList<Float>(256)
    val wCol = ArrayList<Float>(512)
    val wNrm = ArrayList<Float>(512)
    val wIdx = ArrayList<Int>(512)
}

private fun tileUvBounds(tile: Int): DoubleArray = AtlasMapping.tileUv(tile)

/**
 * Neighbor-aware face-culled column mesher with per-vertex AO,
 * biome grass/foliage tinting and quad-diagonal AO anisotropy fix.
 */
fun buildColumnSubChunkMeshes(cols: ColumnNeighbors): List<SubChunkMesh> {
    val results = ArrayList<SubChunkMesh>()
    val lighting = Lighting(cols)

    for (subY in 0 until SUBCHUNKS_Y) {
        val b = SubChunkBuilder()

        val yStart = subY * CHUNK_SIZE
        val yEnd = yStart + CHUNK_SIZE

        for (yIdx in yStart until yEnd) {
            val wy = WORLD_MIN_Y + yIdx
            for (lz in 0 until CHUNK_SIZE) {
                for (lx in 0 until CHUNK_SIZE) {
                    val blockId = cols.center[(yIdx * CHUNK_SIZE + lz) * CHUNK_SIZE + lx].toInt() and 0xFF
                    if (blockId == BlockId.AIR) continue

                    val def = blockDef(blockId) ?: continue
                    val biome = biomeDef(cols.biomes[lz * CHUNK_SIZE + lx].toInt())

                    for (f in 0 until 6) {
                        val face = FACES[f]
                        val (dx, dy, dz) = Triple(face.dirX, face.dirY, face.dirZ)
                        val neighbor = sampleBlock(cols, lx + dx, yIdx + dy, lz + dz)
                        val neighborDef = blockDef(neighbor)
                        val tile = when (face.side) {
                            "top" -> def.topTile
                            "bottom" -> def.bottomTile
                            else -> def.sideTile
                        }
                        val uv = tileUvBounds(tile)
                        val u0 = uv[0]; val v0 = uv[1]; val u1 = uv[2]; val v1 = uv[3]

                        if (def.isLiquid) {
                            // Render water face only against Air or non-opaque non-water blocks
                            if (neighbor == BlockId.WATER || (neighborDef?.isOpaque ?: false)) continue
                            val baseVert = b.wPos.size / 3
                            val cellLight = lighting.cellLight(lx + dx, yIdx + dy, lz + dz)
                            // Water takes the biome's tint, so seas, swamps and frozen lakes differ
                            val wt = waterTintFor(biome.id)

                            for (c in 0 until 4) {
                                val (cx, cy, cz) = face.corners[c]
                                // Lower top water surface slightly by 0.12 for shoreline clarity
                                val yAdj = if (face.side == "top") cy - 0.12 else cy.toDouble()
                                b.wPos.add(lx + cx.toFloat()); b.wPos.add(wy + yAdj.toFloat()); b.wPos.add(lz + cz.toFloat())
                                val (cu, cv) = face.uvs[c]
                                b.wUv.add((if (cu == 0) u0 else u1).toFloat())
                                b.wUv.add((if (cv == 0) v0 else v1).toFloat())
                                b.wCol.add((wt[0] * face.shade * cellLight).toFloat())
                                b.wCol.add((wt[1] * face.shade * cellLight).toFloat())
                                b.wCol.add((wt[2] * face.shade * cellLight).toFloat()); b.wNrm.add(face.dirX.toFloat()); b.wNrm.add(face.dirY.toFloat()); b.wNrm.add(face.dirZ.toFloat())
                            }
                            b.wIdx.add(baseVert); b.wIdx.add(baseVert + 1); b.wIdx.add(baseVert + 2)
                            b.wIdx.add(baseVert); b.wIdx.add(baseVert + 2); b.wIdx.add(baseVert + 3)
                            continue
                        }

                        // Opaque / cutout leaves / glass / crops face culling
                        if (neighborDef?.isOpaque == true) continue
                        if (!def.isOpaque && neighbor == blockId && (blockId == BlockId.CLEAR_GLASS || f != 0)) {
                            continue
                        }

                        if (blockId == BlockId.GRAIN_CROP) {
                            if (f != 0) continue // Emit crossed crop planes once per block
                            val cropLight = lighting.cellLight(lx, yIdx, lz)
                            val diagQuads = listOf(
                                doubleArrayOf(0.15, 0.15, 0.85, 0.85),
                                doubleArrayOf(0.15, 0.85, 0.85, 0.15),
                            )
                            for (q in diagQuads) {
                                val x0 = q[0]; val z0 = q[1]; val x1 = q[2]; val z1 = q[3]
                                val bv = b.oPos.size / 3
                                b.oPos.add(lx + x0.toFloat()); b.oPos.add(wy.toFloat()); b.oPos.add(lz + z0.toFloat())
                                b.oPos.add(lx + x1.toFloat()); b.oPos.add(wy.toFloat()); b.oPos.add(lz + z1.toFloat())
                                b.oPos.add(lx + x1.toFloat()); b.oPos.add(wy + 0.9f); b.oPos.add(lz + z1.toFloat())
                                b.oPos.add(lx + x0.toFloat()); b.oPos.add(wy + 0.9f); b.oPos.add(lz + z0.toFloat())
                                b.oUv.add(u0.toFloat()); b.oUv.add(v0.toFloat())
                                b.oUv.add(u1.toFloat()); b.oUv.add(v0.toFloat())
                                b.oUv.add(u1.toFloat()); b.oUv.add(v1.toFloat())
                                b.oUv.add(u0.toFloat()); b.oUv.add(v1.toFloat())
                                for (k in 0 until 4) {
                                    b.oCol.add(cropLight); b.oCol.add((0.98f * cropLight)); b.oCol.add((0.9f * cropLight)); b.oNrm.add(0f); b.oNrm.add(1f); b.oNrm.add(0f)
                                }
                                b.oIdx.add(bv); b.oIdx.add(bv + 1); b.oIdx.add(bv + 2)
                                b.oIdx.add(bv); b.oIdx.add(bv + 2); b.oIdx.add(bv + 3)
                                b.oIdx.add(bv + 2); b.oIdx.add(bv + 1); b.oIdx.add(bv)
                                b.oIdx.add(bv + 3); b.oIdx.add(bv + 2); b.oIdx.add(bv)
                            }
                            continue
                        }

                        val baseVert = b.oPos.size / 3
                        val ao = computeFaceAO(cols, lx, yIdx, lz, face)
                        // Minecraft-style: the face borrows the light of the air cell it looks into
                        val cellLight = lighting.cellLight(lx + dx, yIdx + dy, lz + dz)

                        var tr = 1.0; var tg = 1.0; var tb = 1.0
                        when {
                            def.tintGrass && face.side == "top" -> {
                                tr = biome.grassTint[0].toDouble(); tg = biome.grassTint[1].toDouble(); tb = biome.grassTint[2].toDouble()
                            }
                            def.tintFoliage -> {
                                tr = biome.foliageTint[0].toDouble(); tg = biome.foliageTint[1].toDouble(); tb = biome.foliageTint[2].toDouble()
                            }
                            def.emissive -> {
                                tr = 1.25; tg = 1.25; tb = 1.25
                            }
                        }

                        for (c in 0 until 4) {
                            val (cx, cy, cz) = face.corners[c]
                            b.oPos.add(lx + cx.toFloat()); b.oPos.add(wy + cy.toFloat()); b.oPos.add(lz + cz.toFloat())
                            val (cu, cv) = face.uvs[c]
                            b.oUv.add((if (cu == 0) u0 else u1).toFloat())
                            b.oUv.add((if (cv == 0) v0 else v1).toFloat())
                            val light = face.shade * ao[c] * cellLight
                            b.oCol.add((tr * light).toFloat())
                            b.oCol.add((tg * light).toFloat())
                            b.oCol.add((tb * light).toFloat()); b.oNrm.add(face.dirX.toFloat()); b.oNrm.add(face.dirY.toFloat()); b.oNrm.add(face.dirZ.toFloat())
                        }

                        // Flip quad diagonal to eliminate AO interpolation anisotropy
                        if (ao[0] + ao[2] > ao[1] + ao[3]) {
                            b.oIdx.add(baseVert); b.oIdx.add(baseVert + 1); b.oIdx.add(baseVert + 2)
                            b.oIdx.add(baseVert); b.oIdx.add(baseVert + 2); b.oIdx.add(baseVert + 3)
                        } else {
                            b.oIdx.add(baseVert + 1); b.oIdx.add(baseVert + 2); b.oIdx.add(baseVert + 3)
                            b.oIdx.add(baseVert + 1); b.oIdx.add(baseVert + 3); b.oIdx.add(baseVert)
                        }

                        // Grass block sides: the upper strip is drawn as a tinted overlay with
                        // the same biome colour as the top face. Without it the ground and the
                        // block edges showed two different greens (a baked strip vs the tint).
                        if (def.tintGrass && face.side == "side") {
                            val stripUv = tileUvBounds(57)
                            val su0 = stripUv[0]; val sv0 = stripUv[1]
                            val su1 = stripUv[2]; val sv1 = stripUv[3]
                            val stripBottom = 0.74
                            val outX = dx * 0.004
                            val outZ = dz * 0.004
                            val gr = biome.grassTint[0].toDouble()
                            val gg = biome.grassTint[1].toDouble()
                            val gb = biome.grassTint[2].toDouble()
                            val stripLight = face.shade * cellLight
                            val stripBase = b.oPos.size / 3
                            for (c in 0 until 4) {
                                val (cx, cy, cz) = face.corners[c]
                                val yy = if (cy == 1) 1.0 else stripBottom
                                b.oPos.add((lx + cx).toFloat() + outX.toFloat())
                                b.oPos.add((wy + yy).toFloat())
                                b.oPos.add((lz + cz).toFloat() + outZ.toFloat())
                                val (cu, cv) = face.uvs[c]
                                b.oUv.add((if (cu == 0) su0 else su1).toFloat())
                                b.oUv.add((if (cv == 0) sv0 else sv1).toFloat())
                                b.oCol.add((gr * stripLight).toFloat())
                                b.oCol.add((gg * stripLight).toFloat())
                                b.oCol.add((gb * stripLight).toFloat()); b.oNrm.add(face.dirX.toFloat()); b.oNrm.add(face.dirY.toFloat()); b.oNrm.add(face.dirZ.toFloat())
                            }
                            b.oIdx.add(stripBase); b.oIdx.add(stripBase + 1); b.oIdx.add(stripBase + 2)
                            b.oIdx.add(stripBase); b.oIdx.add(stripBase + 2); b.oIdx.add(stripBase + 3)
                        }
                    }
                }
            }
        }

        if (b.oIdx.isEmpty() && b.wIdx.isEmpty()) continue

        results.add(
            SubChunkMesh(
                subY,
                b.oPos.toFloatArray(),
                b.oUv.toFloatArray(),
                b.oCol.toFloatArray(),
                b.oNrm.toFloatArray(),
                b.oIdx.toIntArray(),
                b.wPos.toFloatArray(),
                b.wUv.toFloatArray(),
                b.wCol.toFloatArray(),
                b.wNrm.toFloatArray(),
                b.wIdx.toIntArray(),
            ),
        )
    }

    return results
}
