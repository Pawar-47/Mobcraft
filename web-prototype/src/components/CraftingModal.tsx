import { useState } from 'react';
import { Flame, Hammer, X } from 'lucide-react';
import {
  BlockId,
  CRAFTING_RECIPES,
  ITEM_REGISTRY,
  ItemId,
} from '../engine/registries.ts';
import type { GameMode, InventorySlot, VoxelEngine } from '../game/VoxelEngine.ts';
import { soundEngine } from '../game/audio.ts';
import { ItemIcon } from './ItemIcon.tsx';

interface CraftingModalProps {
  engine: VoxelEngine;
  inventory: Array<InventorySlot | null>;
  mode: GameMode;
  atlasUrl: string | null;
  onClose: () => void;
}

export function CraftingModal({ engine, inventory, mode, atlasUrl, onClose }: CraftingModalProps) {
  const [selectedSlot, setSelectedSlot] = useState<number | null>(null);

  const countOf = (itemId: ItemId) =>
    inventory.reduce((acc, s) => (s && s.itemId === itemId ? acc + s.count : acc), 0);

  const hasBenchNearby =
    mode === 'creative' ||
    inventory.some((s) => s?.itemId === ItemId.CraftBench) ||
    engine.hasNearbyBlock(BlockId.CraftBench, 6);

  const hasSmelterNearby =
    mode === 'creative' ||
    inventory.some((s) => s?.itemId === ItemId.SmelterBlock) ||
    engine.hasNearbyBlock(BlockId.Smelter, 6);

  const canCraft = (recipeIdx: number) => {
    const r = CRAFTING_RECIPES[recipeIdx];
    if (r.requiresBench && !hasBenchNearby) return false;
    if (r.requiresSmelter && !hasSmelterNearby) return false;
    return r.ingredients.every((ing) => countOf(ing.item) >= ing.count);
  };

  const handleCraft = (recipeIdx: number) => {
    const r = CRAFTING_RECIPES[recipeIdx];
    if (!canCraft(recipeIdx)) return;
    if (engine.consumeItems(r.ingredients)) {
      engine.giveItem(r.output, r.outputCount);
      soundEngine.playCraft();
    }
  };

  const handleSlotClick = (idx: number) => {
    if (selectedSlot === null) {
      if (inventory[idx]) setSelectedSlot(idx);
    } else {
      engine.swapInventorySlots(selectedSlot, idx);
      setSelectedSlot(null);
    }
  };

  const creativeCatalog = Object.values(ITEM_REGISTRY);

  return (
    <div className="fixed inset-0 z-30 flex items-center justify-center bg-slate-950/75 p-4">
      <div className="flex max-h-[88vh] w-full max-w-4xl flex-col overflow-hidden rounded-xl border border-slate-700 bg-slate-900 text-slate-100 shadow-2xl">
        <div className="flex items-center justify-between border-b border-slate-800 px-5 py-3.5">
          <div className="flex items-center gap-2.5">
            <Hammer className="h-5 w-5 text-amber-400" />
            <h2 className="text-base font-bold tracking-wide">
              {mode === 'creative' ? 'CREATIVE CATALOG & PACK' : 'FIELD PACK, CRAFTING & SMELTING'}
            </h2>
          </div>
          <button
            type="button"
            onClick={onClose}
            className="rounded-lg border border-slate-700 bg-slate-800 p-1.5 text-slate-300 hover:bg-slate-700 hover:text-white"
          >
            <X className="h-4 w-4" />
          </button>
        </div>

        <div className="grid flex-1 gap-5 overflow-y-auto p-5 md:grid-cols-[1.15fr_1fr]">
          {/* Left: Backpack & Hotbar */}
          <div>
            <div className="mb-2 flex items-center justify-between text-xs font-semibold tracking-wider text-slate-400">
              <span>PACK &amp; HOTBAR (CLICK TWO SLOTS TO SWAP)</span>
              {selectedSlot !== null && <span className="text-amber-400">Select destination slot</span>}
            </div>
            <div className="grid grid-cols-9 gap-1.5">
              {inventory.map((slot, idx) => {
                const def = slot ? ITEM_REGISTRY[slot.itemId] : null;
                const isHotbar = idx < 9;
                const isSelected = selectedSlot === idx;
                return (
                  <button
                    key={idx}
                    type="button"
                    onClick={() => handleSlotClick(idx)}
                    title={def ? def.name : 'Empty Slot'}
                    className={`relative flex aspect-square items-center justify-center rounded-md border transition ${
                      isSelected
                        ? 'border-amber-400 bg-amber-950/50'
                        : isHotbar
                        ? 'border-slate-600 bg-slate-800/95 hover:border-slate-400'
                        : 'border-slate-800 bg-slate-950/70 hover:border-slate-600'
                    }`}
                  >
                    {slot && <ItemIcon itemId={slot.itemId} atlasUrl={atlasUrl} size={28} />}
                    {slot && slot.count > 1 && (
                      <span className="absolute right-1 bottom-0.5 text-[11px] font-bold text-white tabular-nums drop-shadow">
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
                    {isHotbar && (
                      <span className="absolute top-0.5 left-1 text-[9px] text-slate-500">{idx + 1}</span>
                    )}
                  </button>
                );
              })}
            </div>
          </div>

          {/* Right: Data-driven Crafting & Smelting Recipes OR Creative Palette */}
          <div className="flex flex-col">
            <div className="mb-2 flex items-center justify-between text-xs font-semibold tracking-wider text-slate-400">
              <span>{mode === 'creative' ? 'GRANT ITEMS (CLICK TO ADD)' : 'RECIPES & SMELTING'}</span>
              {mode !== 'creative' && (
                <div className="flex items-center gap-2 text-[10px]">
                  <span className={hasBenchNearby ? 'text-emerald-300' : 'text-slate-500'}>
                    Bench {hasBenchNearby ? 'Ready' : 'Off'}
                  </span>
                  <span className={hasSmelterNearby ? 'text-orange-300' : 'text-slate-500'}>
                    Smelter {hasSmelterNearby ? 'Ready' : 'Off'}
                  </span>
                </div>
              )}
            </div>
            <div className="grid max-h-[54vh] gap-2 overflow-y-auto pr-1">
              {mode === 'creative' ? (
                <div className="grid grid-cols-5 gap-2">
                  {creativeCatalog.map((item) => (
                    <button
                      key={item.id}
                      type="button"
                      onClick={() => {
                        engine.giveItem(item.id, item.maxStack > 1 ? 16 : 1);
                        soundEngine.playCraft();
                      }}
                      className="flex flex-col items-center gap-1 rounded-lg border border-slate-700 bg-slate-800/80 p-2 text-center hover:border-amber-400"
                    >
                      <ItemIcon itemId={item.id} atlasUrl={atlasUrl} size={28} />
                      <span className="line-clamp-1 text-[10px] text-slate-300">{item.name}</span>
                    </button>
                  ))}
                </div>
              ) : (
                CRAFTING_RECIPES.map((recipe, idx) => {
                  const outDef = ITEM_REGISTRY[recipe.output];
                  const craftable = canCraft(idx);
                  const missingBench = Boolean(recipe.requiresBench && !hasBenchNearby);
                  const missingSmelter = Boolean(recipe.requiresSmelter && !hasSmelterNearby);
                  const badgeLabel = missingBench
                    ? 'Need Bench'
                    : missingSmelter
                    ? 'Need Smelter'
                    : craftable
                    ? recipe.requiresSmelter
                      ? 'Smelt'
                      : 'Craft'
                    : 'Locked';

                  return (
                    <button
                      key={recipe.id}
                      type="button"
                      disabled={!craftable}
                      onClick={() => handleCraft(idx)}
                      className={`flex items-center justify-between rounded-lg border px-3 py-2 text-left transition ${
                        craftable
                          ? 'border-emerald-600/60 bg-slate-800 hover:border-emerald-400 hover:bg-slate-750'
                          : 'cursor-not-allowed border-slate-800 bg-slate-950/60 opacity-55'
                      }`}
                    >
                      <div className="flex items-center gap-3">
                        <ItemIcon itemId={recipe.output} atlasUrl={atlasUrl} size={30} />
                        <div>
                          <div className="flex items-center gap-1.5 text-sm font-semibold text-slate-100">
                            <span>{outDef.name}</span>
                            <span className="text-xs text-amber-300">×{recipe.outputCount}</span>
                            {recipe.requiresSmelter && <Flame className="h-3.5 w-3.5 text-orange-400" />}
                          </div>
                          <div className="text-[11px] text-slate-400">
                            {recipe.ingredients
                              .map((ing) => `${ITEM_REGISTRY[ing.item].name} (${countOf(ing.item)}/${ing.count})`)
                              .join(' · ')}
                          </div>
                        </div>
                      </div>
                      <span
                        className={`rounded px-2 py-0.5 text-[11px] font-bold ${
                          craftable
                            ? recipe.requiresSmelter
                              ? 'bg-orange-500/20 text-orange-300'
                              : 'bg-emerald-500/20 text-emerald-300'
                            : 'bg-slate-800 text-slate-500'
                        }`}
                      >
                        {badgeLabel}
                      </span>
                    </button>
                  );
                })
              )}
            </div>
          </div>
        </div>
      </div>
    </div>
  );
}
