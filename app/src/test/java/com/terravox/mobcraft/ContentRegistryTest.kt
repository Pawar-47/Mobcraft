package com.terravox.mobcraft

import com.terravox.mobcraft.engine.AtlasMapping
import com.terravox.mobcraft.engine.BLOCK_REGISTRY
import com.terravox.mobcraft.engine.BlockId
import com.terravox.mobcraft.engine.CRAFTING_RECIPES
import com.terravox.mobcraft.engine.DYE_COLORS
import com.terravox.mobcraft.engine.DYE_NAMES
import com.terravox.mobcraft.engine.ITEM_REGISTRY
import com.terravox.mobcraft.engine.ItemId
import com.terravox.mobcraft.engine.MINERAL_REGISTRY
import com.terravox.mobcraft.engine.ToolTier
import com.terravox.mobcraft.engine.WORLD_HEIGHT
import com.terravox.mobcraft.engine.WORLD_MIN_Y
import com.terravox.mobcraft.engine.blockDef
import com.terravox.mobcraft.engine.itemDef
import com.terravox.mobcraft.game.Atlas
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry integrity for the expanded palette: every block the world can place must have a painted
 * tile and a matching item, every item must carry usable data, every recipe must only use items that
 * exist, every mineral must sit inside the stone it replaces, and the palette must actually reach the
 * reference's scale instead of shrinking again in a later edit.
 */
class ContentRegistryTest {
    /** Blocks the world places but never hands out as an item (ores drop their shard instead). */
    private val unobtainableBlocks = setOf(
        BlockId.BEDROCK, BlockId.WATER, BlockId.GRAIN_CROP,
        BlockId.COAL_ORE, BlockId.COPPER_ORE, BlockId.IRON_ORE, BlockId.GOLD_ORE,
        BlockId.AETHERITE_ORE, BlockId.DIAMOND_ORE, BlockId.EMERALD_ORE,
        BlockId.LAPIS_ORE, BlockId.REDSTONE_ORE, BlockId.QUARTZ_ORE,
    )

    private fun registeredBlocks() = BLOCK_REGISTRY.filterNotNull()

    private fun registeredItems() = ITEM_REGISTRY.filterNotNull()

    @Test
    fun everyPlacedBlockHasATileAndAnItemThatPlacesItBack() {
        for (block in registeredBlocks()) {
            if (block.id == BlockId.AIR) continue
            assertTrue("block ${block.name} has no top tile", block.topTile >= 0)
            assertTrue("block ${block.name} has no side tile", block.sideTile >= 0)
            assertTrue("block ${block.name} has no bottom tile", block.bottomTile >= 0)

            if (block.id in unobtainableBlocks) continue
            val itemId = block.placeableItem
            assertTrue("block ${block.name} is unobtainable (no block item)", itemId != -1)
            val item = itemDef(itemId)
            assertTrue("block ${block.name} points at a missing item $itemId", item != null)
            assertEquals(
                "item ${item!!.name} must place block ${block.name}",
                block.id,
                item.placesBlock,
            )
            assertEquals("item ${item.name} must be a block item", "block", item.category)
        }
    }

    @Test
    fun everyItemCarriesUsableData() {
        val categories = setOf("block", "resource", "tool", "food")
        for (item in registeredItems()) {
            assertTrue("item ${item.id} has no name", item.name.isNotBlank())
            assertTrue("item ${item.name} has an unknown category", item.category in categories)
            assertTrue("item ${item.name} must stack at least once", item.maxStack >= 1)
            assertTrue("item ${item.name} must be opaque", (item.color ushr 24) == 0xFF)
            if (item.placesBlock >= 0) {
                assertTrue("item ${item.name} places a missing block", blockDef(item.placesBlock) != null)
            }
            if (item.category == "tool") {
                assertTrue(
                    "tool ${item.name} has an unknown kind",
                    item.toolKind == "pickaxe" || item.toolKind == "axe" ||
                        item.toolKind == "sword" || item.toolKind == "shovel",
                )
                assertTrue(
                    "tool ${item.name} has an unknown tier",
                    item.toolTier >= ToolTier.WOOD && item.toolTier <= ToolTier.AETHERITE,
                )
                assertTrue("tool ${item.name} mines at no speed", item.miningSpeed > 0.0)
                assertTrue("tool ${item.name} never breaks", item.maxDurability > 0)
            }
            if (item.category == "food") {
                assertTrue("food ${item.name} restores no hunger", item.hungerRestore > 0)
            }
            if (item.category == "resource") {
                assertEquals("resource ${item.name} must not place a block", -1, item.placesBlock)
            }
        }
    }

    @Test
    fun everyRecipeOnlyUsesRealItemsAndOneStation() {
        val ids = HashSet<String>()
        for (recipe in CRAFTING_RECIPES) {
            assertTrue("duplicate recipe id ${recipe.id}", ids.add(recipe.id))
            assertTrue("recipe ${recipe.id} is empty", recipe.ingredients.isNotEmpty())
            assertTrue("recipe ${recipe.id} crafts nothing", recipe.outputCount >= 1)
            val output = itemDef(recipe.output)
            assertTrue("recipe ${recipe.id} outputs a missing item ${recipe.output}", output != null)
            assertTrue(
                "recipe ${recipe.id} cannot need a bench and a smelter at once",
                !(recipe.requiresBench && recipe.requiresSmelter),
            )
            for (ingredient in recipe.ingredients) {
                assertTrue(
                    "recipe ${recipe.id} needs a missing item ${ingredient.item}",
                    itemDef(ingredient.item) != null,
                )
                assertTrue("recipe ${recipe.id} needs a non-positive count", ingredient.count >= 1)
            }
        }
    }

    @Test
    fun mineralsSitInsideTheirHostBlockAndTheWorld() {
        for (rule in MINERAL_REGISTRY) {
            assertTrue("mineral ${rule.name} has no block", blockDef(rule.blockId) != null)
            assertTrue("mineral ${rule.name} has no host block", blockDef(rule.hostBlock) != null)
            assertTrue("mineral ${rule.name} has an empty depth range", rule.minY < rule.maxY)
            assertTrue(
                "mineral ${rule.name} escapes the world",
                rule.minY >= WORLD_MIN_Y && rule.maxY <= WORLD_MIN_Y + WORLD_HEIGHT,
            )
            assertTrue("mineral ${rule.name} has no veins", rule.veinsPerColumn > 0)
        }
    }

    @Test
    fun everyBlockTileIsPainted() {
        val canvas = IntArray(Atlas.SIZE * Atlas.SIZE)
        Atlas.paintCanvas(canvas)
        for (block in registeredBlocks()) {
            if (block.id == BlockId.AIR) continue
            for (tile in intArrayOf(block.topTile, block.sideTile, block.bottomTile)) {
                assertTrue("block ${block.name} uses an atlas tile out of range: $tile", tile < Atlas.GRID * Atlas.GRID)
                assertTrue(
                    "block ${block.name} samples an unpainted atlas tile $tile",
                    tileBrightness(canvas, tile) > 25,
                )
            }
        }
    }

    @Test
    fun newSeamsDropTheirShardAndUseTheirTier() {
        assertEquals(ItemId.LAPIS_SHARD, blockDef(BlockId.LAPIS_ORE)!!.dropItem)
        assertEquals(4, blockDef(BlockId.LAPIS_ORE)!!.dropCount)
        assertEquals(ItemId.REDSTONE_DUST, blockDef(BlockId.REDSTONE_ORE)!!.dropItem)
        assertEquals(ToolTier.IRON, blockDef(BlockId.REDSTONE_ORE)!!.requiredTier)
        assertEquals(ItemId.QUARTZ_SHARD, blockDef(BlockId.QUARTZ_ORE)!!.dropItem)
        assertEquals(ToolTier.WOOD, blockDef(BlockId.QUARTZ_ORE)!!.requiredTier)
    }

    @Test
    fun theToolLadderRunsFromTimberToAetherite() {
        val ladder = intArrayOf(
            ItemId.WOOD_PICKAXE,
            ItemId.STONE_PICKAXE,
            ItemId.GOLD_PICKAXE,
            ItemId.IRON_PICKAXE,
            ItemId.DIAMOND_PICKAXE,
            ItemId.AETHER_PICKAXE,
        )
        var lastSpeed = 0.0
        var lastTier = ToolTier.HAND
        for (id in ladder) {
            val tool = itemDef(id)!!
            assertEquals("tool ${tool.name} must be a pickaxe", "pickaxe", tool.toolKind)
            assertTrue("tool ${tool.name} must mine faster than the tier below", tool.miningSpeed > lastSpeed)
            assertTrue(
                "tool ${tool.name} must not drop below the tier below",
                tool.toolTier >= lastTier,
            )
            lastSpeed = tool.miningSpeed
            lastTier = tool.toolTier
        }
        assertEquals("the top tier must be Aetherite", ToolTier.AETHERITE, lastTier)
    }

    @Test
    fun thePaletteReachesTheReferenceScale() {
        assertTrue("the block palette must stay above 110 blocks", registeredBlocks().size >= 110)
        assertTrue("the item registry must stay above 160 items", registeredItems().size >= 160)
        assertTrue("the recipe book must stay above 120 recipes", CRAFTING_RECIPES.size >= 120)
        assertTrue("every mineral family must be represented", MINERAL_REGISTRY.size >= 9)
        for (tier in ToolTier.WOOD..ToolTier.AETHERITE) {
            val found = registeredItems().any { it.category == "tool" && it.toolTier == tier }
            assertTrue("no tool reaches tier $tier", found)
        }
    }

    /** Voxels are stored in a byte array, so a block id above 127 would come back negative. */
    @Test
    fun everyBlockIdSurvivesTheVoxelByte() {
        for (block in registeredBlocks()) {
            assertTrue("block ${block.name} (${block.id}) does not fit a voxel byte", block.id in 0..127)
        }
    }

    @Test
    fun theBedrollIsCraftableAndSleepsTheNightAway() {
        val item = itemDef(ItemId.BEDROLL_ITEM)
        assertTrue("the bedroll item is missing", item != null)
        assertEquals(BlockId.BEDROLL, item!!.placesBlock)
        assertTrue(
            "the bedroll cannot be crafted",
            CRAFTING_RECIPES.any { it.output == ItemId.BEDROLL_ITEM },
        )
        val block = blockDef(BlockId.BEDROLL)
        assertTrue("the bedroll block is missing", block != null)
        assertTrue("the bedroll must be a solid, placeable block", block!!.isSolid && block.placeableItem == ItemId.BEDROLL_ITEM)
    }

    @Test
    fun everyHueGetsPigmentWoolConcreteAndGlass() {
        assertEquals("the dye palette must stay at the reference's 16 hues", 16, DYE_NAMES.size)
        assertEquals("every hue needs a colour", DYE_NAMES.size, DYE_COLORS.size)
        assertEquals("the hues must be distinct", DYE_NAMES.size, DYE_COLORS.toSet().size)

        val crafted = CRAFTING_RECIPES.map { it.output }.toSet()
        for (i in DYE_NAMES.indices) {
            val hue = DYE_NAMES[i]
            val pigment = itemDef(ItemId.DYE_WHITE + i)
            assertTrue("hue $hue has no pigment", pigment != null)
            assertEquals("${pigment!!.name} must be a resource", "resource", pigment.category)

            val families = intArrayOf(
                ItemId.WOOL_WHITE_ITEM + i,
                ItemId.CONCRETE_WHITE_ITEM + i,
                ItemId.TINTED_GLASS_WHITE_ITEM + i,
            )
            for (itemId in families) {
                val item = itemDef(itemId)
                assertTrue("hue $hue is missing a material ($itemId)", item != null)
                assertTrue("hue $hue's ${item!!.name} places a missing block", blockDef(item.placesBlock) != null)
                assertTrue("hue $hue's ${item.name} cannot be crafted", itemId in crafted)
            }
        }
    }

    /** Averages the opaque pixels of one atlas tile (0 when it was never painted). */
    private fun tileBrightness(canvas: IntArray, tile: Int): Int {
        val row = tile / AtlasMapping.GRID
        val tx = (tile % AtlasMapping.GRID) * AtlasMapping.TILE
        val yLow = AtlasMapping.bitmapYFor(row, AtlasMapping.TILE - 1)
        val yHigh = AtlasMapping.bitmapYFor(row, 0)
        var sum = 0L
        var n = 0
        for (y in yLow..yHigh) {
            for (x in 0 until AtlasMapping.TILE) {
                val p = canvas[y * AtlasMapping.SIZE + tx + x]
                if ((p ushr 24) == 0) continue
                sum += ((p shr 16) and 0xFF) + ((p shr 8) and 0xFF) + (p and 0xFF)
                n++
            }
        }
        if (n == 0) return 0
        return (sum / n).toInt()
    }
}
