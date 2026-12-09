/**
 * Expandable Data-Driven Registries for Blocks, Biomes, Minerals, Items, and Crafting Recipes.
 */

export enum BlockId {
  Air = 0,
  Bedrock = 1,
  Stone = 2,
  DeepSlate = 3,
  Dirt = 4,
  MeadowTurf = 5,
  DrySand = 6,
  Sandstone = 7,
  Snowpack = 8,
  GlacialIce = 9,
  Clay = 10,
  Gravel = 11,
  Water = 12,
  OakTimber = 13,
  OakLeaves = 14,
  PineTimber = 15,
  PineLeaves = 16,
  AcaciaTimber = 17,
  AcaciaLeaves = 18,
  CoalOre = 19,
  CopperOre = 20,
  IronOre = 21,
  GoldOre = 22,
  AetheriteOre = 23,
  DiamondOre = 24,
  Planks = 25,
  Cobblestone = 26,
  CraftBench = 27,
  AetherLantern = 28,
  RuinBrick = 29,
  EmeraldOre = 30,
  Terracotta = 31,
  RedTerracotta = 32,
  JungleTimber = 33,
  JungleLeaves = 34,
  ClearGlass = 35,
  Smelter = 36,
  VillagePath = 37,
  ThatchRoof = 38,
  GrainCrop = 39,
}

export enum ToolTier {
  Hand = 0,
  Wood = 1,
  Stone = 2,
  Iron = 3,
  Aetherite = 4,
}

export interface BlockDef {
  id: BlockId;
  name: string;
  hardness: number; // seconds with bare hand; -1 = unbreakable
  preferredTool: 'pickaxe' | 'axe' | 'shovel' | 'any';
  requiredTier: ToolTier;
  dropItem: ItemId | null;
  dropCount: number;
  isSolid: boolean;
  isOpaque: boolean;
  isLiquid: boolean;
  emissive?: boolean;
  /** Atlas tile indices (0..255 in 16x16 atlas) */
  tiles: { top: number; side: number; bottom: number };
  tintGrass?: boolean;
  tintFoliage?: boolean;
  placeableItem?: ItemId;
}

export enum ItemId {
  // Block items
  StoneBlock = 2,
  DeepSlateBlock = 3,
  DirtBlock = 4,
  TurfBlock = 5,
  SandBlock = 6,
  SandstoneBlock = 7,
  SnowBlock = 8,
  IceBlock = 9,
  ClayBlock = 10,
  GravelBlock = 11,
  OakTimber = 13,
  OakLeaves = 14,
  PineTimber = 15,
  PineLeaves = 16,
  AcaciaTimber = 17,
  AcaciaLeaves = 18,
  Planks = 25,
  Cobblestone = 26,
  CraftBench = 27,
  AetherLantern = 28,
  RuinBrick = 29,
  TerracottaBlock = 31,
  RedTerracottaBlock = 32,
  JungleTimber = 33,
  JungleLeaves = 34,
  ClearGlassBlock = 35,
  SmelterBlock = 36,
  VillagePathBlock = 37,
  ThatchRoofBlock = 38,

  // Raw & refined resources (100+)
  Coal = 100,
  CopperChunk = 101,
  IronChunk = 102,
  GoldNugget = 103,
  AetheriteCrystal = 104,
  DiamondGem = 105,
  Stick = 106,
  WildBerry = 107,
  EmeraldGem = 108,
  CopperIngot = 109,
  IronIngot = 110,
  GoldIngot = 111,
  GrainBundle = 112,
  LoafBread = 113,

  // Tools (200+)
  WoodPickaxe = 200,
  StonePickaxe = 201,
  IronPickaxe = 202,
  AetherPickaxe = 203,
  WoodAxe = 204,
  StoneAxe = 205,
  StoneBlade = 206,
  AetherBlade = 207,
}

export interface ItemDef {
  id: ItemId;
  name: string;
  category: 'block' | 'resource' | 'tool' | 'food';
  maxStack: number;
  placesBlock?: BlockId;
  toolKind?: 'pickaxe' | 'axe' | 'sword';
  toolTier?: ToolTier;
  miningSpeed?: number;
  attackDamage?: number;
  maxDurability?: number;
  hungerRestore?: number;
  color: string;
  atlasTile?: number;
}

export const BLOCK_REGISTRY: Record<BlockId, BlockDef> = {
  [BlockId.Air]: {
    id: BlockId.Air, name: 'Air', hardness: 0, preferredTool: 'any', requiredTier: ToolTier.Hand,
    dropItem: null, dropCount: 0, isSolid: false, isOpaque: false, isLiquid: false,
    tiles: { top: 0, side: 0, bottom: 0 },
  },
  [BlockId.Bedrock]: {
    id: BlockId.Bedrock, name: 'Abyssal Bedrock', hardness: -1, preferredTool: 'pickaxe', requiredTier: ToolTier.Aetherite,
    dropItem: null, dropCount: 0, isSolid: true, isOpaque: true, isLiquid: false,
    tiles: { top: 1, side: 1, bottom: 1 },
  },
  [BlockId.Stone]: {
    id: BlockId.Stone, name: 'Granite Stone', hardness: 2.2, preferredTool: 'pickaxe', requiredTier: ToolTier.Wood,
    dropItem: ItemId.Cobblestone, dropCount: 1, isSolid: true, isOpaque: true, isLiquid: false,
    tiles: { top: 2, side: 2, bottom: 2 }, placeableItem: ItemId.StoneBlock,
  },
  [BlockId.DeepSlate]: {
    id: BlockId.DeepSlate, name: 'Basalt Slate', hardness: 3.4, preferredTool: 'pickaxe', requiredTier: ToolTier.Stone,
    dropItem: ItemId.DeepSlateBlock, dropCount: 1, isSolid: true, isOpaque: true, isLiquid: false,
    tiles: { top: 3, side: 3, bottom: 3 }, placeableItem: ItemId.DeepSlateBlock,
  },
  [BlockId.Dirt]: {
    id: BlockId.Dirt, name: 'Loam Soil', hardness: 0.65, preferredTool: 'shovel', requiredTier: ToolTier.Hand,
    dropItem: ItemId.DirtBlock, dropCount: 1, isSolid: true, isOpaque: true, isLiquid: false,
    tiles: { top: 4, side: 4, bottom: 4 }, placeableItem: ItemId.DirtBlock,
  },
  [BlockId.MeadowTurf]: {
    id: BlockId.MeadowTurf, name: 'Meadow Turf', hardness: 0.75, preferredTool: 'shovel', requiredTier: ToolTier.Hand,
    dropItem: ItemId.DirtBlock, dropCount: 1, isSolid: true, isOpaque: true, isLiquid: false,
    tiles: { top: 5, side: 6, bottom: 4 }, tintGrass: true, placeableItem: ItemId.TurfBlock,
  },
  [BlockId.DrySand]: {
    id: BlockId.DrySand, name: 'Dune Sand', hardness: 0.6, preferredTool: 'shovel', requiredTier: ToolTier.Hand,
    dropItem: ItemId.SandBlock, dropCount: 1, isSolid: true, isOpaque: true, isLiquid: false,
    tiles: { top: 7, side: 7, bottom: 7 }, placeableItem: ItemId.SandBlock,
  },
  [BlockId.Sandstone]: {
    id: BlockId.Sandstone, name: 'Amber Sandstone', hardness: 1.8, preferredTool: 'pickaxe', requiredTier: ToolTier.Wood,
    dropItem: ItemId.SandstoneBlock, dropCount: 1, isSolid: true, isOpaque: true, isLiquid: false,
    tiles: { top: 8, side: 9, bottom: 8 }, placeableItem: ItemId.SandstoneBlock,
  },
  [BlockId.Snowpack]: {
    id: BlockId.Snowpack, name: 'Alpine Snowpack', hardness: 0.5, preferredTool: 'shovel', requiredTier: ToolTier.Hand,
    dropItem: ItemId.SnowBlock, dropCount: 1, isSolid: true, isOpaque: true, isLiquid: false,
    tiles: { top: 10, side: 11, bottom: 4 }, placeableItem: ItemId.SnowBlock,
  },
  [BlockId.GlacialIce]: {
    id: BlockId.GlacialIce, name: 'Glacial Ice', hardness: 1.0, preferredTool: 'pickaxe', requiredTier: ToolTier.Hand,
    dropItem: ItemId.IceBlock, dropCount: 1, isSolid: true, isOpaque: true, isLiquid: false,
    tiles: { top: 12, side: 12, bottom: 12 }, placeableItem: ItemId.IceBlock,
  },
  [BlockId.Clay]: {
    id: BlockId.Clay, name: 'River Clay', hardness: 0.85, preferredTool: 'shovel', requiredTier: ToolTier.Hand,
    dropItem: ItemId.ClayBlock, dropCount: 1, isSolid: true, isOpaque: true, isLiquid: false,
    tiles: { top: 13, side: 13, bottom: 13 }, placeableItem: ItemId.ClayBlock,
  },
  [BlockId.Gravel]: {
    id: BlockId.Gravel, name: 'River Gravel', hardness: 0.8, preferredTool: 'shovel', requiredTier: ToolTier.Hand,
    dropItem: ItemId.GravelBlock, dropCount: 1, isSolid: true, isOpaque: true, isLiquid: false,
    tiles: { top: 14, side: 14, bottom: 14 }, placeableItem: ItemId.GravelBlock,
  },
  [BlockId.Water]: {
    id: BlockId.Water, name: 'Spring Water', hardness: -1, preferredTool: 'any', requiredTier: ToolTier.Hand,
    dropItem: null, dropCount: 0, isSolid: false, isOpaque: false, isLiquid: true,
    tiles: { top: 15, side: 15, bottom: 15 },
  },
  [BlockId.OakTimber]: {
    id: BlockId.OakTimber, name: 'Oak Timber', hardness: 1.5, preferredTool: 'axe', requiredTier: ToolTier.Hand,
    dropItem: ItemId.OakTimber, dropCount: 1, isSolid: true, isOpaque: true, isLiquid: false,
    tiles: { top: 17, side: 16, bottom: 17 }, placeableItem: ItemId.OakTimber,
  },
  [BlockId.OakLeaves]: {
    id: BlockId.OakLeaves, name: 'Oak Canopy', hardness: 0.35, preferredTool: 'any', requiredTier: ToolTier.Hand,
    dropItem: ItemId.WildBerry, dropCount: 1, isSolid: true, isOpaque: false, isLiquid: false,
    tiles: { top: 18, side: 18, bottom: 18 }, tintFoliage: true, placeableItem: ItemId.OakLeaves,
  },
  [BlockId.PineTimber]: {
    id: BlockId.PineTimber, name: 'Cedar Timber', hardness: 1.6, preferredTool: 'axe', requiredTier: ToolTier.Hand,
    dropItem: ItemId.PineTimber, dropCount: 1, isSolid: true, isOpaque: true, isLiquid: false,
    tiles: { top: 20, side: 19, bottom: 20 }, placeableItem: ItemId.PineTimber,
  },
  [BlockId.PineLeaves]: {
    id: BlockId.PineLeaves, name: 'Cedar Needles', hardness: 0.35, preferredTool: 'any', requiredTier: ToolTier.Hand,
    dropItem: ItemId.PineLeaves, dropCount: 1, isSolid: true, isOpaque: false, isLiquid: false,
    tiles: { top: 21, side: 21, bottom: 21 }, tintFoliage: true, placeableItem: ItemId.PineLeaves,
  },
  [BlockId.AcaciaTimber]: {
    id: BlockId.AcaciaTimber, name: 'Savanna Timber', hardness: 1.5, preferredTool: 'axe', requiredTier: ToolTier.Hand,
    dropItem: ItemId.AcaciaTimber, dropCount: 1, isSolid: true, isOpaque: true, isLiquid: false,
    tiles: { top: 23, side: 22, bottom: 23 }, placeableItem: ItemId.AcaciaTimber,
  },
  [BlockId.AcaciaLeaves]: {
    id: BlockId.AcaciaLeaves, name: 'Savanna Canopy', hardness: 0.35, preferredTool: 'any', requiredTier: ToolTier.Hand,
    dropItem: ItemId.AcaciaLeaves, dropCount: 1, isSolid: true, isOpaque: false, isLiquid: false,
    tiles: { top: 18, side: 18, bottom: 18 }, tintFoliage: true, placeableItem: ItemId.AcaciaLeaves,
  },
  [BlockId.CoalOre]: {
    id: BlockId.CoalOre, name: 'Coal Seam', hardness: 2.5, preferredTool: 'pickaxe', requiredTier: ToolTier.Wood,
    dropItem: ItemId.Coal, dropCount: 1, isSolid: true, isOpaque: true, isLiquid: false,
    tiles: { top: 24, side: 24, bottom: 24 },
  },
  [BlockId.CopperOre]: {
    id: BlockId.CopperOre, name: 'Copper Vein', hardness: 2.8, preferredTool: 'pickaxe', requiredTier: ToolTier.Stone,
    dropItem: ItemId.CopperChunk, dropCount: 2, isSolid: true, isOpaque: true, isLiquid: false,
    tiles: { top: 25, side: 25, bottom: 25 },
  },
  [BlockId.IronOre]: {
    id: BlockId.IronOre, name: 'Iron Vein', hardness: 3.2, preferredTool: 'pickaxe', requiredTier: ToolTier.Stone,
    dropItem: ItemId.IronChunk, dropCount: 1, isSolid: true, isOpaque: true, isLiquid: false,
    tiles: { top: 26, side: 26, bottom: 26 },
  },
  [BlockId.GoldOre]: {
    id: BlockId.GoldOre, name: 'Gilded Vein', hardness: 3.5, preferredTool: 'pickaxe', requiredTier: ToolTier.Iron,
    dropItem: ItemId.GoldNugget, dropCount: 1, isSolid: true, isOpaque: true, isLiquid: false,
    tiles: { top: 27, side: 27, bottom: 27 },
  },
  [BlockId.AetheriteOre]: {
    id: BlockId.AetheriteOre, name: 'Aetherite Crystal Vein', hardness: 3.8, preferredTool: 'pickaxe', requiredTier: ToolTier.Iron,
    dropItem: ItemId.AetheriteCrystal, dropCount: 2, isSolid: true, isOpaque: true, isLiquid: false,
    emissive: true, tiles: { top: 28, side: 28, bottom: 28 },
  },
  [BlockId.DiamondOre]: {
    id: BlockId.DiamondOre, name: 'Prism Diamond Vein', hardness: 4.5, preferredTool: 'pickaxe', requiredTier: ToolTier.Iron,
    dropItem: ItemId.DiamondGem, dropCount: 1, isSolid: true, isOpaque: true, isLiquid: false,
    tiles: { top: 29, side: 29, bottom: 29 },
  },
  [BlockId.Planks]: {
    id: BlockId.Planks, name: 'Milled Planks', hardness: 1.2, preferredTool: 'axe', requiredTier: ToolTier.Hand,
    dropItem: ItemId.Planks, dropCount: 1, isSolid: true, isOpaque: true, isLiquid: false,
    tiles: { top: 30, side: 30, bottom: 30 }, placeableItem: ItemId.Planks,
  },
  [BlockId.Cobblestone]: {
    id: BlockId.Cobblestone, name: 'Hewn Cobble', hardness: 2.0, preferredTool: 'pickaxe', requiredTier: ToolTier.Wood,
    dropItem: ItemId.Cobblestone, dropCount: 1, isSolid: true, isOpaque: true, isLiquid: false,
    tiles: { top: 31, side: 31, bottom: 31 }, placeableItem: ItemId.Cobblestone,
  },
  [BlockId.CraftBench]: {
    id: BlockId.CraftBench, name: 'Artisan Bench', hardness: 1.4, preferredTool: 'axe', requiredTier: ToolTier.Hand,
    dropItem: ItemId.CraftBench, dropCount: 1, isSolid: true, isOpaque: true, isLiquid: false,
    tiles: { top: 32, side: 33, bottom: 30 }, placeableItem: ItemId.CraftBench,
  },
  [BlockId.AetherLantern]: {
    id: BlockId.AetherLantern, name: 'Aether Lantern', hardness: 0.9, preferredTool: 'any', requiredTier: ToolTier.Hand,
    dropItem: ItemId.AetherLantern, dropCount: 1, isSolid: true, isOpaque: true, isLiquid: false,
    emissive: true, tiles: { top: 34, side: 34, bottom: 34 }, placeableItem: ItemId.AetherLantern,
  },
  [BlockId.RuinBrick]: {
    id: BlockId.RuinBrick, name: 'Ancient Ruin Masonry', hardness: 2.5, preferredTool: 'pickaxe', requiredTier: ToolTier.Wood,
    dropItem: ItemId.RuinBrick, dropCount: 1, isSolid: true, isOpaque: true, isLiquid: false,
    tiles: { top: 35, side: 35, bottom: 35 }, placeableItem: ItemId.RuinBrick,
  },
  [BlockId.EmeraldOre]: {
    id: BlockId.EmeraldOre, name: 'Highland Emerald Vein', hardness: 3.6, preferredTool: 'pickaxe', requiredTier: ToolTier.Iron,
    dropItem: ItemId.EmeraldGem, dropCount: 1, isSolid: true, isOpaque: true, isLiquid: false,
    tiles: { top: 36, side: 36, bottom: 36 },
  },
  [BlockId.Terracotta]: {
    id: BlockId.Terracotta, name: 'Sunbaked Terracotta', hardness: 1.7, preferredTool: 'pickaxe', requiredTier: ToolTier.Wood,
    dropItem: ItemId.TerracottaBlock, dropCount: 1, isSolid: true, isOpaque: true, isLiquid: false,
    tiles: { top: 37, side: 37, bottom: 37 }, placeableItem: ItemId.TerracottaBlock,
  },
  [BlockId.RedTerracotta]: {
    id: BlockId.RedTerracotta, name: 'Ochre Canyon Strata', hardness: 1.7, preferredTool: 'pickaxe', requiredTier: ToolTier.Wood,
    dropItem: ItemId.RedTerracottaBlock, dropCount: 1, isSolid: true, isOpaque: true, isLiquid: false,
    tiles: { top: 38, side: 38, bottom: 38 }, placeableItem: ItemId.RedTerracottaBlock,
  },
  [BlockId.JungleTimber]: {
    id: BlockId.JungleTimber, name: 'Rainforest Timber', hardness: 1.5, preferredTool: 'axe', requiredTier: ToolTier.Hand,
    dropItem: ItemId.JungleTimber, dropCount: 1, isSolid: true, isOpaque: true, isLiquid: false,
    tiles: { top: 40, side: 39, bottom: 40 }, placeableItem: ItemId.JungleTimber,
  },
  [BlockId.JungleLeaves]: {
    id: BlockId.JungleLeaves, name: 'Tropical Canopy', hardness: 0.35, preferredTool: 'any', requiredTier: ToolTier.Hand,
    dropItem: ItemId.WildBerry, dropCount: 1, isSolid: true, isOpaque: false, isLiquid: false,
    tiles: { top: 41, side: 41, bottom: 41 }, tintFoliage: true, placeableItem: ItemId.JungleLeaves,
  },
  [BlockId.ClearGlass]: {
    id: BlockId.ClearGlass, name: 'Framed Glass', hardness: 0.45, preferredTool: 'any', requiredTier: ToolTier.Hand,
    dropItem: ItemId.ClearGlassBlock, dropCount: 1, isSolid: true, isOpaque: false, isLiquid: false,
    tiles: { top: 42, side: 42, bottom: 42 }, placeableItem: ItemId.ClearGlassBlock,
  },
  [BlockId.Smelter]: {
    id: BlockId.Smelter, name: 'Ore Smelter', hardness: 2.4, preferredTool: 'pickaxe', requiredTier: ToolTier.Wood,
    dropItem: ItemId.SmelterBlock, dropCount: 1, isSolid: true, isOpaque: true, isLiquid: false,
    emissive: true, tiles: { top: 43, side: 44, bottom: 31 }, placeableItem: ItemId.SmelterBlock,
  },
  [BlockId.VillagePath]: {
    id: BlockId.VillagePath, name: 'Settlement Paver', hardness: 1.1, preferredTool: 'shovel', requiredTier: ToolTier.Hand,
    dropItem: ItemId.VillagePathBlock, dropCount: 1, isSolid: true, isOpaque: true, isLiquid: false,
    tiles: { top: 45, side: 4, bottom: 4 }, placeableItem: ItemId.VillagePathBlock,
  },
  [BlockId.ThatchRoof]: {
    id: BlockId.ThatchRoof, name: 'Woven Shingle Roof', hardness: 0.9, preferredTool: 'axe', requiredTier: ToolTier.Hand,
    dropItem: ItemId.ThatchRoofBlock, dropCount: 1, isSolid: true, isOpaque: true, isLiquid: false,
    tiles: { top: 46, side: 46, bottom: 30 }, placeableItem: ItemId.ThatchRoofBlock,
  },
  [BlockId.GrainCrop]: {
    id: BlockId.GrainCrop, name: 'Golden Grain', hardness: 0.25, preferredTool: 'any', requiredTier: ToolTier.Hand,
    dropItem: ItemId.GrainBundle, dropCount: 2, isSolid: false, isOpaque: false, isLiquid: false,
    tiles: { top: 47, side: 47, bottom: 47 },
  },
};

export const ITEM_REGISTRY: Record<ItemId, ItemDef> = {
  [ItemId.StoneBlock]: { id: ItemId.StoneBlock, name: 'Granite Stone', category: 'block', maxStack: 64, placesBlock: BlockId.Stone, color: '#8b9198', atlasTile: 2 },
  [ItemId.DeepSlateBlock]: { id: ItemId.DeepSlateBlock, name: 'Basalt Slate', category: 'block', maxStack: 64, placesBlock: BlockId.DeepSlate, color: '#454b54', atlasTile: 3 },
  [ItemId.DirtBlock]: { id: ItemId.DirtBlock, name: 'Loam Soil', category: 'block', maxStack: 64, placesBlock: BlockId.Dirt, color: '#7d5638', atlasTile: 4 },
  [ItemId.TurfBlock]: { id: ItemId.TurfBlock, name: 'Meadow Turf', category: 'block', maxStack: 64, placesBlock: BlockId.MeadowTurf, color: '#589c47', atlasTile: 6 },
  [ItemId.SandBlock]: { id: ItemId.SandBlock, name: 'Dune Sand', category: 'block', maxStack: 64, placesBlock: BlockId.DrySand, color: '#e2cc8a', atlasTile: 7 },
  [ItemId.SandstoneBlock]: { id: ItemId.SandstoneBlock, name: 'Sandstone', category: 'block', maxStack: 64, placesBlock: BlockId.Sandstone, color: '#cfab6d', atlasTile: 9 },
  [ItemId.SnowBlock]: { id: ItemId.SnowBlock, name: 'Snowpack', category: 'block', maxStack: 64, placesBlock: BlockId.Snowpack, color: '#eef5fb', atlasTile: 10 },
  [ItemId.IceBlock]: { id: ItemId.IceBlock, name: 'Glacial Ice', category: 'block', maxStack: 64, placesBlock: BlockId.GlacialIce, color: '#8cc9f0', atlasTile: 12 },
  [ItemId.ClayBlock]: { id: ItemId.ClayBlock, name: 'River Clay', category: 'block', maxStack: 64, placesBlock: BlockId.Clay, color: '#9aa4b2', atlasTile: 13 },
  [ItemId.GravelBlock]: { id: ItemId.GravelBlock, name: 'Gravel', category: 'block', maxStack: 64, placesBlock: BlockId.Gravel, color: '#7c7874', atlasTile: 14 },
  [ItemId.OakTimber]: { id: ItemId.OakTimber, name: 'Oak Timber', category: 'block', maxStack: 64, placesBlock: BlockId.OakTimber, color: '#6b492c', atlasTile: 16 },
  [ItemId.OakLeaves]: { id: ItemId.OakLeaves, name: 'Oak Canopy', category: 'block', maxStack: 64, placesBlock: BlockId.OakLeaves, color: '#457e36', atlasTile: 18 },
  [ItemId.PineTimber]: { id: ItemId.PineTimber, name: 'Cedar Timber', category: 'block', maxStack: 64, placesBlock: BlockId.PineTimber, color: '#523823', atlasTile: 19 },
  [ItemId.PineLeaves]: { id: ItemId.PineLeaves, name: 'Cedar Needles', category: 'block', maxStack: 64, placesBlock: BlockId.PineLeaves, color: '#2b593c', atlasTile: 21 },
  [ItemId.AcaciaTimber]: { id: ItemId.AcaciaTimber, name: 'Savanna Timber', category: 'block', maxStack: 64, placesBlock: BlockId.AcaciaTimber, color: '#6b5a4d', atlasTile: 22 },
  [ItemId.AcaciaLeaves]: { id: ItemId.AcaciaLeaves, name: 'Savanna Canopy', category: 'block', maxStack: 64, placesBlock: BlockId.AcaciaLeaves, color: '#889436', atlasTile: 18 },
  [ItemId.Planks]: { id: ItemId.Planks, name: 'Milled Planks', category: 'block', maxStack: 64, placesBlock: BlockId.Planks, color: '#b58450', atlasTile: 30 },
  [ItemId.Cobblestone]: { id: ItemId.Cobblestone, name: 'Hewn Cobble', category: 'block', maxStack: 64, placesBlock: BlockId.Cobblestone, color: '#747980', atlasTile: 31 },
  [ItemId.CraftBench]: { id: ItemId.CraftBench, name: 'Artisan Bench', category: 'block', maxStack: 16, placesBlock: BlockId.CraftBench, color: '#9e6b3f', atlasTile: 33 },
  [ItemId.AetherLantern]: { id: ItemId.AetherLantern, name: 'Aether Lantern', category: 'block', maxStack: 32, placesBlock: BlockId.AetherLantern, color: '#39e5d4', atlasTile: 34 },
  [ItemId.RuinBrick]: { id: ItemId.RuinBrick, name: 'Ruin Masonry', category: 'block', maxStack: 64, placesBlock: BlockId.RuinBrick, color: '#6b756b', atlasTile: 35 },
  [ItemId.TerracottaBlock]: { id: ItemId.TerracottaBlock, name: 'Sunbaked Terracotta', category: 'block', maxStack: 64, placesBlock: BlockId.Terracotta, color: '#c46f4e', atlasTile: 37 },
  [ItemId.RedTerracottaBlock]: { id: ItemId.RedTerracottaBlock, name: 'Ochre Strata', category: 'block', maxStack: 64, placesBlock: BlockId.RedTerracotta, color: '#a84f34', atlasTile: 38 },
  [ItemId.JungleTimber]: { id: ItemId.JungleTimber, name: 'Rainforest Timber', category: 'block', maxStack: 64, placesBlock: BlockId.JungleTimber, color: '#584930', atlasTile: 39 },
  [ItemId.JungleLeaves]: { id: ItemId.JungleLeaves, name: 'Tropical Canopy', category: 'block', maxStack: 64, placesBlock: BlockId.JungleLeaves, color: '#2b8a3e', atlasTile: 41 },
  [ItemId.ClearGlassBlock]: { id: ItemId.ClearGlassBlock, name: 'Framed Glass', category: 'block', maxStack: 64, placesBlock: BlockId.ClearGlass, color: '#bde6f5', atlasTile: 42 },
  [ItemId.SmelterBlock]: { id: ItemId.SmelterBlock, name: 'Ore Smelter', category: 'block', maxStack: 16, placesBlock: BlockId.Smelter, color: '#696e75', atlasTile: 44 },
  [ItemId.VillagePathBlock]: { id: ItemId.VillagePathBlock, name: 'Settlement Paver', category: 'block', maxStack: 64, placesBlock: BlockId.VillagePath, color: '#9e8f75', atlasTile: 45 },
  [ItemId.ThatchRoofBlock]: { id: ItemId.ThatchRoofBlock, name: 'Woven Shingles', category: 'block', maxStack: 64, placesBlock: BlockId.ThatchRoof, color: '#c99448', atlasTile: 46 },

  [ItemId.Coal]: { id: ItemId.Coal, name: 'Coal', category: 'resource', maxStack: 64, color: '#24262b' },
  [ItemId.CopperChunk]: { id: ItemId.CopperChunk, name: 'Raw Copper', category: 'resource', maxStack: 64, color: '#d47448' },
  [ItemId.IronChunk]: { id: ItemId.IronChunk, name: 'Raw Iron', category: 'resource', maxStack: 64, color: '#c4a693' },
  [ItemId.GoldNugget]: { id: ItemId.GoldNugget, name: 'Gilded Gold', category: 'resource', maxStack: 64, color: '#f2c138' },
  [ItemId.AetheriteCrystal]: { id: ItemId.AetheriteCrystal, name: 'Aetherite Shard', category: 'resource', maxStack: 64, color: '#38e8d6' },
  [ItemId.DiamondGem]: { id: ItemId.DiamondGem, name: 'Prism Diamond', category: 'resource', maxStack: 64, color: '#68e8ff' },
  [ItemId.Stick]: { id: ItemId.Stick, name: 'Timber Dowel', category: 'resource', maxStack: 64, color: '#9c7144' },
  [ItemId.WildBerry]: { id: ItemId.WildBerry, name: 'Foraged Berry', category: 'food', maxStack: 32, hungerRestore: 4, color: '#d94862' },
  [ItemId.EmeraldGem]: { id: ItemId.EmeraldGem, name: 'Trade Emerald', category: 'resource', maxStack: 64, color: '#2ee574' },
  [ItemId.CopperIngot]: { id: ItemId.CopperIngot, name: 'Copper Ingot', category: 'resource', maxStack: 64, color: '#e08253' },
  [ItemId.IronIngot]: { id: ItemId.IronIngot, name: 'Iron Ingot', category: 'resource', maxStack: 64, color: '#dce4ec' },
  [ItemId.GoldIngot]: { id: ItemId.GoldIngot, name: 'Gold Ingot', category: 'resource', maxStack: 64, color: '#ffd24d' },
  [ItemId.GrainBundle]: { id: ItemId.GrainBundle, name: 'Golden Grain', category: 'resource', maxStack: 64, color: '#e2bc54' },
  [ItemId.LoafBread]: { id: ItemId.LoafBread, name: 'Hearth Loaf', category: 'food', maxStack: 32, hungerRestore: 8, color: '#d19248' },

  [ItemId.WoodPickaxe]: { id: ItemId.WoodPickaxe, name: 'Timber Pickaxe', category: 'tool', maxStack: 1, toolKind: 'pickaxe', toolTier: ToolTier.Wood, miningSpeed: 2.5, attackDamage: 3, maxDurability: 60, color: '#b58450' },
  [ItemId.StonePickaxe]: { id: ItemId.StonePickaxe, name: 'Cobble Pickaxe', category: 'tool', maxStack: 1, toolKind: 'pickaxe', toolTier: ToolTier.Stone, miningSpeed: 4.5, attackDamage: 4, maxDurability: 140, color: '#8d949c' },
  [ItemId.IronPickaxe]: { id: ItemId.IronPickaxe, name: 'Forged Iron Pickaxe', category: 'tool', maxStack: 1, toolKind: 'pickaxe', toolTier: ToolTier.Iron, miningSpeed: 7.5, attackDamage: 5, maxDurability: 280, color: '#dce4ec' },
  [ItemId.AetherPickaxe]: { id: ItemId.AetherPickaxe, name: 'Aetherite Pickaxe', category: 'tool', maxStack: 1, toolKind: 'pickaxe', toolTier: ToolTier.Aetherite, miningSpeed: 12.0, attackDamage: 6, maxDurability: 600, color: '#39e5d4' },
  [ItemId.WoodAxe]: { id: ItemId.WoodAxe, name: 'Timber Hatchet', category: 'tool', maxStack: 1, toolKind: 'axe', toolTier: ToolTier.Wood, miningSpeed: 2.8, attackDamage: 4, maxDurability: 60, color: '#b58450' },
  [ItemId.StoneAxe]: { id: ItemId.StoneAxe, name: 'Cobble Axe', category: 'tool', maxStack: 1, toolKind: 'axe', toolTier: ToolTier.Stone, miningSpeed: 4.8, attackDamage: 5, maxDurability: 140, color: '#8d949c' },
  [ItemId.StoneBlade]: { id: ItemId.StoneBlade, name: 'Hewn Blade', category: 'tool', maxStack: 1, toolKind: 'sword', toolTier: ToolTier.Stone, miningSpeed: 2.0, attackDamage: 7, maxDurability: 140, color: '#9ba4ad' },
  [ItemId.AetherBlade]: { id: ItemId.AetherBlade, name: 'Aetherite Sabre', category: 'tool', maxStack: 1, toolKind: 'sword', toolTier: ToolTier.Aetherite, miningSpeed: 3.0, attackDamage: 12, maxDurability: 450, color: '#39e5d4' },
};

export enum BiomeId {
  Ocean = 0,
  Beach = 1,
  Plains = 2,
  Forest = 3,
  Taiga = 4,
  Tundra = 5,
  Desert = 6,
  Savanna = 7,
  Swamp = 8,
  Peaks = 9,
  Mesa = 10,
  Jungle = 11,
}

export interface BiomeDef {
  id: BiomeId;
  name: string;
  surfaceBlock: BlockId;
  subsurfaceBlock: BlockId;
  grassTint: [number, number, number]; // 0..1 RGB
  foliageTint: [number, number, number];
  treeDensity: number; // 0..1
  treeKind: 'oak' | 'pine' | 'acacia' | 'jungle' | 'none';
  ambientMood: string;
}

export const BIOME_REGISTRY: Record<BiomeId, BiomeDef> = {
  [BiomeId.Ocean]: {
    id: BiomeId.Ocean, name: 'Sapphire Sea', surfaceBlock: BlockId.DrySand, subsurfaceBlock: BlockId.Gravel,
    grassTint: [0.38, 0.68, 0.45], foliageTint: [0.34, 0.60, 0.36], treeDensity: 0, treeKind: 'none', ambientMood: 'Oceanic Swell',
  },
  [BiomeId.Beach]: {
    id: BiomeId.Beach, name: 'Coastal Shore', surfaceBlock: BlockId.DrySand, subsurfaceBlock: BlockId.DrySand,
    grassTint: [0.56, 0.78, 0.44], foliageTint: [0.46, 0.70, 0.36], treeDensity: 0.002, treeKind: 'oak', ambientMood: 'Coastal Breeze',
  },
  [BiomeId.Plains]: {
    id: BiomeId.Plains, name: 'Sunlit Meadow', surfaceBlock: BlockId.MeadowTurf, subsurfaceBlock: BlockId.Dirt,
    grassTint: [0.52, 0.78, 0.34], foliageTint: [0.40, 0.69, 0.30], treeDensity: 0.006, treeKind: 'oak', ambientMood: 'Rolling Grasslands',
  },
  [BiomeId.Forest]: {
    id: BiomeId.Forest, name: 'Whispering Woodland', surfaceBlock: BlockId.MeadowTurf, subsurfaceBlock: BlockId.Dirt,
    grassTint: [0.38, 0.70, 0.32], foliageTint: [0.29, 0.60, 0.25], treeDensity: 0.045, treeKind: 'oak', ambientMood: 'Woodland Canopy',
  },
  [BiomeId.Taiga]: {
    id: BiomeId.Taiga, name: 'Boreal Taiga', surfaceBlock: BlockId.MeadowTurf, subsurfaceBlock: BlockId.Dirt,
    grassTint: [0.30, 0.55, 0.39], foliageTint: [0.22, 0.46, 0.33], treeDensity: 0.036, treeKind: 'pine', ambientMood: 'Crisp Cedars',
  },
  [BiomeId.Tundra]: {
    id: BiomeId.Tundra, name: 'Frostbound Tundra', surfaceBlock: BlockId.Snowpack, subsurfaceBlock: BlockId.Dirt,
    grassTint: [0.78, 0.86, 0.90], foliageTint: [0.48, 0.63, 0.62], treeDensity: 0.008, treeKind: 'pine', ambientMood: 'Frost Wind',
  },
  [BiomeId.Desert]: {
    id: BiomeId.Desert, name: 'Amber Dunes', surfaceBlock: BlockId.DrySand, subsurfaceBlock: BlockId.Sandstone,
    grassTint: [0.78, 0.72, 0.38], foliageTint: [0.65, 0.62, 0.30], treeDensity: 0, treeKind: 'none', ambientMood: 'Sunlit Dunes',
  },
  [BiomeId.Savanna]: {
    id: BiomeId.Savanna, name: 'Golden Steppe', surfaceBlock: BlockId.MeadowTurf, subsurfaceBlock: BlockId.Dirt,
    grassTint: [0.76, 0.71, 0.30], foliageTint: [0.64, 0.67, 0.24], treeDensity: 0.012, treeKind: 'acacia', ambientMood: 'Warm Steppe',
  },
  [BiomeId.Swamp]: {
    id: BiomeId.Swamp, name: 'Misty Fen', surfaceBlock: BlockId.MeadowTurf, subsurfaceBlock: BlockId.Clay,
    grassTint: [0.34, 0.53, 0.30], foliageTint: [0.28, 0.46, 0.24], treeDensity: 0.024, treeKind: 'oak', ambientMood: 'Misty Marsh',
  },
  [BiomeId.Peaks]: {
    id: BiomeId.Peaks, name: 'Highland Crags', surfaceBlock: BlockId.Stone, subsurfaceBlock: BlockId.Stone,
    grassTint: [0.55, 0.65, 0.55], foliageTint: [0.42, 0.52, 0.45], treeDensity: 0.002, treeKind: 'pine', ambientMood: 'High Ridge',
  },
  [BiomeId.Mesa]: {
    id: BiomeId.Mesa, name: 'Sunstone Mesa', surfaceBlock: BlockId.Terracotta, subsurfaceBlock: BlockId.RedTerracotta,
    grassTint: [0.76, 0.58, 0.34], foliageTint: [0.62, 0.50, 0.28], treeDensity: 0.002, treeKind: 'acacia', ambientMood: 'Ochre Canyons',
  },
  [BiomeId.Jungle]: {
    id: BiomeId.Jungle, name: 'Emerald Canopy', surfaceBlock: BlockId.MeadowTurf, subsurfaceBlock: BlockId.Dirt,
    grassTint: [0.26, 0.78, 0.32], foliageTint: [0.20, 0.70, 0.26], treeDensity: 0.055, treeKind: 'jungle', ambientMood: 'Tropical Grove',
  },
};

export interface MineralRule {
  blockId: BlockId;
  name: string;
  minY: number;
  maxY: number;
  veinSize: number;
  veinsPerColumn: number;
  hostBlock: BlockId;
  mountainBonus?: number;
  onlyMountains?: boolean;
}

export const MINERAL_REGISTRY: MineralRule[] = [
  { blockId: BlockId.CoalOre, name: 'Coal', minY: -12, maxY: 92, veinSize: 8, veinsPerColumn: 7, hostBlock: BlockId.Stone },
  { blockId: BlockId.CopperOre, name: 'Copper', minY: 4, maxY: 72, veinSize: 7, veinsPerColumn: 6, hostBlock: BlockId.Stone, mountainBonus: 2 },
  { blockId: BlockId.IronOre, name: 'Iron', minY: -14, maxY: 56, veinSize: 6, veinsPerColumn: 6, hostBlock: BlockId.Stone },
  { blockId: BlockId.GoldOre, name: 'Gold', minY: -14, maxY: 28, veinSize: 4, veinsPerColumn: 3, hostBlock: BlockId.Stone },
  { blockId: BlockId.EmeraldOre, name: 'Emerald', minY: 8, maxY: 64, veinSize: 2, veinsPerColumn: 2, hostBlock: BlockId.Stone, onlyMountains: true },
  { blockId: BlockId.AetheriteOre, name: 'Aetherite', minY: -15, maxY: 22, veinSize: 4, veinsPerColumn: 3, hostBlock: BlockId.DeepSlate },
  { blockId: BlockId.DiamondOre, name: 'Diamond', minY: -15, maxY: 10, veinSize: 3, veinsPerColumn: 2, hostBlock: BlockId.DeepSlate },
];

export interface CraftingRecipe {
  id: string;
  output: ItemId;
  outputCount: number;
  ingredients: Array<{ item: ItemId; count: number }>;
  requiresBench?: boolean;
  requiresSmelter?: boolean;
}

export const CRAFTING_RECIPES: CraftingRecipe[] = [
  { id: 'planks_oak', output: ItemId.Planks, outputCount: 4, ingredients: [{ item: ItemId.OakTimber, count: 1 }] },
  { id: 'planks_pine', output: ItemId.Planks, outputCount: 4, ingredients: [{ item: ItemId.PineTimber, count: 1 }] },
  { id: 'planks_acacia', output: ItemId.Planks, outputCount: 4, ingredients: [{ item: ItemId.AcaciaTimber, count: 1 }] },
  { id: 'planks_jungle', output: ItemId.Planks, outputCount: 4, ingredients: [{ item: ItemId.JungleTimber, count: 1 }] },
  { id: 'sticks', output: ItemId.Stick, outputCount: 4, ingredients: [{ item: ItemId.Planks, count: 2 }] },
  { id: 'craft_bench', output: ItemId.CraftBench, outputCount: 1, ingredients: [{ item: ItemId.Planks, count: 4 }] },
  { id: 'smelter', output: ItemId.SmelterBlock, outputCount: 1, ingredients: [{ item: ItemId.Cobblestone, count: 8 }] },
  { id: 'wood_pick', output: ItemId.WoodPickaxe, outputCount: 1, ingredients: [{ item: ItemId.Planks, count: 3 }, { item: ItemId.Stick, count: 2 }] },
  { id: 'wood_axe', output: ItemId.WoodAxe, outputCount: 1, ingredients: [{ item: ItemId.Planks, count: 3 }, { item: ItemId.Stick, count: 2 }] },
  { id: 'stone_pick', output: ItemId.StonePickaxe, outputCount: 1, ingredients: [{ item: ItemId.Cobblestone, count: 3 }, { item: ItemId.Stick, count: 2 }] },
  { id: 'stone_axe', output: ItemId.StoneAxe, outputCount: 1, ingredients: [{ item: ItemId.Cobblestone, count: 3 }, { item: ItemId.Stick, count: 2 }] },
  { id: 'stone_blade', output: ItemId.StoneBlade, outputCount: 1, ingredients: [{ item: ItemId.Cobblestone, count: 2 }, { item: ItemId.Stick, count: 1 }] },
  { id: 'smelt_copper', output: ItemId.CopperIngot, outputCount: 1, ingredients: [{ item: ItemId.CopperChunk, count: 1 }, { item: ItemId.Coal, count: 1 }], requiresSmelter: true },
  { id: 'smelt_iron', output: ItemId.IronIngot, outputCount: 1, ingredients: [{ item: ItemId.IronChunk, count: 1 }, { item: ItemId.Coal, count: 1 }], requiresSmelter: true },
  { id: 'smelt_gold', output: ItemId.GoldIngot, outputCount: 1, ingredients: [{ item: ItemId.GoldNugget, count: 1 }, { item: ItemId.Coal, count: 1 }], requiresSmelter: true },
  { id: 'smelt_glass', output: ItemId.ClearGlassBlock, outputCount: 2, ingredients: [{ item: ItemId.SandBlock, count: 2 }, { item: ItemId.Coal, count: 1 }], requiresSmelter: true },
  { id: 'bake_bread', output: ItemId.LoafBread, outputCount: 1, ingredients: [{ item: ItemId.GrainBundle, count: 3 }] },
  { id: 'iron_pick', output: ItemId.IronPickaxe, outputCount: 1, ingredients: [{ item: ItemId.IronIngot, count: 3 }, { item: ItemId.Stick, count: 2 }], requiresBench: true },
  { id: 'aether_pick', output: ItemId.AetherPickaxe, outputCount: 1, ingredients: [{ item: ItemId.AetheriteCrystal, count: 3 }, { item: ItemId.Stick, count: 2 }], requiresBench: true },
  { id: 'aether_blade', output: ItemId.AetherBlade, outputCount: 1, ingredients: [{ item: ItemId.AetheriteCrystal, count: 2 }, { item: ItemId.IronIngot, count: 1 }, { item: ItemId.Stick, count: 1 }], requiresBench: true },
  { id: 'aether_lantern', output: ItemId.AetherLantern, outputCount: 2, ingredients: [{ item: ItemId.AetheriteCrystal, count: 1 }, { item: ItemId.Planks, count: 2 }] },
  { id: 'thatch_roof', output: ItemId.ThatchRoofBlock, outputCount: 4, ingredients: [{ item: ItemId.GrainBundle, count: 2 }, { item: ItemId.Planks, count: 2 }] },
  { id: 'ruin_brick', output: ItemId.RuinBrick, outputCount: 4, ingredients: [{ item: ItemId.Cobblestone, count: 4 }] },
];
