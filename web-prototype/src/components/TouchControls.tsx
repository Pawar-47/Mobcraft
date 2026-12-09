import { useRef, useState } from 'react';
import type { CameraMode, VoxelEngine } from '../game/VoxelEngine.ts';

interface TouchControlsProps {
  engine: VoxelEngine | null;
  cameraMode: CameraMode;
  crouching: boolean;
  canTalk: boolean;
  onOpenCraft: () => void;
}

export function TouchControls({ engine, cameraMode, crouching, canTalk, onOpenCraft }: TouchControlsProps) {
  const [stickOffset, setStickOffset] = useState({ x: 0, y: 0 });
  const stickOrigin = useRef<{ id: number; x: number; y: number } | null>(null);
  const lookTouch = useRef<{ id: number; x: number; y: number } | null>(null);

  const onStickStart = (e: React.TouchEvent) => {
    e.stopPropagation();
    const t = e.changedTouches[0];
    stickOrigin.current = { id: t.identifier, x: t.clientX, y: t.clientY };
  };

  const onStickMove = (e: React.TouchEvent) => {
    e.stopPropagation();
    if (!stickOrigin.current) return;
    for (let i = 0; i < e.changedTouches.length; i++) {
      const t = e.changedTouches[i];
      if (t.identifier === stickOrigin.current.id) {
        const dx = t.clientX - stickOrigin.current.x;
        const dy = t.clientY - stickOrigin.current.y;
        const maxR = 42;
        const dist = Math.hypot(dx, dy);
        const clamped = dist > maxR ? maxR / dist : 1;
        const nx = (dx * clamped) / maxR;
        const ny = (dy * clamped) / maxR;
        setStickOffset({ x: nx * maxR, y: ny * maxR });
        engine?.setTouchMove(nx, ny);
      }
    }
  };

  const onStickEnd = (e: React.TouchEvent) => {
    e.stopPropagation();
    stickOrigin.current = null;
    setStickOffset({ x: 0, y: 0 });
    engine?.setTouchMove(0, 0);
  };

  const onLookStart = (e: React.TouchEvent) => {
    const t = e.changedTouches[0];
    lookTouch.current = { id: t.identifier, x: t.clientX, y: t.clientY };
  };

  const onLookMove = (e: React.TouchEvent) => {
    if (!lookTouch.current) return;
    for (let i = 0; i < e.changedTouches.length; i++) {
      const t = e.changedTouches[i];
      if (t.identifier === lookTouch.current.id) {
        const dx = t.clientX - lookTouch.current.x;
        const dy = t.clientY - lookTouch.current.y;
        lookTouch.current.x = t.clientX;
        lookTouch.current.y = t.clientY;
        engine?.addTouchLook(dx, dy);
      }
    }
  };

  const onLookEnd = () => {
    lookTouch.current = null;
  };

  const camLabel = cameraMode === '1p' ? '1P' : cameraMode === '3p_back' ? '3P-B' : '3P-F';

  return (
    <div className="pointer-events-none fixed inset-0 z-10 select-none touch-none">
      {/* Right-half invisible touch-look pad */}
      <div
        className="pointer-events-auto absolute top-14 right-0 bottom-28 left-1/2"
        onTouchStart={onLookStart}
        onTouchMove={onLookMove}
        onTouchEnd={onLookEnd}
        onTouchCancel={onLookEnd}
      />

      {/* Left virtual thumbstick + Sneak toggle */}
      <div className="pointer-events-auto absolute bottom-20 left-6 flex items-end gap-3">
        <div
          className="flex h-28 w-28 items-center justify-center rounded-full border border-white/25 bg-slate-900/45"
          onTouchStart={onStickStart}
          onTouchMove={onStickMove}
          onTouchEnd={onStickEnd}
          onTouchCancel={onStickEnd}
        >
          <div
            className="h-12 w-12 rounded-full border border-amber-200/70 bg-amber-400/70 shadow-md"
            style={{ transform: `translate(${stickOffset.x}px, ${stickOffset.y}px)` }}
          />
        </div>
        <button
          type="button"
          onTouchStart={(e) => {
            e.stopPropagation();
            engine?.setCrouch(!crouching);
          }}
          className={`flex h-11 w-14 items-center justify-center rounded-xl border text-[11px] font-bold tracking-wider active:scale-95 ${
            crouching
              ? 'border-amber-300 bg-amber-600/80 text-white'
              : 'border-white/25 bg-slate-900/70 text-slate-200'
          }`}
        >
          SNEAK
        </button>
      </div>

      {/* Right thumb action cluster */}
      <div className="pointer-events-auto absolute right-6 bottom-20 flex items-end gap-3">
        <div className="flex flex-col gap-2.5">
          {canTalk && (
            <button
              type="button"
              onTouchStart={(e) => { e.stopPropagation(); engine?.triggerInteract(); }}
              className="flex h-12 w-14 items-center justify-center rounded-xl border border-emerald-300/60 bg-emerald-600/85 text-xs font-bold tracking-wider text-white active:scale-95"
            >
              TALK
            </button>
          )}
          <button
            type="button"
            onTouchStart={(e) => { e.stopPropagation(); engine?.setTouchMine(true); }}
            onTouchEnd={(e) => { e.stopPropagation(); engine?.setTouchMine(false); }}
            onTouchCancel={() => engine?.setTouchMine(false)}
            className="flex h-14 w-14 items-center justify-center rounded-xl border border-rose-300/40 bg-rose-900/70 text-xs font-bold tracking-wider text-rose-100 active:scale-95"
          >
            MINE
          </button>
          <button
            type="button"
            onTouchStart={(e) => { e.stopPropagation(); engine?.triggerPlaceAction(); }}
            className="flex h-14 w-14 items-center justify-center rounded-xl border border-emerald-300/40 bg-emerald-900/70 text-xs font-bold tracking-wider text-emerald-100 active:scale-95"
          >
            PLACE
          </button>
        </div>
        <div className="flex flex-col gap-2.5">
          <button
            type="button"
            onTouchStart={(e) => { e.stopPropagation(); engine?.cycleCameraMode(); }}
            className="flex h-10 w-14 items-center justify-center rounded-xl border border-sky-300/40 bg-slate-900/80 text-[11px] font-bold text-sky-200 active:scale-95"
          >
            {camLabel}
          </button>
          <button
            type="button"
            onTouchStart={(e) => { e.stopPropagation(); onOpenCraft(); }}
            className="flex h-12 w-14 items-center justify-center rounded-xl border border-amber-300/40 bg-slate-900/80 text-xs font-semibold text-amber-200 active:scale-95"
          >
            CRAFT
          </button>
          <button
            type="button"
            onTouchStart={(e) => { e.stopPropagation(); engine?.triggerTouchJump(); }}
            className="flex h-16 w-16 items-center justify-center rounded-full border border-sky-300/45 bg-slate-900/75 text-xs font-bold tracking-wider text-sky-100 active:scale-95"
          >
            JUMP
          </button>
        </div>
      </div>
    </div>
  );
}
