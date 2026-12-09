import { ArrowRight, Handshake, X } from 'lucide-react';
import { ITEM_REGISTRY, ItemId } from '../engine/registries.ts';
import type { SettlerProfession } from '../engine/settlements.ts';
import { soundEngine } from '../game/audio.ts';
import { PROFESSION_TRADES, type TradeOffer } from '../game/settlers.ts';
import type { InventorySlot, VoxelEngine } from '../game/VoxelEngine.ts';
import { ItemIcon } from './ItemIcon.tsx';

interface TradeModalProps {
  settlerName: string;
  profession: SettlerProfession;
  engine: VoxelEngine;
  inventory: Array<InventorySlot | null>;
  atlasUrl: string | null;
  onClose: () => void;
}

const GREETINGS: Record<SettlerProfession, string> = {
  Farmer: 'Fresh harvest from our irrigated fields. Care to trade grain or berries?',
  Stonewright: 'Deep slate holds rich veins below the hills. Bring me coal or emeralds.',
  'Aether Tinker': 'Aetherite hums with clean energy. Let us barter crystals and lanterns.',
  Wayfarer: 'The frontier stretches far beyond these roads. Stock up before traveling.',
};

export function TradeModal({
  settlerName,
  profession,
  engine,
  inventory,
  atlasUrl,
  onClose,
}: TradeModalProps) {
  const offers: TradeOffer[] = PROFESSION_TRADES[profession] ?? [];

  const countOf = (itemId: ItemId) =>
    inventory.reduce((acc, s) => (s && s.itemId === itemId ? acc + s.count : acc), 0);

  const handleTrade = (offer: TradeOffer) => {
    if (countOf(offer.giveItem) < offer.giveCount) return;
    if (engine.consumeItems([{ item: offer.giveItem, count: offer.giveCount }])) {
      engine.giveItem(offer.receiveItem, offer.receiveCount);
      soundEngine.playCraft();
    }
  };

  return (
    <div className="fixed inset-0 z-30 flex items-center justify-center bg-slate-950/75 p-4">
      <div className="flex w-full max-w-lg flex-col overflow-hidden rounded-xl border border-slate-700 bg-slate-900 text-slate-100 shadow-2xl">
        <div className="flex items-center justify-between border-b border-slate-800 px-5 py-3.5">
          <div className="flex items-center gap-2.5">
            <Handshake className="h-5 w-5 text-emerald-400" />
            <div>
              <h2 className="text-base font-bold tracking-wide">{settlerName}</h2>
              <p className="text-xs text-emerald-300">{profession}</p>
            </div>
          </div>
          <button
            type="button"
            onClick={onClose}
            className="rounded-lg border border-slate-700 bg-slate-800 p-1.5 text-slate-300 hover:bg-slate-700"
          >
            <X className="h-4 w-4" />
          </button>
        </div>

        <div className="flex flex-col gap-3 p-5">
          <p className="rounded-lg border border-slate-800 bg-slate-950/70 px-3.5 py-2.5 text-xs text-slate-300 italic">
            &ldquo;{GREETINGS[profession]}&rdquo;
          </p>

          <div className="flex flex-col gap-2">
            {offers.map((offer) => {
              const giveDef = ITEM_REGISTRY[offer.giveItem];
              const recDef = ITEM_REGISTRY[offer.receiveItem];
              const have = countOf(offer.giveItem);
              const affordable = have >= offer.giveCount;

              return (
                <button
                  key={offer.id}
                  type="button"
                  disabled={!affordable}
                  onClick={() => handleTrade(offer)}
                  className={`flex items-center justify-between rounded-lg border px-3.5 py-2.5 transition ${
                    affordable
                      ? 'border-emerald-600/60 bg-slate-800 hover:border-emerald-400'
                      : 'cursor-not-allowed border-slate-800 bg-slate-950/60 opacity-55'
                  }`}
                >
                  <div className="flex items-center gap-3">
                    <div className="flex items-center gap-2">
                      <ItemIcon itemId={offer.giveItem} atlasUrl={atlasUrl} size={28} />
                      <div className="text-left">
                        <div className="text-xs font-semibold text-slate-200">{giveDef.name}</div>
                        <div className="text-[11px] text-slate-400 tabular-nums">
                          {have}/{offer.giveCount}
                        </div>
                      </div>
                    </div>

                    <ArrowRight className="h-4 w-4 text-slate-500" />

                    <div className="flex items-center gap-2">
                      <ItemIcon itemId={offer.receiveItem} atlasUrl={atlasUrl} size={28} />
                      <div className="text-left">
                        <div className="text-xs font-semibold text-amber-200">
                          {recDef.name} ×{offer.receiveCount}
                        </div>
                      </div>
                    </div>
                  </div>

                  <span
                    className={`rounded px-2.5 py-1 text-xs font-bold ${
                      affordable ? 'bg-emerald-500/20 text-emerald-300' : 'bg-slate-800 text-slate-500'
                    }`}
                  >
                    Barter
                  </span>
                </button>
              );
            })}
          </div>
        </div>
      </div>
    </div>
  );
}
