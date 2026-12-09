import { mixHash, SeededRandom } from './noise.ts';
import { BiomeId, BlockId } from './registries.ts';

export type SettlementStyle = 'frontier' | 'desert' | 'taiga';
export type SettlerProfession = 'Farmer' | 'Stonewright' | 'Aether Tinker' | 'Wayfarer';

export interface SettlerSpawnSpec {
  id: string;
  name: string;
  profession: SettlerProfession;
  x: number;
  y: number;
  z: number;
}

export interface SettlementPlan {
  regionKey: string;
  centerX: number;
  centerZ: number;
  baseY: number;
  radius: number;
  style: SettlementStyle;
  settlers: SettlerSpawnSpec[];
}

const SETTLER_NAMES = [
  'Rowan', 'Kael', 'Lyra', 'Bram', 'Mira', 'Orin', 'Talia', 'Soren', 'Elowen', 'Darian',
];

export const SETTLEMENT_GRID_CHUNKS = 8; // 128 x 128 block macro grid

/**
 * Computes deterministic settlement metadata for a macro-region cell if terrain & biome are suitable.
 */
export function resolveSettlementForRegion(
  numericSeed: number,
  rx: number,
  rz: number,
  sampleTerrain: (wx: number, wz: number) => { biome: BiomeId; surfaceY: number; riverDepth: number },
): SettlementPlan | null {
  const rng = new SeededRandom(mixHash(numericSeed, 1103, rx, rz));
  // Guarantee a settlement near the starting region (rx=0, rz=0) so exploration discovers settlers early; 65% elsewhere
  const isOriginRegion = rx === 0 && rz === 0;
  if (!isOriginRegion && rng.next() > 0.68) return null;

  const regionSizeBlocks = SETTLEMENT_GRID_CHUNKS * 16;
  const baseWx = rx * regionSizeBlocks;
  const baseWz = rz * regionSizeBlocks;

  // Try deterministic random candidate plots inside this macro-region, with a grid fallback for origin
  const candidates: Array<{ cx: number; cz: number }> = [];
  for (let attempt = 0; attempt < 16; attempt++) {
    candidates.push({
      cx: baseWx + 28 + rng.int(0, regionSizeBlocks - 56),
      cz: baseWz + 28 + rng.int(0, regionSizeBlocks - 56),
    });
  }
  if (isOriginRegion) {
    for (let gz = 28; gz <= regionSizeBlocks - 28; gz += 18) {
      for (let gx = 28; gx <= regionSizeBlocks - 28; gx += 18) {
        candidates.push({ cx: baseWx + gx, cz: baseWz + gz });
      }
    }
  }

  for (let attempt = 0; attempt < candidates.length; attempt++) {
    const { cx, cz } = candidates[attempt];
    const center = sampleTerrain(cx, cz);

    if (
      center.biome === BiomeId.Ocean ||
      center.biome === BiomeId.Peaks ||
      center.biome === BiomeId.Swamp ||
      center.surfaceY < 33 ||
      center.surfaceY > 68 ||
      center.riverDepth > 0.35
    ) {
      continue;
    }

    // Slope suitability check across settlement plaza corners
    const s1 = sampleTerrain(cx + 12, cz);
    const s2 = sampleTerrain(cx - 12, cz);
    const s3 = sampleTerrain(cx, cz + 12);
    const s4 = sampleTerrain(cx, cz - 12);
    const minY = Math.min(center.surfaceY, s1.surfaceY, s2.surfaceY, s3.surfaceY, s4.surfaceY);
    const maxY = Math.max(center.surfaceY, s1.surfaceY, s2.surfaceY, s3.surfaceY, s4.surfaceY);
    if (maxY - minY > 8 && attempt < 14) continue;

    const style: SettlementStyle =
      center.biome === BiomeId.Desert || center.biome === BiomeId.Mesa || center.biome === BiomeId.Savanna
        ? 'desert'
        : center.biome === BiomeId.Taiga || center.biome === BiomeId.Tundra
        ? 'taiga'
        : 'frontier';

    const professions: SettlerProfession[] = ['Farmer', 'Stonewright', 'Aether Tinker', 'Wayfarer'];
    const settlers: SettlerSpawnSpec[] = [
      {
        id: `${rx}_${rz}_0`,
        name: SETTLER_NAMES[rng.int(0, SETTLER_NAMES.length - 1)],
        profession: professions[0],
        x: cx - 5 + 0.5,
        y: center.surfaceY + 1,
        z: cz + 3 + 0.5,
      },
      {
        id: `${rx}_${rz}_1`,
        name: SETTLER_NAMES[rng.int(0, SETTLER_NAMES.length - 1)],
        profession: professions[1],
        x: cx + 6 + 0.5,
        y: center.surfaceY + 1,
        z: cz - 4 + 0.5,
      },
      {
        id: `${rx}_${rz}_2`,
        name: SETTLER_NAMES[rng.int(0, SETTLER_NAMES.length - 1)],
        profession: professions[2],
        x: cx + 2 + 0.5,
        y: center.surfaceY + 1,
        z: cz + 7 + 0.5,
      },
      {
        id: `${rx}_${rz}_3`,
        name: SETTLER_NAMES[rng.int(0, SETTLER_NAMES.length - 1)],
        profession: professions[3],
        x: cx - 7 + 0.5,
        y: center.surfaceY + 1,
        z: cz - 6 + 0.5,
      },
    ];

    return {
      regionKey: `${rx},${rz}`,
      centerX: cx,
      centerZ: cz,
      baseY: center.surfaceY,
      radius: 20,
      style,
      settlers,
    };
  }

  return null;
}

/**
 * Stamps deterministic village plazas, wells, roads, cottages, farms, and smithies
 * into any chunk column overlapping a settlement footprint.
 */
export function stampSettlementIntoColumn(
  plan: SettlementPlan,
  baseX: number,
  baseZ: number,
  chunkSize: number,
  setBlock: (lx: number, wy: number, lz: number, id: BlockId) => void,
  sampleSurfaceY: (wx: number, wz: number) => number,
) {
  const { centerX: vx, centerZ: vz, baseY, style } = plan;
  const wallMat =
    style === 'desert' ? BlockId.Sandstone : style === 'taiga' ? BlockId.PineTimber : BlockId.Planks;
  const frameMat =
    style === 'desert' ? BlockId.Terracotta : style === 'taiga' ? BlockId.PineTimber : BlockId.OakTimber;
  const roofMat = style === 'desert' ? BlockId.RedTerracotta : BlockId.ThatchRoof;
  const foundationMat = style === 'desert' ? BlockId.Sandstone : BlockId.Cobblestone;

  const trySetWorld = (wx: number, wy: number, wz: number, id: BlockId) => {
    const lx = wx - baseX;
    const lz = wz - baseZ;
    if (lx >= 0 && lx < chunkSize && lz >= 0 && lz < chunkSize) {
      setBlock(lx, wy, lz, id);
    }
  };

  // 1. Crossroads gravel/paver paths (following terrain height)
  for (let d = -16; d <= 16; d++) {
    for (let w = -1; w <= 1; w++) {
      // North-South road
      const rx1 = vx + w;
      const rz1 = vz + d;
      if (rx1 >= baseX && rx1 < baseX + chunkSize && rz1 >= baseZ && rz1 < baseZ + chunkSize) {
        const sy = Math.abs(d) <= 4 ? baseY : sampleSurfaceY(rx1, rz1);
        trySetWorld(rx1, sy, rz1, BlockId.VillagePath);
        trySetWorld(rx1, sy + 1, rz1, BlockId.Air);
        trySetWorld(rx1, sy + 2, rz1, BlockId.Air);
      }
      // East-West road
      const rx2 = vx + d;
      const rz2 = vz + w;
      if (rx2 >= baseX && rx2 < baseX + chunkSize && rz2 >= baseZ && rz2 < baseZ + chunkSize) {
        const sy = Math.abs(d) <= 4 ? baseY : sampleSurfaceY(rx2, rz2);
        trySetWorld(rx2, sy, rz2, BlockId.VillagePath);
        trySetWorld(rx2, sy + 1, rz2, BlockId.Air);
        trySetWorld(rx2, sy + 2, rz2, BlockId.Air);
      }
    }
  }

  // 2. Central Plaza Well + Aether Lantern posts
  for (let dz = -2; dz <= 2; dz++) {
    for (let dx = -2; dx <= 2; dx++) {
      const wx = vx + dx;
      const wz = vz + dz;
      if (wx < baseX || wx >= baseX + chunkSize || wz < baseZ || wz >= baseZ + chunkSize) continue;
      for (let fy = baseY - 3; fy <= baseY; fy++) {
        trySetWorld(wx, fy, wz, foundationMat);
      }
      const isCenter = dx === 0 && dz === 0;
      const isRim = Math.abs(dx) <= 1 && Math.abs(dz) <= 1 && !isCenter;
      if (isCenter) {
        trySetWorld(wx, baseY, wz, BlockId.Water);
        trySetWorld(wx, baseY + 1, wz, BlockId.Air);
        trySetWorld(wx, baseY + 3, wz, roofMat);
      } else if (isRim) {
        trySetWorld(wx, baseY + 1, wz, BlockId.RuinBrick);
        if (Math.abs(dx) === 1 && Math.abs(dz) === 1) {
          trySetWorld(wx, baseY + 2, wz, frameMat);
          trySetWorld(wx, baseY + 3, wz, roofMat);
        }
      } else {
        trySetWorld(wx, baseY, wz, BlockId.VillagePath);
        trySetWorld(wx, baseY + 1, wz, BlockId.Air);
      }
    }
  }
  // Plaza lantern corners
  trySetWorld(vx + 3, baseY + 1, vz + 3, frameMat);
  trySetWorld(vx + 3, baseY + 2, vz + 3, BlockId.AetherLantern);
  trySetWorld(vx - 3, baseY + 1, vz - 3, frameMat);
  trySetWorld(vx - 3, baseY + 2, vz - 3, BlockId.AetherLantern);

  // 3. Helper to stamp a terrain-fitted Settler Cottage or Artisan Smithy
  const stampBuilding = (
    bx: number,
    bz: number,
    w: number,
    d: number,
    doorSide: 'south' | 'north' | 'east' | 'west',
    kind: 'cottage' | 'smithy',
  ) => {
    const floorY = Math.max(33, sampleSurfaceY(bx + Math.floor(w / 2), bz + Math.floor(d / 2)));
    for (let dz = 0; dz < d; dz++) {
      for (let dx = 0; dx < w; dx++) {
        const wx = bx + dx;
        const wz = bz + dz;
        if (wx < baseX || wx >= baseX + chunkSize || wz < baseZ || wz >= baseZ + chunkSize) continue;

        // Ground foundation down to solid earth
        for (let fy = floorY - 5; fy <= floorY; fy++) {
          trySetWorld(wx, fy, wz, fy === floorY ? foundationMat : foundationMat);
        }
        // Clear interior air up to roof
        for (let cy = floorY + 1; cy <= floorY + 6; cy++) {
          trySetWorld(wx, cy, wz, BlockId.Air);
        }

        const isCorner = (dx === 0 || dx === w - 1) && (dz === 0 || dz === d - 1);
        const isEdge = dx === 0 || dx === w - 1 || dz === 0 || dz === d - 1;
        const isDoorCol =
          (doorSide === 'south' && dz === d - 1 && dx === Math.floor(w / 2)) ||
          (doorSide === 'north' && dz === 0 && dx === Math.floor(w / 2)) ||
          (doorSide === 'east' && dx === w - 1 && dz === Math.floor(d / 2)) ||
          (doorSide === 'west' && dx === 0 && dz === Math.floor(d / 2));

        const isWindow =
          !isCorner &&
          !isDoorCol &&
          isEdge &&
          ((dx === Math.floor(w / 2) && (dz === 0 || dz === d - 1)) ||
            (dz === Math.floor(d / 2) && (dx === 0 || dx === w - 1)));

        if (isEdge) {
          for (let wy = 1; wy <= 3; wy++) {
            if (isDoorCol && wy <= 2) continue;
            if (isWindow && wy === 2) {
              trySetWorld(wx, floorY + wy, wz, BlockId.ClearGlass);
            } else {
              trySetWorld(wx, floorY + wy, wz, isCorner ? frameMat : wallMat);
            }
          }
        }

        // Pitched gable roof
        const distFromMid = Math.abs(dx - Math.floor(w / 2));
        const roofH = floorY + 4 + Math.max(0, 1 - Math.floor(distFromMid / 2));
        trySetWorld(wx, roofH, wz, roofMat);
        if (distFromMid <= 1) {
          trySetWorld(wx, floorY + 4, wz, isEdge ? wallMat : BlockId.Air);
        }
      }
    }

    // Interior workstations & lighting
    if (kind === 'smithy') {
      trySetWorld(bx + 1, floorY + 1, bz + 1, BlockId.Smelter);
      trySetWorld(bx + 2, floorY + 1, bz + 1, BlockId.CraftBench);
    } else {
      trySetWorld(bx + 1, floorY + 1, bz + 1, BlockId.CraftBench);
    }
    trySetWorld(bx + w - 2, floorY + 1, bz + d - 2, BlockId.AetherLantern);
  };

  // Place 3 cottages + 1 smithy around the crossroads
  stampBuilding(vx - 11, vz - 10, 6, 6, 'south', 'cottage');
  stampBuilding(vx + 5, vz - 10, 6, 6, 'south', 'smithy');
  stampBuilding(vx + 5, vz + 4, 6, 6, 'north', 'cottage');

  // 4. Irrigated Village Farm Plot in the SW quadrant
  const farmX = vx - 11;
  const farmZ = vz + 4;
  const farmY = Math.max(33, sampleSurfaceY(farmX + 3, farmZ + 3));
  for (let dz = 0; dz < 6; dz++) {
    for (let dx = 0; dx < 7; dx++) {
      const wx = farmX + dx;
      const wz = farmZ + dz;
      if (wx < baseX || wx >= baseX + chunkSize || wz < baseZ || wz >= baseZ + chunkSize) continue;
      for (let fy = farmY - 4; fy < farmY; fy++) {
        trySetWorld(wx, fy, wz, BlockId.Dirt);
      }
      const isBorder = dx === 0 || dz === 0 || dx === 6 || dz === 5;
      const isChannel = dx === 3 && !isBorder;
      if (isBorder) {
        trySetWorld(wx, farmY, wz, frameMat);
        trySetWorld(wx, farmY + 1, wz, BlockId.Air);
      } else if (isChannel) {
        trySetWorld(wx, farmY, wz, BlockId.Water);
        trySetWorld(wx, farmY + 1, wz, BlockId.Air);
      } else {
        trySetWorld(wx, farmY, wz, BlockId.Dirt);
        trySetWorld(wx, farmY + 1, wz, BlockId.GrainCrop);
      }
      trySetWorld(wx, farmY + 2, wz, BlockId.Air);
    }
  }
}
