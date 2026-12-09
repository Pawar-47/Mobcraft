import * as THREE from 'three';
import { RoomEnvironment } from 'three/addons/environments/RoomEnvironment.js';
import type { SubChunkMeshBuffers } from '../engine/mesher.ts';
import {
  BIOME_REGISTRY,
  BiomeId,
  BLOCK_REGISTRY,
  BlockId,
  ITEM_REGISTRY,
  ItemId,
  ToolTier,
} from '../engine/registries.ts';
import {
  SETTLEMENT_GRID_CHUNKS,
  type SettlerProfession,
} from '../engine/settlements.ts';
import {
  CHUNK_SIZE,
  columnKey,
  SEA_LEVEL,
  type VoxelEdit,
  WORLD_HEIGHT,
  WORLD_MAX_Y,
  WORLD_MIN_Y,
  WorldGenerator,
  worldToChunk,
  worldToLocal,
} from '../engine/worldGen.ts';
import type { WorkerInboundMsg, WorkerOutboundMsg } from '../engine/worldWorker.ts';
import { createProceduralAtlas } from './atlas.ts';
import { soundEngine } from './audio.ts';
import { HostileManager } from './hostiles.ts';
import { PlayerVisuals } from './playerAvatar.ts';
import { castVoxelRay, type VoxelHit } from './raycast.ts';
import { type SettlerEntity, SettlerManager } from './settlers.ts';
import { WildlifeManager } from './wildlife.ts';

export type GraphicsTier = 'low' | 'mid' | 'high';
export type GameMode = 'survival' | 'creative';
export type CameraMode = '1p' | '3p_back' | '3p_front';

export interface InventorySlot {
  itemId: ItemId;
  count: number;
  durability?: number;
}

export interface HudSnapshot {
  x: number;
  y: number;
  z: number;
  biomeName: string;
  biomeMood: string;
  timeOfDayLabel: string;
  health: number;
  hunger: number;
  targetName: string | null;
  targetProgress: number;
  targetedSettler: { name: string; profession: SettlerProfession } | null;
  nearestSettlement: { dist: number; bearing: string } | null;
  cameraMode: CameraMode;
  crouching: boolean;
  fps: number;
  loadedChunks: number;
  dirtyChunksCount: number;
  isUnderwater: boolean;
  isDead: boolean;
}

export interface EngineCallbacks {
  onHudUpdate: (hud: HudSnapshot) => void;
  onInventoryChange: (slots: Array<InventorySlot | null>, selectedIdx: number) => void;
  onDirtyEdit: (cx: number, cz: number, edit: VoxelEdit) => void;
  onAtlasReady: (dataUrl: string) => void;
  onPointerLockChange: (locked: boolean) => void;
  onToggleInventory: () => void;
  onPauseRequest: () => void;
  onInteractSettler: (settler: { name: string; profession: SettlerProfession }) => void;
}

interface ColumnRuntime {
  cx: number;
  cz: number;
  voxels: Uint8Array;
  biomes: Uint8Array;
  group: THREE.Group;
  meshes: THREE.Mesh[];
}

interface ParticlePiece {
  active: boolean;
  x: number; y: number; z: number;
  vx: number; vy: number; vz: number;
  life: number;
  color: THREE.Color;
}

const _vec3 = new THREE.Vector3();
const _eyeVec = new THREE.Vector3();
const _mat4 = new THREE.Matrix4();
const _quat = new THREE.Quaternion();
const _scale = new THREE.Vector3();

const SKY_DAY = new THREE.Color(0x88c8f5);
const SKY_DUSK = new THREE.Color(0xe68c5a);
const SKY_NIGHT = new THREE.Color(0x0c1324);
const SKY_UNDERWATER = new THREE.Color(0x164a70);

const BASE_FOV = 70;
const SPRINT_FOV = 77;
const STAND_EYE_HEIGHT = 1.62;
const CROUCH_EYE_HEIGHT = 1.28;

export class VoxelEngine {
  private readonly container: HTMLElement;
  private readonly callbacks: EngineCallbacks;
  private readonly renderer: THREE.WebGLRenderer;
  private readonly scene: THREE.Scene;
  private readonly camera: THREE.PerspectiveCamera;
  private readonly isSoftwareGl: boolean;

  private readonly sunLight: THREE.DirectionalLight;
  private readonly hemiLight: THREE.HemisphereLight;
  private readonly opaqueMat: THREE.MeshStandardMaterial;
  private readonly waterMat: THREE.MeshStandardMaterial;
  private readonly atlasTexture: THREE.CanvasTexture;

  private readonly highlightMesh: THREE.LineSegments;
  private readonly wildlife: WildlifeManager;
  private readonly settlers: SettlerManager;
  private readonly hostiles: HostileManager;
  private readonly playerVisuals: PlayerVisuals;

  // Pooled break-particle InstancedMesh
  private readonly particleMesh: THREE.InstancedMesh;
  private readonly particles: ParticlePiece[] = [];
  private readonly maxParticles = 96;

  private worker: Worker;
  private readonly columns = new Map<string, ColumnRuntime>();
  private readonly pendingMeshes = new Set<string>();
  private readonly uploadQueue: WorkerOutboundMsg[] = [];
  private deltaEdits = new Map<string, VoxelEdit[]>();

  private seed: string | number = 'TERRA-409';
  private localGen: WorldGenerator;

  // Simulation state
  private running = true;
  private playActive = false; // false = live title camera pan
  private paused = false;
  private mode: GameMode = 'survival';
  private graphicsTier: GraphicsTier = 'mid';
  private renderRadius = 5;

  // Player & camera state
  public playerPos = new THREE.Vector3(8, 60, 8);
  private playerVel = new THREE.Vector3(0, 0, 0);
  private yaw = 0;
  private pitch = -0.15;
  private onGround = false;
  private coyoteTimer = 0;
  private jumpBuffer = 0;
  private stepDist = 0;
  private walkBobPhase = 0;
  private currentEyeHeight = STAND_EYE_HEIGHT;
  private fallPeakY = 60;
  private cameraMode: CameraMode = '1p';
  private touchCrouch = false;
  private isCrouching = false;

  // Survival & interaction state
  public health = 20;
  public hunger = 20;
  private hungerTick = 0;
  private isDead = false;
  private timeOfDay = 0.34; // 0..1 (0.25 dawn, 0.5 noon, 0.75 dusk)
  private currentTarget: VoxelHit | null = null;
  private currentSettlerTarget: SettlerEntity | null = null;
  private miningProgress = 0;
  private miningHitSoundTimer = 0;
  private placeCooldown = 0;
  private attackCooldown = 0;

  // Inventory (27 total: 0..8 hotbar, 9..26 backpack)
  public inventory: Array<InventorySlot | null> = new Array(27).fill(null);
  public selectedHotbar = 0;

  // Inputs
  private readonly heldKeys = new Set<string>();
  private touchMoveX = 0;
  private touchMoveY = 0;
  private touchMineHeld = false;
  private miningMouseHeld = false;

  // Loop & timing
  private frameId = 0;
  private lastTime = performance.now();
  private hudTimer = 0;
  private fpsAccum = 0;
  private fpsFrames = 0;
  private lastFps = 60;
  private titleAngle = 0;

  constructor(container: HTMLElement, callbacks: EngineCallbacks) {
    this.container = container;
    this.callbacks = callbacks;
    this.localGen = new WorldGenerator(this.seed);

    this.isSoftwareGl = (() => {
      const gl = document.createElement('canvas').getContext('webgl2');
      if (!gl) return true;
      const ext = gl.getExtension('WEBGL_debug_renderer_info');
      const param = ext ? ext.UNMASKED_RENDERER_WEBGL : gl.RENDERER;
      const gpu = String(gl.getParameter(param));
      gl.getExtension('WEBGL_lose_context')?.loseContext();
      return /SwiftShader|llvmpipe|softpipe|Software|Basic Render/i.test(gpu);
    })();

    this.renderer = new THREE.WebGLRenderer({
      antialias: !this.isSoftwareGl,
      powerPreference: 'high-performance',
    });
    this.renderer.outputColorSpace = THREE.SRGBColorSpace;
    this.renderer.toneMapping = THREE.ACESFilmicToneMapping;
    this.renderer.toneMappingExposure = 1.08;
    this.renderer.setPixelRatio(this.isSoftwareGl ? 1 : Math.min(window.devicePixelRatio, 2));
    this.renderer.setSize(container.clientWidth || window.innerWidth, container.clientHeight || window.innerHeight);
    this.renderer.shadowMap.enabled = !this.isSoftwareGl;
    this.renderer.shadowMap.type = THREE.PCFSoftShadowMap;
    container.appendChild(this.renderer.domElement);

    this.scene = new THREE.Scene();
    this.scene.background = SKY_DAY.clone();
    this.scene.fog = new THREE.Fog(SKY_DAY.getHex(), 36, 92);

    const pmrem = new THREE.PMREMGenerator(this.renderer);
    this.scene.environment = pmrem.fromScene(new RoomEnvironment(), 0.04).texture;
    pmrem.dispose();

    this.camera = new THREE.PerspectiveCamera(
      BASE_FOV,
      (container.clientWidth || window.innerWidth) / (container.clientHeight || window.innerHeight),
      0.1,
      240,
    );

    // Warm Sun + Cool Hemisphere Fill
    this.hemiLight = new THREE.HemisphereLight(0xa8d8ff, 0x4b4238, 0.72);
    this.scene.add(this.hemiLight);

    this.sunLight = new THREE.DirectionalLight(0xfff1d6, 1.45);
    this.sunLight.castShadow = !this.isSoftwareGl;
    this.sunLight.shadow.mapSize.set(1024, 1024);
    const d = 44;
    this.sunLight.shadow.camera.left = -d;
    this.sunLight.shadow.camera.right = d;
    this.sunLight.shadow.camera.top = d;
    this.sunLight.shadow.camera.bottom = -d;
    this.sunLight.shadow.camera.near = 2;
    this.sunLight.shadow.camera.far = 160;
    this.sunLight.shadow.bias = -0.0005;
    this.sunLight.shadow.normalBias = 0.03;
    this.scene.add(this.sunLight);
    this.scene.add(this.sunLight.target);

    const atlas = createProceduralAtlas(this.renderer);
    this.atlasTexture = atlas.texture;
    callbacks.onAtlasReady(atlas.dataUrl);

    this.opaqueMat = new THREE.MeshStandardMaterial({
      map: this.atlasTexture,
      vertexColors: true,
      roughness: 0.88,
      metalness: 0.04,
      alphaTest: 0.4,
    });

    this.waterMat = new THREE.MeshStandardMaterial({
      map: this.atlasTexture,
      vertexColors: true,
      roughness: 0.14,
      metalness: 0.12,
      transparent: true,
      opacity: 0.76,
      depthWrite: false,
    });

    // Block target wireframe box
    const boxEdges = new THREE.EdgesGeometry(new THREE.BoxGeometry(1.004, 1.004, 1.004));
    this.highlightMesh = new THREE.LineSegments(
      boxEdges,
      new THREE.LineBasicMaterial({ color: 0xffffff, transparent: true, opacity: 0.85 }),
    );
    this.highlightMesh.visible = false;
    this.scene.add(this.highlightMesh);

    // Pooled particle burst InstancedMesh
    const pGeo = new THREE.BoxGeometry(0.16, 0.16, 0.16);
    const pMat = new THREE.MeshStandardMaterial({ roughness: 0.8, metalness: 0.0 });
    this.particleMesh = new THREE.InstancedMesh(pGeo, pMat, this.maxParticles);
    this.particleMesh.frustumCulled = false;
    for (let i = 0; i < this.maxParticles; i++) {
      this.particles.push({ active: false, x: 0, y: -999, z: 0, vx: 0, vy: 0, vz: 0, life: 0, color: new THREE.Color(1, 1, 1) });
      _mat4.makeScale(0, 0, 0);
      this.particleMesh.setMatrixAt(i, _mat4);
      this.particleMesh.setColorAt(i, this.particles[i].color);
    }
    this.particleMesh.instanceMatrix.needsUpdate = true;
    this.scene.add(this.particleMesh);

    this.wildlife = new WildlifeManager(this.scene);
    this.settlers = new SettlerManager(this.scene);
    this.hostiles = new HostileManager(this.scene);
    this.playerVisuals = new PlayerVisuals(this.scene, this.camera);

    // Spawn worker
    this.worker = new Worker(new URL('../engine/worldWorker.ts', import.meta.url), { type: 'module' });
    this.worker.onmessage = (ev: MessageEvent<WorkerOutboundMsg>) => {
      if (ev.data.type === 'columnMeshed') {
        this.pendingMeshes.delete(columnKey(ev.data.cx, ev.data.cz));
        this.uploadQueue.push(ev.data);
      }
    };

    this.bindEvents();
    if (!this.isSoftwareGl) {
      this.renderer.compile(this.scene, this.camera);
    }
    this.resetWorld(this.seed, 'survival');
    this.startLoop();
  }

  resetWorld(
    seed: string | number,
    mode: GameMode,
    savedState?: {
      playerPos?: { x: number; y: number; z: number };
      inventory?: Array<InventorySlot | null>;
      health?: number;
      hunger?: number;
      timeOfDay?: number;
      deltas?: Record<string, VoxelEdit[]>;
    },
  ) {
    this.seed = seed;
    this.mode = mode;
    this.localGen = new WorldGenerator(seed);
    this.deltaEdits = new Map(Object.entries(savedState?.deltas ?? {}));

    // Clear existing chunks & dynamic entities
    for (const col of this.columns.values()) {
      this.disposeColumn(col);
    }
    this.columns.clear();
    this.pendingMeshes.clear();
    this.uploadQueue.length = 0;
    this.settlers.clear();
    this.hostiles.clear();

    const initMsg: WorkerInboundMsg = {
      type: 'init',
      seed,
      initialDeltas: Object.fromEntries(this.deltaEdits.entries()),
    };
    this.worker.postMessage(initMsg);

    if (savedState?.playerPos) {
      this.playerPos.set(savedState.playerPos.x, savedState.playerPos.y, savedState.playerPos.z);
    } else {
      const spawn = this.findSafeSpawn(8, 8);
      this.playerPos.set(spawn.x, spawn.y, spawn.z);
    }
    this.fallPeakY = this.playerPos.y;
    this.playerVel.set(0, 0, 0);
    this.health = savedState?.health ?? 20;
    this.hunger = savedState?.hunger ?? 20;
    this.timeOfDay = savedState?.timeOfDay ?? 0.34;
    this.isDead = false;

    if (savedState?.inventory) {
      this.inventory = savedState.inventory.map((s) => (s ? { ...s } : null));
    } else {
      this.inventory = new Array(27).fill(null);
      this.inventory[0] = { itemId: ItemId.WoodPickaxe, count: 1, durability: 60 };
      this.inventory[1] = { itemId: ItemId.WoodAxe, count: 1, durability: 60 };
      this.inventory[2] = { itemId: ItemId.AetherLantern, count: 4 };
      this.inventory[3] = { itemId: ItemId.Planks, count: 16 };
      this.inventory[4] = { itemId: ItemId.WildBerry, count: 6 };
    }
    this.callbacks.onInventoryChange([...this.inventory], this.selectedHotbar);
    this.streamChunksAround(this.playerPos.x, this.playerPos.z);
  }

  private findSafeSpawn(startX: number, startZ: number): { x: number; y: number; z: number } {
    // If origin settlement exists, spawn on an approachable edge overlooking the settlement road
    const originVillage = this.localGen.getSettlementForRegion(0, 0);
    if (originVillage) {
      const sx = originVillage.centerX;
      const sz = originVillage.centerZ + 22;
      const col = this.localGen.sampleColumn(sx, sz);
      if (col.biome !== BiomeId.Ocean && col.surfaceY >= SEA_LEVEL) {
        return { x: sx + 0.5, y: col.surfaceY + 2, z: sz + 0.5 };
      }
    }
    for (let r = 0; r < 120; r += 8) {
      const col = this.localGen.sampleColumn(startX + r, startZ + r);
      if (col.biome !== BiomeId.Ocean && col.surfaceY >= SEA_LEVEL + 1) {
        return { x: startX + r + 0.5, y: col.surfaceY + 2, z: startZ + r + 0.5 };
      }
    }
    const fallback = this.localGen.sampleColumn(startX, startZ);
    return { x: startX + 0.5, y: Math.max(SEA_LEVEL + 2, fallback.surfaceY + 2), z: startZ + 0.5 };
  }

  setPlayActive(active: boolean) {
    this.playActive = active;
    if (!active) {
      this.playerVisuals.viewModelGroup.visible = false;
      this.playerVisuals.avatarGroup.visible = false;
      if (document.pointerLockElement === this.renderer.domElement) {
        document.exitPointerLock();
      }
    }
  }

  setPaused(paused: boolean) {
    this.paused = paused;
    this.heldKeys.clear();
    this.miningMouseHeld = false;
    this.touchMineHeld = false;
    this.touchCrouch = false;
    if (paused && document.pointerLockElement === this.renderer.domElement) {
      document.exitPointerLock();
    }
  }

  cycleCameraMode(): CameraMode {
    if (this.cameraMode === '1p') this.cameraMode = '3p_back';
    else if (this.cameraMode === '3p_back') this.cameraMode = '3p_front';
    else this.cameraMode = '1p';
    return this.cameraMode;
  }

  getCameraMode(): CameraMode {
    return this.cameraMode;
  }

  setCrouch(crouching: boolean) {
    this.touchCrouch = crouching;
  }

  setGraphicsTier(tier: GraphicsTier) {
    this.graphicsTier = tier;
    if (tier === 'low') {
      this.renderRadius = 3;
      this.renderer.setPixelRatio(1);
      this.sunLight.castShadow = false;
      this.renderer.shadowMap.enabled = false;
    } else if (tier === 'mid') {
      this.renderRadius = 5;
      this.renderer.setPixelRatio(this.isSoftwareGl ? 1 : Math.min(window.devicePixelRatio, 1.5));
      this.renderer.shadowMap.enabled = !this.isSoftwareGl;
      this.sunLight.castShadow = !this.isSoftwareGl;
    } else {
      this.renderRadius = 7;
      this.renderer.setPixelRatio(this.isSoftwareGl ? 1 : Math.min(window.devicePixelRatio, 2));
      this.renderer.shadowMap.enabled = !this.isSoftwareGl;
      this.sunLight.castShadow = !this.isSoftwareGl;
    }
    this.scene.fog = new THREE.Fog(
      (this.scene.background as THREE.Color).getHex(),
      this.renderRadius * CHUNK_SIZE * 0.45,
      this.renderRadius * CHUNK_SIZE * 1.15,
    );
  }

  setRenderRadius(radius: number) {
    this.renderRadius = Math.max(3, Math.min(8, radius));
    this.scene.fog = new THREE.Fog(
      (this.scene.background as THREE.Color).getHex(),
      this.renderRadius * CHUNK_SIZE * 0.45,
      this.renderRadius * CHUNK_SIZE * 1.15,
    );
  }

  setMode(mode: GameMode) {
    this.mode = mode;
    if (mode === 'creative') {
      this.health = 20;
      this.hunger = 20;
      this.isDead = false;
    }
  }

  selectHotbar(idx: number) {
    this.selectedHotbar = Math.max(0, Math.min(8, idx));
    this.callbacks.onInventoryChange([...this.inventory], this.selectedHotbar);
  }

  swapInventorySlots(a: number, b: number) {
    if (a < 0 || b < 0 || a >= 27 || b >= 27 || a === b) return;
    const tmp = this.inventory[a];
    this.inventory[a] = this.inventory[b];
    this.inventory[b] = tmp;
    this.callbacks.onInventoryChange([...this.inventory], this.selectedHotbar);
  }

  giveItem(itemId: ItemId, count: number): boolean {
    const def = ITEM_REGISTRY[itemId];
    if (!def) return false;
    let remaining = count;

    if (def.maxStack > 1) {
      for (let i = 0; i < 27 && remaining > 0; i++) {
        const s = this.inventory[i];
        if (s && s.itemId === itemId && s.count < def.maxStack) {
          const add = Math.min(remaining, def.maxStack - s.count);
          s.count += add;
          remaining -= add;
        }
      }
    }
    for (let i = 0; i < 27 && remaining > 0; i++) {
      if (!this.inventory[i]) {
        const add = Math.min(remaining, def.maxStack);
        this.inventory[i] = {
          itemId,
          count: add,
          durability: def.maxDurability,
        };
        remaining -= add;
      }
    }
    this.callbacks.onInventoryChange([...this.inventory], this.selectedHotbar);
    return remaining === 0;
  }

  consumeItems(requirements: Array<{ item: ItemId; count: number }>): boolean {
    for (const req of requirements) {
      let total = 0;
      for (const s of this.inventory) {
        if (s && s.itemId === req.item) total += s.count;
      }
      if (total < req.count) return false;
    }
    for (const req of requirements) {
      let need = req.count;
      for (let i = 0; i < 27 && need > 0; i++) {
        const s = this.inventory[i];
        if (s && s.itemId === req.item) {
          const take = Math.min(need, s.count);
          s.count -= take;
          need -= take;
          if (s.count <= 0) this.inventory[i] = null;
        }
      }
    }
    this.callbacks.onInventoryChange([...this.inventory], this.selectedHotbar);
    return true;
  }

  respawnPlayer() {
    const spawn = this.findSafeSpawn(Math.round(this.playerPos.x), Math.round(this.playerPos.z));
    this.playerPos.set(spawn.x, spawn.y, spawn.z);
    this.playerVel.set(0, 0, 0);
    this.health = 20;
    this.hunger = 20;
    this.fallPeakY = spawn.y;
    this.isDead = false;
  }

  requestPointerLock() {
    if (!this.playActive || this.paused) return;
    if (document.pointerLockElement !== this.renderer.domElement && this.renderer.domElement.requestPointerLock) {
      this.renderer.domElement.requestPointerLock();
    }
  }

  // Touch input hooks
  setTouchMove(x: number, y: number) {
    this.touchMoveX = x;
    this.touchMoveY = y;
  }

  addTouchLook(dx: number, dy: number) {
    this.yaw -= dx * 0.0055;
    this.pitch = THREE.MathUtils.clamp(this.pitch - dy * 0.0055, -1.52, 1.52);
  }

  triggerTouchJump() {
    this.jumpBuffer = 0.14;
  }

  setTouchMine(held: boolean) {
    if (held && !this.touchMineHeld) {
      this.tryPrimaryAttack();
    }
    this.touchMineHeld = held;
    if (!held) this.miningProgress = 0;
  }

  triggerPlaceAction() {
    this.tryPlaceOrUse();
  }

  triggerInteract() {
    this.tryPlaceOrUse();
  }

  getDeltasObject(): Record<string, VoxelEdit[]> {
    return Object.fromEntries(this.deltaEdits.entries());
  }

  getTimeOfDay(): number {
    return this.timeOfDay;
  }

  getBlockAt(wx: number, wy: number, wz: number): BlockId {
    if (wy < WORLD_MIN_Y || wy >= WORLD_MAX_Y) return BlockId.Air;
    const cx = worldToChunk(wx);
    const cz = worldToChunk(wz);
    const col = this.columns.get(columnKey(cx, cz));
    if (!col) return BlockId.Air;
    const lx = worldToLocal(wx);
    const lz = worldToLocal(wz);
    const yIdx = wy - WORLD_MIN_Y;
    return col.voxels[(yIdx * CHUNK_SIZE + lz) * CHUNK_SIZE + lx] as BlockId;
  }

  hasNearbyBlock(blockId: BlockId, range = 5): boolean {
    const px = Math.floor(this.playerPos.x);
    const py = Math.floor(this.playerPos.y);
    const pz = Math.floor(this.playerPos.z);
    for (let dy = -2; dy <= 3; dy++) {
      for (let dz = -range; dz <= range; dz++) {
        for (let dx = -range; dx <= range; dx++) {
          if (this.getBlockAt(px + dx, py + dy, pz + dz) === blockId) {
            return true;
          }
        }
      }
    }
    return false;
  }

  private setBlockAndSync(wx: number, wy: number, wz: number, blockId: BlockId) {
    if (wy <= WORLD_MIN_Y || wy >= WORLD_MAX_Y) return;
    const cx = worldToChunk(wx);
    const cz = worldToChunk(wz);
    const lx = worldToLocal(wx);
    const lz = worldToLocal(wz);
    const key = columnKey(cx, cz);

    const col = this.columns.get(key);
    if (col) {
      const yIdx = wy - WORLD_MIN_Y;
      col.voxels[(yIdx * CHUNK_SIZE + lz) * CHUNK_SIZE + lx] = blockId;
    }

    const edit: VoxelEdit = { x: lx, y: wy, z: lz, blockId };
    const list = this.deltaEdits.get(key) ?? [];
    const idx = list.findIndex((e) => e.x === lx && e.y === wy && e.z === lz);
    if (idx >= 0) list[idx] = edit;
    else list.push(edit);
    this.deltaEdits.set(key, list);
    this.callbacks.onDirtyEdit(cx, cz, edit);

    const msg: WorkerInboundMsg = { type: 'applyEdit', cx, cz, edit };
    this.worker.postMessage(msg);
  }

  private streamChunksAround(px: number, pz: number) {
    const pcx = worldToChunk(Math.floor(px));
    const pcz = worldToChunk(Math.floor(pz));
    const r = this.renderRadius;

    this.settlers.syncSettlementsAround(px, pz, this.localGen);

    // Unload distant columns
    for (const [key, col] of this.columns.entries()) {
      if (Math.abs(col.cx - pcx) > r + 2 || Math.abs(col.cz - pcz) > r + 2) {
        this.disposeColumn(col);
        this.columns.delete(key);
        this.worker.postMessage({ type: 'unloadColumn', cx: col.cx, cz: col.cz } satisfies WorkerInboundMsg);
      }
    }

    // Queue nearest missing columns first
    const missing: Array<{ cx: number; cz: number; dist: number }> = [];
    for (let dz = -r; dz <= r; dz++) {
      for (let dx = -r; dx <= r; dx++) {
        if (dx * dx + dz * dz > (r + 0.5) * (r + 0.5)) continue;
        const cx = pcx + dx;
        const cz = pcz + dz;
        const key = columnKey(cx, cz);
        if (!this.columns.has(key) && !this.pendingMeshes.has(key)) {
          missing.push({ cx, cz, dist: dx * dx + dz * dz });
        }
      }
    }

    missing.sort((a, b) => a.dist - b.dist);
    const maxDispatch = 8;
    for (let i = 0; i < Math.min(maxDispatch, missing.length); i++) {
      const m = missing[i];
      const key = columnKey(m.cx, m.cz);
      this.pendingMeshes.add(key);
      this.worker.postMessage({ type: 'ensureAndMesh', cx: m.cx, cz: m.cz } satisfies WorkerInboundMsg);
    }
  }

  private flushUploadQueue() {
    const budget = this.isSoftwareGl ? 6 : 3;
    for (let i = 0; i < budget && this.uploadQueue.length > 0; i++) {
      const data = this.uploadQueue.shift()!;
      const key = columnKey(data.cx, data.cz);
      const existing = this.columns.get(key);

      let group: THREE.Group;
      if (existing) {
        for (const m of existing.meshes) {
          existing.group.remove(m);
          m.geometry.dispose();
        }
        existing.meshes.length = 0;
        existing.voxels = data.voxels;
        existing.biomes = data.biomes;
        group = existing.group;
      } else {
        group = new THREE.Group();
        group.position.set(data.cx * CHUNK_SIZE, 0, data.cz * CHUNK_SIZE);
        this.scene.add(group);
      }

      const meshes: THREE.Mesh[] = [];
      for (const sub of data.meshes) {
        if (sub.opaqueIndices.length > 0) {
          const geo = this.makeGeometry(
            sub.opaquePositions,
            sub.opaqueNormals,
            sub.opaqueUvs,
            sub.opaqueColors,
            sub.opaqueIndices,
          );
          const mesh = new THREE.Mesh(geo, this.opaqueMat);
          mesh.castShadow = !this.isSoftwareGl && this.graphicsTier !== 'low';
          mesh.receiveShadow = !this.isSoftwareGl && this.graphicsTier !== 'low';
          group.add(mesh);
          meshes.push(mesh);
        }
        if (sub.waterIndices.length > 0) {
          const wGeo = this.makeGeometry(
            sub.waterPositions,
            sub.waterNormals,
            sub.waterUvs,
            sub.waterColors,
            sub.waterIndices,
          );
          const wMesh = new THREE.Mesh(wGeo, this.waterMat);
          wMesh.renderOrder = 2;
          group.add(wMesh);
          meshes.push(wMesh);
        }
      }

      if (existing) {
        existing.meshes = meshes;
      } else {
        this.columns.set(key, {
          cx: data.cx,
          cz: data.cz,
          voxels: data.voxels,
          biomes: data.biomes,
          group,
          meshes,
        });
      }
    }
  }

  private makeGeometry(
    pos: Float32Array,
    norm: Float32Array,
    uv: Float32Array,
    col: Float32Array,
    idx: Uint32Array,
  ): THREE.BufferGeometry {
    const geo = new THREE.BufferGeometry();
    geo.setAttribute('position', new THREE.BufferAttribute(pos, 3));
    geo.setAttribute('normal', new THREE.BufferAttribute(norm, 3));
    geo.setAttribute('uv', new THREE.BufferAttribute(uv, 2));
    geo.setAttribute('color', new THREE.BufferAttribute(col, 3));
    geo.setIndex(new THREE.BufferAttribute(idx, 1));
    geo.computeBoundingSphere();
    return geo;
  }

  private disposeColumn(col: ColumnRuntime) {
    this.scene.remove(col.group);
    for (const m of col.meshes) m.geometry.dispose();
  }

  private spawnBreakParticles(bx: number, by: number, bz: number, hexColor: string) {
    let spawned = 0;
    for (let i = 0; i < this.maxParticles && spawned < 10; i++) {
      const p = this.particles[i];
      if (!p.active) {
        p.active = true;
        p.x = bx + 0.2 + Math.random() * 0.6;
        p.y = by + 0.2 + Math.random() * 0.6;
        p.z = bz + 0.2 + Math.random() * 0.6;
        p.vx = (Math.random() - 0.5) * 3.6;
        p.vy = 2.0 + Math.random() * 2.8;
        p.vz = (Math.random() - 0.5) * 3.6;
        p.life = 0.45 + Math.random() * 0.25;
        p.color.set(hexColor);
        this.particleMesh.setColorAt(i, p.color);
        spawned++;
      }
    }
    if (this.particleMesh.instanceColor) this.particleMesh.instanceColor.needsUpdate = true;
  }

  private updateParticles(dt: number) {
    let dirty = false;
    for (let i = 0; i < this.maxParticles; i++) {
      const p = this.particles[i];
      if (!p.active) continue;
      dirty = true;
      p.life -= dt;
      if (p.life <= 0) {
        p.active = false;
        _mat4.makeScale(0, 0, 0);
        this.particleMesh.setMatrixAt(i, _mat4);
        continue;
      }
      p.vy -= 14 * dt;
      p.x += p.vx * dt;
      p.y += p.vy * dt;
      p.z += p.vz * dt;
      const s = Math.min(1, p.life * 2.4);
      _vec3.set(p.x, p.y, p.z);
      _scale.set(s, s, s);
      _mat4.compose(_vec3, _quat, _scale);
      this.particleMesh.setMatrixAt(i, _mat4);
    }
    if (dirty) this.particleMesh.instanceMatrix.needsUpdate = true;
  }

  private getLookDirection(target: THREE.Vector3): THREE.Vector3 {
    return target.set(
      -Math.sin(this.yaw) * Math.cos(this.pitch),
      Math.sin(this.pitch),
      -Math.cos(this.yaw) * Math.cos(this.pitch),
    );
  }

  private tryPrimaryAttack(): boolean {
    if (!this.playActive || this.paused || this.isDead) return false;
    this.playerVisuals.triggerSwing();
    if (this.attackCooldown > 0) return false;

    const eyePos = _eyeVec.set(this.playerPos.x, this.playerPos.y + this.currentEyeHeight, this.playerPos.z);
    const dir = this.getLookDirection(_vec3);
    const held = this.inventory[this.selectedHotbar];
    const dmg = held ? (ITEM_REGISTRY[held.itemId]?.attackDamage ?? 2) : 2;

    const res = this.hostiles.tryAttack(eyePos, dir, dmg);
    if (res.hit) {
      this.attackCooldown = 0.28;
      soundEngine.playBreak(res.killed);
      if (res.killed && res.dropItem) {
        this.giveItem(res.dropItem, res.dropCount ?? 1);
      }
      if (this.mode === 'survival' && held && held.durability !== undefined) {
        held.durability -= 1;
        if (held.durability <= 0) this.inventory[this.selectedHotbar] = null;
        this.callbacks.onInventoryChange([...this.inventory], this.selectedHotbar);
      }
      return true;
    }
    return false;
  }

  private tryPlaceOrUse() {
    if (!this.playActive || this.paused || this.isDead) return;

    // 1. Settler interaction takes top priority even with an empty hand
    const eyePos = _eyeVec.set(this.playerPos.x, this.playerPos.y + this.currentEyeHeight, this.playerPos.z);
    const dir = this.getLookDirection(_vec3);
    const targetedSettler = this.settlers.findTargetedSettler(eyePos, dir, 4.5);
    if (targetedSettler) {
      soundEngine.playCraft();
      this.callbacks.onInteractSettler({
        name: targetedSettler.name,
        profession: targetedSettler.profession,
      });
      return;
    }

    // 2. Interacting with CraftBench or Smelter opens Crafting & Smelting drawer
    if (
      this.currentTarget &&
      (this.currentTarget.blockId === BlockId.CraftBench || this.currentTarget.blockId === BlockId.Smelter)
    ) {
      this.callbacks.onToggleInventory();
      return;
    }

    const heldSlot = this.inventory[this.selectedHotbar];
    if (!heldSlot) return;
    const itemDef = ITEM_REGISTRY[heldSlot.itemId];
    if (!itemDef) return;

    // 3. Food consumption
    if (itemDef.category === 'food' && itemDef.hungerRestore && this.hunger < 20) {
      this.hunger = Math.min(20, this.hunger + itemDef.hungerRestore);
      this.health = Math.min(20, this.health + 2);
      heldSlot.count -= 1;
      if (heldSlot.count <= 0) this.inventory[this.selectedHotbar] = null;
      this.callbacks.onInventoryChange([...this.inventory], this.selectedHotbar);
      soundEngine.playCraft();
      return;
    }

    if (!this.currentTarget || !itemDef.placesBlock) return;
    const tx = this.currentTarget.bx + this.currentTarget.nx;
    const ty = this.currentTarget.by + this.currentTarget.ny;
    const tz = this.currentTarget.bz + this.currentTarget.nz;

    // Prevent placing inside player's capsule AABB
    const pMinX = this.playerPos.x - 0.32;
    const pMaxX = this.playerPos.x + 0.32;
    const pMinY = this.playerPos.y;
    const pMaxY = this.playerPos.y + (this.isCrouching ? 1.45 : 1.75);
    const pMinZ = this.playerPos.z - 0.32;
    const pMaxZ = this.playerPos.z + 0.32;
    const overlapsPlayer =
      tx + 1 > pMinX && tx < pMaxX &&
      ty + 1 > pMinY && ty < pMaxY &&
      tz + 1 > pMinZ && tz < pMaxZ;
    if (overlapsPlayer) return;

    this.playerVisuals.triggerSwing();
    this.setBlockAndSync(tx, ty, tz, itemDef.placesBlock);
    soundEngine.playPlace();

    if (this.mode === 'survival') {
      heldSlot.count -= 1;
      if (heldSlot.count <= 0) this.inventory[this.selectedHotbar] = null;
      this.callbacks.onInventoryChange([...this.inventory], this.selectedHotbar);
    }
  }

  private updateMining(dt: number) {
    const dir = this.getLookDirection(_vec3);
    const eyePos = _eyeVec.set(this.playerPos.x, this.playerPos.y + this.currentEyeHeight, this.playerPos.z);

    this.currentSettlerTarget = this.settlers.findTargetedSettler(eyePos, dir, 4.5);

    const hit = castVoxelRay(
      eyePos.x, eyePos.y, eyePos.z,
      dir.x, dir.y, dir.z, 5.2,
      (x, y, z) => this.getBlockAt(x, y, z),
    );

    if (!hit) {
      this.currentTarget = null;
      this.highlightMesh.visible = false;
      this.miningProgress = 0;
      return;
    }

    if (!this.currentTarget ||
      this.currentTarget.bx !== hit.bx ||
      this.currentTarget.by !== hit.by ||
      this.currentTarget.bz !== hit.bz) {
      this.miningProgress = 0;
    }
    this.currentTarget = hit;
    this.highlightMesh.visible = !this.currentSettlerTarget;
    this.highlightMesh.position.set(hit.bx + 0.5, hit.by + 0.5, hit.bz + 0.5);

    const miningActive = this.miningMouseHeld || this.touchMineHeld;
    if (!miningActive || !this.playActive || this.paused || this.isDead || this.currentSettlerTarget) {
      this.miningProgress = 0;
      return;
    }

    const bDef = BLOCK_REGISTRY[hit.blockId];
    if (!bDef || bDef.hardness < 0) return;

    if (this.mode === 'creative') {
      this.miningProgress += dt * 10;
    } else {
      const held = this.inventory[this.selectedHotbar];
      const toolDef = held ? ITEM_REGISTRY[held.itemId] : null;
      let speed = 1.0;
      if (toolDef && toolDef.toolKind === bDef.preferredTool && toolDef.miningSpeed) {
        speed = toolDef.miningSpeed;
      } else if (bDef.requiredTier > ToolTier.Hand && (!toolDef || (toolDef.toolTier ?? 0) < bDef.requiredTier)) {
        speed = 0.3;
      }
      this.miningProgress += (dt * speed) / Math.max(0.15, bDef.hardness);

      this.miningHitSoundTimer -= dt;
      if (this.miningHitSoundTimer <= 0) {
        this.miningHitSoundTimer = 0.24;
        this.playerVisuals.triggerSwing();
        soundEngine.playMineHit(bDef.hardness);
      }
    }

    if (this.miningProgress >= 1.0) {
      this.miningProgress = 0;
      this.setBlockAndSync(hit.bx, hit.by, hit.bz, BlockId.Air);

      const isRare =
        hit.blockId === BlockId.AetheriteOre ||
        hit.blockId === BlockId.DiamondOre ||
        hit.blockId === BlockId.GoldOre ||
        hit.blockId === BlockId.EmeraldOre;
      soundEngine.playBreak(isRare);
      const dropDef = bDef.dropItem ? ITEM_REGISTRY[bDef.dropItem] : null;
      this.spawnBreakParticles(hit.bx, hit.by, hit.bz, dropDef?.color ?? '#8b9198');

      if (this.mode === 'survival') {
        const held = this.inventory[this.selectedHotbar];
        const heldTier = held ? (ITEM_REGISTRY[held.itemId]?.toolTier ?? ToolTier.Hand) : ToolTier.Hand;
        if (bDef.dropItem && heldTier >= bDef.requiredTier) {
          this.giveItem(bDef.dropItem, bDef.dropCount);
        }
        if (held && held.durability !== undefined) {
          held.durability -= 1;
          if (held.durability <= 0) this.inventory[this.selectedHotbar] = null;
          this.callbacks.onInventoryChange([...this.inventory], this.selectedHotbar);
        }
      }
    }
  }

  private isSolidAt(wx: number, wy: number, wz: number): boolean {
    const b = this.getBlockAt(Math.floor(wx), Math.floor(wy), Math.floor(wz));
    return BLOCK_REGISTRY[b]?.isSolid ?? false;
  }

  private hasGroundSupport(x: number, y: number, z: number): boolean {
    const r = 0.25;
    for (const ox of [-r, r]) {
      for (const oz of [-r, r]) {
        if (this.isSolidAt(x + ox, y - 0.12, z + oz) || this.isSolidAt(x + ox, y - 1.05, z + oz)) {
          return true;
        }
      }
    }
    return false;
  }

  private collidesAABB(x: number, y: number, z: number): boolean {
    const r = 0.3;
    const minX = Math.floor(x - r);
    const maxX = Math.floor(x + r);
    const minY = Math.floor(y);
    const maxY = Math.floor(y + (this.isCrouching ? 1.45 : 1.75));
    const minZ = Math.floor(z - r);
    const maxZ = Math.floor(z + r);

    for (let iy = minY; iy <= maxY; iy++) {
      for (let iz = minZ; iz <= maxZ; iz++) {
        for (let ix = minX; ix <= maxX; ix++) {
          if (this.isSolidAt(ix, iy, iz)) return true;
        }
      }
    }
    return false;
  }

  private updatePlayer(dt: number) {
    if (this.isDead) return;

    // Combine keyboard + virtual touch stick
    let fwd = (this.heldKeys.has('KeyW') || this.heldKeys.has('ArrowUp') ? 1 : 0) -
      (this.heldKeys.has('KeyS') || this.heldKeys.has('ArrowDown') ? 1 : 0) -
      this.touchMoveY;
    let strafe = (this.heldKeys.has('KeyD') || this.heldKeys.has('ArrowRight') ? 1 : 0) -
      (this.heldKeys.has('KeyA') || this.heldKeys.has('ArrowLeft') ? 1 : 0) +
      this.touchMoveX;

    const mag = Math.hypot(fwd, strafe);
    if (mag > 1) {
      fwd /= mag;
      strafe /= mag;
    }

    const crouchKey =
      this.touchCrouch ||
      this.heldKeys.has('ControlLeft') ||
      this.heldKeys.has('ControlRight') ||
      (this.mode === 'survival' && this.heldKeys.has('KeyC'));
    this.isCrouching = crouchKey;

    const sprinting = !this.isCrouching && (this.heldKeys.has('ShiftLeft') || this.heldKeys.has('ShiftRight')) && fwd > 0.1;
    const inWater = this.getBlockAt(Math.floor(this.playerPos.x), Math.floor(this.playerPos.y + 0.4), Math.floor(this.playerPos.z)) === BlockId.Water;
    const baseSpeed = this.mode === 'creative' && sprinting ? 12 : sprinting ? 6.8 : this.isCrouching ? 2.1 : 4.7;
    const speed = baseSpeed * (inWater ? 0.65 : 1);

    const sinY = Math.sin(this.yaw);
    const cosY = Math.cos(this.yaw);
    const moveX = (-sinY * fwd + cosY * strafe) * speed;
    const moveZ = (-cosY * fwd - sinY * strafe) * speed;

    this.playerVel.x = THREE.MathUtils.damp(this.playerVel.x, moveX, 14, dt);
    this.playerVel.z = THREE.MathUtils.damp(this.playerVel.z, moveZ, 14, dt);

    if (this.jumpBuffer > 0) this.jumpBuffer -= dt;
    if (this.onGround) this.coyoteTimer = 0.1;
    else this.coyoteTimer -= dt;

    if (this.mode === 'creative' && this.heldKeys.has('Space')) {
      this.playerVel.y = 6.5;
    } else if (this.mode === 'creative' && this.heldKeys.has('KeyC')) {
      this.playerVel.y = -6.5;
    } else if (inWater) {
      this.playerVel.y -= 6.5 * dt;
      if (this.heldKeys.has('Space') || this.jumpBuffer > 0) {
        this.playerVel.y = 4.2;
      }
      this.playerVel.y = THREE.MathUtils.clamp(this.playerVel.y, -4, 4.5);
    } else {
      this.playerVel.y -= 22 * dt;
      if (this.jumpBuffer > 0 && this.coyoteTimer > 0) {
        this.playerVel.y = 7.7;
        this.jumpBuffer = 0;
        this.coyoteTimer = 0;
        this.onGround = false;
      }
    }

    // Swept axis-separated AABB resolution with sneak ledge-clamp & 1-block auto-step
    const nx = this.playerPos.x + this.playerVel.x * dt;
    if (!this.collidesAABB(nx, this.playerPos.y, this.playerPos.z)) {
      if (this.isCrouching && this.onGround && !this.hasGroundSupport(nx, this.playerPos.y, this.playerPos.z)) {
        this.playerVel.x = 0;
      } else {
        this.playerPos.x = nx;
      }
    } else if (this.onGround && !this.isCrouching && !this.collidesAABB(nx, this.playerPos.y + 1.02, this.playerPos.z)) {
      this.playerPos.x = nx;
      this.playerPos.y += 1.02;
    } else {
      this.playerVel.x = 0;
    }

    const nz = this.playerPos.z + this.playerVel.z * dt;
    if (!this.collidesAABB(this.playerPos.x, this.playerPos.y, nz)) {
      if (this.isCrouching && this.onGround && !this.hasGroundSupport(this.playerPos.x, this.playerPos.y, nz)) {
        this.playerVel.z = 0;
      } else {
        this.playerPos.z = nz;
      }
    } else if (this.onGround && !this.isCrouching && !this.collidesAABB(this.playerPos.x, this.playerPos.y + 1.02, nz)) {
      this.playerPos.z = nz;
      this.playerPos.y += 1.02;
    } else {
      this.playerVel.z = 0;
    }

    const ny = this.playerPos.y + this.playerVel.y * dt;
    if (!this.collidesAABB(this.playerPos.x, ny, this.playerPos.z)) {
      this.playerPos.y = ny;
      this.onGround = false;
      if (this.playerPos.y > this.fallPeakY) this.fallPeakY = this.playerPos.y;
    } else {
      if (this.playerVel.y < 0) {
        this.onGround = true;
        const fallDist = this.fallPeakY - this.playerPos.y;
        if (this.mode === 'survival' && !inWater && fallDist > 5.5) {
          const dmg = Math.floor(fallDist - 4.5);
          this.health = Math.max(0, this.health - dmg);
          if (this.health <= 0) this.isDead = true;
        }
        this.fallPeakY = this.playerPos.y;
      }
      this.playerVel.y = 0;
    }

    if (this.playerPos.y < WORLD_MIN_Y - 8) {
      this.respawnPlayer();
    }

    const horizSpeed = Math.hypot(this.playerVel.x, this.playerVel.z);

    // Footstep sound cadence
    if ((this.onGround || inWater) && horizSpeed > 1.2) {
      this.stepDist += horizSpeed * dt;
      if (this.stepDist > 1.85) {
        this.stepDist = 0;
        const under = this.getBlockAt(Math.floor(this.playerPos.x), Math.floor(this.playerPos.y - 0.2), Math.floor(this.playerPos.z));
        if (inWater) soundEngine.playStep('water');
        else if (under === BlockId.Stone || under === BlockId.Cobblestone || under === BlockId.DeepSlate) soundEngine.playStep('stone');
        else if (under === BlockId.DrySand) soundEngine.playStep('sand');
        else if (under === BlockId.Planks || under === BlockId.OakTimber) soundEngine.playStep('wood');
        else soundEngine.playStep('grass');
      }
    }

    // Survival hunger drain & natural regen
    if (this.mode === 'survival') {
      this.hungerTick += dt * (sprinting ? 1.8 : 1.0);
      if (this.hungerTick >= 28) {
        this.hungerTick = 0;
        this.hunger = Math.max(0, this.hunger - 1);
      }
      if (this.hunger >= 16 && this.health < 20 && Math.random() < dt * 0.25) {
        this.health = Math.min(20, this.health + 1);
      }
    }

    // Smooth eye height + dynamic sprint FOV + 1P/3P camera positioning
    const targetEye = this.isCrouching ? CROUCH_EYE_HEIGHT : STAND_EYE_HEIGHT;
    this.currentEyeHeight = THREE.MathUtils.damp(this.currentEyeHeight, targetEye, 16, dt);

    const targetFov = sprinting ? SPRINT_FOV : BASE_FOV;
    if (Math.abs(this.camera.fov - targetFov) > 0.03) {
      this.camera.fov = THREE.MathUtils.damp(this.camera.fov, targetFov, 10, dt);
      this.camera.updateProjectionMatrix();
    }

    if (horizSpeed > 0.3 && this.onGround) {
      this.walkBobPhase += dt * Math.min(13, horizSpeed * 1.9);
    } else {
      this.walkBobPhase = THREE.MathUtils.damp(this.walkBobPhase, 0, 6, dt);
    }

    const eyeX = this.playerPos.x;
    const eyeY = this.playerPos.y + this.currentEyeHeight;
    const eyeZ = this.playerPos.z;
    const lookDir = this.getLookDirection(_vec3);

    if (this.cameraMode === '1p') {
      const bobOffset = horizSpeed > 0.3 && this.onGround ? Math.sin(this.walkBobPhase * 2) * 0.038 : 0;
      this.camera.position.set(eyeX, eyeY + bobOffset, eyeZ);
      this.camera.rotation.order = 'YXZ';
      this.camera.rotation.y = this.yaw;
      this.camera.rotation.x = this.pitch;
    } else {
      const armSign = this.cameraMode === '3p_back' ? -1 : 1;
      const armDirX = lookDir.x * armSign;
      const armDirY = lookDir.y * armSign;
      const armDirZ = lookDir.z * armSign;
      const maxArm = 4.2;
      const wallHit = castVoxelRay(
        eyeX, eyeY, eyeZ,
        armDirX, armDirY, armDirZ, maxArm,
        (wx, wy, wz) => this.getBlockAt(wx, wy, wz),
      );
      const dist = wallHit ? Math.max(0.55, wallHit.distance - 0.35) : maxArm;
      this.camera.position.set(
        eyeX + armDirX * dist,
        eyeY + armDirY * dist + 0.15,
        eyeZ + armDirZ * dist,
      );
      this.camera.lookAt(eyeX, eyeY, eyeZ);
    }

    // Sync held viewmodel + 3P Explorer avatar
    const heldItem = this.inventory[this.selectedHotbar]?.itemId ?? null;
    this.playerVisuals.setHeldItem(heldItem);
    this.playerVisuals.update(
      dt,
      this.cameraMode === '1p',
      this.playerPos.x,
      this.playerPos.y - (this.isCrouching ? 0.2 : 0),
      this.playerPos.z,
      this.yaw,
      this.pitch,
      horizSpeed,
      this.onGround,
    );
  }

  private updateSkyAndSun(dt: number): boolean {
    this.timeOfDay = (this.timeOfDay + dt * 0.0028) % 1; // ~6 minute full day/night cycle
    const sunAngle = (this.timeOfDay - 0.25) * Math.PI * 2;
    const sunY = Math.sin(sunAngle);
    const sunX = Math.cos(sunAngle);

    this.sunLight.position.set(
      this.playerPos.x + sunX * 60,
      this.playerPos.y + Math.max(12, sunY * 65),
      this.playerPos.z + 24,
    );
    this.sunLight.target.position.copy(this.playerPos);

    const daylight = THREE.MathUtils.clamp(sunY * 1.6 + 0.35, 0, 1);
    const duskFactor = Math.exp(-Math.pow(sunY * 4.2, 2));

    const skyColor = (this.scene.background as THREE.Color);
    const headBlock = this.getBlockAt(Math.floor(this.camera.position.x), Math.floor(this.camera.position.y), Math.floor(this.camera.position.z));
    if (headBlock === BlockId.Water) {
      skyColor.copy(SKY_UNDERWATER);
      if (this.scene.fog instanceof THREE.Fog) {
        this.scene.fog.color.copy(SKY_UNDERWATER);
        this.scene.fog.near = 2;
        this.scene.fog.far = 26;
      }
    } else {
      skyColor.copy(SKY_NIGHT).lerp(SKY_DAY, daylight).lerp(SKY_DUSK, duskFactor * 0.55);
      if (this.scene.fog instanceof THREE.Fog) {
        this.scene.fog.color.copy(skyColor);
        this.scene.fog.near = this.renderRadius * CHUNK_SIZE * 0.45;
        this.scene.fog.far = this.renderRadius * CHUNK_SIZE * 1.15;
      }
    }

    this.sunLight.intensity = 0.15 + daylight * 1.35;
    this.hemiLight.intensity = 0.28 + daylight * 0.5;
    return sunY < -0.05;
  }

  private getNearestSettlementInfo(): { dist: number; bearing: string } | null {
    const regionBlocks = SETTLEMENT_GRID_CHUNKS * CHUNK_SIZE;
    const prx = Math.floor(this.playerPos.x / regionBlocks);
    const prz = Math.floor(this.playerPos.z / regionBlocks);
    let bestDist = Infinity;
    let bestDx = 0;
    let bestDz = 0;

    for (let rz = prz - 1; rz <= prz + 1; rz++) {
      for (let rx = prx - 1; rx <= prx + 1; rx++) {
        const plan = this.localGen.getSettlementForRegion(rx, rz);
        if (!plan) continue;
        const dx = plan.centerX - this.playerPos.x;
        const dz = plan.centerZ - this.playerPos.z;
        const d = Math.hypot(dx, dz);
        if (d < bestDist) {
          bestDist = d;
          bestDx = dx;
          bestDz = dz;
        }
      }
    }

    if (!Number.isFinite(bestDist)) return null;
    const ns = bestDz < -6 ? 'N' : bestDz > 6 ? 'S' : '';
    const ew = bestDx > 6 ? 'E' : bestDx < -6 ? 'W' : '';
    return { dist: Math.round(bestDist), bearing: `${ns}${ew}` || 'Here' };
  }

  private startLoop() {
    const tick = () => {
      if (!this.running) return;
      const now = performance.now();
      const rawDt = (now - this.lastTime) / 1000;
      this.lastTime = now;
      const dt = Math.min(rawDt, 0.05);

      this.fpsAccum += rawDt;
      this.fpsFrames++;
      if (this.fpsAccum >= 0.5) {
        this.lastFps = Math.round(this.fpsFrames / this.fpsAccum);
        this.fpsAccum = 0;
        this.fpsFrames = 0;
      }

      if (this.placeCooldown > 0) this.placeCooldown -= dt;
      if (this.attackCooldown > 0) this.attackCooldown -= dt;

      if (!this.paused) {
        this.flushUploadQueue();
        const isNight = this.updateSkyAndSun(dt);
        this.updateParticles(dt);

        if (this.playActive) {
          this.updatePlayer(dt);
          this.updateMining(dt);
          this.streamChunksAround(this.playerPos.x, this.playerPos.z);
          const blockLookup = (x: number, y: number, z: number) => this.getBlockAt(x, y, z);
          this.wildlife.update(dt, this.playerPos.x, this.playerPos.y, this.playerPos.z, blockLookup);
          this.settlers.update(dt, this.playerPos.x, this.playerPos.z, blockLookup);
          this.hostiles.update(
            dt,
            this.playerPos.x,
            this.playerPos.y,
            this.playerPos.z,
            isNight,
            this.mode === 'survival',
            blockLookup,
            (dmg) => {
              if (this.isDead || this.mode !== 'survival') return;
              this.health = Math.max(0, this.health - dmg);
              soundEngine.playMineHit(3.0);
              if (this.health <= 0) this.isDead = true;
            },
          );
        } else {
          // Atmospheric live Title Screen camera pan over generated terrain
          this.titleAngle += dt * 0.12;
          const camX = this.playerPos.x + Math.cos(this.titleAngle) * 26;
          const camZ = this.playerPos.z + Math.sin(this.titleAngle) * 26;
          const col = this.localGen.sampleColumn(Math.round(camX), Math.round(camZ));
          const targetCamY = Math.max(SEA_LEVEL + 16, col.surfaceY + 14);
          this.camera.position.set(camX, targetCamY, camZ);
          this.camera.lookAt(this.playerPos.x, Math.max(SEA_LEVEL + 4, this.playerPos.y - 2), this.playerPos.z);
          this.highlightMesh.visible = false;
          this.playerVisuals.viewModelGroup.visible = false;
          this.playerVisuals.avatarGroup.visible = false;
          this.streamChunksAround(this.playerPos.x, this.playerPos.z);
        }

        this.hudTimer -= dt;
        if (this.hudTimer <= 0) {
          this.hudTimer = 0.12;
          const col = this.localGen.sampleColumn(Math.floor(this.playerPos.x), Math.floor(this.playerPos.z));
          const bDef = BIOME_REGISTRY[col.biome];
          const hour = Math.floor(this.timeOfDay * 24);
          const timeLabel = hour >= 6 && hour < 12 ? 'Morning' : hour >= 12 && hour < 17 ? 'Midday' : hour >= 17 && hour < 20 ? 'Dusk' : 'Night';
          const headBlock = this.getBlockAt(Math.floor(this.camera.position.x), Math.floor(this.camera.position.y), Math.floor(this.camera.position.z));

          this.callbacks.onHudUpdate({
            x: Math.floor(this.playerPos.x),
            y: Math.floor(this.playerPos.y),
            z: Math.floor(this.playerPos.z),
            biomeName: bDef.name,
            biomeMood: bDef.ambientMood,
            timeOfDayLabel: timeLabel,
            health: this.health,
            hunger: this.hunger,
            targetName: this.currentTarget ? BLOCK_REGISTRY[this.currentTarget.blockId].name : null,
            targetProgress: this.miningProgress,
            targetedSettler: this.currentSettlerTarget
              ? { name: this.currentSettlerTarget.name, profession: this.currentSettlerTarget.profession }
              : null,
            nearestSettlement: this.getNearestSettlementInfo(),
            cameraMode: this.cameraMode,
            crouching: this.isCrouching,
            fps: this.lastFps,
            loadedChunks: this.columns.size,
            dirtyChunksCount: this.deltaEdits.size,
            isUnderwater: headBlock === BlockId.Water,
            isDead: this.isDead,
          });
        }
      }

      this.renderer.render(this.scene, this.camera);
      if (this.isSoftwareGl) this.afterDraw(tick);
      else this.frameId = requestAnimationFrame(tick);
    };

    if (this.isSoftwareGl) this.frameId = window.setTimeout(tick, 16);
    else this.frameId = requestAnimationFrame(tick);
  }

  private afterDraw(cb: () => void) {
    const gl = this.renderer.getContext() as WebGL2RenderingContext;
    const sync = gl.fenceSync(gl.SYNC_GPU_COMMANDS_COMPLETE, 0);
    gl.flush();
    const poll = () => {
      if (!this.running) return;
      const state = sync && gl.getSyncParameter(sync, gl.SYNC_STATUS);
      if (state === gl.UNSIGNALED) {
        this.frameId = window.setTimeout(poll, 5);
      } else {
        if (sync) gl.deleteSync(sync);
        this.frameId = window.setTimeout(cb, 80);
      }
    };
    this.frameId = window.setTimeout(poll, 5);
  }

  private onKeyDown = (e: KeyboardEvent) => {
    if (!this.playActive) return;
    if (e.code === 'Escape') {
      this.callbacks.onPauseRequest();
      return;
    }
    if (e.code === 'KeyE') {
      this.callbacks.onToggleInventory();
      return;
    }
    if (e.code === 'F5') {
      e.preventDefault();
      this.cycleCameraMode();
      return;
    }
    if (this.paused) return;

    if (e.code === 'KeyF') {
      this.tryPlaceOrUse();
      return;
    }

    this.heldKeys.add(e.code);
    if (e.code === 'Space') this.jumpBuffer = 0.14;
    if (e.code.startsWith('Digit')) {
      const idx = parseInt(e.code.replace('Digit', ''), 10) - 1;
      if (idx >= 0 && idx <= 8) this.selectHotbar(idx);
    }
  };

  private onKeyUp = (e: KeyboardEvent) => {
    this.heldKeys.delete(e.code);
  };

  private onBlur = () => {
    this.heldKeys.clear();
    this.miningMouseHeld = false;
    this.touchMineHeld = false;
    this.touchCrouch = false;
  };

  private onMouseMove = (e: MouseEvent) => {
    if (!this.playActive || this.paused) return;
    if (document.pointerLockElement === this.renderer.domElement) {
      this.yaw -= e.movementX * 0.0022;
      this.pitch = THREE.MathUtils.clamp(this.pitch - e.movementY * 0.0022, -1.52, 1.52);
    }
  };

  private onMouseDown = (e: MouseEvent) => {
    if (!this.playActive || this.paused) return;
    if (e.target !== this.renderer.domElement) return;
    if (document.pointerLockElement !== this.renderer.domElement) {
      this.requestPointerLock();
      return;
    }
    if (e.button === 0) {
      const hitEnemy = this.tryPrimaryAttack();
      if (!hitEnemy) {
        this.miningMouseHeld = true;
      }
    } else if (e.button === 2 && this.placeCooldown <= 0) {
      this.placeCooldown = 0.18;
      this.tryPlaceOrUse();
    }
  };

  private onMouseUp = (e: MouseEvent) => {
    if (e.button === 0) {
      this.miningMouseHeld = false;
      this.miningProgress = 0;
    }
  };

  private onContextMenu = (e: MouseEvent) => {
    if (this.playActive) e.preventDefault();
  };

  private onWheel = (e: WheelEvent) => {
    if (!this.playActive || this.paused) return;
    const dir = e.deltaY > 0 ? 1 : -1;
    this.selectHotbar((this.selectedHotbar + dir + 9) % 9);
  };

  private onPointerLockChange = () => {
    this.callbacks.onPointerLockChange(document.pointerLockElement === this.renderer.domElement);
  };

  private onResize = () => {
    const w = this.container.clientWidth || window.innerWidth;
    const h = this.container.clientHeight || window.innerHeight;
    this.camera.aspect = w / h;
    this.camera.updateProjectionMatrix();
    this.renderer.setSize(w, h);
  };

  private bindEvents() {
    window.addEventListener('keydown', this.onKeyDown);
    window.addEventListener('keyup', this.onKeyUp);
    window.addEventListener('blur', this.onBlur);
    window.addEventListener('mousemove', this.onMouseMove);
    window.addEventListener('mousedown', this.onMouseDown);
    window.addEventListener('mouseup', this.onMouseUp);
    window.addEventListener('contextmenu', this.onContextMenu);
    window.addEventListener('wheel', this.onWheel, { passive: true });
    document.addEventListener('pointerlockchange', this.onPointerLockChange);
    window.addEventListener('resize', this.onResize);
  }

  dispose() {
    this.running = false;
    cancelAnimationFrame(this.frameId);
    clearTimeout(this.frameId);
    window.removeEventListener('keydown', this.onKeyDown);
    window.removeEventListener('keyup', this.onKeyUp);
    window.removeEventListener('blur', this.onBlur);
    window.removeEventListener('mousemove', this.onMouseMove);
    window.removeEventListener('mousedown', this.onMouseDown);
    window.removeEventListener('mouseup', this.onMouseUp);
    window.removeEventListener('contextmenu', this.onContextMenu);
    window.removeEventListener('wheel', this.onWheel);
    document.removeEventListener('pointerlockchange', this.onPointerLockChange);
    window.removeEventListener('resize', this.onResize);

    this.worker.terminate();
    this.wildlife.dispose();
    this.settlers.clear();
    this.hostiles.clear();
    this.playerVisuals.dispose(this.scene, this.camera);
    for (const col of this.columns.values()) this.disposeColumn(col);
    this.columns.clear();
    this.atlasTexture.dispose();
    this.opaqueMat.dispose();
    this.waterMat.dispose();
    this.highlightMesh.geometry.dispose();
    this.particleMesh.geometry.dispose();
    (this.particleMesh.material as THREE.Material).dispose();
    this.renderer.dispose();
    if (this.renderer.domElement.parentNode === this.container) {
      this.container.removeChild(this.renderer.domElement);
    }
  }
}

export { WORLD_HEIGHT };
