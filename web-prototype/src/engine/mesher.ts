import {
  BIOME_REGISTRY,
  BiomeId,
  BLOCK_REGISTRY,
  BlockId,
} from './registries.ts';
import {
  CHUNK_SIZE,
  SUBCHUNKS_Y,
  WORLD_HEIGHT,
  WORLD_MIN_Y,
} from './worldGen.ts';

export interface SubChunkMeshBuffers {
  subY: number;
  opaquePositions: Float32Array;
  opaqueNormals: Float32Array;
  opaqueUvs: Float32Array;
  opaqueColors: Float32Array;
  opaqueIndices: Uint32Array;
  waterPositions: Float32Array;
  waterNormals: Float32Array;
  waterUvs: Float32Array;
  waterColors: Float32Array;
  waterIndices: Uint32Array;
}

export interface ColumnNeighbors {
  center: Uint8Array;
  biomes: Uint8Array;
  px?: Uint8Array; // +X column
  nx?: Uint8Array; // -X column
  pz?: Uint8Array; // +Z column
  nz?: Uint8Array; // -Z column
}

const ATLAS_GRID = 16;
const TILE_UV_SIZE = 1 / ATLAS_GRID;
// Slight inset prevents bilinear/edge bleeding on mobile GPUs
const UV_PAD = 0.0018;

interface FaceSpec {
  dir: [number, number, number];
  corners: Array<[number, number, number]>;
  uvs: Array<[number, number]>;
  side: 'top' | 'bottom' | 'side';
  shade: number;
}

const FACES: FaceSpec[] = [
  // +Y Top
  {
    dir: [0, 1, 0],
    corners: [[0, 1, 1], [1, 1, 1], [1, 1, 0], [0, 1, 0]],
    uvs: [[0, 0], [1, 0], [1, 1], [0, 1]],
    side: 'top',
    shade: 1.0,
  },
  // -Y Bottom
  {
    dir: [0, -1, 0],
    corners: [[0, 0, 0], [1, 0, 0], [1, 0, 1], [0, 0, 1]],
    uvs: [[0, 0], [1, 0], [1, 1], [0, 1]],
    side: 'bottom',
    shade: 0.58,
  },
  // +X East
  {
    dir: [1, 0, 0],
    corners: [[1, 0, 1], [1, 0, 0], [1, 1, 0], [1, 1, 1]],
    uvs: [[0, 0], [1, 0], [1, 1], [0, 1]],
    side: 'side',
    shade: 0.86,
  },
  // -X West
  {
    dir: [-1, 0, 0],
    corners: [[0, 0, 0], [0, 0, 1], [0, 1, 1], [0, 1, 0]],
    uvs: [[0, 0], [1, 0], [1, 1], [0, 1]],
    side: 'side',
    shade: 0.80,
  },
  // +Z South
  {
    dir: [0, 0, 1],
    corners: [[0, 0, 1], [1, 0, 1], [1, 1, 1], [0, 1, 1]],
    uvs: [[0, 0], [1, 0], [1, 1], [0, 1]],
    side: 'side',
    shade: 0.92,
  },
  // -Z North
  {
    dir: [0, 0, -1],
    corners: [[1, 0, 0], [0, 0, 0], [0, 1, 0], [1, 1, 0]],
    uvs: [[0, 0], [1, 0], [1, 1], [0, 1]],
    side: 'side',
    shade: 0.74,
  },
];

const AO_CURVE = [0.46, 0.67, 0.85, 1.0];

function sampleBlock(cols: ColumnNeighbors, lx: number, yIdx: number, lz: number): BlockId {
  if (yIdx < 0 || yIdx >= WORLD_HEIGHT) return BlockId.Air;
  if (lx >= 0 && lx < CHUNK_SIZE && lz >= 0 && lz < CHUNK_SIZE) {
    return cols.center[(yIdx * CHUNK_SIZE + lz) * CHUNK_SIZE + lx] as BlockId;
  }
  if (lx < 0 && lz >= 0 && lz < CHUNK_SIZE && cols.nx) {
    return cols.nx[(yIdx * CHUNK_SIZE + lz) * CHUNK_SIZE + (lx + CHUNK_SIZE)] as BlockId;
  }
  if (lx >= CHUNK_SIZE && lz >= 0 && lz < CHUNK_SIZE && cols.px) {
    return cols.px[(yIdx * CHUNK_SIZE + lz) * CHUNK_SIZE + (lx - CHUNK_SIZE)] as BlockId;
  }
  if (lz < 0 && lx >= 0 && lx < CHUNK_SIZE && cols.nz) {
    return cols.nz[(yIdx * CHUNK_SIZE + (lz + CHUNK_SIZE)) * CHUNK_SIZE + lx] as BlockId;
  }
  if (lz >= CHUNK_SIZE && lx >= 0 && lx < CHUNK_SIZE && cols.pz) {
    return cols.pz[(yIdx * CHUNK_SIZE + (lz - CHUNK_SIZE)) * CHUNK_SIZE + lx] as BlockId;
  }
  return BlockId.Air;
}

function isOpaqueAt(cols: ColumnNeighbors, lx: number, yIdx: number, lz: number): boolean {
  const b = sampleBlock(cols, lx, yIdx, lz);
  return BLOCK_REGISTRY[b]?.isOpaque ?? false;
}

function vertexAO(side1: boolean, side2: boolean, corner: boolean): number {
  if (side1 && side2) return AO_CURVE[0];
  const occluders = (side1 ? 1 : 0) + (side2 ? 1 : 0) + (corner ? 1 : 0);
  return AO_CURVE[3 - occluders];
}

/**
 * Computes 4-corner ambient occlusion for a voxel face by sampling the 3 adjacent blocks
 * around each corner in the plane normal to the face.
 */
function computeFaceAO(
  cols: ColumnNeighbors,
  lx: number,
  yIdx: number,
  lz: number,
  face: FaceSpec,
): [number, number, number, number] {
  const [nx, ny, nz] = face.dir;
  const out: [number, number, number, number] = [1, 1, 1, 1];

  for (let c = 0; c < 4; c++) {
    const [cx, cy, cz] = face.corners[c];
    const sx = cx === 1 ? 1 : -1;
    const sy = cy === 1 ? 1 : -1;
    const sz = cz === 1 ? 1 : -1;

    if (ny !== 0) {
      const s1 = isOpaqueAt(cols, lx + sx, yIdx + ny, lz);
      const s2 = isOpaqueAt(cols, lx, yIdx + ny, lz + sz);
      const cr = isOpaqueAt(cols, lx + sx, yIdx + ny, lz + sz);
      out[c] = vertexAO(s1, s2, cr);
    } else if (nx !== 0) {
      const s1 = isOpaqueAt(cols, lx + nx, yIdx + sy, lz);
      const s2 = isOpaqueAt(cols, lx + nx, yIdx, lz + sz);
      const cr = isOpaqueAt(cols, lx + nx, yIdx + sy, lz + sz);
      out[c] = vertexAO(s1, s2, cr);
    } else {
      const s1 = isOpaqueAt(cols, lx + sx, yIdx, lz + nz);
      const s2 = isOpaqueAt(cols, lx, yIdx + sy, lz + nz);
      const cr = isOpaqueAt(cols, lx + sx, yIdx + sy, lz + nz);
      out[c] = vertexAO(s1, s2, cr);
    }
  }
  return out;
}

export function buildColumnSubChunkMeshes(cols: ColumnNeighbors): SubChunkMeshBuffers[] {
  const results: SubChunkMeshBuffers[] = [];

  for (let subY = 0; subY < SUBCHUNKS_Y; subY++) {
    const oPos: number[] = [];
    const oNorm: number[] = [];
    const oUv: number[] = [];
    const oCol: number[] = [];
    const oIdx: number[] = [];

    const wPos: number[] = [];
    const wNorm: number[] = [];
    const wUv: number[] = [];
    const wCol: number[] = [];
    const wIdx: number[] = [];

    const yStart = subY * CHUNK_SIZE;
    const yEnd = yStart + CHUNK_SIZE;

    for (let yIdx = yStart; yIdx < yEnd; yIdx++) {
      const wy = WORLD_MIN_Y + yIdx;
      for (let lz = 0; lz < CHUNK_SIZE; lz++) {
        for (let lx = 0; lx < CHUNK_SIZE; lx++) {
          const blockId = cols.center[(yIdx * CHUNK_SIZE + lz) * CHUNK_SIZE + lx] as BlockId;
          if (blockId === BlockId.Air) continue;

          const def = BLOCK_REGISTRY[blockId];
          const biome = BIOME_REGISTRY[cols.biomes[lz * CHUNK_SIZE + lx] as BiomeId] ?? BIOME_REGISTRY[BiomeId.Plains];

          for (let f = 0; f < 6; f++) {
            const face = FACES[f];
            const [dx, dy, dz] = face.dir;
            const neighbor = sampleBlock(cols, lx + dx, yIdx + dy, lz + dz);

            if (def.isLiquid) {
              // Render water face only against Air or non-opaque non-water blocks
              if (neighbor === BlockId.Water || (BLOCK_REGISTRY[neighbor]?.isOpaque ?? false)) continue;
              const baseVert = wPos.length / 3;
              const tile = def.tiles[face.side];
              const colIdx = tile % ATLAS_GRID;
              const rowIdx = Math.floor(tile / ATLAS_GRID);
              const u0 = colIdx * TILE_UV_SIZE + UV_PAD;
              const v0 = 1 - (rowIdx + 1) * TILE_UV_SIZE + UV_PAD;
              const u1 = (colIdx + 1) * TILE_UV_SIZE - UV_PAD;
              const v1 = 1 - rowIdx * TILE_UV_SIZE - UV_PAD;

              for (let c = 0; c < 4; c++) {
                const [cx, cy, cz] = face.corners[c];
                // Lower top water surface slightly by 0.12 for shoreline clarity
                const yAdj = face.side === 'top' ? cy - 0.12 : cy;
                wPos.push(lx + cx, wy + yAdj, lz + cz);
                wNorm.push(dx, dy, dz);
                const [cu, cv] = face.uvs[c];
                wUv.push(cu === 0 ? u0 : u1, cv === 0 ? v0 : v1);
                wCol.push(0.24 * face.shade, 0.56 * face.shade, 0.85 * face.shade);
              }
              wIdx.push(baseVert, baseVert + 1, baseVert + 2, baseVert, baseVert + 2, baseVert + 3);
              continue;
            }

            // Opaque / cutout leaves / glass / crops face culling
            const nDef = BLOCK_REGISTRY[neighbor];
            if (nDef?.isOpaque) continue;
            if (!def.isOpaque && neighbor === blockId && (blockId === BlockId.ClearGlass || f !== 0)) {
              continue;
            }

            if (blockId === BlockId.GrainCrop) {
              if (f !== 0) continue; // Emit crossed crop planes once per block
              const tile = def.tiles.top;
              const colIdx = tile % ATLAS_GRID;
              const rowIdx = Math.floor(tile / ATLAS_GRID);
              const u0 = colIdx * TILE_UV_SIZE + UV_PAD;
              const v0 = 1 - (rowIdx + 1) * TILE_UV_SIZE + UV_PAD;
              const u1 = (colIdx + 1) * TILE_UV_SIZE - UV_PAD;
              const v1 = 1 - rowIdx * TILE_UV_SIZE - UV_PAD;
              const diagQuads: Array<[number, number, number, number]> = [
                [0.15, 0.15, 0.85, 0.85],
                [0.15, 0.85, 0.85, 0.15],
              ];
              for (const [x0, z0, x1, z1] of diagQuads) {
                const bv = oPos.length / 3;
                oPos.push(
                  lx + x0, wy, lz + z0,
                  lx + x1, wy, lz + z1,
                  lx + x1, wy + 0.9, lz + z1,
                  lx + x0, wy + 0.9, lz + z0,
                );
                oNorm.push(0, 1, 0, 0, 1, 0, 0, 1, 0, 0, 1, 0);
                oUv.push(u0, v0, u1, v0, u1, v1, u0, v1);
                oCol.push(1, 0.98, 0.9, 1, 0.98, 0.9, 1, 0.98, 0.9, 1, 0.98, 0.9);
                oIdx.push(bv, bv + 1, bv + 2, bv, bv + 2, bv + 3, bv + 2, bv + 1, bv, bv + 3, bv + 2, bv);
              }
              continue;
            }

            const baseVert = oPos.length / 3;
            const tile = def.tiles[face.side];
            const colIdx = tile % ATLAS_GRID;
            const rowIdx = Math.floor(tile / ATLAS_GRID);
            const u0 = colIdx * TILE_UV_SIZE + UV_PAD;
            const v0 = 1 - (rowIdx + 1) * TILE_UV_SIZE + UV_PAD;
            const u1 = (colIdx + 1) * TILE_UV_SIZE - UV_PAD;
            const v1 = 1 - rowIdx * TILE_UV_SIZE - UV_PAD;

            const ao = computeFaceAO(cols, lx, yIdx, lz, face);

            let tr = 1, tg = 1, tb = 1;
            if (def.tintGrass && face.side === 'top') {
              [tr, tg, tb] = biome.grassTint;
            } else if (def.tintFoliage) {
              [tr, tg, tb] = biome.foliageTint;
            } else if (def.emissive) {
              tr = 1.25; tg = 1.25; tb = 1.25;
            }

            for (let c = 0; c < 4; c++) {
              const [cx, cy, cz] = face.corners[c];
              oPos.push(lx + cx, wy + cy, lz + cz);
              oNorm.push(dx, dy, dz);
              const [cu, cv] = face.uvs[c];
              oUv.push(cu === 0 ? u0 : u1, cv === 0 ? v0 : v1);
              const light = face.shade * ao[c];
              oCol.push(tr * light, tg * light, tb * light);
            }

            // Flip quad diagonal to eliminate AO interpolation anisotropy
            if (ao[0] + ao[2] > ao[1] + ao[3]) {
              oIdx.push(baseVert, baseVert + 1, baseVert + 2, baseVert, baseVert + 2, baseVert + 3);
            } else {
              oIdx.push(baseVert + 1, baseVert + 2, baseVert + 3, baseVert + 1, baseVert + 3, baseVert);
            }
          }
        }
      }
    }

    if (oIdx.length === 0 && wIdx.length === 0) continue;

    results.push({
      subY,
      opaquePositions: new Float32Array(oPos),
      opaqueNormals: new Float32Array(oNorm),
      opaqueUvs: new Float32Array(oUv),
      opaqueColors: new Float32Array(oCol),
      opaqueIndices: new Uint32Array(oIdx),
      waterPositions: new Float32Array(wPos),
      waterNormals: new Float32Array(wNorm),
      waterUvs: new Float32Array(wUv),
      waterColors: new Float32Array(wCol),
      waterIndices: new Uint32Array(wIdx),
    });
  }

  return results;
}
