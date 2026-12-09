import { useCallback, useEffect, useRef, useState } from 'react';
import {
  Backpack,
  Camera,
  Compass,
  Heart,
  Home,
  Pause,
  Play,
  RotateCcw,
  Save,
  Smartphone,
  Sparkles,
  Volume2,
  VolumeX,
} from 'lucide-react';
import { CraftingModal } from './components/CraftingModal.tsx';
import { ItemIcon } from './components/ItemIcon.tsx';
import { TouchControls } from './components/TouchControls.tsx';
import { TradeModal } from './components/TradeModal.tsx';
import {
  clearWorldSnapshot,
  loadWorldSnapshot,
  saveWorldSnapshot,
  type SavedWorldData,
} from './engine/persistence.ts';
import { ITEM_REGISTRY } from './engine/registries.ts';
import type { SettlerProfession } from './engine/settlements.ts';
import { soundEngine } from './game/audio.ts';
import {
  type GameMode,
  type GraphicsTier,
  type HudSnapshot,
  type InventorySlot,
  VoxelEngine,
} from './game/VoxelEngine.ts';

type ScreenState = 'title' | 'playing';

const PRESET_SEEDS = ['TERRA-409', 'AETHER-PEAKS', 'VERDANT-BASIN'];

const INITIAL_HUD: HudSnapshot = {
  x: 8,
  y: 48,
  z: 8,
  biomeName: 'Lush Plains',
  biomeMood: 'Sunlit Meadow',
  timeOfDayLabel: 'Morning',
  health: 20,
  hunger: 20,
  targetName: null,
  targetProgress: 0,
  targetedSettler: null,
  nearestSettlement: null,
  cameraMode: '1p',
  crouching: false,
  fps: 60,
  loadedChunks: 0,
  dirtyChunksCount: 0,
  isUnderwater: false,
  isDead: false,
};

export default function App() {
  const mountRef = useRef<HTMLDivElement | null>(null);
  const engineRef = useRef<VoxelEngine | null>(null);

  const [screen, setScreen] = useState<ScreenState>('title');
  const [paused, setPaused] = useState(false);
  const [showCraft, setShowCraft] = useState(false);
  const [activeSettler, setActiveSettler] = useState<{ name: string; profession: SettlerProfession } | null>(null);
  const [pointerLocked, setPointerLocked] = useState(false);

  const [seedInput, setSeedInput] = useState('TERRA-409');
  const [mode, setMode] = useState<GameMode>('survival');
  const [tier, setTier] = useState<GraphicsTier>('mid');
  const [renderRadius, setRenderRadius] = useState(5);
  const [touchEnabled, setTouchEnabled] = useState(() =>
    typeof window !== 'undefined' && ('ontouchstart' in window || navigator.maxTouchPoints > 0),
  );
  const [muted, setMuted] = useState(false);

  const [hud, setHud] = useState<HudSnapshot>(INITIAL_HUD);
  const [inventory, setInventory] = useState<Array<InventorySlot | null>>(new Array(27).fill(null));
  const [selectedSlot, setSelectedSlot] = useState(0);
  const [atlasUrl, setAtlasUrl] = useState<string | null>(null);
  const [savedWorld, setSavedWorld] = useState<SavedWorldData | null>(null);
  const [saveNotice, setSaveNotice] = useState<string | null>(null);

  const screenRef = useRef(screen);
  screenRef.current = screen;
  const showCraftRef = useRef(showCraft);
  showCraftRef.current = showCraft;
  const activeSettlerRef = useRef(activeSettler);
  activeSettlerRef.current = activeSettler;
  const pausedRef = useRef(paused);
  pausedRef.current = paused;

  useEffect(() => {
    void loadWorldSnapshot().then((s) => {
      if (s) setSavedWorld(s);
    });
  }, []);

  const persistCurrentWorld = useCallback(async (announce = false) => {
    const eng = engineRef.current;
    if (!eng) return;
    const ok = await saveWorldSnapshot({
      seed: seedInput,
      mode,
      playerPos: { x: eng.playerPos.x, y: eng.playerPos.y, z: eng.playerPos.z },
      health: eng.health,
      hunger: eng.hunger,
      timeOfDay: eng.getTimeOfDay(),
      inventory: eng.inventory,
      deltas: eng.getDeltasObject(),
    });
    if (ok) {
      const refreshed = await loadWorldSnapshot();
      if (refreshed) setSavedWorld(refreshed);
      if (announce) {
        setSaveNotice('World Saved');
        window.setTimeout(() => setSaveNotice(null), 1800);
      }
    }
  }, [mode, seedInput]);

  useEffect(() => {
    if (!mountRef.current) return;
    const eng = new VoxelEngine(mountRef.current, {
      onHudUpdate: (snap) => setHud(snap),
      onInventoryChange: (slots, sel) => {
        setInventory(slots);
        setSelectedSlot(sel);
      },
      onDirtyEdit: () => {
        // Incremental delta tracked inside engine; autosave runs periodically
      },
      onAtlasReady: (url) => setAtlasUrl(url),
      onPointerLockChange: (locked) => setPointerLocked(locked),
      onInteractSettler: (settler) => {
        if (screenRef.current !== 'playing') return;
        setShowCraft(false);
        setActiveSettler(settler);
        engineRef.current?.setPaused(true);
        if (document.pointerLockElement) document.exitPointerLock();
      },
      onToggleInventory: () => {
        if (screenRef.current !== 'playing') return;
        if (activeSettlerRef.current) {
          setActiveSettler(null);
          engineRef.current?.setPaused(pausedRef.current);
          return;
        }
        const next = !showCraftRef.current;
        setShowCraft(next);
        engineRef.current?.setPaused(next || pausedRef.current);
        if (next && document.pointerLockElement) document.exitPointerLock();
      },
      onPauseRequest: () => {
        if (screenRef.current !== 'playing') return;
        if (activeSettlerRef.current) {
          setActiveSettler(null);
          engineRef.current?.setPaused(pausedRef.current);
          return;
        }
        if (showCraftRef.current) {
          setShowCraft(false);
          engineRef.current?.setPaused(false);
          return;
        }
        const next = !pausedRef.current;
        setPaused(next);
        engineRef.current?.setPaused(next);
      },
    });
    engineRef.current = eng;

    return () => {
      eng.dispose();
      engineRef.current = null;
    };
  }, []);

  // Periodic autosave every 18s while playing
  useEffect(() => {
    if (screen !== 'playing') return;
    const id = window.setInterval(() => {
      void persistCurrentWorld(false);
    }, 18000);
    return () => window.clearInterval(id);
  }, [screen, persistCurrentWorld]);

  const startNewWorld = useCallback(async () => {
    const eng = engineRef.current;
    if (!eng) return;
    await clearWorldSnapshot();
    setSavedWorld(null);
    eng.resetWorld(seedInput.trim() || 'TERRA-409', mode);
    eng.setGraphicsTier(tier);
    eng.setPlayActive(true);
    eng.setPaused(false);
    setPaused(false);
    setShowCraft(false);
    setActiveSettler(null);
    setScreen('playing');
    if (!touchEnabled) eng.requestPointerLock();
  }, [seedInput, mode, tier, touchEnabled]);

  const resumeSavedWorld = useCallback(() => {
    const eng = engineRef.current;
    if (!eng || !savedWorld) return;
    setSeedInput(String(savedWorld.seed));
    setMode(savedWorld.mode);
    eng.resetWorld(savedWorld.seed, savedWorld.mode, savedWorld);
    eng.setGraphicsTier(tier);
    eng.setPlayActive(true);
    eng.setPaused(false);
    setPaused(false);
    setShowCraft(false);
    setActiveSettler(null);
    setScreen('playing');
    if (!touchEnabled) eng.requestPointerLock();
  }, [savedWorld, tier, touchEnabled]);

  // Title screen keyboard Enter/Space start shortcut
  useEffect(() => {
    if (screen !== 'title') return;
    const onKey = (e: KeyboardEvent) => {
      if (document.activeElement?.tagName === 'INPUT') return;
      if (e.code === 'Enter' || e.code === 'Space') {
        e.preventDefault();
        if (savedWorld) resumeSavedWorld();
        else void startNewWorld();
      }
    };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, [screen, savedWorld, resumeSavedWorld, startNewWorld]);

  const toggleMute = () => {
    const next = !muted;
    setMuted(next);
    soundEngine.setMuted(next);
  };

  const handleTierChange = (nextTier: GraphicsTier) => {
    setTier(nextTier);
    engineRef.current?.setGraphicsTier(nextTier);
    setRenderRadius(nextTier === 'low' ? 3 : nextTier === 'mid' ? 5 : 7);
  };

  const handleRadiusChange = (val: number) => {
    setRenderRadius(val);
    engineRef.current?.setRenderRadius(val);
  };

  const cameraModeLabel =
    hud.cameraMode === '1p' ? '1P' : hud.cameraMode === '3p_back' ? '3P Back' : '3P Front';

  const modalOpen = paused || showCraft || activeSettler !== null || hud.isDead;

  return (
    <div className="relative h-full w-full overflow-hidden bg-slate-950 font-sans text-slate-100">
      {/* Isolated WebGL Mount Container */}
      <div ref={mountRef} className="fixed inset-0 z-0" />

      {/* TITLE SCREEN */}
      {screen === 'title' && (
        <div className="pointer-events-auto fixed inset-0 z-20 flex flex-col justify-between bg-gradient-to-b from-slate-950/65 via-slate-950/20 to-slate-950/85 p-6 md:p-10">
          <div className="flex items-start justify-between">
            <div>
              {/* Bespoke Inline SVG Emblem */}
              <svg width="290" height="62" viewBox="0 0 290 62" fill="none" className="drop-shadow-lg">
                <polygon points="24,6 44,17 44,39 24,50 4,39 4,17" fill="#1e293b" stroke="#38bdf8" strokeWidth="2.5" />
                <polygon points="24,6 44,17 24,28 4,17" fill="#34d399" fillOpacity="0.88" />
                <polygon points="24,28 44,17 44,39 24,50" fill="#0ea5e9" fillOpacity="0.72" />
                <text x="58" y="34" fill="#f8fafc" fontSize="28" fontWeight="800" letterSpacing="4" fontFamily="system-ui, sans-serif">
                  TERRAVOX
                </text>
                <text x="59" y="50" fill="#94a3b8" fontSize="10.5" fontWeight="600" letterSpacing="2.4" fontFamily="system-ui, sans-serif">
                  PROCEDURAL VOXEL FRONTIER
                </text>
              </svg>
            </div>
            <button
              type="button"
              onClick={toggleMute}
              className="flex h-10 w-10 items-center justify-center rounded-lg border border-slate-700 bg-slate-900/90 text-slate-200 hover:border-slate-500"
              aria-label="Toggle Sound"
            >
              {muted ? <VolumeX className="h-4 w-4" /> : <Volume2 className="h-4 w-4" />}
            </button>
          </div>

          <div className="mx-auto flex w-full max-w-md flex-col gap-3 rounded-xl border border-slate-700/80 bg-slate-900/92 p-5 shadow-2xl">
            <div className="flex items-center justify-between gap-2">
              <label className="text-xs font-semibold tracking-wider text-slate-400">WORLD SEED</label>
              <div className="flex gap-1">
                {PRESET_SEEDS.map((s) => (
                  <button
                    key={s}
                    type="button"
                    onClick={() => setSeedInput(s)}
                    className={`rounded px-2 py-0.5 text-[10px] font-semibold ${
                      seedInput === s ? 'bg-emerald-500/25 text-emerald-300' : 'bg-slate-800 text-slate-400 hover:text-slate-200'
                    }`}
                  >
                    {s}
                  </button>
                ))}
              </div>
            </div>

            <input
              type="text"
              value={seedInput}
              onChange={(e) => setSeedInput(e.target.value)}
              placeholder="Enter world seed..."
              className="w-full rounded-lg border border-slate-700 bg-slate-950 px-3 py-2 text-sm font-mono text-white outline-none focus:border-emerald-400"
            />

            <div className="grid grid-cols-2 gap-2">
              <button
                type="button"
                onClick={() => setMode('survival')}
                className={`rounded-lg border py-2 text-xs font-bold tracking-wider ${
                  mode === 'survival'
                    ? 'border-emerald-400 bg-emerald-500/20 text-emerald-200'
                    : 'border-slate-700 bg-slate-800/70 text-slate-400'
                }`}
              >
                SURVIVAL
              </button>
              <button
                type="button"
                onClick={() => setMode('creative')}
                className={`rounded-lg border py-2 text-xs font-bold tracking-wider ${
                  mode === 'creative'
                    ? 'border-sky-400 bg-sky-500/20 text-sky-200'
                    : 'border-slate-700 bg-slate-800/70 text-slate-400'
                }`}
              >
                CREATIVE FLIGHT
              </button>
            </div>

            {savedWorld && (
              <button
                type="button"
                onClick={resumeSavedWorld}
                className="flex w-full items-center justify-center gap-2 rounded-lg bg-emerald-500 py-2.5 text-sm font-bold tracking-wide text-slate-950 hover:bg-emerald-400"
              >
                <Play className="h-4 w-4 fill-current" />
                CONTINUE SAVED WORLD ({String(savedWorld.seed)})
              </button>
            )}

            <button
              type="button"
              onClick={() => void startNewWorld()}
              className={`flex w-full items-center justify-center gap-2 rounded-lg py-2.5 text-sm font-bold tracking-wide ${
                savedWorld
                  ? 'border border-slate-600 bg-slate-800 text-slate-100 hover:bg-slate-700'
                  : 'bg-emerald-500 text-slate-950 hover:bg-emerald-400'
              }`}
            >
              <Sparkles className="h-4 w-4" />
              {savedWorld ? 'GENERATE NEW WORLD' : 'ENTER WORLD'}
            </button>
          </div>

          <div className="text-center text-xs font-medium tracking-wider text-slate-300">
            WASD Move · Space Jump · F5 Camera · Ctrl/C Sneak · Click Mine/Attack · Right-Click/F Place/Talk · E Craft · Esc Pause
          </div>
        </div>
      )}

      {/* IN-GAME HUD (Low occlusion, pointer-events: none wrapper, no backdrop-filter) */}
      {screen === 'playing' && (
        <>
          <div className="pointer-events-none fixed inset-0 z-10 flex flex-col justify-between p-3 md:p-4">
            {/* Top Perimeter Clusters */}
            <div className="flex items-start justify-between gap-2">
              {/* Top-Left World & Survival Cluster */}
              <div className="flex flex-col gap-1.5 rounded-lg border border-slate-700/75 bg-slate-900/85 px-3 py-2 text-xs">
                <div className="flex items-center gap-2 font-bold text-emerald-300">
                  <Compass className="h-3.5 w-3.5" />
                  <span>{hud.biomeName}</span>
                  <span className="font-normal text-slate-400">· {hud.timeOfDayLabel}</span>
                </div>
                <div className="font-mono text-[11px] text-slate-300 tabular-nums">
                  XYZ {hud.x}, {hud.y}, {hud.z} · {hud.fps} FPS · {hud.loadedChunks} Chunks
                </div>
                {hud.nearestSettlement && (
                  <div className="flex items-center gap-1.5 text-[11px] text-amber-300 tabular-nums">
                    <Home className="h-3 w-3" />
                    <span>
                      Settlement {hud.nearestSettlement.dist}m {hud.nearestSettlement.bearing}
                    </span>
                  </div>
                )}
                {mode === 'survival' && (
                  <div className="mt-0.5 flex items-center gap-3 tabular-nums">
                    <div className="flex items-center gap-1.5">
                      <Heart className="h-3.5 w-3.5 fill-rose-400 text-rose-400" />
                      <div className="h-2 w-20 overflow-hidden rounded-full bg-slate-800">
                        <div className="h-full bg-rose-500" style={{ width: `${(hud.health / 20) * 100}%` }} />
                      </div>
                    </div>
                    <div className="flex items-center gap-1.5">
                      <span className="text-[10px] font-bold text-amber-300">FOOD</span>
                      <div className="h-2 w-16 overflow-hidden rounded-full bg-slate-800">
                        <div className="h-full bg-amber-400" style={{ width: `${(hud.hunger / 20) * 100}%` }} />
                      </div>
                    </div>
                  </div>
                )}
              </div>

              {/* Top-Right Compact Controls */}
              <div className="pointer-events-auto flex items-center gap-1.5">
                {saveNotice && (
                  <span className="rounded-md border border-emerald-500/40 bg-emerald-950/90 px-2.5 py-1 text-xs font-semibold text-emerald-300">
                    {saveNotice}
                  </span>
                )}
                <button
                  type="button"
                  onClick={() => engineRef.current?.cycleCameraMode()}
                  title="Cycle Camera Angle (F5)"
                  className="flex h-9 items-center gap-1.5 rounded-lg border border-slate-700 bg-slate-900/85 px-2.5 text-xs font-semibold text-sky-200 hover:border-sky-500"
                >
                  <Camera className="h-3.5 w-3.5" />
                  <span>{cameraModeLabel}</span>
                </button>
                <button
                  type="button"
                  onClick={() => setTouchEnabled((v) => !v)}
                  title="Toggle Android Touch HUD"
                  className={`flex h-9 items-center gap-1.5 rounded-lg border px-2.5 text-xs font-semibold ${
                    touchEnabled
                      ? 'border-amber-400/70 bg-amber-950/85 text-amber-200'
                      : 'border-slate-700 bg-slate-900/85 text-slate-300'
                  }`}
                >
                  <Smartphone className="h-3.5 w-3.5" />
                  <span className="hidden sm:inline">Touch</span>
                </button>
                <button
                  type="button"
                  onClick={toggleMute}
                  className="flex h-9 w-9 items-center justify-center rounded-lg border border-slate-700 bg-slate-900/85 text-slate-200"
                  aria-label="Toggle Mute"
                >
                  {muted ? <VolumeX className="h-4 w-4" /> : <Volume2 className="h-4 w-4" />}
                </button>
                <button
                  type="button"
                  onClick={() => {
                    setPaused(true);
                    engineRef.current?.setPaused(true);
                  }}
                  className="flex h-9 w-9 items-center justify-center rounded-lg border border-slate-700 bg-slate-900/85 text-slate-200"
                  aria-label="Pause"
                >
                  <Pause className="h-4 w-4" />
                </button>
              </div>
            </div>

            {/* Center Reticle & Target Readout */}
            {!modalOpen && (
              <div className="flex flex-col items-center justify-center gap-2">
                {!pointerLocked && !touchEnabled && (
                  <button
                    type="button"
                    onClick={() => engineRef.current?.requestPointerLock()}
                    className="pointer-events-auto mb-3 rounded-md border border-amber-400/50 bg-slate-900/90 px-3 py-1 text-xs font-semibold text-amber-200"
                  >
                    Click viewport to lock look
                  </button>
                )}
                <div className="relative flex h-6 w-6 items-center justify-center">
                  <div className="h-0.5 w-4 bg-white/85 shadow" />
                  <div className="absolute h-4 w-0.5 bg-white/85 shadow" />
                </div>
                {hud.targetedSettler ? (
                  <div className="rounded border border-emerald-400/60 bg-slate-950/85 px-3 py-1 text-[11px] font-semibold text-emerald-300">
                    Right-Click / F · Barter with {hud.targetedSettler.name} ({hud.targetedSettler.profession})
                  </div>
                ) : (
                  hud.targetName && (
                    <div className="flex flex-col items-center gap-1 rounded bg-slate-950/80 px-2.5 py-0.5 text-[11px] font-medium text-slate-200">
                      <span>{hud.targetName}</span>
                      {hud.targetProgress > 0.02 && (
                        <div className="h-1 w-20 overflow-hidden rounded-full bg-slate-800">
                          <div className="h-full bg-amber-400" style={{ width: `${Math.min(100, hud.targetProgress * 100)}%` }} />
                        </div>
                      )}
                    </div>
                  )
                )}
              </div>
            )}

            {/* Bottom-Center Hotbar */}
            <div className="flex items-center justify-center">
              <div className="pointer-events-auto flex items-center gap-1 rounded-xl border border-slate-700/85 bg-slate-900/92 p-1.5 shadow-xl">
                {inventory.slice(0, 9).map((slot, idx) => {
                  const active = idx === selectedSlot;
                  const def = slot ? ITEM_REGISTRY[slot.itemId] : null;
                  return (
                    <button
                      key={idx}
                      type="button"
                      onClick={() => engineRef.current?.selectHotbar(idx)}
                      title={def ? def.name : `Slot ${idx + 1}`}
                      className={`relative flex h-11 w-11 items-center justify-center rounded-lg border transition ${
                        active
                          ? 'border-amber-400 bg-slate-800 shadow-[0_0_0_1px_rgba(251,191,36,0.5)]'
                          : 'border-slate-800 bg-slate-950/75 hover:border-slate-600'
                      }`}
                    >
                      {slot && <ItemIcon itemId={slot.itemId} atlasUrl={atlasUrl} size={26} />}
                      {slot && slot.count > 1 && (
                        <span className="absolute right-1 bottom-0.5 text-[10px] font-bold text-white tabular-nums">
                          {slot.count}
                        </span>
                      )}
                      {slot?.durability !== undefined && def?.maxDurability && (
                        <div className="absolute right-1 bottom-0.5 left-1 h-1 overflow-hidden rounded-full bg-slate-950">
                          <div
                            className="h-full bg-emerald-400"
                            style={{ width: `${(slot.durability / def.maxDurability) * 100}%` }}
                          />
                        </div>
                      )}
                    </button>
                  );
                })}
                <button
                  type="button"
                  onClick={() => {
                    setShowCraft(true);
                    engineRef.current?.setPaused(true);
                  }}
                  className="ml-1 flex h-11 items-center gap-1 rounded-lg border border-amber-500/40 bg-amber-950/70 px-2.5 text-xs font-bold text-amber-200 hover:bg-amber-900/80"
                >
                  <Backpack className="h-4 w-4" />
                  <span className="hidden sm:inline">Craft</span>
                </button>
              </div>
            </div>
          </div>

          {/* Underwater tint */}
          {hud.isUnderwater && (
            <div className="pointer-events-none fixed inset-0 z-0 bg-sky-700/25" />
          )}

          {/* Touch Controls Overlay */}
          {touchEnabled && !modalOpen && (
            <TouchControls
              engine={engineRef.current}
              cameraMode={hud.cameraMode}
              crouching={hud.crouching}
              canTalk={hud.targetedSettler !== null}
              onOpenCraft={() => {
                setShowCraft(true);
                engineRef.current?.setPaused(true);
              }}
            />
          )}

          {/* Settler Barter Modal */}
          {activeSettler && engineRef.current && (
            <TradeModal
              settlerName={activeSettler.name}
              profession={activeSettler.profession}
              engine={engineRef.current}
              inventory={inventory}
              atlasUrl={atlasUrl}
              onClose={() => {
                setActiveSettler(null);
                engineRef.current?.setPaused(paused);
                if (!touchEnabled && !paused) engineRef.current?.requestPointerLock();
              }}
            />
          )}

          {/* Crafting & Pack Modal */}
          {showCraft && engineRef.current && (
            <CraftingModal
              engine={engineRef.current}
              inventory={inventory}
              mode={mode}
              atlasUrl={atlasUrl}
              onClose={() => {
                setShowCraft(false);
                engineRef.current?.setPaused(paused);
                if (!touchEnabled && !paused) engineRef.current?.requestPointerLock();
              }}
            />
          )}

          {/* Death Recovery Modal */}
          {hud.isDead && (
            <div className="fixed inset-0 z-30 flex items-center justify-center bg-rose-950/80 p-4">
              <div className="flex w-full max-w-sm flex-col items-center gap-4 rounded-xl border border-rose-500/40 bg-slate-900 p-6 text-center shadow-2xl">
                <h2 className="text-xl font-extrabold tracking-wide text-rose-300">YOU FELL IN THE FRONTIER</h2>
                <p className="text-sm text-slate-300">Your world modifications remain intact.</p>
                <button
                  type="button"
                  onClick={() => engineRef.current?.respawnPlayer()}
                  className="flex w-full items-center justify-center gap-2 rounded-lg bg-emerald-500 py-2.5 text-sm font-bold text-slate-950 hover:bg-emerald-400"
                >
                  <RotateCcw className="h-4 w-4" />
                  RESPAWN AT SAFE GROUND
                </button>
              </div>
            </div>
          )}

          {/* Pause & Android Performance Tier Modal */}
          {paused && (
            <div className="fixed inset-0 z-30 flex items-center justify-center bg-slate-950/80 p-4">
              <div className="flex w-full max-w-md flex-col gap-4 rounded-xl border border-slate-700 bg-slate-900 p-6 shadow-2xl">
                <div className="flex items-center justify-between">
                  <h2 className="text-lg font-extrabold tracking-wide">PAUSED &amp; ANDROID PROFILE</h2>
                  <span className="font-mono text-xs text-slate-400">Seed: {seedInput}</span>
                </div>

                <div>
                  <div className="mb-1.5 text-xs font-semibold tracking-wider text-slate-400">GRAPHICS &amp; FPS TARGET TIER</div>
                  <div className="grid grid-cols-3 gap-2">
                    {([
                      ['low', 'Low (30fps)'],
                      ['mid', 'Mid (60fps)'],
                      ['high', 'Flagship'],
                    ] as const).map(([id, label]) => (
                      <button
                        key={id}
                        type="button"
                        onClick={() => handleTierChange(id)}
                        className={`rounded-lg border py-2 text-xs font-bold ${
                          tier === id
                            ? 'border-emerald-400 bg-emerald-500/20 text-emerald-200'
                            : 'border-slate-700 bg-slate-800 text-slate-400'
                        }`}
                      >
                        {label}
                      </button>
                    ))}
                  </div>
                </div>

                <div>
                  <div className="mb-1 flex justify-between text-xs font-semibold text-slate-400">
                    <span>RENDER DISTANCE</span>
                    <span className="font-mono text-slate-200">{renderRadius} Chunks ({renderRadius * 16}m)</span>
                  </div>
                  <input
                    type="range"
                    min={3}
                    max={8}
                    value={renderRadius}
                    onChange={(e) => handleRadiusChange(Number(e.target.value))}
                    className="w-full accent-emerald-400"
                  />
                </div>

                <div className="grid grid-cols-2 gap-2">
                  <button
                    type="button"
                    onClick={() => {
                      const next: GameMode = mode === 'survival' ? 'creative' : 'survival';
                      setMode(next);
                      engineRef.current?.setMode(next);
                    }}
                    className="rounded-lg border border-slate-700 bg-slate-800 py-2 text-xs font-semibold text-slate-200 hover:border-slate-500"
                  >
                    Mode: {mode === 'survival' ? 'Survival' : 'Creative'}
                  </button>
                  <button
                    type="button"
                    onClick={() => void persistCurrentWorld(true)}
                    className="flex items-center justify-center gap-1.5 rounded-lg border border-sky-500/50 bg-sky-950/70 py-2 text-xs font-semibold text-sky-200 hover:bg-sky-900/70"
                  >
                    <Save className="h-3.5 w-3.5" />
                    Save Deltas ({hud.dirtyChunksCount})
                  </button>
                </div>

                <div className="mt-1 flex flex-col gap-2">
                  <button
                    type="button"
                    onClick={() => {
                      setPaused(false);
                      engineRef.current?.setPaused(false);
                      if (!touchEnabled) engineRef.current?.requestPointerLock();
                    }}
                    className="w-full rounded-lg bg-emerald-500 py-2.5 text-sm font-bold text-slate-950 hover:bg-emerald-400"
                  >
                    RESUME WORLD
                  </button>
                  <button
                    type="button"
                    onClick={async () => {
                      await persistCurrentWorld(false);
                      setPaused(false);
                      engineRef.current?.setPaused(false);
                      engineRef.current?.setPlayActive(false);
                      setScreen('title');
                    }}
                    className="w-full rounded-lg border border-slate-700 bg-slate-800 py-2 text-xs font-semibold text-slate-300 hover:bg-slate-700"
                  >
                    SAVE &amp; RETURN TO TITLE
                  </button>
                </div>
              </div>
            </div>
          )}
        </>
      )}
    </div>
  );
}
