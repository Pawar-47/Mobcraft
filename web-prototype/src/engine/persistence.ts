import { GENERATOR_VERSION, type VoxelEdit } from './worldGen.ts';
import type { GameMode, InventorySlot } from '../game/VoxelEngine.ts';

export interface SavedWorldData {
  version: number;
  generatorVersion: number;
  seed: string | number;
  mode: GameMode;
  playerPos: { x: number; y: number; z: number };
  health: number;
  hunger: number;
  timeOfDay: number;
  inventory: Array<InventorySlot | null>;
  deltas: Record<string, VoxelEdit[]>;
  savedAt: number;
  checksum: number;
}

const DB_NAME = 'terravox_worlds_db';
const STORE_NAME = 'worlds';
const ACTIVE_KEY = 'primary_world';

function computeChecksum(payload: Omit<SavedWorldData, 'checksum'>): number {
  const str = JSON.stringify(payload);
  let h = 0x811c9dc5;
  for (let i = 0; i < str.length; i++) {
    h ^= str.charCodeAt(i);
    h = Math.imul(h, 0x01000193);
  }
  return h >>> 0;
}

function openDb(): Promise<IDBDatabase> {
  return new Promise((resolve, reject) => {
    if (typeof indexedDB === 'undefined') {
      reject(new Error('IndexedDB unavailable'));
      return;
    }
    const req = indexedDB.open(DB_NAME, 1);
    req.onupgradeneeded = () => {
      const db = req.result;
      if (!db.objectStoreNames.contains(STORE_NAME)) {
        db.createObjectStore(STORE_NAME);
      }
    };
    req.onsuccess = () => resolve(req.result);
    req.onerror = () => reject(req.error);
  });
}

export async function saveWorldSnapshot(
  input: Omit<SavedWorldData, 'version' | 'generatorVersion' | 'savedAt' | 'checksum'>,
): Promise<boolean> {
  const core: Omit<SavedWorldData, 'checksum'> = {
    version: 1,
    generatorVersion: GENERATOR_VERSION,
    savedAt: Date.now(),
    ...input,
  };
  const record: SavedWorldData = {
    ...core,
    checksum: computeChecksum(core),
  };

  try {
    const db = await openDb();
    await new Promise<void>((resolve, reject) => {
      const tx = db.transaction(STORE_NAME, 'readwrite');
      tx.objectStore(STORE_NAME).put(record, ACTIVE_KEY);
      tx.oncomplete = () => resolve();
      tx.onerror = () => reject(tx.error);
    });
    db.close();
    return true;
  } catch {
    try {
      localStorage.setItem(ACTIVE_KEY, JSON.stringify(record));
      return true;
    } catch {
      return false;
    }
  }
}

export async function loadWorldSnapshot(): Promise<SavedWorldData | null> {
  let record: SavedWorldData | null = null;
  try {
    const db = await openDb();
    record = await new Promise<SavedWorldData | null>((resolve, reject) => {
      const tx = db.transaction(STORE_NAME, 'readonly');
      const req = tx.objectStore(STORE_NAME).get(ACTIVE_KEY);
      req.onsuccess = () => resolve((req.result as SavedWorldData | undefined) ?? null);
      req.onerror = () => reject(req.error);
    });
    db.close();
  } catch {
    try {
      const raw = localStorage.getItem(ACTIVE_KEY);
      record = raw ? (JSON.parse(raw) as SavedWorldData) : null;
    } catch {
      return null;
    }
  }

  if (!record) return null;
  const { checksum, ...rest } = record;
  if (computeChecksum(rest) !== checksum) {
    return null; // Reject corrupted save
  }
  return record;
}

export async function clearWorldSnapshot(): Promise<void> {
  try {
    const db = await openDb();
    await new Promise<void>((resolve) => {
      const tx = db.transaction(STORE_NAME, 'readwrite');
      tx.objectStore(STORE_NAME).delete(ACTIVE_KEY);
      tx.oncomplete = () => resolve();
      tx.onerror = () => resolve();
    });
    db.close();
  } catch {
    // ignore
  }
  try {
    localStorage.removeItem(ACTIVE_KEY);
  } catch {
    // ignore
  }
}
