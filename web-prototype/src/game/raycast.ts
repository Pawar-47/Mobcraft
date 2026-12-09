import { BLOCK_REGISTRY, BlockId } from '../engine/registries.ts';

export interface VoxelHit {
  bx: number;
  by: number;
  bz: number;
  nx: number;
  ny: number;
  nz: number;
  blockId: BlockId;
  distance: number;
}

/**
 * Exact 3D DDA Voxel Grid Raycaster (Amanatides & Woo).
 * Runs in O(reach) integer steps with zero mesh triangle intersection overhead.
 */
export function castVoxelRay(
  ox: number,
  oy: number,
  oz: number,
  dx: number,
  dy: number,
  dz: number,
  maxDistance: number,
  getBlock: (wx: number, wy: number, wz: number) => BlockId,
): VoxelHit | null {
  const len = Math.hypot(dx, dy, dz);
  if (len < 1e-6) return null;
  const rx = dx / len;
  const ry = dy / len;
  const rz = dz / len;

  let x = Math.floor(ox);
  let y = Math.floor(oy);
  let z = Math.floor(oz);

  const stepX = rx >= 0 ? 1 : -1;
  const stepY = ry >= 0 ? 1 : -1;
  const stepZ = rz >= 0 ? 1 : -1;

  const tDeltaX = rx === 0 ? Infinity : Math.abs(1 / rx);
  const tDeltaY = ry === 0 ? Infinity : Math.abs(1 / ry);
  const tDeltaZ = rz === 0 ? Infinity : Math.abs(1 / rz);

  let tMaxX = rx === 0 ? Infinity : ((stepX > 0 ? x + 1 - ox : ox - x) * tDeltaX);
  let tMaxY = ry === 0 ? Infinity : ((stepY > 0 ? y + 1 - oy : oy - y) * tDeltaY);
  let tMaxZ = rz === 0 ? Infinity : ((stepZ > 0 ? z + 1 - oz : oz - z) * tDeltaZ);

  let nx = 0;
  let ny = 0;
  let nz = 0;
  let dist = 0;

  for (let i = 0; i < 64; i++) {
    const b = getBlock(x, y, z);
    const def = BLOCK_REGISTRY[b];
    if (def && def.isSolid) {
      return { bx: x, by: y, bz: z, nx, ny, nz, blockId: b, distance: dist };
    }

    if (tMaxX < tMaxY) {
      if (tMaxX < tMaxZ) {
        dist = tMaxX;
        x += stepX;
        tMaxX += tDeltaX;
        nx = -stepX; ny = 0; nz = 0;
      } else {
        dist = tMaxZ;
        z += stepZ;
        tMaxZ += tDeltaZ;
        nx = 0; ny = 0; nz = -stepZ;
      }
    } else {
      if (tMaxY < tMaxZ) {
        dist = tMaxY;
        y += stepY;
        tMaxY += tDeltaY;
        nx = 0; ny = -stepY; nz = 0;
      } else {
        dist = tMaxZ;
        z += stepZ;
        tMaxZ += tDeltaZ;
        nx = 0; ny = 0; nz = -stepZ;
      }
    }

    if (dist > maxDistance) break;
  }

  return null;
}
