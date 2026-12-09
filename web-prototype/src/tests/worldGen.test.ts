import assert from 'node:assert/strict';
import { buildColumnSubChunkMeshes } from '../engine/mesher.ts';
import {
  BIOME_REGISTRY,
  BiomeId,
  BlockId,
  CRAFTING_RECIPES,
  MINERAL_REGISTRY,
} from '../engine/registries.ts';
import {
  CHUNK_SIZE,
  type VoxelEdit,
  WORLD_HEIGHT,
  WORLD_MIN_Y,
  WorldGenerator,
  worldToChunk,
} from '../engine/worldGen.ts';

function runTests() {
  // 1. Seed Determinism
  const genA = new WorldGenerator('TERRA-409');
  const genB = new WorldGenerator('TERRA-409');
  const genC = new WorldGenerator('OTHER-SEED-99');

  const colA = genA.generateColumnBuffer(2, -3);
  const colB = genB.generateColumnBuffer(2, -3);
  const colC = genC.generateColumnBuffer(2, -3);

  assert.equal(colA.voxels.length, CHUNK_SIZE * WORLD_HEIGHT * CHUNK_SIZE);
  assert.deepEqual(colA.voxels, colB.voxels, 'Same seed must produce bit-identical chunks');
  assert.deepEqual(colA.biomes, colB.biomes, 'Same seed must produce identical biome arrays');
  assert.notDeepEqual(colA.voxels, colC.voxels, 'Different seeds must produce distinct terrain');

  // 2. Chunk Boundary Continuity (second-difference smoothness across cx=0|1 seam)
  for (let wz = -32; wz <= 32; wz++) {
    const prev = genA.sampleColumn(14, wz);
    const left = genA.sampleColumn(15, wz);
    const right = genA.sampleColumn(16, wz);
    const slopeLeft = left.surfaceY - prev.surfaceY;
    const slopeSeam = right.surfaceY - left.surfaceY;
    assert.ok(
      Math.abs(slopeSeam - slopeLeft) <= 7,
      `Unexpected chunk-border slope discontinuity at z=${wz}: prev=${prev.surfaceY}, left=${left.surfaceY}, right=${right.surfaceY}`,
    );
    // Cave function depends strictly on world coordinates
    const caveLeft = genA.isCaveCarved(15, 22, wz, left.surfaceY);
    const caveCheck = genB.isCaveCarved(15, 22, wz, left.surfaceY);
    assert.equal(caveLeft, caveCheck);
  }

  // 3. Multi-Biome & Mineral Depth Rule Stress Check
  const biomesSeen = new Set<number>();
  const mineralCounts = new Map<BlockId, number>();

  for (let cz = -12; cz < 12; cz += 4) {
    for (let cx = -12; cx < 12; cx += 4) {
      const { voxels, biomes } = genA.generateColumnBuffer(cx, cz);
      for (let i = 0; i < biomes.length; i++) biomesSeen.add(biomes[i]);

      for (let yIdx = 0; yIdx < WORLD_HEIGHT; yIdx++) {
        const wy = WORLD_MIN_Y + yIdx;
        for (let lz = 0; lz < CHUNK_SIZE; lz++) {
          for (let lx = 0; lx < CHUNK_SIZE; lx++) {
            const b = voxels[(yIdx * CHUNK_SIZE + lz) * CHUNK_SIZE + lx] as BlockId;
            const rule = MINERAL_REGISTRY.find((r) => r.blockId === b);
            if (rule) {
              assert.ok(
                wy >= rule.minY && wy <= rule.maxY,
                `${rule.name} spawned outside depth bounds [${rule.minY}, ${rule.maxY}] at y=${wy}`,
              );
              mineralCounts.set(b, (mineralCounts.get(b) ?? 0) + 1);
            }
          }
        }
      }
    }
  }

  assert.ok(biomesSeen.size >= 4, `Expected >=4 distinct biomes across stress sweep, saw ${biomesSeen.size}`);
  assert.ok(Object.keys(BIOME_REGISTRY).length >= 12, 'Expected 12 distinct biomes in BIOME_REGISTRY');
  assert.ok((mineralCounts.get(BlockId.CoalOre) ?? 0) > 0, 'CoalOre should generate');
  assert.ok((mineralCounts.get(BlockId.IronOre) ?? 0) > 0, 'IronOre should generate');
  assert.ok((mineralCounts.get(BlockId.AetheriteOre) ?? 0) > 0, 'AetheriteOre should generate');
  assert.ok(
    MINERAL_REGISTRY.some((r) => r.blockId === BlockId.EmeraldOre && r.onlyMountains),
    'EmeraldOre should be registered as highland/mountain ore',
  );
  assert.ok(
    CRAFTING_RECIPES.some((r) => r.requiresSmelter),
    'Smelting recipes should be registered in CRAFTING_RECIPES',
  );

  // 4. Procedural Settlement Determinism & Structure Stamping
  const originPlan = genA.getSettlementForRegion(0, 0);
  assert.ok(originPlan !== null, 'Origin region (0,0) should deterministically generate a starter settlement');
  assert.equal(originPlan.settlers.length, 4, 'Settlement should spawn 4 profession settlers');

  const centerCx = worldToChunk(originPlan.centerX);
  const centerCz = worldToChunk(originPlan.centerZ);
  let foundVillageBlock = false;
  for (let dz = -1; dz <= 1; dz++) {
    for (let dx = -1; dx <= 1; dx++) {
      const col = genA.generateColumnBuffer(centerCx + dx, centerCz + dz);
      for (let i = 0; i < col.voxels.length; i++) {
        const b = col.voxels[i] as BlockId;
        if (b === BlockId.VillagePath || b === BlockId.ThatchRoof || b === BlockId.Smelter || b === BlockId.GrainCrop) {
          foundVillageBlock = true;
          break;
        }
      }
    }
  }
  assert.ok(foundVillageBlock, 'Generated settlement chunks must contain stamped settlement blocks');

  // 5. Delta Edit Persistence & Regeneration Consistency
  const edits: VoxelEdit[] = [
    { x: 4, y: 50, z: 7, blockId: BlockId.AetherLantern },
    { x: 4, y: 49, z: 7, blockId: BlockId.RuinBrick },
  ];
  const edited = genA.generateColumnBuffer(0, 0, edits);
  const idxLantern = ((50 - WORLD_MIN_Y) * CHUNK_SIZE + 7) * CHUNK_SIZE + 4;
  const idxBrick = ((49 - WORLD_MIN_Y) * CHUNK_SIZE + 7) * CHUNK_SIZE + 4;
  assert.equal(edited.voxels[idxLantern], BlockId.AetherLantern);
  assert.equal(edited.voxels[idxBrick], BlockId.RuinBrick);

  // 6. Mesher Geometry Integrity
  const center = genA.generateColumnBuffer(centerCx, centerCz);
  const px = genA.generateColumnBuffer(centerCx + 1, centerCz).voxels;
  const nx = genA.generateColumnBuffer(centerCx - 1, centerCz).voxels;
  const pz = genA.generateColumnBuffer(centerCx, centerCz + 1).voxels;
  const nz = genA.generateColumnBuffer(centerCx, centerCz - 1).voxels;

  const meshes = buildColumnSubChunkMeshes({
    center: center.voxels,
    biomes: center.biomes,
    px, nx, pz, nz,
  });
  assert.ok(meshes.length > 0, 'Mesher must emit at least one sub-chunk mesh');
  for (const sub of meshes) {
    const vertCount = sub.opaquePositions.length / 3;
    for (let i = 0; i < sub.opaqueIndices.length; i++) {
      assert.ok(sub.opaqueIndices[i] < vertCount, 'Opaque index out of bounds');
    }
  }

  // Ensure Mesa & Jungle biome enums are valid
  assert.ok(BIOME_REGISTRY[BiomeId.Mesa].name.length > 0);
  assert.ok(BIOME_REGISTRY[BiomeId.Jungle].name.length > 0);

  console.log(
    `ALL WORLD-GEN TESTS PASSED | Biomes seen: ${biomesSeen.size} | Coal: ${mineralCounts.get(BlockId.CoalOre)} | Iron: ${mineralCounts.get(BlockId.IronOre)} | Aetherite: ${mineralCounts.get(BlockId.AetheriteOre)} | Settlement: (${originPlan.centerX}, ${originPlan.centerZ})`,
  );
}

runTests();
