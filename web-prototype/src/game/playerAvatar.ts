import * as THREE from 'three';
import { ITEM_REGISTRY, ItemId } from '../engine/registries.ts';

/**
 * First-Person Held Viewmodel (arm + held 3D block or crafted tool) attached to the camera,
 * plus Third-Person Composite Explorer Avatar shown when cycling camera angles (F5).
 */
export class PlayerVisuals {
  readonly viewModelGroup: THREE.Group;
  private readonly armMesh: THREE.Mesh;
  private readonly heldBlockMesh: THREE.Mesh;
  private readonly heldToolGroup: THREE.Group;
  private readonly toolHeadMesh: THREE.Mesh;
  private readonly toolHeadMat: THREE.MeshStandardMaterial;
  private readonly heldBlockMat: THREE.MeshStandardMaterial;

  readonly avatarGroup: THREE.Group;
  private readonly avatarHead: THREE.Group;
  private readonly avatarLegL: THREE.Mesh;
  private readonly avatarLegR: THREE.Mesh;
  private readonly avatarArmL: THREE.Mesh;
  private readonly avatarArmR: THREE.Mesh;

  private swingTimer = 0;
  private walkPhase = 0;
  private lastItemId: ItemId | null = null;

  constructor(scene: THREE.Scene, camera: THREE.PerspectiveCamera) {
    // 1. First-person Viewmodel attached to camera
    this.viewModelGroup = new THREE.Group();
    this.viewModelGroup.position.set(0.42, -0.34, -0.58);

    const sleeveMat = new THREE.MeshStandardMaterial({ color: 0x295f6b, roughness: 0.8, metalness: 0.05 });
    const skinMat = new THREE.MeshStandardMaterial({ color: 0xd9a882, roughness: 0.72, metalness: 0.0 });

    this.armMesh = new THREE.Mesh(new THREE.BoxGeometry(0.14, 0.42, 0.14), skinMat);
    this.armMesh.position.set(0.08, -0.05, 0.08);
    this.armMesh.rotation.set(-0.55, -0.25, 0.2);
    this.viewModelGroup.add(this.armMesh);

    const cuff = new THREE.Mesh(new THREE.BoxGeometry(0.16, 0.16, 0.16), sleeveMat);
    cuff.position.set(0, -0.14, 0);
    this.armMesh.add(cuff);

    this.heldBlockMat = new THREE.MeshStandardMaterial({ color: 0x8b9198, roughness: 0.85, metalness: 0.05 });
    this.heldBlockMesh = new THREE.Mesh(new THREE.BoxGeometry(0.24, 0.24, 0.24), this.heldBlockMat);
    this.heldBlockMesh.position.set(0.0, 0.04, -0.08);
    this.heldBlockMesh.rotation.set(0.15, 0.55, 0);
    this.heldBlockMesh.visible = false;
    this.viewModelGroup.add(this.heldBlockMesh);

    this.heldToolGroup = new THREE.Group();
    this.heldToolGroup.position.set(0.02, 0.06, -0.12);
    this.heldToolGroup.rotation.set(-0.35, 0.15, 0.15);
    const handle = new THREE.Mesh(
      new THREE.BoxGeometry(0.045, 0.36, 0.045),
      new THREE.MeshStandardMaterial({ color: 0x7a5230, roughness: 0.82 }),
    );
    this.toolHeadMat = new THREE.MeshStandardMaterial({ color: 0x9ba4ad, roughness: 0.38, metalness: 0.45 });
    this.toolHeadMesh = new THREE.Mesh(new THREE.BoxGeometry(0.24, 0.07, 0.06), this.toolHeadMat);
    this.toolHeadMesh.position.set(0, 0.16, 0);
    this.heldToolGroup.add(handle, this.toolHeadMesh);
    this.heldToolGroup.visible = false;
    this.viewModelGroup.add(this.heldToolGroup);

    camera.add(this.viewModelGroup);
    scene.add(camera);

    // 2. Third-Person Explorer Avatar (Composite 9-part voxel character)
    this.avatarGroup = new THREE.Group();
    const tunicMat = new THREE.MeshStandardMaterial({ color: 0x295f6b, roughness: 0.82, metalness: 0.05 });
    const trouserMat = new THREE.MeshStandardMaterial({ color: 0x3b4454, roughness: 0.88, metalness: 0.05 });
    const packMat = new THREE.MeshStandardMaterial({ color: 0x875c36, roughness: 0.82, metalness: 0.1 });
    const visorMat = new THREE.MeshStandardMaterial({ color: 0x38e8d6, roughness: 0.2, metalness: 0.3, emissive: 0x165e59 });

    const legGeo = new THREE.BoxGeometry(0.2, 0.68, 0.2);
    this.avatarLegL = new THREE.Mesh(legGeo, trouserMat);
    this.avatarLegL.position.set(-0.11, 0.34, 0);
    this.avatarLegL.castShadow = true;
    this.avatarLegR = new THREE.Mesh(legGeo, trouserMat);
    this.avatarLegR.position.set(0.11, 0.34, 0);
    this.avatarLegR.castShadow = true;
    this.avatarGroup.add(this.avatarLegL, this.avatarLegR);

    const torso = new THREE.Mesh(new THREE.BoxGeometry(0.46, 0.64, 0.26), tunicMat);
    torso.position.set(0, 1.0, 0);
    torso.castShadow = true;
    this.avatarGroup.add(torso);

    const pack = new THREE.Mesh(new THREE.BoxGeometry(0.36, 0.44, 0.16), packMat);
    pack.position.set(0, 1.02, 0.2);
    pack.castShadow = true;
    this.avatarGroup.add(pack);

    const armGeo = new THREE.BoxGeometry(0.16, 0.6, 0.16);
    this.avatarArmL = new THREE.Mesh(armGeo, tunicMat);
    this.avatarArmL.position.set(-0.32, 1.0, 0);
    this.avatarArmL.castShadow = true;
    this.avatarArmR = new THREE.Mesh(armGeo, tunicMat);
    this.avatarArmR.position.set(0.32, 1.0, 0);
    this.avatarArmR.castShadow = true;
    this.avatarGroup.add(this.avatarArmL, this.avatarArmR);

    this.avatarHead = new THREE.Group();
    this.avatarHead.position.set(0, 1.52, 0);
    const skull = new THREE.Mesh(new THREE.BoxGeometry(0.4, 0.4, 0.4), skinMat);
    skull.castShadow = true;
    const cap = new THREE.Mesh(new THREE.BoxGeometry(0.42, 0.14, 0.42), packMat);
    cap.position.set(0, 0.16, 0);
    const goggles = new THREE.Mesh(new THREE.BoxGeometry(0.36, 0.1, 0.06), visorMat);
    goggles.position.set(0, 0.05, -0.2);
    this.avatarHead.add(skull, cap, goggles);
    this.avatarGroup.add(this.avatarHead);

    this.avatarGroup.visible = false;
    scene.add(this.avatarGroup);
  }

  triggerSwing() {
    this.swingTimer = 0.24;
  }

  setHeldItem(itemId: ItemId | null) {
    if (itemId === this.lastItemId) return;
    this.lastItemId = itemId;

    if (!itemId) {
      this.armMesh.visible = true;
      this.heldBlockMesh.visible = false;
      this.heldToolGroup.visible = false;
      return;
    }

    const def = ITEM_REGISTRY[itemId];
    if (!def) return;

    if (def.category === 'tool') {
      this.armMesh.visible = false;
      this.heldBlockMesh.visible = false;
      this.heldToolGroup.visible = true;
      this.toolHeadMat.color.set(def.color);
      this.toolHeadMesh.scale.set(def.toolKind === 'sword' ? 0.45 : 1, def.toolKind === 'sword' ? 3.2 : 1, 1);
      this.toolHeadMesh.position.set(0, def.toolKind === 'sword' ? 0.2 : 0.16, 0);
    } else {
      this.armMesh.visible = false;
      this.heldToolGroup.visible = false;
      this.heldBlockMesh.visible = true;
      this.heldBlockMat.color.set(def.color);
    }
  }

  update(
    dt: number,
    isFirstPerson: boolean,
    px: number,
    py: number,
    pz: number,
    yaw: number,
    pitch: number,
    horizSpeed: number,
    onGround: boolean,
  ) {
    if (this.swingTimer > 0) this.swingTimer = Math.max(0, this.swingTimer - dt);
    const swing = Math.sin((this.swingTimer / 0.24) * Math.PI);

    if (horizSpeed > 0.3 && onGround) {
      this.walkPhase += dt * Math.min(13, horizSpeed * 1.9);
    } else {
      this.walkPhase = THREE.MathUtils.damp(this.walkPhase, 0, 6, dt);
    }

    const bobX = Math.cos(this.walkPhase) * (horizSpeed > 0.3 && onGround ? 0.018 : 0);
    const bobY = Math.abs(Math.sin(this.walkPhase)) * (horizSpeed > 0.3 && onGround ? 0.022 : 0);

    this.viewModelGroup.visible = isFirstPerson;
    this.viewModelGroup.position.set(0.42 + bobX, -0.34 - bobY - swing * 0.08, -0.58 - swing * 0.14);
    this.viewModelGroup.rotation.set(-swing * 0.65, swing * 0.25, swing * 0.35);

    this.avatarGroup.visible = !isFirstPerson;
    if (!isFirstPerson) {
      this.avatarGroup.position.set(px, py, pz);
      this.avatarGroup.rotation.y = yaw;
      this.avatarHead.rotation.x = pitch * 0.75;
      const legSwing = horizSpeed > 0.3 ? Math.sin(this.walkPhase) * 0.55 : 0;
      this.avatarLegL.rotation.x = legSwing;
      this.avatarLegR.rotation.x = -legSwing;
      this.avatarArmL.rotation.x = -legSwing * 0.7;
      this.avatarArmR.rotation.x = legSwing * 0.7 + swing * 0.9;
    }
  }

  dispose(scene: THREE.Scene, camera: THREE.PerspectiveCamera) {
    camera.remove(this.viewModelGroup);
    scene.remove(this.avatarGroup);
    const clean = (root: THREE.Object3D) => {
      root.traverse((obj) => {
        if ((obj as THREE.Mesh).isMesh) {
          const m = obj as THREE.Mesh;
          m.geometry.dispose();
          if (Array.isArray(m.material)) m.material.forEach((mt) => mt.dispose());
          else m.material.dispose();
        }
      });
    };
    clean(this.viewModelGroup);
    clean(this.avatarGroup);
  }
}
