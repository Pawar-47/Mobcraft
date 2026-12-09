import * as THREE from 'three';
import { BLOCK_REGISTRY, BlockId, ItemId } from '../engine/registries.ts';
import {
  SETTLEMENT_GRID_CHUNKS,
  type SettlementPlan,
  type SettlerProfession,
  type SettlerSpawnSpec,
} from '../engine/settlements.ts';
import { CHUNK_SIZE, type WorldGenerator } from '../engine/worldGen.ts';

export interface TradeOffer {
  id: string;
  giveItem: ItemId;
  giveCount: number;
  receiveItem: ItemId;
  receiveCount: number;
}

export const PROFESSION_TRADES: Record<SettlerProfession, TradeOffer[]> = {
  Farmer: [
    { id: 'f_grain', giveItem: ItemId.GrainBundle, giveCount: 6, receiveItem: ItemId.EmeraldGem, receiveCount: 1 },
    { id: 'f_bread', giveItem: ItemId.EmeraldGem, giveCount: 1, receiveItem: ItemId.LoafBread, receiveCount: 4 },
    { id: 'f_berries', giveItem: ItemId.WildBerry, giveCount: 8, receiveItem: ItemId.EmeraldGem, receiveCount: 1 },
  ],
  Stonewright: [
    { id: 's_coal', giveItem: ItemId.Coal, giveCount: 8, receiveItem: ItemId.EmeraldGem, receiveCount: 1 },
    { id: 's_pick', giveItem: ItemId.EmeraldGem, giveCount: 2, receiveItem: ItemId.IronPickaxe, receiveCount: 1 },
    { id: 's_smelter', giveItem: ItemId.EmeraldGem, giveCount: 1, receiveItem: ItemId.SmelterBlock, receiveCount: 1 },
  ],
  'Aether Tinker': [
    { id: 'a_copper', giveItem: ItemId.CopperIngot, giveCount: 4, receiveItem: ItemId.EmeraldGem, receiveCount: 1 },
    { id: 'a_lantern', giveItem: ItemId.EmeraldGem, giveCount: 1, receiveItem: ItemId.AetherLantern, receiveCount: 3 },
    { id: 'a_shard', giveItem: ItemId.EmeraldGem, giveCount: 3, receiveItem: ItemId.AetheriteCrystal, receiveCount: 2 },
  ],
  Wayfarer: [
    { id: 'w_timber', giveItem: ItemId.OakTimber, giveCount: 10, receiveItem: ItemId.EmeraldGem, receiveCount: 1 },
    { id: 'w_glass', giveItem: ItemId.EmeraldGem, giveCount: 1, receiveItem: ItemId.ClearGlassBlock, receiveCount: 6 },
    { id: 'w_blade', giveItem: ItemId.EmeraldGem, giveCount: 3, receiveItem: ItemId.AetherBlade, receiveCount: 1 },
  ],
};

export interface SettlerEntity {
  id: string;
  name: string;
  profession: SettlerProfession;
  homeX: number;
  homeZ: number;
  x: number;
  y: number;
  z: number;
  vy: number;
  yaw: number;
  walkPhase: number;
  state: 'stroll' | 'idle';
  timer: number;
  group: THREE.Group;
  legs: THREE.Mesh[];
  arms: THREE.Mesh[];
  head: THREE.Group;
}

function buildSettlerMesh(profession: SettlerProfession): {
  group: THREE.Group;
  legs: THREE.Mesh[];
  arms: THREE.Mesh[];
  head: THREE.Group;
} {
  const group = new THREE.Group();
  const robeHex =
    profession === 'Farmer' ? 0x4f7a3e :
    profession === 'Stonewright' ? 0x6b5142 :
    profession === 'Aether Tinker' ? 0x1e6f78 : 0x514773;
  const trimHex =
    profession === 'Farmer' ? 0xd9b86c :
    profession === 'Stonewright' ? 0x8b9198 :
    profession === 'Aether Tinker' ? 0x38e8d6 : 0xc99c52;

  const skinMat = new THREE.MeshStandardMaterial({ color: 0xdfb18c, roughness: 0.72, metalness: 0.0 });
  const robeMat = new THREE.MeshStandardMaterial({ color: robeHex, roughness: 0.86, metalness: 0.05 });
  const trimMat = new THREE.MeshStandardMaterial({ color: trimHex, roughness: 0.45, metalness: 0.18 });
  const bootMat = new THREE.MeshStandardMaterial({ color: 0x362a23, roughness: 0.9, metalness: 0.0 });
  const eyeMat = new THREE.MeshStandardMaterial({ color: 0x161b22, roughness: 0.2, metalness: 0.1 });

  // Legs (pivoted at hip Y=0.68)
  const legGeo = new THREE.BoxGeometry(0.18, 0.66, 0.18);
  const leftLeg = new THREE.Mesh(legGeo, bootMat);
  leftLeg.position.set(-0.11, 0.33, 0);
  leftLeg.castShadow = true;
  const rightLeg = new THREE.Mesh(legGeo, bootMat);
  rightLeg.position.set(0.11, 0.33, 0);
  rightLeg.castShadow = true;
  group.add(leftLeg, rightLeg);

  // Torso + profession apron/sash
  const torso = new THREE.Mesh(new THREE.BoxGeometry(0.46, 0.64, 0.26), robeMat);
  torso.position.set(0, 0.98, 0);
  torso.castShadow = true;
  group.add(torso);

  const sash = new THREE.Mesh(new THREE.BoxGeometry(0.48, 0.14, 0.28), trimMat);
  sash.position.set(0, 0.82, 0);
  group.add(sash);

  // Arms
  const armGeo = new THREE.BoxGeometry(0.15, 0.56, 0.15);
  const leftArm = new THREE.Mesh(armGeo, robeMat);
  leftArm.position.set(-0.31, 0.98, 0);
  leftArm.castShadow = true;
  const rightArm = new THREE.Mesh(armGeo, robeMat);
  rightArm.position.set(0.31, 0.98, 0);
  rightArm.castShadow = true;
  group.add(leftArm, rightArm);

  // Head + Profession Hat/Hood
  const head = new THREE.Group();
  head.position.set(0, 1.5, 0);
  const skull = new THREE.Mesh(new THREE.BoxGeometry(0.38, 0.38, 0.38), skinMat);
  skull.castShadow = true;
  head.add(skull);

  const eyeL = new THREE.Mesh(new THREE.BoxGeometry(0.06, 0.06, 0.04), eyeMat);
  eyeL.position.set(-0.09, 0.03, 0.19);
  const eyeR = eyeL.clone();
  eyeR.position.x = 0.09;
  head.add(eyeL, eyeR);

  if (profession === 'Farmer') {
    const brim = new THREE.Mesh(new THREE.BoxGeometry(0.58, 0.06, 0.58), trimMat);
    brim.position.set(0, 0.18, 0);
    const crown = new THREE.Mesh(new THREE.BoxGeometry(0.36, 0.14, 0.36), trimMat);
    crown.position.set(0, 0.26, 0);
    head.add(brim, crown);
  } else if (profession === 'Aether Tinker') {
    const visor = new THREE.Mesh(new THREE.BoxGeometry(0.40, 0.1, 0.42), trimMat);
    visor.position.set(0, 0.14, 0);
    head.add(visor);
  } else {
    const hood = new THREE.Mesh(new THREE.BoxGeometry(0.42, 0.14, 0.42), robeMat);
    hood.position.set(0, 0.16, -0.02);
    head.add(hood);
  }

  group.add(head);
  return { group, legs: [leftLeg, rightLeg], arms: [leftArm, rightArm], head };
}

export class SettlerManager {
  private readonly scene: THREE.Scene;
  private readonly settlers = new Map<string, SettlerEntity>();
  private readonly loadedRegions = new Set<string>();

  constructor(scene: THREE.Scene) {
    this.scene = scene;
  }

  syncSettlementsAround(px: number, pz: number, generator: WorldGenerator) {
    const regionBlocks = SETTLEMENT_GRID_CHUNKS * CHUNK_SIZE;
    const prx = Math.floor(px / regionBlocks);
    const prz = Math.floor(pz / regionBlocks);

    for (let rz = prz - 1; rz <= prz + 1; rz++) {
      for (let rx = prx - 1; rx <= prx + 1; rx++) {
        const rKey = `${rx},${rz}`;
        if (this.loadedRegions.has(rKey)) continue;
        this.loadedRegions.add(rKey);

        const plan: SettlementPlan | null = generator.getSettlementForRegion(rx, rz);
        if (!plan) continue;
        for (const spec of plan.settlers) {
          this.spawnSettler(spec);
        }
      }
    }
  }

  private spawnSettler(spec: SettlerSpawnSpec) {
    if (this.settlers.has(spec.id)) return;
    const { group, legs, arms, head } = buildSettlerMesh(spec.profession);
    group.position.set(spec.x, spec.y, spec.z);
    this.scene.add(group);

    this.settlers.set(spec.id, {
      id: spec.id,
      name: spec.name,
      profession: spec.profession,
      homeX: spec.x,
      homeZ: spec.z,
      x: spec.x,
      y: spec.y,
      z: spec.z,
      vy: 0,
      yaw: Math.random() * Math.PI * 2,
      walkPhase: 0,
      state: 'idle',
      timer: 1 + Math.random() * 2,
      group,
      legs,
      arms,
      head,
    });
  }

  update(
    dt: number,
    px: number,
    pz: number,
    getBlock: (x: number, y: number, z: number) => BlockId,
  ) {
    for (const s of this.settlers.values()) {
      const distPlayer = Math.hypot(s.x - px, s.z - pz);
      if (distPlayer > 96) {
        s.group.visible = false;
        continue;
      }
      s.group.visible = true;

      // Face the player politely if standing right beside them
      if (distPlayer < 4.5) {
        const targetYaw = Math.atan2(px - s.x, pz - s.z);
        s.yaw = targetYaw;
        for (const leg of s.legs) leg.rotation.x = THREE.MathUtils.damp(leg.rotation.x, 0, 8, dt);
        for (const arm of s.arms) arm.rotation.x = THREE.MathUtils.damp(arm.rotation.x, 0, 8, dt);
      } else {
        s.timer -= dt;
        if (s.timer <= 0) {
          s.state = Math.random() < 0.55 ? 'stroll' : 'idle';
          s.timer = 2 + Math.random() * 3.5;
          if (s.state === 'stroll') {
            const distHome = Math.hypot(s.x - s.homeX, s.z - s.homeZ);
            if (distHome > 14) {
              s.yaw = Math.atan2(s.homeX - s.x, s.homeZ - s.z);
            } else {
              s.yaw += (Math.random() - 0.5) * 2.6;
            }
          }
        }

        if (s.state === 'stroll') {
          const speed = 1.65;
          const nx = s.x + Math.sin(s.yaw) * speed * dt;
          const nz = s.z + Math.cos(s.yaw) * speed * dt;
          const bx = Math.floor(nx);
          const bz = Math.floor(nz);
          const by = Math.floor(s.y);
          const frontSolid = BLOCK_REGISTRY[getBlock(bx, by, bz)]?.isSolid ?? false;
          const aboveClear = !(BLOCK_REGISTRY[getBlock(bx, by + 1, bz)]?.isSolid ?? false);
          const isWater = getBlock(bx, by - 1, bz) === BlockId.Water;

          if (!isWater) {
            if (frontSolid && aboveClear) {
              s.vy = 5.2;
              s.x = nx;
              s.z = nz;
            } else if (!frontSolid) {
              s.x = nx;
              s.z = nz;
            } else {
              s.yaw += Math.PI * 0.75;
            }
          } else {
            s.yaw += Math.PI * 0.7;
          }

          s.walkPhase += dt * 7.5;
          const swing = Math.sin(s.walkPhase) * 0.45;
          s.legs[0].rotation.x = swing;
          s.legs[1].rotation.x = -swing;
          s.arms[0].rotation.x = -swing * 0.7;
          s.arms[1].rotation.x = swing * 0.7;
        } else {
          for (const leg of s.legs) leg.rotation.x = THREE.MathUtils.damp(leg.rotation.x, 0, 8, dt);
          for (const arm of s.arms) arm.rotation.x = THREE.MathUtils.damp(arm.rotation.x, 0, 8, dt);
        }
      }

      // Gravity & ground snap (skip falling if host chunk isn't loaded yet)
      const groundProbe = getBlock(Math.floor(s.x), Math.floor(s.y - 1), Math.floor(s.z));
      const chunkLoaded = groundProbe !== BlockId.Air || getBlock(Math.floor(s.x), 0, Math.floor(s.z)) !== BlockId.Air;
      if (chunkLoaded) {
        s.vy -= 18 * dt;
        const nextY = s.y + s.vy * dt;
        const foot = getBlock(Math.floor(s.x), Math.floor(nextY - 0.05), Math.floor(s.z));
        if (BLOCK_REGISTRY[foot]?.isSolid && s.vy <= 0) {
          s.y = Math.floor(nextY - 0.05) + 1;
          s.vy = 0;
        } else {
          s.y = nextY;
        }
      }

      s.group.position.set(s.x, s.y, s.z);
      s.group.rotation.y = s.yaw;
    }
  }

  findTargetedSettler(eyePos: THREE.Vector3, dir: THREE.Vector3, maxDist: number): SettlerEntity | null {
    let best: SettlerEntity | null = null;
    let bestD = maxDist;
    for (const s of this.settlers.values()) {
      if (!s.group.visible) continue;
      const dx = s.x - eyePos.x;
      const dy = s.y + 1.0 - eyePos.y;
      const dz = s.z - eyePos.z;
      const proj = dx * dir.x + dy * dir.y + dz * dir.z;
      if (proj < 0 || proj > bestD) continue;
      const perpSq = dx * dx + dy * dy + dz * dz - proj * proj;
      if (perpSq < 0.42) {
        best = s;
        bestD = proj;
      }
    }
    return best;
  }

  clear() {
    for (const s of this.settlers.values()) {
      this.scene.remove(s.group);
      s.group.traverse((obj) => {
        if ((obj as THREE.Mesh).isMesh) {
          const m = obj as THREE.Mesh;
          m.geometry.dispose();
          if (Array.isArray(m.material)) m.material.forEach((mat) => mat.dispose());
          else m.material.dispose();
        }
      });
    }
    this.settlers.clear();
    this.loadedRegions.clear();
  }
}
