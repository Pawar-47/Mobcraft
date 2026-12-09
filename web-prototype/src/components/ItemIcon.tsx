import { ITEM_REGISTRY, ItemId } from '../engine/registries.ts';

interface ItemIconProps {
  itemId: ItemId;
  atlasUrl: string | null;
  size?: number;
}

export function ItemIcon({ itemId, atlasUrl, size = 32 }: ItemIconProps) {
  const def = ITEM_REGISTRY[itemId];
  if (!def) return null;

  if (def.atlasTile !== undefined && atlasUrl) {
    const col = def.atlasTile % 16;
    const row = Math.floor(def.atlasTile / 16);
    const bgPos = `${(col / 15) * 100}% ${(row / 15) * 100}%`;
    return (
      <div
        className="rounded-sm border border-black/40 shadow-inner"
        style={{
          width: size,
          height: size,
          backgroundImage: `url(${atlasUrl})`,
          backgroundSize: '1600% 1600%',
          backgroundPosition: bgPos,
          imageRendering: 'pixelated',
        }}
      />
    );
  }

  if (def.toolKind === 'pickaxe') {
    return (
      <svg width={size} height={size} viewBox="0 0 32 32" fill="none">
        <path d="M8 24L21 11" stroke="#8a6038" strokeWidth="3.2" strokeLinecap="round" />
        <path d="M11 7C17 7 23 11 25 19L22 20C20 14 16 11 11 10Z" fill={def.color} stroke="#1a1d24" strokeWidth="1.4" />
      </svg>
    );
  }

  if (def.toolKind === 'axe') {
    return (
      <svg width={size} height={size} viewBox="0 0 32 32" fill="none">
        <path d="M8 25L22 10" stroke="#8a6038" strokeWidth="3.2" strokeLinecap="round" />
        <path d="M15 7L24 10L22 18L15 14Z" fill={def.color} stroke="#1a1d24" strokeWidth="1.4" />
      </svg>
    );
  }

  if (def.toolKind === 'sword') {
    return (
      <svg width={size} height={size} viewBox="0 0 32 32" fill="none">
        <path d="M7 25L12 20" stroke="#8a6038" strokeWidth="3.2" strokeLinecap="round" />
        <path d="M10 17L15 22" stroke="#555b66" strokeWidth="2.8" strokeLinecap="round" />
        <path d="M12 20L25 7L26 11L16 21Z" fill={def.color} stroke="#1a1d24" strokeWidth="1.2" />
      </svg>
    );
  }

  if (itemId === ItemId.AetheriteCrystal || itemId === ItemId.DiamondGem || itemId === ItemId.EmeraldGem) {
    return (
      <svg width={size} height={size} viewBox="0 0 32 32" fill="none">
        <polygon points="16,4 25,13 16,28 7,13" fill={def.color} stroke="#0f172a" strokeWidth="1.5" />
        <polygon points="16,4 21,13 16,24 11,13" fill="#ffffff" fillOpacity="0.35" />
      </svg>
    );
  }

  if (itemId === ItemId.CopperIngot || itemId === ItemId.IronIngot || itemId === ItemId.GoldIngot) {
    return (
      <svg width={size} height={size} viewBox="0 0 32 32" fill="none">
        <polygon points="6,19 12,10 26,10 20,19" fill={def.color} stroke="#1a1d24" strokeWidth="1.4" />
        <polygon points="6,19 20,19 20,24 6,24" fill={def.color} fillOpacity="0.82" stroke="#1a1d24" strokeWidth="1.4" />
        <polygon points="20,19 26,10 26,15 20,24" fill="#0f172a" fillOpacity="0.28" stroke="#1a1d24" strokeWidth="1.4" />
      </svg>
    );
  }

  if (itemId === ItemId.GrainBundle) {
    return (
      <svg width={size} height={size} viewBox="0 0 32 32" fill="none">
        <path d="M9 24L22 8M13 25L25 11M7 20L19 7" stroke={def.color} strokeWidth="2.8" strokeLinecap="round" />
        <path d="M12 18L19 22" stroke="#9e6b3f" strokeWidth="2.6" strokeLinecap="round" />
      </svg>
    );
  }

  if (itemId === ItemId.LoafBread) {
    return (
      <svg width={size} height={size} viewBox="0 0 32 32" fill="none">
        <rect x="6" y="13" width="20" height="11" rx="5" fill={def.color} stroke="#3b2312" strokeWidth="1.5" />
        <path d="M11 15L14 19M17 15L20 19" stroke="#f5d598" strokeWidth="1.8" strokeLinecap="round" />
      </svg>
    );
  }

  if (itemId === ItemId.WildBerry) {
    return (
      <svg width={size} height={size} viewBox="0 0 32 32" fill="none">
        <circle cx="13" cy="18" r="6" fill="#d94862" stroke="#2c1218" strokeWidth="1.4" />
        <circle cx="20" cy="17" r="5" fill="#e65c73" stroke="#2c1218" strokeWidth="1.4" />
        <path d="M14 11L17 7L20 10" stroke="#4f8f3d" strokeWidth="2.4" strokeLinecap="round" />
      </svg>
    );
  }

  if (itemId === ItemId.Stick) {
    return (
      <svg width={size} height={size} viewBox="0 0 32 32" fill="none">
        <path d="M8 24L24 8" stroke="#9c7144" strokeWidth="4" strokeLinecap="round" />
      </svg>
    );
  }

  // Raw mineral chunk / coal
  return (
    <svg width={size} height={size} viewBox="0 0 32 32" fill="none">
      <polygon points="9,10 19,6 26,14 22,25 10,24 6,16" fill={def.color} stroke="#181a20" strokeWidth="1.6" />
      <polygon points="11,11 18,9 21,14 14,17" fill="#ffffff" fillOpacity="0.22" />
    </svg>
  );
}
