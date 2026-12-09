import * as THREE from 'three';
import { BLOCK_REGISTRY, BlockId } from '../engine/registries.ts';

export type CreatureSpecies = 'stag' | 'sheep' | 'boar';

interface CreatureInstance {
  group: THREE.Group;
  legs: THREE.Mesh[];
  head: THREE.Group;
  species: CreatureSpecies;
  x: number;
  y: number;
  z: number;
  vy: number;
  yaw: number;
  state: 'wander' | 'graze' | 'flee';
  timer: number;
  walkPhase: number;
}

function buildCreatureMesh(species: CreatureSpecies): {
  group: THREE.Group;
  legs: THREE.Mesh[];
  head: THREE.Group;
} {
  const group = new THREE.Group();
  const coatHex = species === 'sheep' ? 0xf2efe6 : species === 'stag' ? 0x9c6840 : 0x5c4438;
  const accentHex = species === 'sheep' ? 0x3b3530 : species === 'stag' ? 0xd9c2a3 : 0x2f2521;

  const coatMat = new THREE.MeshStandardMaterial({ color: coatHex, roughness: 0.88, metalness: 0.0 });
  const accentMat = new THREE.MeshStandardMaterial({ color: accentHex, roughness: 0.45, metalness: 0.1 });
  const eyeMat = new THREE.MeshStandardMaterial({ color: 0x16181c, roughness: 0.2, metalness: 0.1 });

  // Torso (primary silhouette)
  const torsoGeo = new THREE.BoxGeometry(species === 'sheep' ? 0.62 : 0.52, 0.48, 0.92);
  const torso = new THREE.Mesh(torsoGeo, coatMat);
  torso.position.set(0, 0.62, 0);
  torso.castShadow = true;
  group.add(torso);

  // Tail accent
  const tail = new THREE.Mesh(new THREE.BoxGeometry(0.16, 0.16, 0.16), accentMat);
  tail.position.set(0, 0.72, -0.5);
  group.add(tail);

  // 4 articulated legs anchored to bottom-center Y=0
  const legGeo = new THREE.BoxGeometry(0.15, 0.42, 0.15);
  const legPositions: Array<[number, number]> = [
    [-0.18, 0.3],
    [0.18, 0.3],
    [-0.18, -0.3],
    [0.18, -0.3],
  ];
  const legs: THREE.Mesh[] = [];
  for (const [lx, lz] of legPositions) {
    const leg = new THREE.Mesh(legGeo, accentMat);
    leg.position.set(lx, 0.21, lz);
    leg.castShadow = true;
    group.add(leg);
    legs.push(leg);
  }

  // Head group (secondary silhouette + eyes + species horns/antlers)
  const head = new THREE.Group();
  head.position.set(0, species === 'stag' ? 0.94 : 0.72, 0.5);

  const skull = new THREE.Mesh(new THREE.BoxGeometry(0.34, 0.32, 0.38), species === 'sheep' ? accentMat : coatMat);
  skull.castShadow = true;
  head.add(skull);

  const snout = new THREE.Mesh(new THREE.BoxGeometry(0.22, 0.16, 0.14), accentMat);
  snout.position.set(0, -0.05, 0.22);
  head.add(snout);

  const eyeL = new THREE.Mesh(new THREE.BoxGeometry(0.06, 0.06, 0.06), eyeMat);
  eyeL.position.set(-0.16, 0.05, 0.11);
  const eyeR = eyeL.clone();
  eyeR.position.x = 0.16;
  head.add(eyeL, eyeR);

  if (species === 'stag') {
    const antlerMat = new THREE.MeshStandardMaterial({ color: 0xe4d5b7, roughness: 0.5, metalness: 0.05 });
    const leftAntler = new THREE.Mesh(new THREE.BoxGeometry(0.06, 0.38, 0.06), antlerMat);
    leftAntler.position.set(-0.12, 0.32, -0.02);
    leftAntler.rotation.z = 0.25;
    const rightAntler = leftAntler.clone();
    rightAntler.position.x = 0.12;
    rightAntler.rotation.z = -0.25;
    head.add(leftAntler, rightAntler);
  }

  group.add(head);
  return { group, legs, head };
}

/**
 * Manages active procedural wildlife within the simulation ring around the player.
 */
export class WildlifeManager {
  private readonly scene: THREE.Scene;
  private readonly creatures: CreatureInstance[] = [];
  private readonly maxCount = 12;
  private spawnCooldown = 1.0;

  constructor(scene: THREE.Scene) {
    this.scene = scene;
  }

  update(
    dt: number,
    px: number,
    py: number,
    pz: number,
    getBlock: (x: number, y: number, z: number) => BlockId,
  ) {
    this.spawnCooldown -= dt;
    if (this.creatures.length < this.maxCount && this.spawnCooldown <= 0) {
      this.spawnCooldown = 1.4;
      this.trySpawnNear(px, pz, getBlock);
    }

    for (let i = this.creatures.length - 1; i >= 0; i--) {
      const c = this.creatures[i];
      const dist = Math.hypot(c.x - px, c.z - pz);
      if (dist > 54) {
        this.disposeCreature(c);
        this.creatures.splice(i, 1);
        continue;
      }

      // Simplified distance culling beyond 36m
      if (dist > 36) continue;

      c.timer -= dt;
      if (dist < 4.5) {
        c.state = 'flee';
        c.yaw = Math.atan2(c.x - px, c.z - pz);
        c.timer = 2.0;
      } else if (c.timer <= 0) {
        c.state = Math.random() < 0.45 ? 'graze' : 'wander';
        c.timer = 2.2 + Math.random() * 3.5;
        if (c.state === 'wander') {
          c.yaw += (Math.random() - 0.5) * 2.4;
        }
      }

      const speed = c.state === 'flee' ? 4.4 : c.state === 'wander' ? 1.55 : 0;
      if (speed > 0) {
        const nx = c.x + Math.sin(c.yaw) * speed * dt;
        const nz = c.z + Math.cos(c.yaw) * speed * dt;
        const bx = Math.floor(nx);
        const bz = Math.floor(nz);
        const by = Math.floor(c.y);

        const frontSolid = BLOCK_REGISTRY[getBlock(bx, by, bz)]?.isSolid ?? false;
        const aboveClear = !(BLOCK_REGISTRY[getBlock(bx, by + 1, bz)]?.isSolid ?? false);
        const waterCheck = getBlock(bx, by - 1, bz) === BlockId.Water;

        if (!waterCheck) {
          if (frontSolid && aboveClear) {
            c.vy = 5.4; // Hop up 1-block ledge
            c.x = nx;
            c.z = nz;
          } else if (!frontSolid) {
            c.x = nx;
            c.z = nz;
          } else {
            c.yaw += Math.PI * 0.7;
          }
        } else {
          c.yaw += Math.PI * 0.6;
        }

        c.walkPhase += dt * (c.state === 'flee' ? 14 : 7);
        const swing = Math.sin(c.walkPhase) * 0.48;
        c.legs[0].rotation.x = swing;
        c.legs[1].rotation.x = -swing;
        c.legs[2].rotation.x = -swing;
        c.legs[3].rotation.x = swing;
        c.head.rotation.x = 0;
      } else {
        for (const leg of c.legs) leg.rotation.x = THREE.MathUtils.damp(leg.rotation.x, 0, 8, dt);
        c.head.rotation.x = THREE.MathUtils.damp(c.head.rotation.x, 0.38, 6, dt);
      }

      // Vertical gravity + ground snapping
      c.vy -= 18 * dt;
      const nextY = c.y + c.vy * dt;
      const footBlock = getBlock(Math.floor(c.x), Math.floor(nextY - 0.05), Math.floor(c.z));
      if (BLOCK_REGISTRY[footBlock]?.isSolid && c.vy <= 0) {
        c.y = Math.floor(nextY - 0.05) + 1;
        c.vy = 0;
      } else {
        c.y = nextY;
      }

      if (c.y < -20 || Math.abs(c.y - py) > 36) {
        this.disposeCreature(c);
        this.creatures.splice(i, 1);
        continue;
      }

      c.group.position.set(c.x, c.y, c.z);
      c.group.rotation.y = c.yaw;
    }
  }

  private trySpawnNear(px: number, pz: number, getBlock: (x: number, y: number, z: number) => BlockId) {
    const angle = Math.random() * Math.PI * 2;
    const radius = 14 + Math.random() * 22;
    const sx = Math.floor(px + Math.cos(angle) * radius) + 0.5;
    const sz = Math.floor(pz + Math.sin(angle) * radius) + 0.5;

    for (let y = 96; y >= 32; y--) {
      const b = getBlock(Math.floor(sx), y, Math.floor(sz));
      const above = getBlock(Math.floor(sx), y + 1, Math.floor(sz));
      if ((b === BlockId.MeadowTurf || b === BlockId.Snowpack) && above === BlockId.Air) {
        const species: CreatureSpecies =
          b === BlockId.Snowpack ? 'sheep' : Math.random() < 0.45 ? 'stag' : Math.random() < 0.5 ? 'sheep' : 'boar';
        const { group, legs, head } = buildCreatureMesh(species);
        group.position.set(sx, y + 1, sz);
        this.scene.add(group);
        this.creatures.push({
          group, legs, head, species,
          x: sx, y: y + 1, z: sz, vy: 0,
          yaw: Math.random() * Math.PI * 2,
          state: 'wander',
          timer: 2 + Math.random() * 3,
          walkPhase: 0,
        });
        return;
      }
    }
  }

  private disposeCreature(c: CreatureInstance) {
    this.scene.remove(c.group);
    c.group.traverse((obj) => {
      if ((obj as THREE.Mesh).isMesh) {
        const mesh = obj as THREE.Mesh;
        mesh.geometry.dispose();
        if (Array.isArray(mesh.material)) mesh.material.forEach((m) => m.dispose());
        else mesh.material.dispose();
      }
    });
  }

  dispose() {
    for (const c of this.creatures) this.disposeCreature(c);
    this.creatures.length = 0;
  }
}
