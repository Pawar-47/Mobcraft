import * as THREE from 'three';
import { BLOCK_REGISTRY, BlockId, ItemId } from '../engine/registries.ts';

interface CragStalker {
  id: number;
  x: number;
  y: number;
  z: number;
  vy: number;
  vx: number;
  vz: number;
  yaw: number;
  hp: number;
  windup: number;
  hitFlash: number;
  walkPhase: number;
  group: THREE.Group;
  legs: THREE.Mesh[];
  arms: THREE.Mesh[];
  eyeMat: THREE.MeshStandardMaterial;
}

function buildStalkerMesh(): {
  group: THREE.Group;
  legs: THREE.Mesh[];
  arms: THREE.Mesh[];
  eyeMat: THREE.MeshStandardMaterial;
} {
  const group = new THREE.Group();
  const bodyMat = new THREE.MeshStandardMaterial({ color: 0x262933, roughness: 0.78, metalness: 0.22 });
  const crestMat = new THREE.MeshStandardMaterial({ color: 0x454c5e, roughness: 0.5, metalness: 0.35 });
  const eyeMat = new THREE.MeshStandardMaterial({
    color: 0xff6b2c,
    emissive: 0xff4500,
    emissiveIntensity: 1.4,
    roughness: 0.2,
  });

  const legGeo = new THREE.BoxGeometry(0.18, 0.72, 0.18);
  const legL = new THREE.Mesh(legGeo, bodyMat);
  legL.position.set(-0.14, 0.36, 0);
  const legR = new THREE.Mesh(legGeo, bodyMat);
  legR.position.set(0.14, 0.36, 0);
  group.add(legL, legR);

  const torso = new THREE.Mesh(new THREE.BoxGeometry(0.52, 0.74, 0.3), bodyMat);
  torso.position.set(0, 1.08, 0);
  torso.castShadow = true;
  group.add(torso);

  const armGeo = new THREE.BoxGeometry(0.16, 0.68, 0.16);
  const armL = new THREE.Mesh(armGeo, crestMat);
  armL.position.set(-0.36, 1.08, 0.12);
  armL.rotation.x = -0.7;
  const armR = new THREE.Mesh(armGeo, crestMat);
  armR.position.set(0.36, 1.08, 0.12);
  armR.rotation.x = -0.7;
  group.add(armL, armR);

  const head = new THREE.Mesh(new THREE.BoxGeometry(0.42, 0.4, 0.42), bodyMat);
  head.position.set(0, 1.66, 0);
  head.castShadow = true;
  group.add(head);

  const eyeL = new THREE.Mesh(new THREE.BoxGeometry(0.08, 0.06, 0.05), eyeMat);
  eyeL.position.set(-0.1, 1.68, 0.21);
  const eyeR = eyeL.clone();
  eyeR.position.x = 0.1;
  group.add(eyeL, eyeR);

  return { group, legs: [legL, legR], arms: [armL, armR], eyeMat };
}

export class HostileManager {
  private readonly scene: THREE.Scene;
  private readonly stalkers: CragStalker[] = [];
  private nextId = 1;
  private spawnTimer = 2.0;

  constructor(scene: THREE.Scene) {
    this.scene = scene;
  }

  update(
    dt: number,
    px: number,
    py: number,
    pz: number,
    isNight: boolean,
    isSurvival: boolean,
    getBlock: (x: number, y: number, z: number) => BlockId,
    onDamagePlayer: (amount: number) => void,
  ) {
    this.spawnTimer -= dt;
    const allowHostiles = isSurvival && (isNight || py < 26);
    if (allowHostiles && this.stalkers.length < 4 && this.spawnTimer <= 0) {
      this.spawnTimer = 3.5;
      this.trySpawn(px, py, pz, getBlock);
    }

    for (let i = this.stalkers.length - 1; i >= 0; i--) {
      const m = this.stalkers[i];
      const dist = Math.hypot(m.x - px, m.z - pz);

      // Despawn in daylight surface or if far away
      if (dist > 46 || (!isNight && m.y > 30 && dist > 20)) {
        this.disposeOne(m);
        this.stalkers.splice(i, 1);
        continue;
      }

      if (m.hitFlash > 0) {
        m.hitFlash -= dt;
        m.eyeMat.emissiveIntensity = 3.0;
      } else {
        m.eyeMat.emissiveIntensity = m.windup > 0 ? 2.8 : 1.3;
      }

      // Knockback decay
      m.x += m.vx * dt;
      m.z += m.vz * dt;
      m.vx *= Math.exp(-8 * dt);
      m.vz *= Math.exp(-8 * dt);

      const dirX = px - m.x;
      const dirZ = pz - m.z;
      m.yaw = Math.atan2(dirX, dirZ);

      if (isSurvival && dist < 20 && dist > 1.55) {
        const speed = 2.95;
        const nx = m.x + Math.sin(m.yaw) * speed * dt;
        const nz = m.z + Math.cos(m.yaw) * speed * dt;
        const bx = Math.floor(nx);
        const bz = Math.floor(nz);
        const by = Math.floor(m.y);
        const frontSolid = BLOCK_REGISTRY[getBlock(bx, by, bz)]?.isSolid ?? false;
        const aboveClear = !(BLOCK_REGISTRY[getBlock(bx, by + 1, bz)]?.isSolid ?? false);
        if (frontSolid && aboveClear) {
          m.vy = 5.8;
          m.x = nx;
          m.z = nz;
        } else if (!frontSolid) {
          m.x = nx;
          m.z = nz;
        }
        m.walkPhase += dt * 10;
        const swing = Math.sin(m.walkPhase) * 0.55;
        m.legs[0].rotation.x = swing;
        m.legs[1].rotation.x = -swing;
      }

      // Telegraph windup + melee hit
      if (isSurvival && dist <= 1.85 && Math.abs(m.y - py) < 1.8) {
        m.windup += dt;
        m.arms[0].rotation.x = -1.4;
        m.arms[1].rotation.x = -1.4;
        if (m.windup >= 0.75) {
          m.windup = 0;
          onDamagePlayer(3);
        }
      } else {
        m.windup = Math.max(0, m.windup - dt);
        m.arms[0].rotation.x = -0.7;
        m.arms[1].rotation.x = -0.7;
      }

      // Gravity
      m.vy -= 18 * dt;
      const nextY = m.y + m.vy * dt;
      const foot = getBlock(Math.floor(m.x), Math.floor(nextY - 0.05), Math.floor(m.z));
      if (BLOCK_REGISTRY[foot]?.isSolid && m.vy <= 0) {
        m.y = Math.floor(nextY - 0.05) + 1;
        m.vy = 0;
      } else {
        m.y = nextY;
      }

      m.group.position.set(m.x, m.y, m.z);
      m.group.rotation.y = m.yaw;
    }
  }

  tryAttack(
    eyePos: THREE.Vector3,
    dir: THREE.Vector3,
    damage: number,
  ): { hit: boolean; killed: boolean; dropItem?: ItemId; dropCount?: number } {
    for (let i = 0; i < this.stalkers.length; i++) {
      const m = this.stalkers[i];
      const dx = m.x - eyePos.x;
      const dy = m.y + 1.0 - eyePos.y;
      const dz = m.z - eyePos.z;
      const proj = dx * dir.x + dy * dir.y + dz * dir.z;
      if (proj < 0 || proj > 4.2) continue;
      const perpSq = dx * dx + dy * dy + dz * dz - proj * proj;
      if (perpSq < 0.55) {
        m.hp -= damage;
        m.hitFlash = 0.25;
        m.vx = dir.x * 7.5;
        m.vz = dir.z * 7.5;
        m.vy = 3.2;
        if (m.hp <= 0) {
          this.disposeOne(m);
          this.stalkers.splice(i, 1);
          const rare = Math.random() < 0.35;
          return {
            hit: true,
            killed: true,
            dropItem: rare ? ItemId.AetheriteCrystal : ItemId.Coal,
            dropCount: rare ? 1 : 2,
          };
        }
        return { hit: true, killed: false };
      }
    }
    return { hit: false, killed: false };
  }

  private trySpawn(px: number, py: number, pz: number, getBlock: (x: number, y: number, z: number) => BlockId) {
    const ang = Math.random() * Math.PI * 2;
    const rad = 14 + Math.random() * 14;
    const sx = Math.floor(px + Math.cos(ang) * rad) + 0.5;
    const sz = Math.floor(pz + Math.sin(ang) * rad) + 0.5;

    for (let y = Math.min(92, Math.floor(py) + 12); y >= Math.max(0, Math.floor(py) - 12); y--) {
      const b = getBlock(Math.floor(sx), y, Math.floor(sz));
      const a1 = getBlock(Math.floor(sx), y + 1, Math.floor(sz));
      const a2 = getBlock(Math.floor(sx), y + 2, Math.floor(sz));
      if (BLOCK_REGISTRY[b]?.isSolid && a1 === BlockId.Air && a2 === BlockId.Air) {
        const { group, legs, arms, eyeMat } = buildStalkerMesh();
        group.position.set(sx, y + 1, sz);
        this.scene.add(group);
        this.stalkers.push({
          id: this.nextId++,
          x: sx, y: y + 1, z: sz,
          vy: 0, vx: 0, vz: 0,
          yaw: Math.random() * Math.PI * 2,
          hp: 14, windup: 0, hitFlash: 0, walkPhase: 0,
          group, legs, arms, eyeMat,
        });
        return;
      }
    }
  }

  private disposeOne(m: CragStalker) {
    this.scene.remove(m.group);
    m.group.traverse((obj) => {
      if ((obj as THREE.Mesh).isMesh) {
        const mesh = obj as THREE.Mesh;
        mesh.geometry.dispose();
        if (Array.isArray(mesh.material)) mesh.material.forEach((mt) => mt.dispose());
        else mesh.material.dispose();
      }
    });
  }

  clear() {
    for (const m of this.stalkers) this.disposeOne(m);
    this.stalkers.length = 0;
  }
}
