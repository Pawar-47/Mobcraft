import { hashStringToSeed, mixHash, SeededRandom, SimplexNoise } from './noise.ts';
import {
  BIOME_REGISTRY,
  BiomeId,
  BlockId,
  MINERAL_REGISTRY,
} from './registries.ts';
import {
  resolveSettlementForRegion,
  SETTLEMENT_GRID_CHUNKS,
  type SettlementPlan,
  stampSettlementIntoColumn,
} from './settlements.ts';

export const CHUNK_SIZE = 16;
export const WORLD_MIN_Y = -16;
export const WORLD_MAX_Y = 112; // exclusive
export const WORLD_HEIGHT = WORLD_MAX_Y - WORLD_MIN_Y; // 128
export const SUBCHUNKS_Y = WORLD_HEIGHT / CHUNK_SIZE; // 8
export const SEA_LEVEL = 32;
export const GENERATOR_VERSION = 2;

export interface ColumnSample {
  biome: BiomeId;
  surfaceY: number;
  riverDepth: number;
  continentalness: number;
  erosion: number;
  peaks: number;
  temp: number;
  humidity: number;
}

export interface VoxelEdit {
  x: number; // 0..15 local
  y: number; // WORLD_MIN_Y..WORLD_MAX_Y-1
  z: number; // 0..15 local
  blockId: BlockId;
}

export function columnKey(cx: number, cz: number): string {
  return `${cx},${cz}`;
}

export function subChunkKey(cx: number, cy: number, cz: number): string {
  return `${cx},${cy},${cz}`;
}

export function worldToChunk(v: number): number {
  return Math.floor(v / CHUNK_SIZE);
}

export function worldToLocal(v: number): number {
  return ((v % CHUNK_SIZE) + CHUNK_SIZE) % CHUNK_SIZE;
}

/**
 * Piecewise spline interpolation for natural multi-noise elevation shaping.
 */
function evalSpline(t: number, pts: ReadonlyArray<[number, number]>): number {
  if (t <= pts[0][0]) return pts[0][1];
  for (let i = 1; i < pts.length; i++) {
    const [x1, y1] = pts[i];
    if (t <= x1) {
      const [x0, y0] = pts[i - 1];
      const u = (t - x0) / (x1 - x0);
      const smooth = u * u * (3 - 2 * u);
      return y0 + (y1 - y0) * smooth;
    }
  }
  return pts[pts.length - 1][1];
}

const CONTINENT_SPLINE: ReadonlyArray<[number, number]> = [
  [-1.0, 14],
  [-0.45, 20],
  [-0.20, 29],
  [-0.08, 33],
  [0.08, 38],
  [0.35, 45],
  [0.65, 56],
  [1.0, 68],
];

const PEAKS_SPLINE: ReadonlyArray<[number, number]> = [
  [0.0, -4],
  [0.35, 2],
  [0.65, 14],
  [0.85, 34],
  [1.0, 50],
];

export class WorldGenerator {
  readonly numericSeed: number;

  private readonly warpX: SimplexNoise;
  private readonly warpZ: SimplexNoise;
  private readonly continental: SimplexNoise;
  private readonly erosion: SimplexNoise;
  private readonly peaks: SimplexNoise;
  private readonly temp: SimplexNoise;
  private readonly humidity: SimplexNoise;
  private readonly riverA: SimplexNoise;
  private readonly caveA: SimplexNoise;
  private readonly caveB: SimplexNoise;
  private readonly cavern: SimplexNoise;
  private readonly detail: SimplexNoise;
  private readonly settlementCache = new Map<string, SettlementPlan | null>();

  constructor(seed: string | number) {
    this.numericSeed = hashStringToSeed(seed);
    // Independent noise streams so vegetation/structures never mutate geology/biomes
    this.warpX = new SimplexNoise(mixHash(this.numericSeed, 101));
    this.warpZ = new SimplexNoise(mixHash(this.numericSeed, 102));
    this.continental = new SimplexNoise(mixHash(this.numericSeed, 201));
    this.erosion = new SimplexNoise(mixHash(this.numericSeed, 202));
    this.peaks = new SimplexNoise(mixHash(this.numericSeed, 203));
    this.temp = new SimplexNoise(mixHash(this.numericSeed, 301));
    this.humidity = new SimplexNoise(mixHash(this.numericSeed, 302));
    this.riverA = new SimplexNoise(mixHash(this.numericSeed, 401));
    this.caveA = new SimplexNoise(mixHash(this.numericSeed, 501));
    this.caveB = new SimplexNoise(mixHash(this.numericSeed, 502));
    this.cavern = new SimplexNoise(mixHash(this.numericSeed, 503));
    this.detail = new SimplexNoise(mixHash(this.numericSeed, 601));
  }

  getSettlementForRegion(rx: number, rz: number): SettlementPlan | null {
    const key = `${rx},${rz}`;
    if (this.settlementCache.has(key)) return this.settlementCache.get(key) ?? null;
    const plan = resolveSettlementForRegion(this.numericSeed, rx, rz, (wx, wz) => {
      const col = this.sampleColumn(wx, wz);
      return { biome: col.biome, surfaceY: col.surfaceY, riverDepth: col.riverDepth };
    });
    this.settlementCache.set(key, plan);
    return plan;
  }

  sampleColumn(wx: number, wz: number): ColumnSample {
    const warpAmt = 24;
    const sx = wx + this.warpX.noise2D(wx * 0.0045, wz * 0.0045) * warpAmt;
    const sz = wz + this.warpZ.noise2D(wx * 0.0045, wz * 0.0045) * warpAmt;

    const cont = this.continental.fbm2D(sx * 0.0018, sz * 0.0018, 4, 2.05, 0.5);
    const eros = this.erosion.fbm2D(sx * 0.0026, sz * 0.0026, 3, 2.0, 0.5);
    const peakVal = this.peaks.ridged2D(sx * 0.0028, sz * 0.0028, 4, 2.05, 0.5);
    const tempVal = this.temp.fbm2D(wx * 0.0013, wz * 0.0013, 3);
    const humVal = this.humidity.fbm2D(wx * 0.0015, wz * 0.0015, 3);

    const baseHeight = evalSpline(cont, CONTINENT_SPLINE);
    const mountainFactor = Math.max(0, 0.55 - eros) * 1.45;
    const ridgeLift = evalSpline(peakVal, PEAKS_SPLINE) * mountainFactor;
    const microDetail = this.detail.noise2D(wx * 0.035, wz * 0.035) * 1.8;

    let rawY = baseHeight + ridgeLift + microDetail;

    // Continuous drainage river channels with smooth coastal/altitude fade
    let riverDepth = 0;
    const contFade = Math.max(0, Math.min(1, (cont + 0.14) / 0.14));
    const elevFade = Math.max(0, Math.min(1, (60 - rawY) / 26));
    if (contFade > 0 && elevFade > 0) {
      const rField = Math.abs(this.riverA.fbm2D(sx * 0.0022, sz * 0.0022, 3));
      const riverBand = 0.068;
      if (rField < riverBand) {
        const t = 1 - rField / riverBand;
        const smooth = t * t * (3 - 2 * t);
        const targetRiverFloor = SEA_LEVEL - 4;
        const blend = smooth * contFade * elevFade;
        const carved = rawY + (targetRiverFloor - rawY) * blend;
        riverDepth = Math.max(0, rawY - carved);
        rawY = carved;
      }
    }

    const surfaceY = Math.max(WORLD_MIN_Y + 6, Math.min(WORLD_MAX_Y - 12, Math.round(rawY)));

    // 12-Biome Climate + Landform Classification
    let biome: BiomeId;
    if (cont < -0.18 && surfaceY < SEA_LEVEL + 1) {
      biome = BiomeId.Ocean;
    } else if (cont < -0.08 && surfaceY <= SEA_LEVEL + 3) {
      biome = BiomeId.Beach;
    } else if (surfaceY >= 64 || (cont > 0.25 && mountainFactor > 0.72 && peakVal > 0.65)) {
      biome = BiomeId.Peaks;
    } else if (tempVal < -0.42) {
      biome = BiomeId.Tundra;
    } else if (tempVal < -0.12) {
      biome = humVal > -0.1 ? BiomeId.Taiga : BiomeId.Plains;
    } else if (tempVal > 0.42) {
      if (humVal < -0.25) biome = BiomeId.Desert;
      else if (humVal < 0.05 && surfaceY > 42) biome = BiomeId.Mesa;
      else if (humVal > 0.35) biome = BiomeId.Jungle;
      else biome = BiomeId.Savanna;
    } else if (humVal > 0.45 && surfaceY <= SEA_LEVEL + 6) {
      biome = BiomeId.Swamp;
    } else if (humVal > 0.35 && tempVal > 0.15) {
      biome = BiomeId.Jungle;
    } else if (humVal > 0.20) {
      biome = BiomeId.Forest;
    } else {
      biome = BiomeId.Plains;
    }

    return {
      biome,
      surfaceY,
      riverDepth,
      continentalness: cont,
      erosion: eros,
      peaks: peakVal,
      temp: tempVal,
      humidity: humVal,
    };
  }

  isCaveCarved(wx: number, wy: number, wz: number, surfaceY: number): boolean {
    if (wy <= WORLD_MIN_Y + 2 || wy >= surfaceY - 1) return false;

    const c = this.cavern.noise3D(wx * 0.022, wy * 0.032, wz * 0.022);
    if (wy < 34 && c > 0.56) {
      return true;
    }

    const a = this.caveA.noise3D(wx * 0.034, wy * 0.044, wz * 0.034);
    const b = this.caveB.noise3D(wx * 0.034 + 19.3, wy * 0.044, wz * 0.034 - 7.1);
    const tunnelDist = a * a + b * b;
    const surfaceFade = wy > surfaceY - 5 ? 0.009 : 0.017;
    return tunnelDist < surfaceFade;
  }

  generateColumnBuffer(
    cx: number,
    cz: number,
    edits?: VoxelEdit[],
  ): { voxels: Uint8Array; biomes: Uint8Array } {
    const voxels = new Uint8Array(CHUNK_SIZE * WORLD_HEIGHT * CHUNK_SIZE);
    const biomes = new Uint8Array(CHUNK_SIZE * CHUNK_SIZE);

    const baseX = cx * CHUNK_SIZE;
    const baseZ = cz * CHUNK_SIZE;

    const setAt = (lx: number, wy: number, lz: number, id: BlockId) => {
      if (lx < 0 || lx >= CHUNK_SIZE || lz < 0 || lz >= CHUNK_SIZE) return;
      if (wy < WORLD_MIN_Y || wy >= WORLD_MAX_Y) return;
      const yIdx = wy - WORLD_MIN_Y;
      voxels[(yIdx * CHUNK_SIZE + lz) * CHUNK_SIZE + lx] = id;
    };

    const getAt = (lx: number, wy: number, lz: number): BlockId => {
      if (lx < 0 || lx >= CHUNK_SIZE || lz < 0 || lz >= CHUNK_SIZE) return BlockId.Air;
      if (wy < WORLD_MIN_Y || wy >= WORLD_MAX_Y) return BlockId.Air;
      const yIdx = wy - WORLD_MIN_Y;
      return voxels[(yIdx * CHUNK_SIZE + lz) * CHUNK_SIZE + lx] as BlockId;
    };

    // 1. Base terrain, biomes, water, strata, and 3D caves
    let mountainCount = 0;
    for (let lz = 0; lz < CHUNK_SIZE; lz++) {
      for (let lx = 0; lx < CHUNK_SIZE; lx++) {
        const wx = baseX + lx;
        const wz = baseZ + lz;
        const col = this.sampleColumn(wx, wz);
        const idx2D = lz * CHUNK_SIZE + lx;
        biomes[idx2D] = col.biome;
        if (col.biome === BiomeId.Peaks || col.biome === BiomeId.Mesa) mountainCount++;

        const bDef = BIOME_REGISTRY[col.biome];
        const isUnderwater = col.surfaceY < SEA_LEVEL;

        for (let wy = WORLD_MIN_Y; wy <= Math.max(col.surfaceY, SEA_LEVEL); wy++) {
          if (wy === WORLD_MIN_Y) {
            setAt(lx, wy, lz, BlockId.Bedrock);
            continue;
          }

          if (wy > col.surfaceY) {
            if (wy <= SEA_LEVEL) {
              setAt(lx, wy, lz, col.biome === BiomeId.Tundra && wy === SEA_LEVEL ? BlockId.GlacialIce : BlockId.Water);
            }
            continue;
          }

          if (this.isCaveCarved(wx, wy, wz, col.surfaceY)) {
            if (wy < WORLD_MIN_Y + 4) {
              setAt(lx, wy, lz, BlockId.Water);
            }
            continue;
          }

          if (wy === col.surfaceY) {
            if (col.biome === BiomeId.Peaks && wy >= 72) {
              setAt(lx, wy, lz, BlockId.Snowpack);
            } else if (isUnderwater) {
              setAt(lx, wy, lz, col.riverDepth > 0.6 ? BlockId.Clay : BlockId.Gravel);
            } else {
              setAt(lx, wy, lz, bDef.surfaceBlock);
            }
          } else if (wy >= col.surfaceY - 3) {
            if (col.biome === BiomeId.Mesa) {
              setAt(lx, wy, lz, wy % 3 === 0 ? BlockId.RedTerracotta : BlockId.Terracotta);
            } else {
              setAt(lx, wy, lz, isUnderwater ? BlockId.DrySand : bDef.subsurfaceBlock);
            }
          } else if (wy < 8) {
            setAt(lx, wy, lz, BlockId.DeepSlate);
          } else {
            setAt(lx, wy, lz, BlockId.Stone);
          }
        }
      }
    }

    // 2. Deterministic Mineral Vein Deposits
    for (let ncz = cz - 1; ncz <= cz + 1; ncz++) {
      for (let ncx = cx - 1; ncx <= cx + 1; ncx++) {
        const oreRng = new SeededRandom(mixHash(this.numericSeed, 701, ncx, ncz));
        const nBaseX = ncx * CHUNK_SIZE;
        const nBaseZ = ncz * CHUNK_SIZE;

        for (const rule of MINERAL_REGISTRY) {
          const attempts = rule.veinsPerColumn + (mountainCount > 64 && rule.mountainBonus ? rule.mountainBonus : 0);
          for (let v = 0; v < attempts; v++) {
            const ox = nBaseX + oreRng.next() * CHUNK_SIZE;
            const oy = rule.minY + Math.floor(oreRng.next() * (rule.maxY - rule.minY + 1));
            const oz = nBaseZ + oreRng.next() * CHUNK_SIZE;

            if (
              (rule.onlyMountains && mountainCount < 32) ||
              ox < baseX - 3 ||
              ox >= baseX + CHUNK_SIZE + 3 ||
              oz < baseZ - 3 ||
              oz >= baseZ + CHUNK_SIZE + 3
            ) {
              for (let s = 0; s < rule.veinSize; s++) {
                oreRng.next(); oreRng.next(); oreRng.next();
              }
              continue;
            }

            let vx = ox;
            let vy = oy;
            let vz = oz;
            for (let s = 0; s < rule.veinSize; s++) {
              const bx = Math.round(vx) - baseX;
              const by = Math.round(vy);
              const bz = Math.round(vz) - baseZ;
              if (bx >= 0 && bx < CHUNK_SIZE && bz >= 0 && bz < CHUNK_SIZE && by >= rule.minY && by <= rule.maxY) {
                const cur = getAt(bx, by, bz);
                if (cur === rule.hostBlock || (rule.hostBlock === BlockId.DeepSlate && cur === BlockId.Stone && by < 16)) {
                  setAt(bx, by, bz, rule.blockId);
                }
              }
              vx += (oreRng.next() - 0.5) * 1.6;
              vy += (oreRng.next() - 0.5) * 1.4;
              vz += (oreRng.next() - 0.5) * 1.6;
            }
          }
        }
      }
    }

    // 3. Deterministic Biome Trees (Oak, Pine, Acacia, Tall Rainforest Jungle)
    for (let ncz = cz - 1; ncz <= cz + 1; ncz++) {
      for (let ncx = cx - 1; ncx <= cx + 1; ncx++) {
        const vegRng = new SeededRandom(mixHash(this.numericSeed, 801, ncx, ncz));
        const nBaseX = ncx * CHUNK_SIZE;
        const nBaseZ = ncz * CHUNK_SIZE;

        for (let t = 0; t < 14; t++) {
          const tx = nBaseX + Math.floor(vegRng.next() * CHUNK_SIZE);
          const tz = nBaseZ + Math.floor(vegRng.next() * CHUNK_SIZE);
          const roll = vegRng.next();
          const treeHeight = 4 + Math.floor(vegRng.next() * 3);

          if (tx < baseX - 3 || tx >= baseX + CHUNK_SIZE + 3 || tz < baseZ - 3 || tz >= baseZ + CHUNK_SIZE + 3) {
            continue;
          }

          const col = this.sampleColumn(tx, tz);
          const bDef = BIOME_REGISTRY[col.biome];
          if (bDef.treeKind === 'none' || col.surfaceY <= SEA_LEVEL || col.riverDepth > 0.2) continue;
          if (roll > bDef.treeDensity * 14) continue;
          if (this.isCaveCarved(tx, col.surfaceY - 1, tz, col.surfaceY)) continue;

          const trunkBlock =
            bDef.treeKind === 'pine' ? BlockId.PineTimber :
            bDef.treeKind === 'acacia' ? BlockId.AcaciaTimber :
            bDef.treeKind === 'jungle' ? BlockId.JungleTimber : BlockId.OakTimber;
          const leafBlock =
            bDef.treeKind === 'pine' ? BlockId.PineLeaves :
            bDef.treeKind === 'acacia' ? BlockId.AcaciaLeaves :
            bDef.treeKind === 'jungle' ? BlockId.JungleLeaves : BlockId.OakLeaves;

          const finalH = bDef.treeKind === 'jungle' ? treeHeight + 3 : treeHeight;
          const baseY = col.surfaceY + 1;
          for (let h = 0; h < finalH; h++) {
            setAt(tx - baseX, baseY + h, tz - baseZ, trunkBlock);
          }

          if (bDef.treeKind === 'pine') {
            for (let dy = 2; dy <= finalH + 1; dy++) {
              const r = dy >= finalH ? 1 : dy <= 3 ? 2 : 1;
              for (let dz = -r; dz <= r; dz++) {
                for (let dx = -r; dx <= r; dx++) {
                  if (Math.abs(dx) === r && Math.abs(dz) === r && dy > 2) continue;
                  if (dx === 0 && dz === 0 && dy < finalH) continue;
                  const lx = tx + dx - baseX;
                  const lz = tz + dz - baseZ;
                  if (getAt(lx, baseY + dy, lz) === BlockId.Air) setAt(lx, baseY + dy, lz, leafBlock);
                }
              }
            }
          } else if (bDef.treeKind === 'acacia') {
            const topY = baseY + finalH;
            for (let dz = -2; dz <= 2; dz++) {
              for (let dx = -2; dx <= 2; dx++) {
                if (Math.abs(dx) === 2 && Math.abs(dz) === 2) continue;
                const lx = tx + dx - baseX;
                const lz = tz + dz - baseZ;
                if (getAt(lx, topY, lz) === BlockId.Air) setAt(lx, topY, lz, leafBlock);
                if (Math.abs(dx) <= 1 && Math.abs(dz) <= 1 && getAt(lx, topY + 1, lz) === BlockId.Air) {
                  setAt(lx, topY + 1, lz, leafBlock);
                }
              }
            }
          } else {
            for (let dy = finalH - 2; dy <= finalH + 1; dy++) {
              const r = dy === finalH + 1 ? 1 : 2;
              for (let dz = -r; dz <= r; dz++) {
                for (let dx = -r; dx <= r; dx++) {
                  if (Math.abs(dx) === 2 && Math.abs(dz) === 2 && dy === finalH - 2) continue;
                  if (dx === 0 && dz === 0 && dy < finalH) continue;
                  const lx = tx + dx - baseX;
                  const lz = tz + dz - baseZ;
                  if (getAt(lx, baseY + dy, lz) === BlockId.Air) setAt(lx, baseY + dy, lz, leafBlock);
                }
              }
            }
          }
        }
      }
    }

    // 4. Procedural Villages & Settlements (check macro-regions overlapping this chunk)
    const minRx = Math.floor((cx - 2) / SETTLEMENT_GRID_CHUNKS);
    const maxRx = Math.floor((cx + 2) / SETTLEMENT_GRID_CHUNKS);
    const minRz = Math.floor((cz - 2) / SETTLEMENT_GRID_CHUNKS);
    const maxRz = Math.floor((cz + 2) / SETTLEMENT_GRID_CHUNKS);

    for (let rz = minRz; rz <= maxRz; rz++) {
      for (let rx = minRx; rx <= maxRx; rx++) {
        const plan = this.getSettlementForRegion(rx, rz);
        if (!plan) continue;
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
            setAt,
            (wx, wz) => this.sampleColumn(wx, wz).surfaceY,
          );
        }
      }
    }

    // 5. Standalone Ancient Ruins (non-settlement chunks)
    const ruinRx = Math.floor(cx / 6);
    const ruinRz = Math.floor(cz / 6);
    const structRng = new SeededRandom(mixHash(this.numericSeed, 901, ruinRx, ruinRz));
    const targetCx = ruinRx * 6 + structRng.int(1, 4);
    const targetCz = ruinRz * 6 + structRng.int(1, 4);
    if (cx === targetCx && cz === targetCz) {
      const centerCol = this.sampleColumn(baseX + 8, baseZ + 8);
      if (centerCol.biome !== BiomeId.Ocean && centerCol.biome !== BiomeId.Peaks && centerCol.surfaceY > SEA_LEVEL + 1) {
        const floorY = centerCol.surfaceY;
        const size = 5;
        for (let dz = 0; dz < size; dz++) {
          for (let dx = 0; dx < size; dx++) {
            const lx = 6 + dx;
            const lz = 6 + dz;
            for (let fy = floorY - 3; fy <= floorY; fy++) setAt(lx, fy, lz, BlockId.RuinBrick);
            for (let cy = floorY + 1; cy <= floorY + 5; cy++) setAt(lx, cy, lz, BlockId.Air);
            const isEdge = dx === 0 || dz === 0 || dx === size - 1 || dz === size - 1;
            if (isEdge && !(dz === 0 && dx === 2)) {
              const wallH = (dx === 0 || dx === size - 1) && (dz === 0 || dz === size - 1) ? 4 : 3;
              for (let wy = 1; wy <= wallH; wy++) {
                if (wy === 4 && structRng.next() < 0.35) continue;
                setAt(lx, floorY + wy, lz, BlockId.RuinBrick);
              }
            }
          }
        }
        setAt(8, floorY + 1, 8, BlockId.CraftBench);
        setAt(8, floorY + 2, 8, BlockId.AetherLantern);
      }
    }

    // 6. Apply persistent player voxel edits
    if (edits && edits.length > 0) {
      for (const e of edits) {
        setAt(e.x, e.y, e.z, e.blockId);
      }
    }

    return { voxels, biomes };
  }
}
