package com.terravox.mobcraft.engine

/** Helper: opaque ARGB color from a 0xRRGGBB int (ports the hex strings of the prototype). */
private fun argb(hex: Long): Int = (0xFF shl 24).toLong().or(hex).toInt()

object BlockId {
    const val AIR = 0
    const val BEDROCK = 1
    const val STONE = 2
    const val DEEP_SLATE = 3
    const val DIRT = 4
    const val MEADOW_TURF = 5
    const val DRY_SAND = 6
    const val SANDSTONE = 7
    const val SNOWPACK = 8
    const val GLACIAL_ICE = 9
    const val CLAY = 10
    const val GRAVEL = 11
    const val WATER = 12
    const val OAK_TIMBER = 13
    const val OAK_LEAVES = 14
    const val PINE_TIMBER = 15
    const val PINE_LEAVES = 16
    const val ACACIA_TIMBER = 17
    const val ACACIA_LEAVES = 18
    const val COAL_ORE = 19
    const val COPPER_ORE = 20
    const val IRON_ORE = 21
    const val GOLD_ORE = 22
    const val AETHERITE_ORE = 23
    const val DIAMOND_ORE = 24
    const val PLANKS = 25
    const val COBBLESTONE = 26
    const val CRAFT_BENCH = 27
    const val AETHER_LANTERN = 28
    const val RUIN_BRICK = 29
    const val EMERALD_ORE = 30
    const val TERRACOTTA = 31
    const val RED_TERRACOTTA = 32
    const val JUNGLE_TIMBER = 33
    const val JUNGLE_LEAVES = 34
    const val CLEAR_GLASS = 35
    const val SMELTER = 36
    const val VILLAGE_PATH = 37
    const val THATCH_ROOF = 38
    const val GRAIN_CROP = 39
    /** Vanilla-style village light source (replaces the out-of-place sea lantern). */
    const val LIGHT_BLOCK = 40

    // ---- Building palette: the timber species, cut stone and mineral blocks of the reference
    const val BIRCH_TIMBER = 41
    const val BIRCH_LEAVES = 42
    const val SPRUCE_TIMBER = 43
    const val SPRUCE_LEAVES = 44
    const val DARK_TIMBER = 45
    const val DARK_LEAVES = 46
    const val STONE_BRICK = 47
    const val MOSSY_STONE_BRICK = 48
    const val BRICK = 49
    const val SMOOTH_STONE = 50
    const val POLISHED_GRANITE = 51
    const val POLISHED_ANDESITE = 52
    const val POLISHED_DIORITE = 53
    const val MOSSY_COBBLE = 54
    const val LAPIS_BLOCK = 55
    const val REDSTONE_BLOCK = 56
    const val COPPER_BLOCK = 57
    const val IRON_BLOCK = 58
    const val GOLD_BLOCK = 59
    const val DIAMOND_BLOCK = 60
    const val EMERALD_BLOCK = 61
    const val QUARTZ_BLOCK = 62
    const val PRISMARINE = 63
    const val DARK_PRISMARINE = 64
    const val LAPIS_ORE = 65
    const val REDSTONE_ORE = 66
    const val QUARTZ_ORE = 67

    /** First of the 16 contiguous wool colours (white → black, see [DYE_NAMES]). */
    const val WOOL_WHITE = 68
    /** First of the 16 contiguous concrete colours. */
    const val CONCRETE_WHITE = 84
    /** First of the 16 contiguous tinted-glass colours. */
    const val TINTED_GLASS_WHITE = 100
    /** Woven bedroll: tapping it at night sleeps through to sunrise. */
    const val BEDROLL = 116
    /** Blasting charge: light the fuse and the blocks around it give way. */
    const val TNT = 117
}

/**
 * The 16 dye hues in the reference's classic order, with an original palette tuned so each colour
 * stays readable as a block at 16x16 pixels. Wool, concrete and tinted glass all read from this.
 */
val DYE_NAMES: Array<String> = arrayOf(
    "White", "Orange", "Magenta", "Light Blue", "Yellow", "Lime", "Pink", "Gray",
    "Light Gray", "Cyan", "Purple", "Blue", "Brown", "Green", "Red", "Black",
)

val DYE_COLORS: IntArray = intArrayOf(
    0xf2f2f2, 0xe08a3c, 0xc451c4, 0x7fb4e8, 0xf2d84a, 0x8fd04a, 0xe9a0b8, 0x9aa0a6,
    0xd0d4d8, 0x3fc6c6, 0x8f56d8, 0x3f5fd8, 0x8b5a2b, 0x4f9a3f, 0xd04a3f, 0x2b2f35,
)

object ToolTier {
    const val HAND = 0
    const val WOOD = 1
    const val STONE = 2
    const val IRON = 3
    const val DIAMOND = 4
    const val AETHERITE = 5
}

object ItemId {
    // Block items
    const val STONE_BLOCK = 2
    const val DEEP_SLATE_BLOCK = 3
    const val DIRT_BLOCK = 4
    const val TURF_BLOCK = 5
    const val SAND_BLOCK = 6
    const val SANDSTONE_BLOCK = 7
    const val SNOW_BLOCK = 8
    const val ICE_BLOCK = 9
    const val CLAY_BLOCK = 10
    const val GRAVEL_BLOCK = 11
    const val OAK_TIMBER = 13
    const val OAK_LEAVES = 14
    const val PINE_TIMBER = 15
    const val PINE_LEAVES = 16
    const val ACACIA_TIMBER = 17
    const val ACACIA_LEAVES = 18
    const val PLANKS = 25
    const val COBBLESTONE = 26
    const val CRAFT_BENCH = 27
    const val AETHER_LANTERN = 28
    const val RUIN_BRICK = 29
    const val TERRACOTTA_BLOCK = 31
    const val RED_TERRACOTTA_BLOCK = 32
    const val JUNGLE_TIMBER = 33
    const val JUNGLE_LEAVES = 34
    const val CLEAR_GLASS_BLOCK = 35
    const val SMELTER_BLOCK = 36
    const val VILLAGE_PATH_BLOCK = 37
    const val THATCH_ROOF_BLOCK = 38

    // Raw & refined resources
    const val COAL = 100
    const val COPPER_CHUNK = 101
    const val IRON_CHUNK = 102
    const val GOLD_NUGGET = 103
    const val AETHERITE_CRYSTAL = 104
    const val DIAMOND_GEM = 105
    const val STICK = 106
    const val WILD_BERRY = 107
    const val EMERALD_GEM = 108
    const val COPPER_INGOT = 109
    const val IRON_INGOT = 110
    const val GOLD_INGOT = 111
    const val GRAIN_BUNDLE = 112
    const val LOAF_BREAD = 113
    const val ROTTEN_FLESH = 114
    const val RAW_BEEF = 115
    const val PORKCHOP = 116
    const val RAW_CHICKEN = 117
    const val LIGHT_BLOCK = 118

    // Food items with hunger restore
    const val COOKED_BEEF = 223
    const val COOKED_PORK = 224
    const val COOKED_CHICKEN = 225

    // Building palette block items
    const val BIRCH_TIMBER_ITEM = 120
    const val BIRCH_LEAVES_ITEM = 121
    const val SPRUCE_TIMBER_ITEM = 122
    const val SPRUCE_LEAVES_ITEM = 123
    const val DARK_TIMBER_ITEM = 124
    const val DARK_LEAVES_ITEM = 125
    const val STONE_BRICK_ITEM = 126
    const val MOSSY_STONE_BRICK_ITEM = 127
    const val BRICK_ITEM = 128
    const val SMOOTH_STONE_ITEM = 129
    const val POLISHED_GRANITE_ITEM = 130
    const val POLISHED_ANDESITE_ITEM = 131
    const val POLISHED_DIORITE_ITEM = 132
    const val MOSSY_COBBLE_ITEM = 133
    const val LAPIS_BLOCK_ITEM = 134
    const val REDSTONE_BLOCK_ITEM = 135
    const val COPPER_BLOCK_ITEM = 136
    const val IRON_BLOCK_ITEM = 137
    const val GOLD_BLOCK_ITEM = 138
    const val DIAMOND_BLOCK_ITEM = 139
    const val EMERALD_BLOCK_ITEM = 140
    const val QUARTZ_BLOCK_ITEM = 141
    const val PRISMARINE_ITEM = 142
    const val DARK_PRISMARINE_ITEM = 143

    // Palette resources (ore drops, charcoal from the smelter)
    const val LAPIS_SHARD = 144
    const val REDSTONE_DUST = 145
    const val QUARTZ_SHARD = 146
    const val CHARCOAL = 147

    // Dye items (one per hue) and the block items of the three dyed families
    const val DYE_WHITE = 40
    const val WOOL_WHITE_ITEM = 148
    const val CONCRETE_WHITE_ITEM = 164
    const val TINTED_GLASS_WHITE_ITEM = 180
    const val BEDROLL_ITEM = 196
    const val TNT_ITEM = 197

    // Gold and diamond tool tiers, plus the missing iron/aetherite axe and blade
    const val GOLD_PICKAXE = 211
    const val GOLD_AXE = 212
    const val GOLD_BLADE = 213
    const val GOLD_SHOVEL = 214
    const val DIAMOND_PICKAXE = 215
    const val DIAMOND_AXE = 216
    const val DIAMOND_BLADE = 217
    const val DIAMOND_SHOVEL = 218
    const val IRON_AXE = 219
    const val IRON_BLADE = 220
    const val AETHER_AXE = 221
    const val AETHER_SHOVEL = 222

    // Tools
    const val WOOD_PICKAXE = 200
    const val STONE_PICKAXE = 201
    const val IRON_PICKAXE = 202
    const val AETHER_PICKAXE = 203
    const val WOOD_AXE = 204
    const val STONE_AXE = 205
    const val STONE_BLADE = 206
    const val AETHER_BLADE = 207
    const val WOOD_SHOVEL = 208
    const val STONE_SHOVEL = 209
    const val IRON_SHOVEL = 210
}

object BiomeId {
    const val OCEAN = 0
    const val BEACH = 1
    const val PLAINS = 2
    const val FOREST = 3
    const val TAIGA = 4
    const val TUNDRA = 5
    const val DESERT = 6
    const val SAVANNA = 7
    const val SWAMP = 8
    const val PEAKS = 9
    const val MESA = 10
    const val JUNGLE = 11
    const val COUNT = 12
}

class BlockDef(
    val id: Int,
    val name: String,
    /** Seconds with bare hand; -1 = unbreakable */
    val hardness: Double,
    val preferredTool: String, // pickaxe | axe | shovel | any
    val requiredTier: Int,
    val dropItem: Int, // ItemId or -1
    val dropCount: Int,
    val isSolid: Boolean,
    val isOpaque: Boolean,
    val isLiquid: Boolean,
    val emissive: Boolean,
    /** Atlas tile indices (0..255 in the 16x16 atlas) */
    val topTile: Int,
    val sideTile: Int,
    val bottomTile: Int,
    val tintGrass: Boolean = false,
    val tintFoliage: Boolean = false,
    val placeableItem: Int = -1, // ItemId or -1
)

class ItemDef(
    val id: Int,
    val name: String,
    val category: String, // block | resource | tool | food
    val maxStack: Int,
    val placesBlock: Int, // BlockId or -1
    val toolKind: String?, // pickaxe | axe | sword
    val toolTier: Int,
    val miningSpeed: Double,
    val attackDamage: Int,
    val maxDurability: Int,
    val hungerRestore: Int,
    val color: Int,
    val atlasTile: Int, // -1 = none
)

class BiomeDef(
    val id: Int,
    val name: String,
    val surfaceBlock: Int,
    val subsurfaceBlock: Int,
    val grassTint: FloatArray, // 0..1 RGB
    val foliageTint: FloatArray,
    val treeDensity: Double,
    val treeKind: String, // oak | pine | acacia | jungle | none
    val ambientMood: String,
)

class MineralRule(
    val blockId: Int,
    val name: String,
    val minY: Int,
    val maxY: Int,
    val veinSize: Int,
    val veinsPerColumn: Int,
    val hostBlock: Int,
    val mountainBonus: Int = 0,
    val onlyMountains: Boolean = false,
)

class Ingredient(val item: Int, val count: Int)

class CraftingRecipe(
    val id: String,
    val output: Int,
    val outputCount: Int,
    val ingredients: List<Ingredient>,
    val requiresBench: Boolean = false,
    val requiresSmelter: Boolean = false,
)

val BLOCK_REGISTRY: Array<BlockDef?> = arrayOfNulls<BlockDef?>(128).also { arr ->
    fun def(
        id: Int, name: String, hardness: Double, tool: String, tier: Int,
        drop: Int, dropCount: Int, solid: Boolean, opaque: Boolean, liquid: Boolean,
        top: Int, side: Int, bottom: Int, emissive: Boolean = false,
        tintGrass: Boolean = false, tintFoliage: Boolean = false, placeable: Int = -1,
    ) {
        arr[id] = BlockDef(id, name, hardness, tool, tier, drop, dropCount, solid, opaque, liquid, emissive, top, side, bottom, tintGrass, tintFoliage, placeable)
    }

    def(BlockId.AIR, "Air", 0.0, "any", ToolTier.HAND, -1, 0, false, false, false, 0, 0, 0)
    def(BlockId.BEDROCK, "Abyssal Bedrock", -1.0, "pickaxe", ToolTier.AETHERITE, -1, 0, true, true, false, 1, 1, 1)
    def(BlockId.STONE, "Granite Stone", 2.2, "pickaxe", ToolTier.WOOD, ItemId.COBBLESTONE, 1, true, true, false, 2, 2, 2, placeable = ItemId.STONE_BLOCK)
    def(BlockId.DEEP_SLATE, "Basalt Slate", 3.4, "pickaxe", ToolTier.STONE, ItemId.DEEP_SLATE_BLOCK, 1, true, true, false, 3, 3, 3, placeable = ItemId.DEEP_SLATE_BLOCK)
    def(BlockId.DIRT, "Loam Soil", 0.65, "shovel", ToolTier.HAND, ItemId.DIRT_BLOCK, 1, true, true, false, 4, 4, 4, placeable = ItemId.DIRT_BLOCK)
    def(BlockId.MEADOW_TURF, "Meadow Turf", 0.75, "shovel", ToolTier.HAND, ItemId.DIRT_BLOCK, 1, true, true, false, 5, 4, 4, tintGrass = true, placeable = ItemId.TURF_BLOCK)
    def(BlockId.DRY_SAND, "Dune Sand", 0.6, "shovel", ToolTier.HAND, ItemId.SAND_BLOCK, 1, true, true, false, 7, 7, 7, placeable = ItemId.SAND_BLOCK)
    def(BlockId.SANDSTONE, "Amber Sandstone", 1.8, "pickaxe", ToolTier.WOOD, ItemId.SANDSTONE_BLOCK, 1, true, true, false, 8, 9, 8, placeable = ItemId.SANDSTONE_BLOCK)
    def(BlockId.SNOWPACK, "Alpine Snowpack", 0.5, "shovel", ToolTier.HAND, ItemId.SNOW_BLOCK, 1, true, true, false, 10, 11, 4, placeable = ItemId.SNOW_BLOCK)
    def(BlockId.GLACIAL_ICE, "Glacial Ice", 1.0, "pickaxe", ToolTier.HAND, ItemId.ICE_BLOCK, 1, true, true, false, 12, 12, 12, placeable = ItemId.ICE_BLOCK)
    def(BlockId.CLAY, "River Clay", 0.85, "shovel", ToolTier.HAND, ItemId.CLAY_BLOCK, 1, true, true, false, 13, 13, 13, placeable = ItemId.CLAY_BLOCK)
    def(BlockId.GRAVEL, "River Gravel", 0.8, "shovel", ToolTier.HAND, ItemId.GRAVEL_BLOCK, 1, true, true, false, 14, 14, 14, placeable = ItemId.GRAVEL_BLOCK)
    def(BlockId.WATER, "Spring Water", -1.0, "any", ToolTier.HAND, -1, 0, false, false, true, 15, 15, 15)
    def(BlockId.OAK_TIMBER, "Oak Timber", 1.5, "axe", ToolTier.HAND, ItemId.OAK_TIMBER, 1, true, true, false, 17, 16, 17, placeable = ItemId.OAK_TIMBER)
    def(BlockId.OAK_LEAVES, "Oak Canopy", 0.35, "any", ToolTier.HAND, ItemId.WILD_BERRY, 1, true, false, false, 18, 18, 18, tintFoliage = true, placeable = ItemId.OAK_LEAVES)
    def(BlockId.PINE_TIMBER, "Cedar Timber", 1.6, "axe", ToolTier.HAND, ItemId.PINE_TIMBER, 1, true, true, false, 20, 19, 20, placeable = ItemId.PINE_TIMBER)
    def(BlockId.PINE_LEAVES, "Cedar Needles", 0.35, "any", ToolTier.HAND, ItemId.PINE_LEAVES, 1, true, false, false, 21, 21, 21, tintFoliage = true, placeable = ItemId.PINE_LEAVES)
    def(BlockId.ACACIA_TIMBER, "Savanna Timber", 1.5, "axe", ToolTier.HAND, ItemId.ACACIA_TIMBER, 1, true, true, false, 23, 22, 23, placeable = ItemId.ACACIA_TIMBER)
    def(BlockId.ACACIA_LEAVES, "Savanna Canopy", 0.35, "any", ToolTier.HAND, ItemId.ACACIA_LEAVES, 1, true, false, false, 18, 18, 18, tintFoliage = true, placeable = ItemId.ACACIA_LEAVES)
    def(BlockId.COAL_ORE, "Coal Seam", 2.5, "pickaxe", ToolTier.WOOD, ItemId.COAL, 1, true, true, false, 24, 24, 24)
    def(BlockId.COPPER_ORE, "Copper Vein", 2.8, "pickaxe", ToolTier.STONE, ItemId.COPPER_CHUNK, 2, true, true, false, 25, 25, 25)
    def(BlockId.IRON_ORE, "Iron Vein", 3.2, "pickaxe", ToolTier.STONE, ItemId.IRON_CHUNK, 1, true, true, false, 26, 26, 26)
    def(BlockId.GOLD_ORE, "Gilded Vein", 3.5, "pickaxe", ToolTier.IRON, ItemId.GOLD_NUGGET, 1, true, true, false, 27, 27, 27)
    def(BlockId.AETHERITE_ORE, "Aetherite Crystal Vein", 3.8, "pickaxe", ToolTier.IRON, ItemId.AETHERITE_CRYSTAL, 2, true, true, false, 28, 28, 28, emissive = true)
    def(BlockId.DIAMOND_ORE, "Prism Diamond Vein", 4.5, "pickaxe", ToolTier.IRON, ItemId.DIAMOND_GEM, 1, true, true, false, 29, 29, 29)
    def(BlockId.PLANKS, "Milled Planks", 1.2, "axe", ToolTier.HAND, ItemId.PLANKS, 1, true, true, false, 30, 30, 30, placeable = ItemId.PLANKS)
    def(BlockId.COBBLESTONE, "Hewn Cobble", 2.0, "pickaxe", ToolTier.WOOD, ItemId.COBBLESTONE, 1, true, true, false, 31, 31, 31, placeable = ItemId.COBBLESTONE)
    def(BlockId.CRAFT_BENCH, "Artisan Bench", 1.4, "axe", ToolTier.HAND, ItemId.CRAFT_BENCH, 1, true, true, false, 32, 33, 30, placeable = ItemId.CRAFT_BENCH)
    def(BlockId.AETHER_LANTERN, "Aether Lantern", 0.9, "any", ToolTier.HAND, ItemId.AETHER_LANTERN, 1, true, true, false, 34, 34, 34, emissive = true, placeable = ItemId.AETHER_LANTERN)
    def(BlockId.RUIN_BRICK, "Ancient Ruin Masonry", 2.5, "pickaxe", ToolTier.WOOD, ItemId.RUIN_BRICK, 1, true, true, false, 35, 35, 35, placeable = ItemId.RUIN_BRICK)
    def(BlockId.EMERALD_ORE, "Highland Emerald Vein", 3.6, "pickaxe", ToolTier.IRON, ItemId.EMERALD_GEM, 1, true, true, false, 36, 36, 36)
    def(BlockId.TERRACOTTA, "Sunbaked Terracotta", 1.7, "pickaxe", ToolTier.WOOD, ItemId.TERRACOTTA_BLOCK, 1, true, true, false, 37, 37, 37, placeable = ItemId.TERRACOTTA_BLOCK)
    def(BlockId.RED_TERRACOTTA, "Ochre Canyon Strata", 1.7, "pickaxe", ToolTier.WOOD, ItemId.RED_TERRACOTTA_BLOCK, 1, true, true, false, 38, 38, 38, placeable = ItemId.RED_TERRACOTTA_BLOCK)
    def(BlockId.JUNGLE_TIMBER, "Rainforest Timber", 1.5, "axe", ToolTier.HAND, ItemId.JUNGLE_TIMBER, 1, true, true, false, 40, 39, 40, placeable = ItemId.JUNGLE_TIMBER)
    def(BlockId.JUNGLE_LEAVES, "Tropical Canopy", 0.35, "any", ToolTier.HAND, ItemId.WILD_BERRY, 1, true, false, false, 41, 41, 41, tintFoliage = true, placeable = ItemId.JUNGLE_LEAVES)
    def(BlockId.CLEAR_GLASS, "Framed Glass", 0.45, "any", ToolTier.HAND, ItemId.CLEAR_GLASS_BLOCK, 1, true, false, false, 42, 42, 42, placeable = ItemId.CLEAR_GLASS_BLOCK)
    def(BlockId.SMELTER, "Ore Smelter", 2.4, "pickaxe", ToolTier.WOOD, ItemId.SMELTER_BLOCK, 1, true, true, false, 43, 44, 31, emissive = true, placeable = ItemId.SMELTER_BLOCK)
    def(BlockId.VILLAGE_PATH, "Settlement Paver", 1.1, "shovel", ToolTier.HAND, ItemId.VILLAGE_PATH_BLOCK, 1, true, true, false, 45, 4, 4, placeable = ItemId.VILLAGE_PATH_BLOCK)
    def(BlockId.THATCH_ROOF, "Woven Shingle Roof", 0.9, "axe", ToolTier.HAND, ItemId.THATCH_ROOF_BLOCK, 1, true, true, false, 46, 46, 30, placeable = ItemId.THATCH_ROOF_BLOCK)
    def(BlockId.GRAIN_CROP, "Golden Grain", 0.25, "any", ToolTier.HAND, ItemId.GRAIN_BUNDLE, 2, false, false, false, 47, 47, 47)
    def(BlockId.LIGHT_BLOCK, "Village Light", 0.35, "any", ToolTier.HAND, ItemId.LIGHT_BLOCK, 1, true, false, false, 55, 55, 55, emissive = true, placeable = ItemId.LIGHT_BLOCK)

    // ---- Timber species (birch, spruce, umbra) — same rules as oak, their own bark and canopy
    def(BlockId.BIRCH_TIMBER, "Birch Timber", 1.4, "axe", ToolTier.HAND, ItemId.BIRCH_TIMBER_ITEM, 1, true, true, false, 59, 58, 59, placeable = ItemId.BIRCH_TIMBER_ITEM)
    def(BlockId.BIRCH_LEAVES, "Birch Canopy", 0.35, "any", ToolTier.HAND, ItemId.WILD_BERRY, 1, true, false, false, 60, 60, 60, tintFoliage = true, placeable = ItemId.BIRCH_LEAVES_ITEM)
    def(BlockId.SPRUCE_TIMBER, "Spruce Timber", 1.6, "axe", ToolTier.HAND, ItemId.SPRUCE_TIMBER_ITEM, 1, true, true, false, 62, 61, 62, placeable = ItemId.SPRUCE_TIMBER_ITEM)
    def(BlockId.SPRUCE_LEAVES, "Spruce Needles", 0.35, "any", ToolTier.HAND, ItemId.WILD_BERRY, 1, true, false, false, 63, 63, 63, tintFoliage = true, placeable = ItemId.SPRUCE_LEAVES_ITEM)
    def(BlockId.DARK_TIMBER, "Umbra Timber", 1.7, "axe", ToolTier.HAND, ItemId.DARK_TIMBER_ITEM, 1, true, true, false, 65, 64, 65, placeable = ItemId.DARK_TIMBER_ITEM)
    def(BlockId.DARK_LEAVES, "Umbra Canopy", 0.35, "any", ToolTier.HAND, ItemId.WILD_BERRY, 1, true, false, false, 66, 66, 66, tintFoliage = true, placeable = ItemId.DARK_LEAVES_ITEM)

    // ---- Cut stone, brick and polished blocks (cutting the stone you already mine)
    def(BlockId.STONE_BRICK, "Cut Stone Brick", 2.4, "pickaxe", ToolTier.WOOD, ItemId.STONE_BRICK_ITEM, 1, true, true, false, 67, 67, 67, placeable = ItemId.STONE_BRICK_ITEM)
    def(BlockId.MOSSY_STONE_BRICK, "Mossy Stone Brick", 2.4, "pickaxe", ToolTier.WOOD, ItemId.MOSSY_STONE_BRICK_ITEM, 1, true, true, false, 68, 68, 68, placeable = ItemId.MOSSY_STONE_BRICK_ITEM)
    def(BlockId.BRICK, "Kiln Brick", 2.2, "pickaxe", ToolTier.WOOD, ItemId.BRICK_ITEM, 1, true, true, false, 69, 69, 69, placeable = ItemId.BRICK_ITEM)
    def(BlockId.SMOOTH_STONE, "Smooth Stone", 2.2, "pickaxe", ToolTier.WOOD, ItemId.SMOOTH_STONE_ITEM, 1, true, true, false, 70, 70, 70, placeable = ItemId.SMOOTH_STONE_ITEM)
    def(BlockId.POLISHED_GRANITE, "Polished Granite", 2.3, "pickaxe", ToolTier.WOOD, ItemId.POLISHED_GRANITE_ITEM, 1, true, true, false, 71, 71, 71, placeable = ItemId.POLISHED_GRANITE_ITEM)
    def(BlockId.POLISHED_ANDESITE, "Polished Andesite", 2.3, "pickaxe", ToolTier.WOOD, ItemId.POLISHED_ANDESITE_ITEM, 1, true, true, false, 72, 72, 72, placeable = ItemId.POLISHED_ANDESITE_ITEM)
    def(BlockId.POLISHED_DIORITE, "Polished Diorite", 2.3, "pickaxe", ToolTier.WOOD, ItemId.POLISHED_DIORITE_ITEM, 1, true, true, false, 73, 73, 73, placeable = ItemId.POLISHED_DIORITE_ITEM)
    def(BlockId.MOSSY_COBBLE, "Mossy Cobble", 2.0, "pickaxe", ToolTier.WOOD, ItemId.MOSSY_COBBLE_ITEM, 1, true, true, false, 74, 74, 74, placeable = ItemId.MOSSY_COBBLE_ITEM)

    // ---- Mineral blocks (nine shards/ingots pressed into a block, as in the reference)
    def(BlockId.LAPIS_BLOCK, "Azurite Block", 2.2, "pickaxe", ToolTier.STONE, ItemId.LAPIS_BLOCK_ITEM, 1, true, true, false, 75, 75, 75, placeable = ItemId.LAPIS_BLOCK_ITEM)
    def(BlockId.REDSTONE_BLOCK, "Emberdust Block", 2.6, "pickaxe", ToolTier.WOOD, ItemId.REDSTONE_BLOCK_ITEM, 1, true, true, false, 76, 76, 76, placeable = ItemId.REDSTONE_BLOCK_ITEM)
    def(BlockId.COPPER_BLOCK, "Copper Block", 2.8, "pickaxe", ToolTier.STONE, ItemId.COPPER_BLOCK_ITEM, 1, true, true, false, 77, 77, 77, placeable = ItemId.COPPER_BLOCK_ITEM)
    def(BlockId.IRON_BLOCK, "Iron Block", 3.2, "pickaxe", ToolTier.STONE, ItemId.IRON_BLOCK_ITEM, 1, true, true, false, 78, 78, 78, placeable = ItemId.IRON_BLOCK_ITEM)
    def(BlockId.GOLD_BLOCK, "Gold Block", 3.2, "pickaxe", ToolTier.IRON, ItemId.GOLD_BLOCK_ITEM, 1, true, true, false, 79, 79, 79, placeable = ItemId.GOLD_BLOCK_ITEM)
    def(BlockId.DIAMOND_BLOCK, "Prism Diamond Block", 3.6, "pickaxe", ToolTier.IRON, ItemId.DIAMOND_BLOCK_ITEM, 1, true, true, false, 80, 80, 80, placeable = ItemId.DIAMOND_BLOCK_ITEM)
    def(BlockId.EMERALD_BLOCK, "Emerald Block", 3.4, "pickaxe", ToolTier.IRON, ItemId.EMERALD_BLOCK_ITEM, 1, true, true, false, 81, 81, 81, placeable = ItemId.EMERALD_BLOCK_ITEM)
    def(BlockId.QUARTZ_BLOCK, "Quartz Block", 2.1, "pickaxe", ToolTier.WOOD, ItemId.QUARTZ_BLOCK_ITEM, 1, true, true, false, 82, 82, 82, placeable = ItemId.QUARTZ_BLOCK_ITEM)
    def(BlockId.PRISMARINE, "Tidal Prismarine", 2.4, "pickaxe", ToolTier.WOOD, ItemId.PRISMARINE_ITEM, 1, true, true, false, 83, 83, 83, placeable = ItemId.PRISMARINE_ITEM)
    def(BlockId.DARK_PRISMARINE, "Deep Prismarine", 2.6, "pickaxe", ToolTier.WOOD, ItemId.DARK_PRISMARINE_ITEM, 1, true, true, false, 84, 84, 84, placeable = ItemId.DARK_PRISMARINE_ITEM)

    // ---- Palette ores (azurite, emberdust, quartz seams in the stone)
    def(BlockId.LAPIS_ORE, "Azurite Seam", 3.0, "pickaxe", ToolTier.STONE, ItemId.LAPIS_SHARD, 4, true, true, false, 85, 85, 85)
    def(BlockId.REDSTONE_ORE, "Emberdust Seam", 3.8, "pickaxe", ToolTier.IRON, ItemId.REDSTONE_DUST, 4, true, true, false, 86, 86, 86)
    def(BlockId.QUARTZ_ORE, "Quartz Seam", 2.4, "pickaxe", ToolTier.WOOD, ItemId.QUARTZ_SHARD, 2, true, true, false, 87, 87, 87)

    // ---- The 16 dyed families: wool, concrete and tinted glass share one hue set
    for (i in DYE_NAMES.indices) {
        def(
            BlockId.WOOL_WHITE + i, "${DYE_NAMES[i]} Wool", 0.5, "any", ToolTier.HAND,
            ItemId.WOOL_WHITE_ITEM + i, 1, true, true, false, 88 + i, 88 + i, 88 + i,
            placeable = ItemId.WOOL_WHITE_ITEM + i,
        )
        def(
            BlockId.CONCRETE_WHITE + i, "${DYE_NAMES[i]} Concrete", 1.8, "pickaxe", ToolTier.WOOD,
            ItemId.CONCRETE_WHITE_ITEM + i, 1, true, true, false, 104 + i, 104 + i, 104 + i,
            placeable = ItemId.CONCRETE_WHITE_ITEM + i,
        )
        def(
            BlockId.TINTED_GLASS_WHITE + i, "${DYE_NAMES[i]} Glass", 0.4, "any", ToolTier.HAND,
            ItemId.TINTED_GLASS_WHITE_ITEM + i, 1, true, false, false, 120 + i, 120 + i, 120 + i,
            placeable = ItemId.TINTED_GLASS_WHITE_ITEM + i,
        )
    }

    // ---- Bedroll: the night skip, so a survival night can be slept through like the reference
    def(
        BlockId.BEDROLL, "Woven Bedroll", 0.4, "any", ToolTier.HAND, ItemId.BEDROLL_ITEM, 1,
        true, true, false, 136, 136, 136, placeable = ItemId.BEDROLL_ITEM,
    )

    // ---- Blasting charge: light the fuse and the blocks around it give way
    def(
        BlockId.TNT, "Blasting Charge", 0.1, "any", ToolTier.HAND, ItemId.TNT_ITEM, 1,
        true, true, false, 137, 137, 137, placeable = ItemId.TNT_ITEM,
    )
}

fun blockDef(id: Int): BlockDef? = if (id in BLOCK_REGISTRY.indices) BLOCK_REGISTRY[id] else null

val ITEM_REGISTRY: Array<ItemDef?> = arrayOfNulls<ItemDef?>(256).also { arr ->
    fun def(id: Int, name: String, category: String, maxStack: Int, color: Long, atlasTile: Int = -1, placesBlock: Int = -1) {
        arr[id] = ItemDef(id, name, category, maxStack, placesBlock, null, 0, 0.0, 0, 0, 0, argb(color), atlasTile)
    }
    fun res(id: Int, name: String, maxStack: Int, color: Long, hungerRestore: Int = 0) {
        arr[id] = ItemDef(id, name, "resource", maxStack, -1, null, 0, 0.0, 0, 0, hungerRestore, argb(color), -1)
    }
    fun food(id: Int, name: String, maxStack: Int, color: Long, hungerRestore: Int) {
        arr[id] = ItemDef(id, name, "food", maxStack, -1, null, 0, 0.0, 0, 0, hungerRestore, argb(color), -1)
    }
    fun tool(
        id: Int, name: String, kind: String, tier: Int, speed: Double,
        dmg: Int, durability: Int, color: Long,
    ) {
        arr[id] = ItemDef(id, name, "tool", 1, -1, kind, tier, speed, dmg, durability, 0, argb(color), -1)
    }

    def(ItemId.STONE_BLOCK, "Granite Stone", "block", 64, 0x8b9198, 2, BlockId.STONE)
    def(ItemId.DEEP_SLATE_BLOCK, "Basalt Slate", "block", 64, 0x454b54, 3, BlockId.DEEP_SLATE)
    def(ItemId.DIRT_BLOCK, "Loam Soil", "block", 64, 0x7d5638, 4, BlockId.DIRT)
    def(ItemId.TURF_BLOCK, "Meadow Turf", "block", 64, 0x589c47, 6, BlockId.MEADOW_TURF)
    def(ItemId.SAND_BLOCK, "Dune Sand", "block", 64, 0xe2cc8a, 7, BlockId.DRY_SAND)
    def(ItemId.SANDSTONE_BLOCK, "Sandstone", "block", 64, 0xcfab6d, 9, BlockId.SANDSTONE)
    def(ItemId.SNOW_BLOCK, "Snowpack", "block", 64, 0xeef5fb, 10, BlockId.SNOWPACK)
    def(ItemId.ICE_BLOCK, "Glacial Ice", "block", 64, 0x8cc9f0, 12, BlockId.GLACIAL_ICE)
    def(ItemId.CLAY_BLOCK, "River Clay", "block", 64, 0x9aa4b2, 13, BlockId.CLAY)
    def(ItemId.GRAVEL_BLOCK, "Gravel", "block", 64, 0x7c7874, 14, BlockId.GRAVEL)
    def(ItemId.OAK_TIMBER, "Oak Timber", "block", 64, 0x6b492c, 16, BlockId.OAK_TIMBER)
    def(ItemId.OAK_LEAVES, "Oak Canopy", "block", 64, 0x457e36, 18, BlockId.OAK_LEAVES)
    def(ItemId.PINE_TIMBER, "Cedar Timber", "block", 64, 0x523823, 19, BlockId.PINE_TIMBER)
    def(ItemId.PINE_LEAVES, "Cedar Needles", "block", 64, 0x2b593c, 21, BlockId.PINE_LEAVES)
    def(ItemId.ACACIA_TIMBER, "Savanna Timber", "block", 64, 0x6b5a4d, 22, BlockId.ACACIA_TIMBER)
    def(ItemId.ACACIA_LEAVES, "Savanna Canopy", "block", 64, 0x889436, 18, BlockId.ACACIA_LEAVES)
    def(ItemId.PLANKS, "Milled Planks", "block", 64, 0xb58450, 30, BlockId.PLANKS)
    def(ItemId.COBBLESTONE, "Hewn Cobble", "block", 64, 0x747980, 31, BlockId.COBBLESTONE)
    def(ItemId.CRAFT_BENCH, "Artisan Bench", "block", 16, 0x9e6b3f, 33, BlockId.CRAFT_BENCH)
    def(ItemId.AETHER_LANTERN, "Aether Lantern", "block", 32, 0x39e5d4, 34, BlockId.AETHER_LANTERN)
    def(ItemId.RUIN_BRICK, "Ruin Masonry", "block", 64, 0x6b756b, 35, BlockId.RUIN_BRICK)
    def(ItemId.TERRACOTTA_BLOCK, "Sunbaked Terracotta", "block", 64, 0xc46f4e, 37, BlockId.TERRACOTTA)
    def(ItemId.RED_TERRACOTTA_BLOCK, "Ochre Strata", "block", 64, 0xa84f34, 38, BlockId.RED_TERRACOTTA)
    def(ItemId.JUNGLE_TIMBER, "Rainforest Timber", "block", 64, 0x584930, 39, BlockId.JUNGLE_TIMBER)
    def(ItemId.JUNGLE_LEAVES, "Tropical Canopy", "block", 64, 0x2b8a3e, 41, BlockId.JUNGLE_LEAVES)
    def(ItemId.CLEAR_GLASS_BLOCK, "Framed Glass", "block", 64, 0xbde6f5, 42, BlockId.CLEAR_GLASS)
    def(ItemId.SMELTER_BLOCK, "Ore Smelter", "block", 16, 0x696e75, 44, BlockId.SMELTER)
    def(ItemId.VILLAGE_PATH_BLOCK, "Settlement Paver", "block", 64, 0x9e8f75, 45, BlockId.VILLAGE_PATH)
    def(ItemId.THATCH_ROOF_BLOCK, "Woven Shingles", "block", 64, 0xc99448, 46, BlockId.THATCH_ROOF)
    def(ItemId.LIGHT_BLOCK, "Village Light", "block", 64, 0xffe9a8, 55, BlockId.LIGHT_BLOCK)

    def(ItemId.BIRCH_TIMBER_ITEM, "Birch Timber", "block", 64, 0xd8d4c8, 58, BlockId.BIRCH_TIMBER)
    def(ItemId.BIRCH_LEAVES_ITEM, "Birch Canopy", "block", 64, 0x8fb56a, 60, BlockId.BIRCH_LEAVES)
    def(ItemId.SPRUCE_TIMBER_ITEM, "Spruce Timber", "block", 64, 0x5a3d24, 61, BlockId.SPRUCE_TIMBER)
    def(ItemId.SPRUCE_LEAVES_ITEM, "Spruce Needles", "block", 64, 0x35604a, 63, BlockId.SPRUCE_LEAVES)
    def(ItemId.DARK_TIMBER_ITEM, "Umbra Timber", "block", 64, 0x352518, 64, BlockId.DARK_TIMBER)
    def(ItemId.DARK_LEAVES_ITEM, "Umbra Canopy", "block", 64, 0x2c5233, 66, BlockId.DARK_LEAVES)
    def(ItemId.STONE_BRICK_ITEM, "Cut Stone Brick", "block", 64, 0x82868d, 67, BlockId.STONE_BRICK)
    def(ItemId.MOSSY_STONE_BRICK_ITEM, "Mossy Stone Brick", "block", 64, 0x6d7f68, 68, BlockId.MOSSY_STONE_BRICK)
    def(ItemId.BRICK_ITEM, "Kiln Brick", "block", 64, 0x9d5a45, 69, BlockId.BRICK)
    def(ItemId.SMOOTH_STONE_ITEM, "Smooth Stone", "block", 64, 0x8d9198, 70, BlockId.SMOOTH_STONE)
    def(ItemId.POLISHED_GRANITE_ITEM, "Polished Granite", "block", 64, 0x9a7a6a, 71, BlockId.POLISHED_GRANITE)
    def(ItemId.POLISHED_ANDESITE_ITEM, "Polished Andesite", "block", 64, 0x7f858c, 72, BlockId.POLISHED_ANDESITE)
    def(ItemId.POLISHED_DIORITE_ITEM, "Polished Diorite", "block", 64, 0xc3c8cd, 73, BlockId.POLISHED_DIORITE)
    def(ItemId.MOSSY_COBBLE_ITEM, "Mossy Cobble", "block", 64, 0x6b7a63, 74, BlockId.MOSSY_COBBLE)
    def(ItemId.LAPIS_BLOCK_ITEM, "Azurite Block", "block", 64, 0x2f5fc4, 75, BlockId.LAPIS_BLOCK)
    def(ItemId.REDSTONE_BLOCK_ITEM, "Emberdust Block", "block", 64, 0xb42a1e, 76, BlockId.REDSTONE_BLOCK)
    def(ItemId.COPPER_BLOCK_ITEM, "Copper Block", "block", 64, 0xc0703f, 77, BlockId.COPPER_BLOCK)
    def(ItemId.IRON_BLOCK_ITEM, "Iron Block", "block", 64, 0xd3dae2, 78, BlockId.IRON_BLOCK)
    def(ItemId.GOLD_BLOCK_ITEM, "Gold Block", "block", 64, 0xf7c948, 79, BlockId.GOLD_BLOCK)
    def(ItemId.DIAMOND_BLOCK_ITEM, "Prism Diamond Block", "block", 64, 0x5fd8ea, 80, BlockId.DIAMOND_BLOCK)
    def(ItemId.EMERALD_BLOCK_ITEM, "Emerald Block", "block", 64, 0x2fbf60, 81, BlockId.EMERALD_BLOCK)
    def(ItemId.QUARTZ_BLOCK_ITEM, "Quartz Block", "block", 64, 0xe9e5da, 82, BlockId.QUARTZ_BLOCK)
    def(ItemId.PRISMARINE_ITEM, "Tidal Prismarine", "block", 64, 0x4f9d92, 83, BlockId.PRISMARINE)
    def(ItemId.DARK_PRISMARINE_ITEM, "Deep Prismarine", "block", 64, 0x2f5f57, 84, BlockId.DARK_PRISMARINE)

    // Dyes and the three dyed families (one hue set, sixteen of each material)
    for (i in DYE_NAMES.indices) {
        res(ItemId.DYE_WHITE + i, "${DYE_NAMES[i]} Pigment", 64, DYE_COLORS[i].toLong())
        def(ItemId.WOOL_WHITE_ITEM + i, "${DYE_NAMES[i]} Wool", "block", 64, DYE_COLORS[i].toLong(), 88 + i, BlockId.WOOL_WHITE + i)
        def(ItemId.CONCRETE_WHITE_ITEM + i, "${DYE_NAMES[i]} Concrete", "block", 64, DYE_COLORS[i].toLong(), 104 + i, BlockId.CONCRETE_WHITE + i)
        def(ItemId.TINTED_GLASS_WHITE_ITEM + i, "${DYE_NAMES[i]} Glass", "block", 64, DYE_COLORS[i].toLong(), 120 + i, BlockId.TINTED_GLASS_WHITE + i)
    }

    def(ItemId.BEDROLL_ITEM, "Woven Bedroll", "block", 16, 0xd8c4a8, 136, BlockId.BEDROLL)
    def(ItemId.TNT_ITEM, "Blasting Charge", "block", 16, 0xc8402f, 137, BlockId.TNT)

    res(ItemId.COAL, "Coal", 64, 0x24262b)
    res(ItemId.COPPER_CHUNK, "Raw Copper", 64, 0xd47448)
    res(ItemId.IRON_CHUNK, "Raw Iron", 64, 0xc4a693)
    res(ItemId.GOLD_NUGGET, "Gilded Gold", 64, 0xf2c138)
    res(ItemId.AETHERITE_CRYSTAL, "Aetherite Shard", 64, 0x38e8d6)
    res(ItemId.DIAMOND_GEM, "Prism Diamond", 64, 0x68e8ff)
    res(ItemId.STICK, "Timber Dowel", 64, 0x9c7144)
    food(ItemId.WILD_BERRY, "Foraged Berry", 32, 0xd94862, 4)
    res(ItemId.EMERALD_GEM, "Trade Emerald", 64, 0x2ee574)
    res(ItemId.COPPER_INGOT, "Copper Ingot", 64, 0xe08253)
    res(ItemId.IRON_INGOT, "Iron Ingot", 64, 0xdce4ec)
    res(ItemId.GOLD_INGOT, "Gold Ingot", 64, 0xffd24d)
    res(ItemId.GRAIN_BUNDLE, "Golden Grain", 64, 0xe2bc54)
    food(ItemId.LOAF_BREAD, "Hearth Loaf", 32, 0xd19248, 8)
    food(ItemId.ROTTEN_FLESH, "Rotten Flesh", 32, 0x7a5230, 3)
    food(ItemId.RAW_BEEF, "Raw Beef", 32, 0xc25a52, 5)
    food(ItemId.PORKCHOP, "Porkchop", 32, 0xe8a0a8, 5)
    food(ItemId.RAW_CHICKEN, "Raw Chicken", 32, 0xf0e2c8, 3)

    // Palette resources: the new seams drop their own shard, timber becomes charcoal
    res(ItemId.LAPIS_SHARD, "Azurite Shard", 64, 0x3b6fd4)
    res(ItemId.REDSTONE_DUST, "Emberdust", 64, 0xc02a1e)
    res(ItemId.QUARTZ_SHARD, "Quartz Shard", 64, 0xe8e4dc)
    res(ItemId.CHARCOAL, "Charcoal", 64, 0x33312f)
    food(ItemId.COOKED_BEEF, "Seared Beef", 32, 0xa8483e, 9)
    food(ItemId.COOKED_PORK, "Roast Pork", 32, 0xd08a70, 9)
    food(ItemId.COOKED_CHICKEN, "Roast Fowl", 32, 0xd8b58a, 7)

    tool(ItemId.WOOD_PICKAXE, "Timber Pickaxe", "pickaxe", ToolTier.WOOD, 2.5, 3, 60, 0xb58450)
    tool(ItemId.STONE_PICKAXE, "Cobble Pickaxe", "pickaxe", ToolTier.STONE, 4.5, 4, 140, 0x8d949c)
    tool(ItemId.IRON_PICKAXE, "Forged Iron Pickaxe", "pickaxe", ToolTier.IRON, 7.5, 5, 280, 0xdce4ec)
    tool(ItemId.AETHER_PICKAXE, "Aetherite Pickaxe", "pickaxe", ToolTier.AETHERITE, 12.0, 6, 600, 0x39e5d4)
    tool(ItemId.WOOD_AXE, "Timber Hatchet", "axe", ToolTier.WOOD, 2.8, 4, 60, 0xb58450)
    tool(ItemId.STONE_AXE, "Cobble Axe", "axe", ToolTier.STONE, 4.8, 5, 140, 0x8d949c)
    tool(ItemId.STONE_BLADE, "Hewn Blade", "sword", ToolTier.STONE, 2.0, 7, 140, 0x9ba4ad)
    tool(ItemId.AETHER_BLADE, "Aetherite Sabre", "sword", ToolTier.AETHERITE, 3.0, 12, 450, 0x39e5d4)
    tool(ItemId.WOOD_SHOVEL, "Timber Spade", "shovel", ToolTier.WOOD, 2.6, 2, 60, 0xb58450)
    tool(ItemId.STONE_SHOVEL, "Cobble Spade", "shovel", ToolTier.STONE, 4.6, 3, 140, 0x8d949c)
    tool(ItemId.IRON_SHOVEL, "Forged Iron Spade", "shovel", ToolTier.IRON, 7.5, 4, 280, 0xdce4ec)

    // Gold mines fast but breaks sooner and cannot mine iron or gold; diamond sits under Aetherite
    tool(ItemId.GOLD_PICKAXE, "Gilded Pickaxe", "pickaxe", ToolTier.STONE, 6.0, 4, 90, 0xffd24d)
    tool(ItemId.GOLD_AXE, "Gilded Hatchet", "axe", ToolTier.STONE, 6.4, 5, 90, 0xffd24d)
    tool(ItemId.GOLD_BLADE, "Gilded Blade", "sword", ToolTier.STONE, 2.4, 8, 90, 0xffd24d)
    tool(ItemId.GOLD_SHOVEL, "Gilded Spade", "shovel", ToolTier.STONE, 6.0, 3, 90, 0xffd24d)
    tool(ItemId.DIAMOND_PICKAXE, "Prism Diamond Pickaxe", "pickaxe", ToolTier.DIAMOND, 9.5, 5, 420, 0x68e8ff)
    tool(ItemId.DIAMOND_AXE, "Prism Diamond Axe", "axe", ToolTier.DIAMOND, 10.0, 6, 420, 0x68e8ff)
    tool(ItemId.DIAMOND_BLADE, "Prism Diamond Blade", "sword", ToolTier.DIAMOND, 2.8, 11, 420, 0x68e8ff)
    tool(ItemId.DIAMOND_SHOVEL, "Prism Diamond Spade", "shovel", ToolTier.DIAMOND, 9.5, 5, 420, 0x68e8ff)
    tool(ItemId.IRON_AXE, "Forged Iron Axe", "axe", ToolTier.IRON, 8.0, 6, 280, 0xdce4ec)
    tool(ItemId.IRON_BLADE, "Forged Iron Blade", "sword", ToolTier.IRON, 2.6, 9, 280, 0xdce4ec)
    tool(ItemId.AETHER_AXE, "Aetherite Axe", "axe", ToolTier.AETHERITE, 12.4, 7, 600, 0x39e5d4)
    tool(ItemId.AETHER_SHOVEL, "Aetherite Spade", "shovel", ToolTier.AETHERITE, 12.0, 6, 600, 0x39e5d4)
}

fun itemDef(id: Int): ItemDef? = if (id in ITEM_REGISTRY.indices) ITEM_REGISTRY[id] else null

val BIOME_REGISTRY: Array<BiomeDef> = arrayOf(
    BiomeDef(BiomeId.OCEAN, "Sapphire Sea", BlockId.DRY_SAND, BlockId.GRAVEL,
        floatArrayOf(0.38f, 0.68f, 0.45f), floatArrayOf(0.34f, 0.60f, 0.36f), 0.0, "none", "Oceanic Swell"),
    BiomeDef(BiomeId.BEACH, "Coastal Shore", BlockId.DRY_SAND, BlockId.DRY_SAND,
        floatArrayOf(0.56f, 0.78f, 0.44f), floatArrayOf(0.46f, 0.70f, 0.36f), 0.002, "oak", "Coastal Breeze"),
    BiomeDef(BiomeId.PLAINS, "Sunlit Meadow", BlockId.MEADOW_TURF, BlockId.DIRT,
        floatArrayOf(0.52f, 0.78f, 0.34f), floatArrayOf(0.40f, 0.69f, 0.30f), 0.006, "oak", "Rolling Grasslands"),
    BiomeDef(BiomeId.FOREST, "Whispering Woodland", BlockId.MEADOW_TURF, BlockId.DIRT,
        floatArrayOf(0.38f, 0.70f, 0.32f), floatArrayOf(0.29f, 0.60f, 0.25f), 0.045, "oak", "Woodland Canopy"),
    BiomeDef(BiomeId.TAIGA, "Boreal Taiga", BlockId.MEADOW_TURF, BlockId.DIRT,
        floatArrayOf(0.30f, 0.55f, 0.39f), floatArrayOf(0.22f, 0.46f, 0.33f), 0.036, "pine", "Crisp Cedars"),
    BiomeDef(BiomeId.TUNDRA, "Frostbound Tundra", BlockId.SNOWPACK, BlockId.DIRT,
        floatArrayOf(0.78f, 0.86f, 0.90f), floatArrayOf(0.48f, 0.63f, 0.62f), 0.008, "pine", "Frost Wind"),
    BiomeDef(BiomeId.DESERT, "Amber Dunes", BlockId.DRY_SAND, BlockId.SANDSTONE,
        floatArrayOf(0.78f, 0.72f, 0.38f), floatArrayOf(0.65f, 0.62f, 0.30f), 0.0, "none", "Sunlit Dunes"),
    BiomeDef(BiomeId.SAVANNA, "Golden Steppe", BlockId.MEADOW_TURF, BlockId.DIRT,
        floatArrayOf(0.76f, 0.71f, 0.30f), floatArrayOf(0.64f, 0.67f, 0.24f), 0.012, "acacia", "Warm Steppe"),
    BiomeDef(BiomeId.SWAMP, "Misty Fen", BlockId.MEADOW_TURF, BlockId.CLAY,
        floatArrayOf(0.34f, 0.53f, 0.30f), floatArrayOf(0.28f, 0.46f, 0.24f), 0.024, "oak", "Misty Marsh"),
    BiomeDef(BiomeId.PEAKS, "Highland Crags", BlockId.STONE, BlockId.STONE,
        floatArrayOf(0.55f, 0.65f, 0.55f), floatArrayOf(0.42f, 0.52f, 0.45f), 0.002, "pine", "High Ridge"),
    BiomeDef(BiomeId.MESA, "Sunstone Mesa", BlockId.TERRACOTTA, BlockId.RED_TERRACOTTA,
        floatArrayOf(0.76f, 0.58f, 0.34f), floatArrayOf(0.62f, 0.50f, 0.28f), 0.002, "acacia", "Ochre Canyons"),
    BiomeDef(BiomeId.JUNGLE, "Emerald Canopy", BlockId.MEADOW_TURF, BlockId.DIRT,
        floatArrayOf(0.26f, 0.78f, 0.32f), floatArrayOf(0.20f, 0.70f, 0.26f), 0.055, "jungle", "Tropical Grove"),
)

fun biomeDef(id: Int): BiomeDef = if (id in BIOME_REGISTRY.indices) BIOME_REGISTRY[id] else BIOME_REGISTRY[BiomeId.PLAINS]

/**
 * Per-biome water surface tint (RGB 0..1), read by the mesher when it bakes water vertices.
 * Original palette tuned to each biome's mood — swamps are murky, oceans deep, tropics vivid.
 */
val BIOME_WATER_TINT: Array<FloatArray> = arrayOf(
    floatArrayOf(0.09f, 0.42f, 0.72f), // OCEAN — deep sapphire
    floatArrayOf(0.13f, 0.55f, 0.78f), // BEACH — shallow tropical
    floatArrayOf(0.26f, 0.58f, 0.85f), // PLAINS — sky-reflected
    floatArrayOf(0.10f, 0.48f, 0.70f), // FOREST — cool teal
    floatArrayOf(0.15f, 0.38f, 0.48f), // TAIGA — cold steel
    floatArrayOf(0.45f, 0.65f, 0.78f), // TUNDRA — icy pale
    floatArrayOf(0.20f, 0.55f, 0.52f), // DESERT — warm jade
    floatArrayOf(0.20f, 0.50f, 0.55f), // SAVANNA — dusty blue-green
    floatArrayOf(0.30f, 0.38f, 0.24f), // SWAMP — murky reed green
    floatArrayOf(0.05f, 0.35f, 0.75f), // PEAKS — glacial deep
    floatArrayOf(0.25f, 0.48f, 0.50f), // MESA — desert river
    floatArrayOf(0.08f, 0.60f, 0.72f), // JUNGLE — vivid lagoon
)

fun waterTintFor(biomeId: Int): FloatArray =
    if (biomeId in BIOME_WATER_TINT.indices) BIOME_WATER_TINT[biomeId]
    else BIOME_WATER_TINT[BiomeId.PLAINS]


val MINERAL_REGISTRY: List<MineralRule> = listOf(
    // Vein counts roughly doubled so deposits appear in ordinary exploration, not only deep digging
    MineralRule(BlockId.COAL_ORE, "Coal", -12, 92, 8, 14, BlockId.STONE),
    MineralRule(BlockId.COPPER_ORE, "Copper", 4, 72, 7, 12, BlockId.STONE, mountainBonus = 2),
    MineralRule(BlockId.IRON_ORE, "Iron", -14, 56, 6, 12, BlockId.STONE),
    MineralRule(BlockId.GOLD_ORE, "Gold", -14, 28, 4, 5, BlockId.STONE),
    MineralRule(BlockId.EMERALD_ORE, "Emerald", 8, 64, 2, 4, BlockId.STONE, onlyMountains = true),
    MineralRule(BlockId.AETHERITE_ORE, "Aetherite", -15, 22, 4, 4, BlockId.DEEP_SLATE),
    MineralRule(BlockId.DIAMOND_ORE, "Diamond", -15, 10, 3, 3, BlockId.DEEP_SLATE),
    MineralRule(BlockId.LAPIS_ORE, "Azurite", -8, 44, 5, 6, BlockId.STONE),
    MineralRule(BlockId.REDSTONE_ORE, "Emberdust", -15, 18, 7, 7, BlockId.STONE),
    MineralRule(BlockId.QUARTZ_ORE, "Quartz", 6, 78, 4, 5, BlockId.STONE, mountainBonus = 3),
)

val CRAFTING_RECIPES: List<CraftingRecipe> = listOf(
    CraftingRecipe("planks_oak", ItemId.PLANKS, 4, listOf(Ingredient(ItemId.OAK_TIMBER, 1))),
    CraftingRecipe("planks_pine", ItemId.PLANKS, 4, listOf(Ingredient(ItemId.PINE_TIMBER, 1))),
    CraftingRecipe("planks_acacia", ItemId.PLANKS, 4, listOf(Ingredient(ItemId.ACACIA_TIMBER, 1))),
    CraftingRecipe("planks_jungle", ItemId.PLANKS, 4, listOf(Ingredient(ItemId.JUNGLE_TIMBER, 1))),
    CraftingRecipe("sticks", ItemId.STICK, 4, listOf(Ingredient(ItemId.PLANKS, 2))),
    CraftingRecipe("craft_bench", ItemId.CRAFT_BENCH, 1, listOf(Ingredient(ItemId.PLANKS, 4))),
    CraftingRecipe("smelter", ItemId.SMELTER_BLOCK, 1, listOf(Ingredient(ItemId.COBBLESTONE, 8))),
    CraftingRecipe("wood_pick", ItemId.WOOD_PICKAXE, 1, listOf(Ingredient(ItemId.PLANKS, 3), Ingredient(ItemId.STICK, 2))),
    CraftingRecipe("wood_axe", ItemId.WOOD_AXE, 1, listOf(Ingredient(ItemId.PLANKS, 3), Ingredient(ItemId.STICK, 2))),
    CraftingRecipe("wood_shovel", ItemId.WOOD_SHOVEL, 1, listOf(Ingredient(ItemId.PLANKS, 1), Ingredient(ItemId.STICK, 2))),
    CraftingRecipe("stone_pick", ItemId.STONE_PICKAXE, 1, listOf(Ingredient(ItemId.COBBLESTONE, 3), Ingredient(ItemId.STICK, 2))),
    CraftingRecipe("stone_axe", ItemId.STONE_AXE, 1, listOf(Ingredient(ItemId.COBBLESTONE, 3), Ingredient(ItemId.STICK, 2))),
    CraftingRecipe("stone_shovel", ItemId.STONE_SHOVEL, 1, listOf(Ingredient(ItemId.COBBLESTONE, 1), Ingredient(ItemId.STICK, 2))),
    CraftingRecipe("stone_blade", ItemId.STONE_BLADE, 1, listOf(Ingredient(ItemId.COBBLESTONE, 2), Ingredient(ItemId.STICK, 1))),
    CraftingRecipe("smelt_copper", ItemId.COPPER_INGOT, 1, listOf(Ingredient(ItemId.COPPER_CHUNK, 1), Ingredient(ItemId.COAL, 1)), requiresSmelter = true),
    CraftingRecipe("smelt_iron", ItemId.IRON_INGOT, 1, listOf(Ingredient(ItemId.IRON_CHUNK, 1), Ingredient(ItemId.COAL, 1)), requiresSmelter = true),
    CraftingRecipe("smelt_gold", ItemId.GOLD_INGOT, 1, listOf(Ingredient(ItemId.GOLD_NUGGET, 1), Ingredient(ItemId.COAL, 1)), requiresSmelter = true),
    CraftingRecipe("smelt_glass", ItemId.CLEAR_GLASS_BLOCK, 2, listOf(Ingredient(ItemId.SAND_BLOCK, 2), Ingredient(ItemId.COAL, 1)), requiresSmelter = true),
    CraftingRecipe("bake_bread", ItemId.LOAF_BREAD, 1, listOf(Ingredient(ItemId.GRAIN_BUNDLE, 3))),
    CraftingRecipe("iron_pick", ItemId.IRON_PICKAXE, 1, listOf(Ingredient(ItemId.IRON_INGOT, 3), Ingredient(ItemId.STICK, 2)), requiresBench = true),
    CraftingRecipe("iron_shovel", ItemId.IRON_SHOVEL, 1, listOf(Ingredient(ItemId.IRON_INGOT, 1), Ingredient(ItemId.STICK, 2)), requiresBench = true),
    CraftingRecipe("aether_pick", ItemId.AETHER_PICKAXE, 1, listOf(Ingredient(ItemId.AETHERITE_CRYSTAL, 3), Ingredient(ItemId.STICK, 2)), requiresBench = true),
    CraftingRecipe("aether_blade", ItemId.AETHER_BLADE, 1, listOf(Ingredient(ItemId.AETHERITE_CRYSTAL, 2), Ingredient(ItemId.IRON_INGOT, 1), Ingredient(ItemId.STICK, 1)), requiresBench = true),
    CraftingRecipe("aether_lantern", ItemId.AETHER_LANTERN, 2, listOf(Ingredient(ItemId.AETHERITE_CRYSTAL, 1), Ingredient(ItemId.PLANKS, 2))),
    CraftingRecipe("thatch_roof", ItemId.THATCH_ROOF_BLOCK, 4, listOf(Ingredient(ItemId.GRAIN_BUNDLE, 2), Ingredient(ItemId.PLANKS, 2))),
    CraftingRecipe("ruin_brick", ItemId.RUIN_BRICK, 4, listOf(Ingredient(ItemId.COBBLESTONE, 4))),
    CraftingRecipe("village_light", ItemId.LIGHT_BLOCK, 2, listOf(Ingredient(ItemId.IRON_INGOT, 1), Ingredient(ItemId.COAL, 1))),

    // ---- Palette crafting: the timber species, cut stone and mineral blocks
    CraftingRecipe("planks_birch", ItemId.PLANKS, 4, listOf(Ingredient(ItemId.BIRCH_TIMBER_ITEM, 1))),
    CraftingRecipe("planks_spruce", ItemId.PLANKS, 4, listOf(Ingredient(ItemId.SPRUCE_TIMBER_ITEM, 1))),
    CraftingRecipe("planks_dark", ItemId.PLANKS, 4, listOf(Ingredient(ItemId.DARK_TIMBER_ITEM, 1))),
    CraftingRecipe("stone_bricks", ItemId.STONE_BRICK_ITEM, 4, listOf(Ingredient(ItemId.STONE_BLOCK, 4)), requiresBench = true),
    CraftingRecipe("mossy_stone_bricks", ItemId.MOSSY_STONE_BRICK_ITEM, 2, listOf(Ingredient(ItemId.STONE_BRICK_ITEM, 2), Ingredient(ItemId.GRAVEL_BLOCK, 1)), requiresBench = true),
    CraftingRecipe("kiln_brick", ItemId.BRICK_ITEM, 4, listOf(Ingredient(ItemId.CLAY_BLOCK, 2), Ingredient(ItemId.COAL, 1)), requiresSmelter = true),
    CraftingRecipe("smooth_stone", ItemId.SMOOTH_STONE_ITEM, 4, listOf(Ingredient(ItemId.STONE_BLOCK, 4), Ingredient(ItemId.COAL, 1)), requiresSmelter = true),
    CraftingRecipe("polished_granite", ItemId.POLISHED_GRANITE_ITEM, 4, listOf(Ingredient(ItemId.STONE_BLOCK, 4), Ingredient(ItemId.SAND_BLOCK, 1)), requiresBench = true),
    CraftingRecipe("polished_andesite", ItemId.POLISHED_ANDESITE_ITEM, 4, listOf(Ingredient(ItemId.COBBLESTONE, 4), Ingredient(ItemId.SAND_BLOCK, 1)), requiresBench = true),
    CraftingRecipe("polished_diorite", ItemId.POLISHED_DIORITE_ITEM, 4, listOf(Ingredient(ItemId.QUARTZ_SHARD, 2), Ingredient(ItemId.COBBLESTONE, 2)), requiresBench = true),
    CraftingRecipe("mossy_cobble", ItemId.MOSSY_COBBLE_ITEM, 2, listOf(Ingredient(ItemId.COBBLESTONE, 2), Ingredient(ItemId.CLAY_BLOCK, 1))),

    CraftingRecipe("azurite_block", ItemId.LAPIS_BLOCK_ITEM, 1, listOf(Ingredient(ItemId.LAPIS_SHARD, 9)), requiresBench = true),
    CraftingRecipe("emberdust_block", ItemId.REDSTONE_BLOCK_ITEM, 1, listOf(Ingredient(ItemId.REDSTONE_DUST, 9)), requiresBench = true),
    CraftingRecipe("copper_block", ItemId.COPPER_BLOCK_ITEM, 1, listOf(Ingredient(ItemId.COPPER_INGOT, 9)), requiresBench = true),
    CraftingRecipe("iron_block", ItemId.IRON_BLOCK_ITEM, 1, listOf(Ingredient(ItemId.IRON_INGOT, 9)), requiresBench = true),
    CraftingRecipe("gold_block", ItemId.GOLD_BLOCK_ITEM, 1, listOf(Ingredient(ItemId.GOLD_INGOT, 9)), requiresBench = true),
    CraftingRecipe("diamond_block", ItemId.DIAMOND_BLOCK_ITEM, 1, listOf(Ingredient(ItemId.DIAMOND_GEM, 9)), requiresBench = true),
    CraftingRecipe("emerald_block", ItemId.EMERALD_BLOCK_ITEM, 1, listOf(Ingredient(ItemId.EMERALD_GEM, 9)), requiresBench = true),
    CraftingRecipe("quartz_block", ItemId.QUARTZ_BLOCK_ITEM, 1, listOf(Ingredient(ItemId.QUARTZ_SHARD, 4))),
    CraftingRecipe("tidal_prismarine", ItemId.PRISMARINE_ITEM, 2, listOf(Ingredient(ItemId.QUARTZ_SHARD, 4), Ingredient(ItemId.COPPER_INGOT, 2)), requiresBench = true),
    CraftingRecipe("deep_prismarine", ItemId.DARK_PRISMARINE_ITEM, 2, listOf(Ingredient(ItemId.PRISMARINE_ITEM, 2), Ingredient(ItemId.COAL, 1)), requiresBench = true),

    // ---- Smelting: charcoal, seared meat (the smelter finally earns its keep)
    CraftingRecipe("charcoal", ItemId.CHARCOAL, 1, listOf(Ingredient(ItemId.OAK_TIMBER, 1)), requiresSmelter = true),
    CraftingRecipe("sear_beef", ItemId.COOKED_BEEF, 1, listOf(Ingredient(ItemId.RAW_BEEF, 1)), requiresSmelter = true),
    CraftingRecipe("roast_pork", ItemId.COOKED_PORK, 1, listOf(Ingredient(ItemId.PORKCHOP, 1)), requiresSmelter = true),
    CraftingRecipe("roast_fowl", ItemId.COOKED_CHICKEN, 1, listOf(Ingredient(ItemId.RAW_CHICKEN, 1)), requiresSmelter = true),

    // ---- Tool tiers: iron, gold, diamond and aetherite, the whole reference ladder
    CraftingRecipe("iron_axe", ItemId.IRON_AXE, 1, listOf(Ingredient(ItemId.IRON_INGOT, 3), Ingredient(ItemId.STICK, 2)), requiresBench = true),
    CraftingRecipe("iron_blade", ItemId.IRON_BLADE, 1, listOf(Ingredient(ItemId.IRON_INGOT, 2), Ingredient(ItemId.STICK, 1)), requiresBench = true),
    CraftingRecipe("aether_axe", ItemId.AETHER_AXE, 1, listOf(Ingredient(ItemId.AETHERITE_CRYSTAL, 3), Ingredient(ItemId.STICK, 2)), requiresBench = true),
    CraftingRecipe("aether_spade", ItemId.AETHER_SHOVEL, 1, listOf(Ingredient(ItemId.AETHERITE_CRYSTAL, 1), Ingredient(ItemId.STICK, 2)), requiresBench = true),
    CraftingRecipe("gold_pick", ItemId.GOLD_PICKAXE, 1, listOf(Ingredient(ItemId.GOLD_INGOT, 3), Ingredient(ItemId.STICK, 2)), requiresBench = true),
    CraftingRecipe("gold_axe", ItemId.GOLD_AXE, 1, listOf(Ingredient(ItemId.GOLD_INGOT, 3), Ingredient(ItemId.STICK, 2)), requiresBench = true),
    CraftingRecipe("gold_blade", ItemId.GOLD_BLADE, 1, listOf(Ingredient(ItemId.GOLD_INGOT, 2), Ingredient(ItemId.STICK, 1)), requiresBench = true),
    CraftingRecipe("gold_shovel", ItemId.GOLD_SHOVEL, 1, listOf(Ingredient(ItemId.GOLD_INGOT, 1), Ingredient(ItemId.STICK, 2)), requiresBench = true),
    CraftingRecipe("diamond_pick", ItemId.DIAMOND_PICKAXE, 1, listOf(Ingredient(ItemId.DIAMOND_GEM, 3), Ingredient(ItemId.STICK, 2)), requiresBench = true),
    CraftingRecipe("diamond_axe", ItemId.DIAMOND_AXE, 1, listOf(Ingredient(ItemId.DIAMOND_GEM, 3), Ingredient(ItemId.STICK, 2)), requiresBench = true),
    CraftingRecipe("diamond_blade", ItemId.DIAMOND_BLADE, 1, listOf(Ingredient(ItemId.DIAMOND_GEM, 2), Ingredient(ItemId.STICK, 1)), requiresBench = true),
    CraftingRecipe("diamond_shovel", ItemId.DIAMOND_SHOVEL, 1, listOf(Ingredient(ItemId.DIAMOND_GEM, 1), Ingredient(ItemId.STICK, 2)), requiresBench = true),
) + buildList {
    // ---- Dyeing: plant fibre becomes white wool, then each hue dyes all three materials
    add(CraftingRecipe("weave_wool", ItemId.WOOL_WHITE_ITEM, 1, listOf(Ingredient(ItemId.GRAIN_BUNDLE, 3))))

    // Base pigments come from the minerals already in the ground
    add(CraftingRecipe("dye_white", ItemId.DYE_WHITE, 2, listOf(Ingredient(ItemId.QUARTZ_SHARD, 2))))
    add(CraftingRecipe("dye_black", ItemId.DYE_WHITE + 15, 2, listOf(Ingredient(ItemId.COAL, 1))))
    add(CraftingRecipe("dye_blue", ItemId.DYE_WHITE + 11, 2, listOf(Ingredient(ItemId.LAPIS_SHARD, 2))))
    add(CraftingRecipe("dye_red", ItemId.DYE_WHITE + 14, 2, listOf(Ingredient(ItemId.REDSTONE_DUST, 2))))
    add(CraftingRecipe("dye_green", ItemId.DYE_WHITE + 13, 2, listOf(Ingredient(ItemId.EMERALD_GEM, 1))))
    add(CraftingRecipe("dye_yellow", ItemId.DYE_WHITE + 4, 2, listOf(Ingredient(ItemId.GOLD_NUGGET, 2))))
    add(CraftingRecipe("dye_cyan", ItemId.DYE_WHITE + 9, 2, listOf(Ingredient(ItemId.AETHERITE_CRYSTAL, 1))))

    // Mixed hues, the same pairs the reference mixes
    fun mix(id: String, hue: Int, a: Int, b: Int) =
        add(CraftingRecipe(id, ItemId.DYE_WHITE + hue, 2, listOf(Ingredient(ItemId.DYE_WHITE + a, 1), Ingredient(ItemId.DYE_WHITE + b, 1))))

    mix("dye_orange", 1, 14, 4)
    mix("dye_lime", 5, 13, 0)
    mix("dye_pink", 6, 14, 0)
    mix("dye_purple", 10, 14, 11)
    mix("dye_magenta", 2, 10, 6)
    mix("dye_light_blue", 3, 11, 0)
    mix("dye_gray", 7, 15, 0)
    mix("dye_light_gray", 8, 7, 0)
    mix("dye_brown", 12, 14, 13)

    // Bedroll: three wool over three planks, the overnight shelter of a survival night
    add(CraftingRecipe("bedroll", ItemId.BEDROLL_ITEM, 1, listOf(Ingredient(ItemId.WOOL_WHITE_ITEM, 3), Ingredient(ItemId.PLANKS, 3)), requiresBench = true))

    // Blasting charge: sand, gravel and emberdust pressed into a charge
    add(
        CraftingRecipe(
            "blasting_charge", ItemId.TNT_ITEM, 1,
            listOf(
                Ingredient(ItemId.SAND_BLOCK, 4),
                Ingredient(ItemId.GRAVEL_BLOCK, 1),
                Ingredient(ItemId.REDSTONE_DUST, 1),
            ),
            requiresBench = true,
        ),
    )

    for (i in DYE_NAMES.indices) {
        if (i > 0) {
            add(
                CraftingRecipe(
                    "wool_$i", ItemId.WOOL_WHITE_ITEM + i, 1,
                    listOf(Ingredient(ItemId.WOOL_WHITE_ITEM, 1), Ingredient(ItemId.DYE_WHITE + i, 1)),
                ),
            )
        }
        add(
            CraftingRecipe(
                "concrete_$i", ItemId.CONCRETE_WHITE_ITEM + i, 4,
                listOf(
                    Ingredient(ItemId.SAND_BLOCK, 2),
                    Ingredient(ItemId.GRAVEL_BLOCK, 1),
                    Ingredient(ItemId.DYE_WHITE + i, 1),
                ),
                requiresBench = true,
            ),
        )
        add(
            CraftingRecipe(
                "glass_$i", ItemId.TINTED_GLASS_WHITE_ITEM + i, 2,
                listOf(Ingredient(ItemId.CLEAR_GLASS_BLOCK, 2), Ingredient(ItemId.DYE_WHITE + i, 1)),
            ),
        )
    }
}
