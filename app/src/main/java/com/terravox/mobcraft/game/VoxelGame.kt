package com.terravox.mobcraft.game

import com.terravox.mobcraft.engine.BiomeId
import com.terravox.mobcraft.engine.BIOME_REGISTRY
import com.terravox.mobcraft.engine.BiomeDef
import com.terravox.mobcraft.engine.BlockId
import com.terravox.mobcraft.engine.Blast
import com.terravox.mobcraft.engine.waterTintFor
import com.terravox.mobcraft.engine.CHUNK_SIZE
import com.terravox.mobcraft.engine.SETTLEMENT_GRID_CHUNKS
import com.terravox.mobcraft.engine.SEA_LEVEL
import com.terravox.mobcraft.engine.ToolTier
import com.terravox.mobcraft.engine.VoxelEdit
import com.terravox.mobcraft.engine.WORLD_MAX_Y
import com.terravox.mobcraft.engine.WORLD_MIN_Y
import com.terravox.mobcraft.engine.WorldGenerator
import com.terravox.mobcraft.engine.columnKey
import com.terravox.mobcraft.engine.itemDef
import com.terravox.mobcraft.engine.blockDef
import com.terravox.mobcraft.engine.worldToChunk
import com.terravox.mobcraft.engine.worldToLocal
import com.terravox.mobcraft.engine.ChunkWorker
import com.terravox.mobcraft.engine.MeshedColumn
import java.io.File
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

enum class GraphicsTier { LOW, MID, HIGH }
enum class GameMode { SURVIVAL, CREATIVE }
enum class CameraMode { FIRST_PERSON, THIRD_BACK, THIRD_FRONT }

class HudSnapshot(
    var x: Int,
    var y: Int,
    var z: Int,
    var biomeName: String,
    var biomeMood: String,
    var timeOfDayLabel: String,
    var health: Int,
    var hunger: Int,
    var targetName: String?,
    var targetProgress: Double,
    var targetedSettlerName: String?,
    var targetedSettlerProfession: String?,
    var nearestSettlementDist: Int, // -1 = none
    var nearestSettlementBearing: String,
    var cameraMode: CameraMode,
    var crouching: Boolean,
    var fps: Int,
    var loadedChunks: Int,
    var dirtyChunksCount: Int,
    var isUnderwater: Boolean,
    var isDead: Boolean,
)

class ParticlePiece(
    var active: Boolean,
    var x: Double,
    var y: Double,
    var z: Double,
    var vx: Double,
    var vy: Double,
    var vz: Double,
    var life: Double,
    var color: Int, // 0xRRGGBB
)

/** Minecraft-style item drop entity: spins, bobs, falls, and magnetizes to the player. */
class ItemDrop(
    val itemId: Int,
    val count: Int,
    var x: Double,
    var y: Double,
    var z: Double,
    var vy: Double,
    var age: Double,
    var spin: Double,
)

/** Bridge the game uses to hand mesh data and unload events to the GL renderer. */
interface RenderBridge {
    fun enqueueMesh(column: MeshedColumn)
    fun removeColumn(cx: Int, cz: Int)
}

/**
 * Native port of the prototype VoxelEngine: simulation, physics, mining, inventory,
 * HUD — renderer-agnostic (drives a RenderBridge + exposes render state to GLRenderer).
 */
class VoxelGame(
    private val filesDir: File,
    private val callbacks: Callbacks,
    private val sfx: SfxEngine,
) {
    interface Callbacks {
        fun onHudUpdate(hud: HudSnapshot)
        fun onInventoryChange(slots: Array<InventorySlot?>, selectedIdx: Int)
        fun onInteractSettler(name: String, profession: String)
        fun onToggleInventory()
        fun onPauseRequest()
    }

    var renderBridge: RenderBridge? = null

    /**
     * Actions posted from the UI thread and run on the GL thread inside tick().
     * World reset/load/save touch chunk maps, the worker and delta edits, which the GL
     * thread is using every frame — doing that from the UI thread crashes the game.
     */
    private val pendingActions = java.util.concurrent.ConcurrentLinkedQueue<() -> Unit>()

    fun postAction(action: () -> Unit) {
        pendingActions.add(action)
    }

    private fun drainActions() {
        while (true) {
            val action = pendingActions.poll() ?: break
            action()
        }
    }

    // Simulation state
    private var running = true
    @Volatile
    var playActive = false // false = live title camera pan
        private set
    @Volatile
    var paused = false
        private set
    var mode = GameMode.SURVIVAL
        private set
    var graphicsTier = GraphicsTier.MID
        private set
    var renderRadius = 5
        private set

    // Player & camera state
    var playerX = 8.0
    var playerY = 60.0
    var playerZ = 8.0
    private var velX = 0.0
    private var velY = 0.0
    private var velZ = 0.0
    var yaw = 0.0
    var pitch = -0.15
    private var onGround = false
    private var coyoteTimer = 0.0
    private var jumpBuffer = 0.0
    /** Held state of the JUMP control: sustained ascent in creative flight. */
    @Volatile
    private var touchJumpHeld = false
    /** Held state of the dedicated fly-down control (creative flight). */
    @Volatile
    private var touchFlyDown = false
    private var stepDist = 0.0
    private var walkBobPhase = 0.0
    /** Camera lag left over from a block step-up: the view glides up instead of snapping. */
    private var stepLag = 0.0
    private var currentEyeHeight = STAND_EYE_HEIGHT
    private var fallPeakY = 60.0
    var cameraMode = CameraMode.FIRST_PERSON
        private set
    private var touchCrouch = false
    var isCrouching = false
        private set

    // Survival & interaction state
    var health = 20
        private set
    var hunger = 20
        private set
    private var hungerTick = 0.0
    var isDead = false
        private set
    var timeOfDay = 0.06
        private set
    private var currentTarget: VoxelHit? = null
    private var currentSettlerTarget: SettlerEntity? = null
    private var miningProgress = 0.0
    private var miningHitSoundTimer = 0.0
    private var placeCooldown = 0.0
    private var attackCooldown = 0.0

    // Inventory (27 total: 0..8 hotbar, 9..26 backpack)
    var inventory: Array<InventorySlot?> = arrayOfNulls(27)
        private set
    var selectedHotbar = 0
        private set

    // Inputs
    private var touchMoveX = 0.0
    private var touchMoveY = 0.0
    private var touchMineHeld = false

    // Timing
    private var lastTimeNanos = 0L
    private var hudTimer = 0.0
    private var fpsAccum = 0.0
    private var fpsFrames = 0
    private var lastFps = 60
    private var titleAngle = 0.0
    private var currentFov = BASE_FOV

    fun getFov(): Double = currentFov

    fun getMiningProgress(): Double = miningProgress

    // World
    var seed = "TERRA-409"
        private set
    private var localGen = WorldGenerator(seed)
    private val columns = HashMap<String, Pair<ByteArray, ByteArray>>() // key -> (voxels, biomes)
    private val pendingMeshes = HashSet<String>()
    private val deltaEdits = LinkedHashMap<String, MutableList<VoxelEdit>>()

    // Chunk worker must be declared before init {} (initializers run in declaration order)
    private var freshWorker: ChunkWorker? = null
    private var workerRebuildCooldown = 0.0

    // Entities
    val wildlife = WildlifeManager()
    val settlers = SettlerManager()
    val hostiles = HostileManager()

    // Player visuals
    private val viewModelLimbs = Figures.buildViewModelFigure()
    private val viewModelFigure get() = viewModelLimbs.figure
    private val avatarLimbs = Figures.buildPlayerAvatarFigure()
    private val avatarFigure get() = avatarLimbs.figure
    private var swingTimer = 0.0
    private var avatarWalkPhase = 0.0
    private var lastHeldItemId = -1

    // Particles
    private val maxParticles = 96
    private val particles = ArrayList<ParticlePiece>(maxParticles)
    var particleList: List<ParticlePiece> = emptyList()
        private set

    // Item drop entities (Minecraft parity)
    val itemDrops = ArrayList<ItemDrop>()

    // Lit blasting charges (declared before init {}, which resetWorld runs from)
    private val fuses = ArrayList<Fuse>()

    // Render state read by GLRenderer each frame
    var camX = 8.0; var camY = 60.0; var camZ = 8.0
    var camTargetX = 8.0; var camTargetY = 40.0; var camTargetZ = 8.0
    var camAspect = 16.0 / 9.0
    var skyR = 0.53f; var skyG = 0.78f; var skyB = 0.96f
    var fogR = 0.53f; var fogG = 0.78f; var fogB = 0.96f
    var fogNear = 36.0f; var fogFar = 92.0f
    var lightMul = 1.0f
    /** Unit vector towards the sun, and how strongly sunlight shades terrain (0 at night). */
    var sunDirX = 0.0; var sunDirY = 0.0; var sunDirZ = 0.0
    var sunStrength = 0f
    /** Warm sunlight colour for the current elevation: white at noon, orange near the horizon. */
    var sunLightR = 1f
        private set
    var sunLightG = 0.97f
        private set
    var sunLightB = 0.92f
        private set
    private val sunLightScratch = FloatArray(3)
    var isUnderwaterNow = false
        private set
    var highlightX = 0.0; var highlightY = 0.0; var highlightZ = 0.0
    var highlightVisible = false
        private set

    companion object {
        const val BASE_FOV = 70.0
        const val SPRINT_FOV = 77.0
        const val STAND_EYE_HEIGHT = 1.62
        const val CROUCH_EYE_HEIGHT = 1.28

        /** Render distance bounds in chunks (16 blocks each). */
        const val MIN_RENDER_RADIUS = 2
        const val MAX_RENDER_RADIUS = 16
    }

    init {
        for (i in 0 until maxParticles) {
            particles.add(ParticlePiece(false, 0.0, -999.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0xffffff))
        }
        particleList = particles
        resetWorld(seed, GameMode.SURVIVAL, null)
    }

    // ------------------------------------------------------------------ world

    fun resetWorld(
        newSeed: String,
        newMode: GameMode,
        savedState: SavedWorldData?,
    ) {
        seed = newSeed
        mode = newMode
        localGen = WorldGenerator(newSeed)
        deltaEdits.clear()
        savedState?.deltas?.let { d ->
            for ((k, v) in d) deltaEdits[k] = v.toMutableList()
        }

        // Clear existing chunks & dynamic entities
        for ((key, _) in columns) {
            val (cx, cz) = parseKey(key)
            renderBridge?.removeColumn(cx, cz)
        }
        columns.clear()
        pendingMeshes.clear()
        settlers.clear()
        hostiles.clear()
        wildlife.clear()
        fuses.clear()

        reinitWorker(seed, deltaEdits)

        val savedPos = savedState?.let { doubleArrayOf(it.playerX, it.playerY, it.playerZ) }
        if (savedPos != null) {
            playerX = savedPos[0]
            playerY = savedPos[1]
            playerZ = savedPos[2]
        } else {
            val spawn = findSafeSpawn(8, 8)
            playerX = spawn[0]
            playerY = spawn[1]
            playerZ = spawn[2]
        }
        fallPeakY = playerY
        velX = 0.0; velY = 0.0; velZ = 0.0
        health = savedState?.health ?: 20
        hunger = savedState?.hunger ?: 20
        timeOfDay = savedState?.timeOfDay ?: 0.06
        isDead = false

        if (savedState != null) {
            inventory = savedState.inventory.map { slot ->
                slot?.let { InventorySlot(it.itemId, it.count, it.durability) }
            }.toTypedArray()
        } else {
            inventory = arrayOfNulls(27)
            inventory[0] = InventorySlot(com.terravox.mobcraft.engine.ItemId.WOOD_PICKAXE, 1, 60)
            inventory[1] = InventorySlot(com.terravox.mobcraft.engine.ItemId.WOOD_AXE, 1, 60)
            inventory[2] = InventorySlot(com.terravox.mobcraft.engine.ItemId.AETHER_LANTERN, 4, -1)
            inventory[3] = InventorySlot(com.terravox.mobcraft.engine.ItemId.PLANKS, 16, -1)
            inventory[4] = InventorySlot(com.terravox.mobcraft.engine.ItemId.WILD_BERRY, 6, -1)
        }
        callbacks.onInventoryChange(inventory.copyOf(), selectedHotbar)
        streamChunksAround(playerX, playerZ)
    }

    private fun reinitWorker(seed: String, deltas: Map<String, List<VoxelEdit>>) {
        freshWorker?.shutdown()
        val w = ChunkWorker()
        w.start(seed, deltas)
        freshWorker = w
    }

    private fun activeWorker(): ChunkWorker {
        val w = freshWorker
        if (w != null) return w
        // Fallback (should not happen)
        reinitWorker(seed, deltaEdits)
        return freshWorker!!
    }

    private fun parseKey(key: String): Pair<Int, Int> {
        val parts = key.split(",")
        return Pair(parts[0].toInt(), parts[1].toInt())
    }

    private fun findSafeSpawn(startX: Int, startZ: Int): DoubleArray {
        // If origin settlement exists, spawn on an approachable edge overlooking the road
        val originVillage = localGen.getSettlementForRegion(0, 0)
        if (originVillage != null) {
            val sx = originVillage.centerX
            val sz = originVillage.centerZ + 22
            val col = localGen.sampleColumn(sx, sz)
            if (col.biome != BiomeId.OCEAN && col.surfaceY >= SEA_LEVEL) {
                return doubleArrayOf(sx + 0.5, col.surfaceY + 2.0, sz + 0.5)
            }
        }
        var r = 0
        while (r < 120) {
            val col = localGen.sampleColumn(startX + r, startZ + r)
            if (col.biome != BiomeId.OCEAN && col.surfaceY >= SEA_LEVEL + 1) {
                return doubleArrayOf(startX + r + 0.5, col.surfaceY + 2.0, startZ + r + 0.5)
            }
            r += 8
        }
        val fallback = localGen.sampleColumn(startX, startZ)
        return doubleArrayOf(startX + 0.5, Math.max((SEA_LEVEL + 2).toDouble(), fallback.surfaceY + 2.0), startZ + 0.5)
    }

    fun setPlayActive(active: Boolean) {
        playActive = active
        if (!active) {
            viewModelFigure.visible = false
            avatarFigure.visible = false
        }
    }

    fun setPaused(p: Boolean) {
        paused = p
        touchMineHeld = false
        touchCrouch = false
    }

    fun cycleCameraMode(): CameraMode {
        cameraMode = when (cameraMode) {
            CameraMode.FIRST_PERSON -> CameraMode.THIRD_BACK
            CameraMode.THIRD_BACK -> CameraMode.THIRD_FRONT
            CameraMode.THIRD_FRONT -> CameraMode.FIRST_PERSON
        }
        return cameraMode
    }

    fun setCrouch(crouching: Boolean) {
        touchCrouch = crouching
    }

    fun setGraphicsTier(tier: GraphicsTier) {
        graphicsTier = tier
        renderRadius = when (tier) {
            GraphicsTier.LOW -> 3
            GraphicsTier.MID -> 5
            GraphicsTier.HIGH -> 7
        }
        updateFog()
    }

    fun setRenderRadius(radius: Int) {
        renderRadius = MathUtils.clamp(radius.toDouble(), MIN_RENDER_RADIUS.toDouble(), MAX_RENDER_RADIUS.toDouble()).toInt()
        updateFog()
    }

    /**
     * Active built-in shader pack (0 = Vanilla). Packs grade the final image, tint the sky and
     * change water clarity, cloud brightness and night darkness — switchable at runtime.
     */
    @Volatile
    var shaderPackIndex = 0
        private set

    fun shaderPack(): ShaderPack = ShaderPacks.byIndex(shaderPackIndex)

    fun setShaderPack(index: Int) {
        shaderPackIndex = if (index in ShaderPacks.ALL.indices) index else 0
    }

    /** True for any pack other than Vanilla (kept for callers that only need on/off). */
    val enhancedShaders: Boolean get() = shaderPackIndex != 0

    /** Water opacity for the active pack. */
    fun waterAlpha(): Float = shaderPack().waterAlpha

    /** Elapsed game time driving the (slow) cloud drift. */
    var cloudTime = 0.0
        private set

    /** Weather right now (clear, rain or thunderstorm), derived from [cloudTime]. */
    var weatherKind = WeatherKind.CLEAR
        private set

    /** Storm strength: 0 = dry, 1 = a full storm (drives the drops and the overcast sky). */
    var weatherIntensity = 0f
        private set

    /** What falls where the player stands: nothing in deserts/mesas, snow in the cold biomes. */
    var precipitation = Precipitation.NONE
        private set

    private var lastThunderStamp = -1

    /**
     * Weather changes with the elapsed game time only (see [Weather]); a repeating storm is not
     * replayed, so this needs no save state.
     */
    private fun updateWeather() {
        weatherKind = Weather.kindAt(cloudTime)
        weatherIntensity = Weather.intensityAt(cloudTime).toFloat()
        if (weatherKind != WeatherKind.THUNDER) {
            lastThunderStamp = -1
            return
        }
        val stamp = Weather.thunderStamp(cloudTime)
        if (stamp >= 0 && stamp != lastThunderStamp) {
            lastThunderStamp = stamp
            sfx.playThunder()
        }
    }

    private fun updateFog() {
        if (!isUnderwaterNow) {
            // Haze starts only past ~72% of the loaded radius so the world stays sharp
            val radiusBlocks = (renderRadius * CHUNK_SIZE).toFloat()
            fogNear = radiusBlocks * 0.72f
            fogFar = radiusBlocks
        }
    }

    fun setMode(m: GameMode) {
        mode = m
        if (m == GameMode.CREATIVE) {
            health = 20
            hunger = 20
            isDead = false
        }
    }

    fun selectHotbar(idx: Int) {
        selectedHotbar = MathUtils.clamp(idx.toDouble(), 0.0, 8.0).toInt()
        callbacks.onInventoryChange(inventory.copyOf(), selectedHotbar)
    }

    fun swapInventorySlots(a: Int, b: Int) {
        if (a < 0 || b < 0 || a >= 27 || b >= 27 || a == b) return
        val tmp = inventory[a]
        inventory[a] = inventory[b]
        inventory[b] = tmp
        callbacks.onInventoryChange(inventory.copyOf(), selectedHotbar)
    }

    fun giveItem(itemId: Int, count: Int): Boolean {
        val def = itemDef(itemId) ?: return false
        var remaining = count

        if (def.maxStack > 1) {
            for (i in 0 until 27) {
                if (remaining <= 0) break
                val s = inventory[i]
                if (s != null && s.itemId == itemId && s.count < def.maxStack) {
                    val add = Math.min(remaining, def.maxStack - s.count)
                    s.count += add
                    remaining -= add
                }
            }
        }
        for (i in 0 until 27) {
            if (remaining <= 0) break
            if (inventory[i] == null) {
                val add = Math.min(remaining, def.maxStack)
                inventory[i] = InventorySlot(itemId, add, def.maxDurability)
                remaining -= add
            }
        }
        callbacks.onInventoryChange(inventory.copyOf(), selectedHotbar)
        return remaining == 0
    }

    fun consumeItems(requirements: List<Pair<Int, Int>>): Boolean {
        for ((item, count) in requirements) {
            var total = 0
            for (s in inventory) {
                if (s != null && s.itemId == item) total += s.count
            }
            if (total < count) return false
        }
        for ((item, count) in requirements) {
            var need = count
            for (i in 0 until 27) {
                if (need <= 0) break
                val s = inventory[i]
                if (s != null && s.itemId == item) {
                    val take = Math.min(need, s.count)
                    s.count -= take
                    need -= take
                    if (s.count <= 0) inventory[i] = null
                }
            }
        }
        callbacks.onInventoryChange(inventory.copyOf(), selectedHotbar)
        return true
    }

    fun countOf(itemId: Int): Int {
        var total = 0
        for (s in inventory) {
            if (s != null && s.itemId == itemId) total += s.count
        }
        return total
    }

    fun respawnPlayer() {
        val spawn = findSafeSpawn(Math.round(playerX).toInt(), Math.round(playerZ).toInt())
        playerX = spawn[0]
        playerY = spawn[1]
        playerZ = spawn[2]
        velX = 0.0; velY = 0.0; velZ = 0.0
        health = 20
        hunger = 20
        fallPeakY = spawn[1]
        isDead = false
    }

    // Touch input hooks
    fun setTouchMove(x: Double, y: Double) {
        touchMoveX = x
        touchMoveY = y
    }

    /** Current virtual-stick vector (x = strafe, y = forward), for the on-screen pad. */
    fun stickVector(): DoubleArray = doubleArrayOf(touchMoveX, touchMoveY)

    fun isCreative(): Boolean = mode == GameMode.CREATIVE

    /** Held DOWN control in creative flight (dedicated descend button, Pocket Edition style). */
    fun setFlyDownHeld(held: Boolean) {
        touchFlyDown = held
    }

    fun addTouchLook(dx: Double, dy: Double) {
        yaw -= dx * 0.0055
        pitch = MathUtils.clamp(pitch - dy * 0.0055, -1.52, 1.52)
    }

    fun triggerTouchJump() {
        jumpBuffer = 0.14
        touchJumpHeld = true
    }

    /** Called when the JUMP control is released: stops creative ascent immediately. */
    fun releaseTouchJump() {
        touchJumpHeld = false
    }

    /** Held SPRINT control: sprinting on demand, not only when the stick pushes forward. */
    private var touchSprint = false

    /** The on-screen SPRINT button is held: force the sprint speed while it is down. */
    fun setSprintHeld(held: Boolean) {
        touchSprint = held
    }

    /** Dedicated ATTACK control: one swing at whatever is under the crosshair. */
    fun attackOnce(): Boolean {
        if (!playActive || paused || isDead) return false
        return tryPrimaryAttack()
    }

    /**
     * Eats one of [held] if it is food and the player is hungry, then returns true. Shared by the
     * context-sensitive use action and the dedicated EAT control, so both behave the same.
     */
    private fun consumeFood(held: InventorySlot): Boolean {
        val def = itemDef(held.itemId) ?: return false
        if (def.category != "food" || def.hungerRestore <= 0 || hunger >= 20) return false
        hunger = Math.min(20, hunger + def.hungerRestore)
        health = Math.min(20, health + 2)
        held.count -= 1
        if (held.count <= 0) inventory[selectedHotbar] = null
        callbacks.onInventoryChange(inventory.copyOf(), selectedHotbar)
        sfx.playCraft()
        return true
    }

    /** Dedicated EAT control: eats the held food and never places a block. */
    fun eatHeldFood(): Boolean {
        if (!playActive || paused || isDead) return false
        val held = inventory[selectedHotbar] ?: return false
        return consumeFood(held)
    }

    /** Dedicated DROP control: tosses one item from the held stack in front of the player. */
    fun dropHeldItem(): Boolean {
        if (!playActive || paused || isDead) return false
        val held = inventory[selectedHotbar] ?: return false
        val dir = DoubleArray(3)
        lookDirection(dir)
        held.count -= 1
        if (held.count <= 0) inventory[selectedHotbar] = null
        callbacks.onInventoryChange(inventory.copyOf(), selectedHotbar)
        spawnItemDrop(
            held.itemId,
            1,
            playerX + dir[0] * 0.6,
            playerY + currentEyeHeight - 0.3,
            playerZ + dir[2] * 0.6,
        )
        sfx.playPop()
        return true
    }

    /** Selects the hotbar slot that holds an Aether Lantern, the game's own light source. */
    fun equipLantern(): Boolean {
        if (!playActive || paused || isDead) return false
        for (i in 0 until Math.min(9, inventory.size)) {
            val slot = inventory[i] ?: continue
            val def = itemDef(slot.itemId) ?: continue
            if (def.placesBlock == BlockId.AETHER_LANTERN) {
                selectHotbar(i)
                return true
            }
        }
        return false
    }

    /** Selects the next hotbar slot that holds something, skipping the empty ones. */
    fun switchToNextFilledSlot(): Boolean {
        for (step in 1..9) {
            val index = (selectedHotbar + step) % 9
            if (inventory.getOrNull(index) != null) {
                selectHotbar(index)
                return true
            }
        }
        return false
    }

    /** Hold-to-sneak / hold-to-descend (used by the held SNEAK control). */
    fun setCrouchHeld(held: Boolean) {
        touchCrouch = held
    }

    fun setTouchMine(held: Boolean) {
        if (held && !touchMineHeld) {
            tryPrimaryAttack()
        }
        touchMineHeld = held
        if (!held) miningProgress = 0.0
    }

    /**
     * Pocket Edition tap on the world: context-sensitive action — talk to the settler you look
     * at, attack a mob in the crosshair, otherwise place/use the held block or item.
     */
    fun tapAction() {
        postAction {
            if (!playActive || paused || isDead) return@postAction
            if (currentSettlerTarget != null) {
                triggerInteract()
                return@postAction
            }
            if (tryPrimaryAttack()) return@postAction
            tryPlaceOrUse()
        }
    }

    fun triggerPlaceAction() {
        tryPlaceOrUse()
    }

    /**
     * Sleeping in a bedroll: in survival, at night, this fast-forwards the sky to sunrise and
     * restores a little health — the reference's night skip. Returns false when there is nothing
     * to sleep through (daytime, creative mode, or dead).
     */
    fun trySleep(): Boolean {
        if (mode != GameMode.SURVIVAL || isDead) return false
        if (!isNightFlag) return false
        // Java sleeping: the night is skipped to dawn (06:00)
        timeOfDay = SunCycle.SUNRISE
        health = Math.min(20, health + 2)
        return true
    }

    /** A lit blasting charge, counting down to the blast. */
    private class Fuse(val x: Int, val y: Int, val z: Int, var timer: Double)

    /** Lights the charge at [x],[y],[z]; a lit charge does not light twice. */
    fun lightFuse(x: Int, y: Int, z: Int) {
        if (getBlockAt(x, y, z) != BlockId.TNT) return
        for (f in fuses) if (f.x == x && f.y == y && f.z == z) return
        fuses.add(Fuse(x, y, z, Blast.FUSE_SECONDS))
        sfx.playMineHit(0.4)
    }

    fun burningFuses(): Int = fuses.size

    private fun updateFuses(dt: Double) {
        var i = 0
        while (i < fuses.size) {
            val f = fuses[i]
            f.timer -= dt
            if (f.timer <= 0.0) {
                fuses.removeAt(i)
                detonate(f.x, f.y, f.z)
                continue
            }
            i++
        }
    }

    /**
     * Blows the charge apart: every block whose hardness the blast can overcome at its distance
     * becomes air (bedrock never does), the player takes falloff damage, and the whole site throws
     * debris and dust.
     */
    private fun detonate(cx: Int, cy: Int, cz: Int) {
        if (getBlockAt(cx, cy, cz) != BlockId.TNT) return
        val offsets = ArrayList<IntArray>()
        Blast.offsets(offsets)
        for (o in offsets) {
            val bx = cx + o[0]
            val by = cy + o[1]
            val bz = cz + o[2]
            if (by <= WORLD_MIN_Y || by >= WORLD_MAX_Y) continue
            val id = getBlockAt(bx, by, bz)
            if (id == BlockId.AIR || id == BlockId.WATER) continue
            val def = blockDef(id) ?: continue
            if (!Blast.breaksAt(def.hardness, o[0].toDouble(), o[1].toDouble(), o[2].toDouble())) continue
            setBlockAndSync(bx, by, bz, BlockId.AIR)
            if (Math.random() < 0.20) {
                spawnBreakParticles(bx.toDouble(), by.toDouble(), bz.toDouble(), 0x8b9198)
            }
        }
        for (n in 0 until 8) {
            spawnBreakParticles(
                cx - 0.5 + Math.random() * 2.0,
                cy + Math.random() * 1.5,
                cz - 0.5 + Math.random() * 2.0,
                0xffb347,
            )
        }
        sfx.playBreak(true)
        if (mode == GameMode.SURVIVAL && !isDead) {
            val dmg = Blast.damageAt(playerX - (cx + 0.5), playerY + 0.9 - (cy + 0.5), playerZ - (cz + 0.5))
            if (dmg > 0) {
                health = Math.max(0, health - dmg)
                if (health <= 0) isDead = true
            }
        }
    }

    fun triggerInteract() {
        tryPlaceOrUse()
    }

    fun getDeltasObject(): Map<String, List<VoxelEdit>> = deltaEdits

    fun buildSavedData(): SavedWorldData {
        return SavedWorldData(
            seed = seed,
            mode = if (mode == GameMode.SURVIVAL) "survival" else "creative",
            playerX = playerX,
            playerY = playerY,
            playerZ = playerZ,
            health = health,
            hunger = hunger,
            timeOfDay = timeOfDay,
            inventory = inventory.map { s ->
                s?.let { com.terravox.mobcraft.game.InventorySlot(it.itemId, it.count, it.durability) }
            }.toTypedArray(),
            deltas = getDeltasObject(),
            savedAt = System.currentTimeMillis(),
            checksum = 0,
        )
    }

    fun saveNow(): Boolean {
        val data = buildSavedData()
        val checksum = Persistence.computeChecksum(Persistence.serializePayload(data))
        val withChecksum = SavedWorldData(
            data.seed, data.mode, data.playerX, data.playerY, data.playerZ,
            data.health, data.hunger, data.timeOfDay, data.inventory, data.deltas,
            data.savedAt, checksum,
        )
        return Persistence.saveWorldSnapshot(withChecksum, filesDir)
    }

    fun hasSavedWorld(): Boolean = Persistence.loadWorldSnapshot(filesDir) != null

    fun loadSavedWorld(): SavedWorldData? = Persistence.loadWorldSnapshot(filesDir)

    fun clearSavedWorld() = Persistence.clearWorldSnapshot(filesDir)

    // ------------------------------------------------------------- block access

    fun getBlockAt(wx: Int, wy: Int, wz: Int): Int {
        if (wy < WORLD_MIN_Y || wy >= WORLD_MAX_Y) return BlockId.AIR
        val cx = worldToChunk(wx)
        val cz = worldToChunk(wz)
        val col = columns[columnKey(cx, cz)] ?: return BlockId.AIR
        val lx = worldToLocal(wx)
        val lz = worldToLocal(wz)
        val yIdx = wy - WORLD_MIN_Y
        return col.first[(yIdx * CHUNK_SIZE + lz) * CHUNK_SIZE + lx].toInt() and 0xFF
    }

    fun hasNearbyBlock(blockId: Int, range: Int = 5): Boolean {
        val px = Math.floor(playerX).toInt()
        val py = Math.floor(playerY).toInt()
        val pz = Math.floor(playerZ).toInt()
        for (dy in -2..3) {
            for (dz in -range..range) {
                for (dx in -range..range) {
                    if (getBlockAt(px + dx, py + dy, pz + dz) == blockId) {
                        return true
                    }
                }
            }
        }
        return false
    }

    private fun setBlockAndSync(wx: Int, wy: Int, wz: Int, blockId: Int) {
        if (wy <= WORLD_MIN_Y || wy >= WORLD_MAX_Y) return
        val cx = worldToChunk(wx)
        val cz = worldToChunk(wz)
        val lx = worldToLocal(wx)
        val lz = worldToLocal(wz)
        val key = columnKey(cx, cz)

        val col = columns[key]
        if (col != null) {
            val yIdx = wy - WORLD_MIN_Y
            col.first[(yIdx * CHUNK_SIZE + lz) * CHUNK_SIZE + lx] = blockId.toByte()
        }

        val edit = VoxelEdit(lx, wy, lz, blockId)
        val list = deltaEdits.getOrPut(key) { ArrayList() }
        val idx = list.indexOfFirst { it.x == lx && it.y == wy && it.z == lz }
        if (idx >= 0) list[idx] = edit else list.add(edit)

        activeWorker().applyEdit(cx, cz, edit)
    }

    private fun streamChunksAround(px: Double, pz: Double) {
        val pcx = worldToChunk(Math.floor(px).toInt())
        val pcz = worldToChunk(Math.floor(pz).toInt())
        val r = renderRadius

        settlers.syncSettlementsAround(px, pz, localGen)

        // Unload distant columns
        val toRemove = ArrayList<String>()
        for ((key, _) in columns) {
            val (cx, cz) = parseKey(key)
            if (Math.abs(cx - pcx) > r + 2 || Math.abs(cz - pcz) > r + 2) {
                toRemove.add(key)
                renderBridge?.removeColumn(cx, cz)
                activeWorker().unloadColumn(cx, cz)
            }
        }
        for (key in toRemove) columns.remove(key)

        // Queue nearest missing columns first
        val missing = ArrayList<Triple<Int, Int, Int>>() // cx, cz, distSq
        for (dz in -r..r) {
            for (dx in -r..r) {
                if (dx * dx + dz * dz > (r + 0.5) * (r + 0.5)) continue
                val cx = pcx + dx
                val cz = pcz + dz
                val key = columnKey(cx, cz)
                if (!columns.containsKey(key) && !pendingMeshes.contains(key)) {
                    missing.add(Triple(cx, cz, dx * dx + dz * dz))
                }
            }
        }

        missing.sortBy { it.third }
        val maxDispatch = 8
        for (i in 0 until Math.min(maxDispatch, missing.size)) {
            val m = missing[i]
            val key = columnKey(m.first, m.second)
            pendingMeshes.add(key)
            activeWorker().ensureAndMesh(m.first, m.second)
        }
    }

    private fun drainWorkerResults() {
        val w = freshWorker ?: return
        if (!w.isAlive()) {
            // Worker thread died (e.g. a device-specific fault): rebuild it and re-request all chunks
            if (workerRebuildCooldown <= 0.0) {
                workerRebuildCooldown = 3.0
                rebuildWorkerAndChunks()
            }
            return
        }
        var drained = 0
        while (drained < 64) {
            val msg = w.results.poll() ?: break
            drained++
            pendingMeshes.remove(columnKey(msg.cx, msg.cz))
            columns[columnKey(msg.cx, msg.cz)] = Pair(msg.voxels, msg.biomes)
            renderBridge?.enqueueMesh(msg)
        }
    }

    /** Drops all client chunk state and restarts the generation worker with current deltas. */
    private fun rebuildWorkerAndChunks() {
        for ((key, _) in columns) {
            val (cx, cz) = parseKey(key)
            renderBridge?.removeColumn(cx, cz)
        }
        columns.clear()
        pendingMeshes.clear()
        reinitWorker(seed, deltaEdits)
    }

    // ------------------------------------------------------------------ look

    fun lookDirection(out: DoubleArray) {
        out[0] = -sin(yaw) * cos(pitch)
        out[1] = sin(pitch)
        out[2] = -cos(yaw) * cos(pitch)
    }

    private fun tryPrimaryAttack(): Boolean {
        if (!playActive || paused || isDead) return false
        triggerSwing()
        if (attackCooldown > 0) return false

        val eyeX = playerX
        val eyeY = playerY + currentEyeHeight
        val eyeZ = playerZ
        val dir = DoubleArray(3)
        lookDirection(dir)
        val held = inventory[selectedHotbar]
        val dmg = held?.let { itemDef(it.itemId)?.attackDamage ?: 2 } ?: 2

        val res = hostiles.tryAttack(eyeX, eyeY, eyeZ, dir[0], dir[1], dir[2], dmg)
        var hitSomething = res.hit
        if (res.hit) {
            attackCooldown = 0.28
            sfx.playBreak(res.killed)
            if (res.killed && res.dropItem > 0) {
                spawnItemDrop(res.dropItem, res.dropCount, res.deathX, res.deathY, res.deathZ)
            }
            if (mode == GameMode.SURVIVAL && held != null && held.durability >= 0) {
                held.durability -= 1
                if (held.durability <= 0) inventory[selectedHotbar] = null
                callbacks.onInventoryChange(inventory.copyOf(), selectedHotbar)
            }
        } else {
            // Minecraft parity: passive wildlife drops meat when killed
            val wildlifeDrop = wildlife.tryAttack(eyeX, eyeY, eyeZ, dir[0], dir[1], dir[2], dmg)
            if (wildlifeDrop != null) {
                hitSomething = true
                attackCooldown = 0.28
                sfx.playBreak(false)
                spawnItemDrop(wildlifeDrop.itemId, wildlifeDrop.count, eyeX + dir[0] * 2.0, eyeY + dir[1] * 2.0 - 0.4, eyeZ + dir[2] * 2.0)
                if (mode == GameMode.SURVIVAL && held != null && held.durability >= 0) {
                    held.durability -= 1
                    if (held.durability <= 0) inventory[selectedHotbar] = null
                    callbacks.onInventoryChange(inventory.copyOf(), selectedHotbar)
                }
            }
        }
        return hitSomething
    }

    private fun tryPlaceOrUse() {
        if (!playActive || paused || isDead) return

        // 1. Settler interaction takes top priority even with an empty hand
        val eyeX = playerX
        val eyeY = playerY + currentEyeHeight
        val eyeZ = playerZ
        val dir = DoubleArray(3)
        lookDirection(dir)
        val targetedSettler = settlers.findTargetedSettler(eyeX, eyeY, eyeZ, dir[0], dir[1], dir[2], 4.5)
        if (targetedSettler != null) {
            sfx.playCraft()
            callbacks.onInteractSettler(targetedSettler.name, targetedSettler.profession.label)
            return
        }

        // 2. Interacting with CraftBench or Smelter opens Crafting & Smelting drawer
        val target = currentTarget
        if (target != null && (target.blockId == BlockId.CRAFT_BENCH || target.blockId == BlockId.SMELTER)) {
            callbacks.onToggleInventory()
            return
        }

        // 2b. A bedroll at night sleeps through to sunrise
        if (target != null && target.blockId == BlockId.BEDROLL) {
            if (trySleep()) sfx.playCraft()
            return
        }

        // 2c. Tapping a charge lights its fuse
        if (target != null && target.blockId == BlockId.TNT) {
            lightFuse(target.bx, target.by, target.bz)
            return
        }

        val heldSlot = inventory[selectedHotbar] ?: return
        val itemDef2 = itemDef(heldSlot.itemId) ?: return

        // 3. Food consumption (the same path the dedicated EAT control uses)
        if (consumeFood(heldSlot)) return

        if (target == null || itemDef2.placesBlock < 0) return
        val tx = target.bx + target.nx
        val ty = target.by + target.ny
        val tz = target.bz + target.nz

        // Prevent placing inside player's capsule AABB
        val pMinX = playerX - 0.32
        val pMaxX = playerX + 0.32
        val pMinY = playerY
        val pMaxY = playerY + (if (isCrouching) 1.45 else 1.75)
        val pMinZ = playerZ - 0.32
        val pMaxZ = playerZ + 0.32
        val overlapsPlayer =
            tx + 1 > pMinX && tx < pMaxX &&
                ty + 1 > pMinY && ty < pMaxY &&
                tz + 1 > pMinZ && tz < pMaxZ
        if (overlapsPlayer) return

        triggerSwing()
        setBlockAndSync(tx, ty, tz, itemDef2.placesBlock)
        sfx.playPlace()

        if (mode == GameMode.SURVIVAL) {
            heldSlot.count -= 1
            if (heldSlot.count <= 0) inventory[selectedHotbar] = null
            callbacks.onInventoryChange(inventory.copyOf(), selectedHotbar)
        }
    }

    private fun updateMining(dt: Double) {
        val dir = DoubleArray(3)
        lookDirection(dir)
        val eyeX = playerX
        val eyeY = playerY + currentEyeHeight
        val eyeZ = playerZ

        currentSettlerTarget = settlers.findTargetedSettler(eyeX, eyeY, eyeZ, dir[0], dir[1], dir[2], 4.5)

        val hit = castVoxelRay(
            eyeX, eyeY, eyeZ,
            dir[0], dir[1], dir[2], 5.2,
        ) { x, y, z -> getBlockAt(x, y, z) }

        if (hit == null) {
            currentTarget = null
            highlightVisible = false
            miningProgress = 0.0
            return
        }

        val prev = currentTarget
        if (prev == null || prev.bx != hit.bx || prev.by != hit.by || prev.bz != hit.bz) {
            miningProgress = 0.0
        }
        currentTarget = hit
        highlightVisible = currentSettlerTarget == null
        highlightX = hit.bx + 0.5
        highlightY = hit.by + 0.5
        highlightZ = hit.bz + 0.5

        val miningActive = touchMineHeld
        if (!miningActive || !playActive || paused || isDead || currentSettlerTarget != null) {
            miningProgress = 0.0
            return
        }

        val bDef = blockDef(hit.blockId) ?: return
        if (bDef.hardness < 0) return

        if (mode == GameMode.CREATIVE) {
            miningProgress += dt * 10
        } else {
            val held = inventory[selectedHotbar]
            val toolDef = held?.let { itemDef(it.itemId) }
            var speed = 1.0
            if (toolDef != null && toolDef.toolKind == bDef.preferredTool && toolDef.miningSpeed > 0) {
                speed = toolDef.miningSpeed
            } else if (bDef.requiredTier > ToolTier.HAND && (toolDef == null || toolDef.toolTier < bDef.requiredTier)) {
                speed = 0.3
            }
            miningProgress += dt * speed / Math.max(0.15, bDef.hardness)

            miningHitSoundTimer -= dt
            if (miningHitSoundTimer <= 0) {
                miningHitSoundTimer = 0.24
                triggerSwing()
                sfx.playMineHit(bDef.hardness)
            }
        }

        if (miningProgress >= 1.0) {
            miningProgress = 0.0
            setBlockAndSync(hit.bx, hit.by, hit.bz, BlockId.AIR)
            applyGravityColumn(hit.bx, hit.by, hit.bz)

            val isRare = hit.blockId == BlockId.AETHERITE_ORE ||
                hit.blockId == BlockId.DIAMOND_ORE ||
                hit.blockId == BlockId.GOLD_ORE ||
                hit.blockId == BlockId.EMERALD_ORE
            sfx.playBreak(isRare)
            val dropDef = if (bDef.dropItem > 0) itemDef(bDef.dropItem) else null
            spawnBreakParticles(hit.bx.toDouble(), hit.by.toDouble(), hit.bz.toDouble(), dropDef?.color ?: 0x8b9198)

            if (mode == GameMode.SURVIVAL) {
                val held = inventory[selectedHotbar]
                val heldTier = held?.let { itemDef(it.itemId)?.toolTier ?: ToolTier.HAND } ?: ToolTier.HAND
                // Minecraft parity: blocks drop item entities, not direct inventory grants
                if (bDef.dropItem > 0 && heldTier >= bDef.requiredTier) {
                    spawnItemDrop(bDef.dropItem, bDef.dropCount, hit.bx + 0.5, hit.by + 0.4, hit.bz + 0.5)
                }
                if (held != null && held.durability >= 0) {
                    held.durability -= 1
                    if (held.durability <= 0) inventory[selectedHotbar] = null
                    callbacks.onInventoryChange(inventory.copyOf(), selectedHotbar)
                }
            }
        }
    }

    // ---------------------------------------------------- item drops & gravity

    fun spawnItemDrop(itemId: Int, count: Int, x: Double, y: Double, z: Double) {
        if (itemDrops.size >= 64) itemDrops.removeAt(0)
        itemDrops.add(ItemDrop(itemId, count, x, y, z, 2.0, 0.0, Math.random() * Math.PI * 2))
    }

    private fun updateItemDrops(dt: Double) {
        var i = itemDrops.size - 1
        while (i >= 0) {
            val d = itemDrops[i]
            d.age += dt
            d.spin += dt * 2.4

            // Gravity + ground snap
            d.vy -= 18.0 * dt
            val nextY = d.y + d.vy * dt
            val foot = getBlockAt(Math.floor(d.x).toInt(), Math.floor(nextY - 0.15).toInt(), Math.floor(d.z).toInt())
            if ((blockDef(foot)?.isSolid ?: false) && d.vy <= 0) {
                d.y = Math.floor(nextY - 0.15) + 1.15
                d.vy = 0.0
            } else {
                d.y = nextY
            }

            // Magnet pickup within 1.6 blocks (like Minecraft)
            val dx = playerX - d.x
            val dy = (playerY + 0.6) - d.y
            val dz = playerZ - d.z
            val distSq = dx * dx + dy * dy + dz * dz
            if (d.age > 0.5 && distSq < 1.6 * 1.6) {
                if (giveItem(d.itemId, d.count)) {
                    sfx.playPop()
                    itemDrops.removeAt(i)
                }
            } else if (d.age > 300 || d.y < WORLD_MIN_Y - 12) {
                itemDrops.removeAt(i)
            }
            i--
        }
    }

    /**
     * Minecraft block physics: when support is removed beneath sand or gravel,
     * the whole stack falls to the first solid landing spot.
     */
    private fun applyGravityColumn(wx: Int, wy: Int, wz: Int) {
        var y = wy + 1
        var guard = 0
        while (guard++ < 128) {
            val b = getBlockAt(wx, y, wz)
            if (b != BlockId.DRY_SAND && b != BlockId.GRAVEL) break
            var land = y - 1
            while (land > WORLD_MIN_Y && getBlockAt(wx, land, wz) == BlockId.AIR) land--
            val target = land + 1
            if (target != y) {
                setBlockAndSync(wx, y, wz, BlockId.AIR)
                setBlockAndSync(wx, target, wz, b)
            } else {
                break
            }
            y += 1
        }
    }

    // ---------------------------------------------------------------- physics

    private fun isSolidAt(wx: Int, wy: Int, wz: Int): Boolean {
        val b = getBlockAt(wx, wy, wz)
        return blockDef(b)?.isSolid ?: false
    }

    private fun hasGroundSupport(x: Double, y: Double, z: Double): Boolean {
        val r = 0.25
        for (ox in doubleArrayOf(-r, r)) {
            for (oz in doubleArrayOf(-r, r)) {
                if (isSolidAt(Math.floor(x + ox).toInt(), Math.floor(y - 0.12).toInt(), Math.floor(z + oz).toInt()) ||
                    isSolidAt(Math.floor(x + ox).toInt(), Math.floor(y - 1.05).toInt(), Math.floor(z + oz).toInt())
                ) {
                    return true
                }
            }
        }
        return false
    }

    private fun collidesAABB(x: Double, y: Double, z: Double): Boolean {
        val r = 0.3
        val minX = Math.floor(x - r).toInt()
        val maxX = Math.floor(x + r).toInt()
        val minY = Math.floor(y).toInt()
        val maxY = Math.floor(y + (if (isCrouching) 1.45 else 1.75)).toInt()
        val minZ = Math.floor(z - r).toInt()
        val maxZ = Math.floor(z + r).toInt()

        for (iy in minY..maxY) {
            for (iz in minZ..maxZ) {
                for (ix in minX..maxX) {
                    if (isSolidAt(ix, iy, iz)) return true
                }
            }
        }
        return false
    }

    /**
     * Climbs one block lip: the body moves up immediately (collision is AABB-exact), while the
     * camera keeps a lag that [StepClimb] glides out, so the view rises smoothly instead of snapping.
     */
    private fun stepUp(step: Double) {
        playerY += step
        stepLag = StepClimb.afterStep(stepLag, step)
    }

    /** Java moon phase for the current day (0 = full moon), used by the sky pass. */
    fun moonPhase(): Int = SunCycle.moonPhase((cloudTime / SunCycle.DAY_SECONDS).toLong())

    private fun updatePlayer(dt: Double) {
        if (isDead) return

        // Combine virtual touch stick input
        var fwd = -touchMoveY
        var strafe = touchMoveX

        val mag = hypot(fwd, strafe)
        if (mag > 1) {
            fwd /= mag
            strafe /= mag
        }

        val crouchKey = touchCrouch
        isCrouching = crouchKey

        val sprinting = !isCrouching && (fwd > 0.1 || touchSprint)
        val inWater = getBlockAt(
            Math.floor(playerX).toInt(),
            Math.floor(playerY + 0.4).toInt(),
            Math.floor(playerZ).toInt(),
        ) == BlockId.WATER
        val baseSpeed = when {
            mode == GameMode.CREATIVE && sprinting -> 12.0
            sprinting -> 6.8
            isCrouching -> 2.1
            else -> 4.7
        }
        val speed = baseSpeed * (if (inWater) 0.65 else 1.0)

        val sinY = sin(yaw)
        val cosY = cos(yaw)
        val moveX = (-sinY * fwd + cosY * strafe) * speed
        val moveZ = (-cosY * fwd - sinY * strafe) * speed

        velX = MathUtils.damp(velX, moveX, 14.0, dt)
        velZ = MathUtils.damp(velZ, moveZ, 14.0, dt)

        if (jumpBuffer > 0) jumpBuffer -= dt
        if (onGround) coyoteTimer = 0.1 else coyoteTimer -= dt

        if (mode == GameMode.CREATIVE) {
            // Sustained flight: vertical speed follows the held input every frame, so releasing
            // the ascend control stops the climb immediately (the old code only reacted to a
            // jump press and left the player climbing with no way to stop).
            velY = FlightControl.verticalSpeed(touchJumpHeld, touchFlyDown)
        } else if (inWater) {
            velY -= 6.5 * dt
            if (jumpBuffer > 0) {
                velY = 4.2
            }
            velY = MathUtils.clamp(velY, -4.0, 4.5)
        } else {
            velY -= 22 * dt
            if (jumpBuffer > 0 && coyoteTimer > 0) {
                velY = 7.7
                jumpBuffer = 0.0
                coyoteTimer = 0.0
                onGround = false
            }
        }

        // Swept axis-separated AABB resolution with sneak ledge-clamp & 1-block auto-step
        val nx = playerX + velX * dt
        if (!collidesAABB(nx, playerY, playerZ)) {
            if (isCrouching && onGround && !hasGroundSupport(nx, playerY, playerZ)) {
                velX = 0.0
            } else {
                playerX = nx
            }
        } else if (onGround && !isCrouching && !collidesAABB(nx, playerY + 1.02, playerZ)) {
            playerX = nx
            stepUp(1.02)
        } else {
            velX = 0.0
        }

        val nz = playerZ + velZ * dt
        if (!collidesAABB(playerX, playerY, nz)) {
            if (isCrouching && onGround && !hasGroundSupport(playerX, playerY, nz)) {
                velZ = 0.0
            } else {
                playerZ = nz
            }
        } else if (onGround && !isCrouching && !collidesAABB(playerX, playerY + 1.02, nz)) {
            playerZ = nz
            stepUp(1.02)
        } else {
            velZ = 0.0
        }

        val ny = playerY + velY * dt
        if (!collidesAABB(playerX, ny, playerZ)) {
            playerY = ny
            onGround = false
            if (playerY > fallPeakY) fallPeakY = playerY
        } else {
            if (velY < 0) {
                onGround = true
                val fallDist = fallPeakY - playerY
                if (mode == GameMode.SURVIVAL && !inWater && fallDist > 5.5) {
                    val dmg = Math.floor(fallDist - 4.5).toInt()
                    health = Math.max(0, health - dmg)
                    if (health <= 0) isDead = true
                }
                fallPeakY = playerY
            }
            velY = 0.0
        }

        if (playerY < WORLD_MIN_Y - 8) {
            respawnPlayer()
        }

        val horizSpeed = hypot(velX, velZ)

        // Footstep sound cadence
        if ((onGround || inWater) && horizSpeed > 1.2) {
            stepDist += horizSpeed * dt
            if (stepDist > 1.85) {
                stepDist = 0.0
                val under = getBlockAt(
                    Math.floor(playerX).toInt(),
                    Math.floor(playerY - 0.2).toInt(),
                    Math.floor(playerZ).toInt(),
                )
                if (inWater) sfx.playStep("water")
                else if (under == BlockId.STONE || under == BlockId.COBBLESTONE || under == BlockId.DEEP_SLATE) sfx.playStep("stone")
                else if (under == BlockId.DRY_SAND) sfx.playStep("sand")
                else if (under == BlockId.PLANKS || under == BlockId.OAK_TIMBER) sfx.playStep("wood")
                else sfx.playStep("grass")
            }
        }

        // Survival hunger drain & natural regen
        if (mode == GameMode.SURVIVAL) {
            hungerTick += dt * (if (sprinting) 1.8 else 1.0)
            if (hungerTick >= 28) {
                hungerTick = 0.0
                hunger = Math.max(0, hunger - 1)
            }
            if (hunger >= 16 && health < 20 && Math.random() < dt * 0.25) {
                health = Math.min(20, health + 1)
            }
        }

        // Smooth eye height + dynamic sprint FOV
        val targetEye = if (isCrouching) CROUCH_EYE_HEIGHT else STAND_EYE_HEIGHT
        currentEyeHeight = MathUtils.damp(currentEyeHeight, targetEye, 16.0, dt)
        // A block step lifts the camera over ~0.16 s instead of snapping it a full block
        stepLag = StepClimb.decay(stepLag, dt)

        val targetFov = if (sprinting) SPRINT_FOV else BASE_FOV
        if (Math.abs(currentFov - targetFov) > 0.03) {
            currentFov = MathUtils.damp(currentFov, targetFov, 10.0, dt)
        }

        if (horizSpeed > 0.4 && onGround && !isCrouching) {
            // Phase advances with distance walked, not time (one gentle cycle per 1.4 blocks)
            walkBobPhase = WalkBob.advance(walkBobPhase, horizSpeed, dt, true)
        } else {
            walkBobPhase = MathUtils.damp(walkBobPhase, 0.0, 6.0, dt)
        }

        val eyeX = playerX
        val eyeY = playerY + currentEyeHeight
        val eyeZ = playerZ

        if (cameraMode == CameraMode.FIRST_PERSON) {
            // Vanilla walking bob: a few centimetres of sway per step, never a jump-like lift
            val walking = onGround && horizSpeed > 0.4 && !isCrouching
            val bobOffset = WalkBob.eyeRise(walkBobPhase, walking)
            val sway = WalkBob.eyeSway(walkBobPhase, walking)
            camX = eyeX + cos(yaw) * sway
            camY = eyeY - stepLag + bobOffset
            camZ = eyeZ - sin(yaw) * sway
            camTargetX = camX + dirForCamera(0); camTargetY = camY + dirForCamera(1); camTargetZ = camZ + dirForCamera(2)
        } else {
            // Minecraft third-person: camera keeps the exact 1P pitch/yaw, arm = 4.0 blocks
            // with a wall clip so it never enters terrain. THIRD_FRONT looks back at the player.
            val dir = DoubleArray(3)
            lookDirection(dir)
            val maxArm = 4.0
            val isBack = cameraMode == CameraMode.THIRD_BACK
            val armSign = if (isBack) -1.0 else 1.0
            val wallHit = castVoxelRay(
                eyeX, eyeY, eyeZ,
                armSign * dir[0], armSign * dir[1], armSign * dir[2], maxArm,
            ) { wx, wy, wz -> getBlockAt(wx, wy, wz) }
            val dist = if (wallHit != null) Math.max(0.5, wallHit.distance - 0.25) else maxArm
            camX = eyeX + armSign * dir[0] * dist
            camY = eyeY + armSign * dir[1] * dist
            camZ = eyeZ + armSign * dir[2] * dist
            if (isBack) {
                // Same view rotation as first person (look far along the view vector)
                camTargetX = eyeX + armSign * dir[0] * (dist + 8.0)
                camTargetY = eyeY + armSign * dir[1] * (dist + 8.0)
                camTargetZ = eyeZ + armSign * dir[2] * (dist + 8.0)
            } else {
                camTargetX = eyeX; camTargetY = eyeY; camTargetZ = eyeZ
            }
        }

        // Sync held viewmodel + 3P Explorer avatar
        val heldItem = inventory[selectedHotbar]?.itemId ?: -1
        setHeldItem(heldItem)
        updatePlayerVisuals(
            dt,
            cameraMode == CameraMode.FIRST_PERSON,
            playerX,
            playerY - (if (isCrouching) 0.2 else 0.0),
            playerZ,
            horizSpeed,
            onGround,
        )
    }

    private fun dirForCamera(component: Int): Double {
        val dir = DoubleArray(3)
        lookDirection(dir)
        return dir[component]
    }

    // --------------------------------------------------------- player visuals

    private fun triggerSwing() {
        swingTimer = 0.24
    }

    private fun setHeldItem(itemId: Int) {
        if (itemId == lastHeldItemId) return
        lastHeldItemId = itemId
        val def = if (itemId >= 0) itemDef(itemId) else null

        if (def == null) {
            viewModelFigure.tag("arm")!!.visible = true
            viewModelFigure.tag("heldBlock")!!.visible = false
            viewModelFigure.tag("toolHandle")!!.visible = false
            viewModelFigure.tag("toolHead")!!.visible = false
            return
        }

        if (def.category == "tool") {
            viewModelFigure.tag("arm")!!.visible = false
            viewModelFigure.tag("heldBlock")!!.visible = false
            viewModelFigure.tag("toolHandle")!!.visible = true
            viewModelFigure.tag("toolHead")!!.visible = true
            val head = viewModelFigure.tag("toolHead")!!
            val isSword = def.toolKind == "sword"
            head.color = def.color and 0xFFFFFF
            head.rotX = -0.35; head.rotY = 0.15; head.rotZ = 0.15
            if (isSword) {
                // Sword blade: long thin blade along the handle
                head.w = 0.24 * 0.45
                head.h = 0.07 * 3.2
                head.d = 0.06
                head.oy = 0.2
            } else {
                head.w = 0.24
                head.h = 0.07
                head.d = 0.06
                head.oy = 0.16
            }
        } else {
            viewModelFigure.tag("arm")!!.visible = false
            viewModelFigure.tag("toolHandle")!!.visible = false
            viewModelFigure.tag("toolHead")!!.visible = false
            viewModelFigure.tag("heldBlock")!!.visible = true
            viewModelFigure.tag("heldBlock")!!.color = def.color and 0xFFFFFF
        }
    }

    private fun updatePlayerVisuals(
        dt: Double,
        isFirstPerson: Boolean,
        px: Double,
        py: Double,
        pz: Double,
        horizSpeed: Double,
        onGround: Boolean,
    ) {
        if (swingTimer > 0) swingTimer = Math.max(0.0, swingTimer - dt)
        val swing = sin((swingTimer / 0.24) * Math.PI)

        if (horizSpeed > 0.3 && onGround) {
            avatarWalkPhase += dt * Math.min(13.0, horizSpeed * 1.9)
        } else {
            avatarWalkPhase = MathUtils.damp(avatarWalkPhase, 0.0, 6.0, dt)
        }

        val moving = horizSpeed > 0.3 && onGround
        val bobX = cos(avatarWalkPhase) * (if (moving) 0.018 else 0.0)
        val bobY = Math.abs(sin(avatarWalkPhase)) * (if (moving) 0.022 else 0.0)

        viewModelFigure.visible = isFirstPerson
        viewModelFigure.rootX = bobX
        viewModelFigure.rootY = -bobY - swing * 0.08
        viewModelFigure.rootZ = -swing * 0.14
        viewModelFigure.rootRX = -swing * 0.65
        viewModelFigure.rootRY = swing * 0.25
        viewModelFigure.rootRZ = swing * 0.35

        avatarFigure.visible = !isFirstPerson
        if (!isFirstPerson) {
            avatarFigure.rootX = px
            avatarFigure.rootY = py
            avatarFigure.rootZ = pz
            avatarFigure.rootRY = yaw
            val legSwing = if (horizSpeed > 0.3) sin(avatarWalkPhase) * 0.55 else 0.0
            // Climbing a block lip: the legs take a short stride and the body leans into the step
            val climb = StepClimb.strideBlend(stepLag)
            val climbSwing = sin(avatarWalkPhase + Math.PI * 0.5) * 0.45 * climb
            avatarFigure.parts[0].rotX = legSwing - climbSwing
            avatarFigure.parts[1].rotX = -legSwing + climbSwing
            avatarFigure.parts[4].rotX = -legSwing * 0.7 + climbSwing * 0.6
            avatarFigure.parts[5].rotX = legSwing * 0.7 + swing * 0.9 - climbSwing * 0.6
            // Lean into the step instead of standing bolt upright mid-climb
            avatarFigure.rootRX = climb * 0.10
            // Head pitch (parts 6..8 share the head pivot)
            for (i in 6..8) avatarFigure.parts[i].rotX = pitch * 0.75
        } else {
            avatarFigure.rootRX = 0.0
        }
    }

    // ------------------------------------------------------------------- sky

    private fun updateSkyAndSun(dt: Double): Boolean {
        // Java day: 20 real minutes, one full turn of the celestial sphere
        timeOfDay = SunCycle.advance(timeOfDay, dt)
        // Sun elevation: +1 overhead at noon, 0 at sunrise/sunset, -1 at midnight
        val sunY = SunCycle.elevation(timeOfDay)
        val sunDir = DoubleArray(3)
        SunCycle.direction(timeOfDay, sunDir)
        sunDirX = sunDir[0]; sunDirY = sunDir[1]; sunDirZ = sunDir[2]
        sunStrength = MathUtils.clamp(sunY * 5.0, 0.0, 1.0).toFloat()
        SunCycle.sunlightColor(timeOfDay, sunLightScratch)
        sunLightR = sunLightScratch[0]
        sunLightG = sunLightScratch[1]
        sunLightB = sunLightScratch[2]

        val daylight = MathUtils.clamp(sunY * 2.0 + 0.45, 0.0, 1.0)
        val duskFactor = Math.exp(-Math.pow((sunY - 0.02) * 4.2, 2.0))

        val headBlock = getBlockAt(
            Math.floor(camX).toInt(),
            Math.floor(camY).toInt(),
            Math.floor(camZ).toInt(),
        )
        isUnderwaterNow = headBlock == BlockId.WATER
        // Precipitation follows the biome the player stands in: the deserts stay dry and the cold
        // biomes get snow instead of rain.
        precipitation = Weather.precipitationFor(
            localGen.sampleColumn(Math.floor(playerX).toInt(), Math.floor(playerZ).toInt()).biome,
        )
        if (isUnderwaterNow) {
            // Underwater atmosphere follows the biome's water tint, so a swamp dive feels
            // different from an ocean or a frozen lake (the tint the mesher also bakes).
            val headBiome = localGen.sampleColumn(
                Math.floor(camX).toInt(),
                Math.floor(camZ).toInt(),
            ).biome
            val wt = waterTintFor(headBiome)
            skyR = (wt[0] * 0.55f + 0.02f).coerceIn(0f, 1f)
            skyG = (wt[1] * 0.55f + 0.05f).coerceIn(0f, 1f)
            skyB = (wt[2] * 0.55f + 0.10f).coerceIn(0f, 1f)
            fogR = skyR; fogG = skyG; fogB = skyB
            fogNear = 2f; fogFar = 26f
        } else {
            var sr: Double; var sg: Double; var sb: Double
            // night -> day lerp, then dusk lerp
            val nightR = 0x0c / 255.0; val nightG = 0x13 / 255.0; val nightB = 0x24 / 255.0
            val dayR = 0x88 / 255.0; val dayG = 0xc8 / 255.0; val dayB = 0xf5 / 255.0
            val duskR = 0xe6 / 255.0; val duskG = 0x8c / 255.0; val duskB = 0x5a / 255.0
            sr = nightR + (dayR - nightR) * daylight
            sg = nightG + (dayG - nightG) * daylight
            sb = nightB + (dayB - nightB) * daylight
            val duskAmt = duskFactor * 0.55
            sr = sr + (duskR - sr) * duskAmt
            sg = sg + (duskG - sg) * duskAmt
            sb = sb + (duskB - sb) * duskAmt
            skyR = sr.toFloat(); skyG = sg.toFloat(); skyB = sb.toFloat()
            fogR = skyR; fogG = skyG; fogB = skyB
            // Keep the loaded area clear: haze only near the outer edge of the render distance
            val radiusBlocks = (renderRadius * CHUNK_SIZE).toFloat()
            fogNear = radiusBlocks * 0.72f
            fogFar = radiusBlocks * 1.0f
        }

        // Shader pack: ambient level, sky tint and (via the renderer) colour grading
        val pack = shaderPack()
        lightMul = (pack.nightLightMul + daylight.toFloat() * (1.05f - pack.nightLightMul)).coerceIn(0.05f, 1.4f)
        skyR = (skyR + pack.skyTintR).coerceIn(0f, 1f)
        skyG = (skyG + pack.skyTintG).coerceIn(0f, 1f)
        skyB = (skyB + pack.skyTintB).coerceIn(0f, 1f)
        fogR = skyR; fogG = skyG; fogB = skyB

        // Weather: an overcast sky greys the horizon out, softens the sunlight and pulls the haze
        // in; a lightning flash then lights up the whole valley for a fraction of a second.
        val wet = weatherIntensity
        if (wet > 0.001f) {
            val overcast = if (precipitation == Precipitation.SNOW) 0.86f else 0.68f
            skyR = (skyR + (overcast - skyR) * 0.55f * wet).coerceIn(0f, 1f)
            skyG = (skyG + (overcast - skyG) * 0.55f * wet).coerceIn(0f, 1f)
            skyB = (skyB + (overcast - skyB) * 0.55f * wet).coerceIn(0f, 1f)
            lightMul = (lightMul * (1f - 0.16f * wet)).coerceIn(0.05f, 1.4f)
            sunStrength *= 1f - 0.65f * wet
            fogFar *= 1f - 0.25f * wet
            fogNear = Math.min(fogNear, fogFar * 0.72f)
            fogR = skyR; fogG = skyG; fogB = skyB
        }
        val flash = Weather.flashAt(cloudTime).toFloat()
        if (flash > 0.001f) {
            skyR = (skyR + 0.35f * flash).coerceIn(0f, 1f)
            skyG = (skyG + 0.36f * flash).coerceIn(0f, 1f)
            skyB = (skyB + 0.40f * flash).coerceIn(0f, 1f)
            lightMul = (lightMul + 0.85f * flash).coerceIn(0.05f, 1.4f)
            fogR = skyR; fogG = skyG; fogB = skyB
        }

        return sunY < -0.05
    }

    private fun getNearestSettlementInfo(): Pair<Int, String>? {
        val regionBlocks = (SETTLEMENT_GRID_CHUNKS * CHUNK_SIZE).toDouble()
        val prx = Math.floor(playerX / regionBlocks).toInt()
        val prz = Math.floor(playerZ / regionBlocks).toInt()
        var bestDist = Double.POSITIVE_INFINITY
        var bestDx = 0.0
        var bestDz = 0.0

        for (rz in prz - 1..prz + 1) {
            for (rx in prx - 1..prx + 1) {
                val plan = localGen.getSettlementForRegion(rx, rz) ?: continue
                val dx = plan.centerX - playerX
                val dz = plan.centerZ - playerZ
                val d = hypot(dx, dz)
                if (d < bestDist) {
                    bestDist = d
                    bestDx = dx
                    bestDz = dz
                }
            }
        }

        if (!bestDist.isFinite()) return null
        val ns = if (bestDz < -6) "N" else if (bestDz > 6) "S" else ""
        val ew = if (bestDx > 6) "E" else if (bestDx < -6) "W" else ""
        return Pair(Math.round(bestDist).toInt(), (ns + ew).ifEmpty { "Here" })
    }

    // -------------------------------------------------------------- particles

    private fun spawnBreakParticles(bx: Double, by: Double, bz: Double, hexColor: Int) {
        var spawned = 0
        for (p in particles) {
            if (spawned >= 10) break
            if (!p.active) {
                p.active = true
                p.x = bx + 0.2 + Math.random() * 0.6
                p.y = by + 0.2 + Math.random() * 0.6
                p.z = bz + 0.2 + Math.random() * 0.6
                p.vx = (Math.random() - 0.5) * 3.6
                p.vy = 2.0 + Math.random() * 2.8
                p.vz = (Math.random() - 0.5) * 3.6
                p.life = 0.45 + Math.random() * 0.25
                p.color = hexColor and 0xFFFFFF
                spawned++
            }
        }
    }

    private fun updateParticles(dt: Double) {
        for (p in particles) {
            if (!p.active) continue
            p.life -= dt
            if (p.life <= 0) {
                p.active = false
                continue
            }
            p.vy -= 14 * dt
            p.x += p.vx * dt
            p.y += p.vy * dt
            p.z += p.vz * dt
        }
    }

    // ------------------------------------------------------------------- tick

    fun tick(rawDtNanos: Long) {
        // UI-thread requests (enter world, save, tier/radius changes) run here, on the GL thread
        drainActions()
        val now = lastTimeNanos
        lastTimeNanos = rawDtNanos
        val rawDt = if (now == 0L) 0.016 else (rawDtNanos - now) / 1_000_000_000.0
        val dt = Math.min(rawDt, 0.05)

        fpsAccum += rawDt
        fpsFrames++
        if (fpsAccum >= 0.5) {
            lastFps = Math.round(fpsFrames / fpsAccum).toInt()
            fpsAccum = 0.0
            fpsFrames = 0
        }

        if (placeCooldown > 0) placeCooldown -= dt
        if (attackCooldown > 0) attackCooldown -= dt
        if (workerRebuildCooldown > 0) workerRebuildCooldown -= dt

        drainWorkerResults()
        cloudTime += dt
        updateWeather()
        isNightFlag = updateSkyAndSun(dt)
        updateParticles(dt)
        updateFuses(dt)
        updateItemDrops(dt)

        if (playActive) {
            updatePlayer(dt)
            updateMining(dt)
            streamChunksAround(playerX, playerZ)

            val blockLookup = { x: Int, y: Int, z: Int -> getBlockAt(x, y, z) }
            wildlife.update(dt, playerX, playerY, playerZ, blockLookup)
            settlers.update(dt, playerX, playerZ, blockLookup)
            val onDamagePlayer: (Int) -> Unit = fun(dmg: Int) {
                if (isDead || mode != GameMode.SURVIVAL) return
                health = Math.max(0, health - dmg)
                sfx.playMineHit(3.0)
                if (health <= 0) isDead = true
            }
            hostiles.update(
                dt,
                playerX,
                playerY,
                playerZ,
                isNightFlag,
                mode == GameMode.SURVIVAL,
                blockLookup,
                onDamagePlayer,
            )
        } else {
            // Atmospheric live Title Screen camera pan over generated terrain
            titleAngle += dt * 0.12
            val camPanX = playerX + cos(titleAngle) * 26
            val camPanZ = playerZ + sin(titleAngle) * 26
            val col = localGen.sampleColumn(Math.round(camPanX).toInt(), Math.round(camPanZ).toInt())
            val targetCamY = Math.max((SEA_LEVEL + 16).toDouble(), col.surfaceY + 14.0)
            camX = camPanX; camY = targetCamY; camZ = camPanZ
            camTargetX = playerX
            camTargetY = Math.max((SEA_LEVEL + 4).toDouble(), playerY - 2)
            camTargetZ = playerZ
            highlightVisible = false
            viewModelFigure.visible = false
            avatarFigure.visible = false
            streamChunksAround(playerX, playerZ)
        }

        hudTimer -= dt
        if (hudTimer <= 0) {
            hudTimer = 0.12
            val col = localGen.sampleColumn(Math.floor(playerX).toInt(), Math.floor(playerZ).toInt())
            val bDef = biomeDef(col.biome)
            val hour = SunCycle.clockHour(timeOfDay)
            val timeLabel = when {
                hour in 6..11 -> "Morning"
                hour in 12..16 -> "Midday"
                hour in 17..19 -> "Dusk"
                else -> "Night"
            }
            val settlementInfo = getNearestSettlementInfo()

            callbacks.onHudUpdate(
                HudSnapshot(
                    Math.floor(playerX).toInt(),
                    Math.floor(playerY).toInt(),
                    Math.floor(playerZ).toInt(),
                    bDef.name,
                    bDef.ambientMood,
                    timeLabel,
                    health,
                    hunger,
                    currentTarget?.let { blockDef(it.blockId)?.name },
                    miningProgress,
                    currentSettlerTarget?.name,
                    currentSettlerTarget?.profession?.label,
                    settlementInfo?.first ?: -1,
                    settlementInfo?.second ?: "",
                    cameraMode,
                    isCrouching,
                    lastFps,
                    columns.size,
                    deltaEdits.size,
                    isUnderwaterNow,
                    isDead,
                ),
            )
        }
    }

    @Volatile
    private var isNightFlag = false

    /** GL context was recreated: forget client chunk mirrors so streaming re-requests them. */
    fun onGlContextLost() {
        columns.clear()
        pendingMeshes.clear()
    }

    /** On-device diagnostics: chunk/queue counts and the last worker error, if any. */
    fun debugStatus(): String {
        val w = freshWorker
        val err = w?.lastError
        val alive = if (w == null || w.isAlive()) "" else " · worker dead"
        val errText = if (err != null) " · ERR $err" else ""
        val state = if (pendingMeshes.isNotEmpty()) "generating" else "ready"
        val weatherText = when {
            weatherIntensity <= 0.02f -> ""
            precipitation == Precipitation.SNOW -> " · snow"
            weatherKind == WeatherKind.THUNDER -> " · storm"
            else -> " · rain"
        }
        return "$state ${columns.size} chunks$weatherText${errText}${alive}"
    }

    fun biomeDef(id: Int): BiomeDef {
        return if (id in BIOME_REGISTRY.indices) BIOME_REGISTRY[id] else BIOME_REGISTRY[BiomeId.PLAINS]
    }

    fun worldFigures(out: MutableList<BoxFigure>) {
        if (avatarFigure.visible) out.add(avatarFigure)
        out.addAll(wildlife.figures())
        out.addAll(settlers.figures())
        out.addAll(hostiles.figures())
    }

    fun viewModel(): BoxFigure = viewModelFigure

    fun shutdown() {
        running = false
        freshWorker?.shutdown()
        sfx.release()
    }
}
