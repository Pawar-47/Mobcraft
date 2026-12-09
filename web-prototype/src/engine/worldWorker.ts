/// <reference lib="webworker" />
import { buildColumnSubChunkMeshes, type SubChunkMeshBuffers } from './mesher.ts';
import { columnKey, type VoxelEdit, WorldGenerator } from './worldGen.ts';

interface CachedColumn {
  voxels: Uint8Array;
  biomes: Uint8Array;
}

let generator: WorldGenerator | null = null;
const columnCache = new Map<string, CachedColumn>();
const dirtyEdits = new Map<string, VoxelEdit[]>();

export type WorkerInboundMsg =
  | { type: 'init'; seed: string | number; initialDeltas: Record<string, VoxelEdit[]> }
  | { type: 'ensureAndMesh'; cx: number; cz: number }
  | { type: 'applyEdit'; cx: number; cz: number; edit: VoxelEdit }
  | { type: 'unloadColumn'; cx: number; cz: number };

export type WorkerOutboundMsg =
  | {
      type: 'columnMeshed';
      cx: number;
      cz: number;
      voxels: Uint8Array;
      biomes: Uint8Array;
      meshes: SubChunkMeshBuffers[];
    };

function getOrGenerateColumn(cx: number, cz: number): CachedColumn {
  const key = columnKey(cx, cz);
  const existing = columnCache.get(key);
  if (existing) return existing;
  if (!generator) throw new Error('WorldWorker not initialized');
  const gen = generator.generateColumnBuffer(cx, cz, dirtyEdits.get(key));
  columnCache.set(key, gen);
  return gen;
}

function meshAndPost(cx: number, cz: number) {
  const center = getOrGenerateColumn(cx, cz);
  const px = getOrGenerateColumn(cx + 1, cz).voxels;
  const nx = getOrGenerateColumn(cx - 1, cz).voxels;
  const pz = getOrGenerateColumn(cx, cz + 1).voxels;
  const nz = getOrGenerateColumn(cx, cz - 1).voxels;

  const meshes = buildColumnSubChunkMeshes({
    center: center.voxels,
    biomes: center.biomes,
    px,
    nx,
    pz,
    nz,
  });

  // Clone voxel buffer for main-thread physics/raycast mirror; transfer mesh buffers zero-copy
  const voxelsCopy = new Uint8Array(center.voxels);
  const biomesCopy = new Uint8Array(center.biomes);
  const transferables: Transferable[] = [voxelsCopy.buffer, biomesCopy.buffer];
  for (const m of meshes) {
    transferables.push(
      m.opaquePositions.buffer,
      m.opaqueNormals.buffer,
      m.opaqueUvs.buffer,
      m.opaqueColors.buffer,
      m.opaqueIndices.buffer,
      m.waterPositions.buffer,
      m.waterNormals.buffer,
      m.waterUvs.buffer,
      m.waterColors.buffer,
      m.waterIndices.buffer,
    );
  }

  const msg: WorkerOutboundMsg = {
    type: 'columnMeshed',
    cx,
    cz,
    voxels: voxelsCopy,
    biomes: biomesCopy,
    meshes,
  };
  self.postMessage(msg, { transfer: transferables });
}

self.onmessage = (ev: MessageEvent<WorkerInboundMsg>) => {
  const data = ev.data;
  if (data.type === 'init') {
    generator = new WorldGenerator(data.seed);
    columnCache.clear();
    dirtyEdits.clear();
    for (const [k, edits] of Object.entries(data.initialDeltas)) {
      dirtyEdits.set(k, edits);
    }
    return;
  }

  if (data.type === 'ensureAndMesh') {
    meshAndPost(data.cx, data.cz);
    return;
  }

  if (data.type === 'applyEdit') {
    const key = columnKey(data.cx, data.cz);
    const list = dirtyEdits.get(key) ?? [];
    const existingIdx = list.findIndex((e) => e.x === data.edit.x && e.y === data.edit.y && e.z === data.edit.z);
    if (existingIdx >= 0) list[existingIdx] = data.edit;
    else list.push(data.edit);
    dirtyEdits.set(key, list);

    const col = getOrGenerateColumn(data.cx, data.cz);
    const yIdx = data.edit.y - (-16); // WORLD_MIN_Y
    if (yIdx >= 0 && yIdx < 128) {
      col.voxels[(yIdx * 16 + data.edit.z) * 16 + data.edit.x] = data.edit.blockId;
    }

    meshAndPost(data.cx, data.cz);
    // Remesh neighbor columns if edit touched a chunk border
    if (data.edit.x === 0) meshAndPost(data.cx - 1, data.cz);
    if (data.edit.x === 15) meshAndPost(data.cx + 1, data.cz);
    if (data.edit.z === 0) meshAndPost(data.cx, data.cz - 1);
    if (data.edit.z === 15) meshAndPost(data.cx, data.cz + 1);
    return;
  }

  if (data.type === 'unloadColumn') {
    columnCache.delete(columnKey(data.cx, data.cz));
  }
};
