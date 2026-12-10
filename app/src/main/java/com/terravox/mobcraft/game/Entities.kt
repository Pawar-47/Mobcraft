package com.terravox.mobcraft.game

import com.terravox.mobcraft.engine.BlockId
import com.terravox.mobcraft.engine.ItemId
import com.terravox.mobcraft.engine.SettlerProfession
import com.terravox.mobcraft.engine.SettlementPlan
import com.terravox.mobcraft.engine.SettlerSpawnSpec
import com.terravox.mobcraft.engine.blockDef
import com.terravox.mobcraft.engine.SETTLEMENT_GRID_CHUNKS
import com.terravox.mobcraft.engine.CHUNK_SIZE
import com.terravox.mobcraft.engine.WorldGenerator
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.sin

class TradeOffer(
    val id: String,
    val giveItem: Int,
    val giveCount: Int,
    val receiveItem: Int,
    val receiveCount: Int,
)

val PROFESSION_TRADES: Map<SettlerProfession, List<TradeOffer>> = mapOf(
    SettlerProfession.FARMER to listOf(
        TradeOffer("f_grain", ItemId.GRAIN_BUNDLE, 6, ItemId.EMERALD_GEM, 1),
        TradeOffer("f_bread", ItemId.EMERALD_GEM, 1, ItemId.LOAF_BREAD, 4),
        TradeOffer("f_berries", ItemId.WILD_BERRY, 8, ItemId.EMERALD_GEM, 1),
    ),
    SettlerProfession.STONEWRIGHT to listOf(
        TradeOffer("s_coal", ItemId.COAL, 8, ItemId.EMERALD_GEM, 1),
        TradeOffer("s_pick", ItemId.EMERALD_GEM, 2, ItemId.IRON_PICKAXE, 1),
        TradeOffer("s_smelter", ItemId.EMERALD_GEM, 1, ItemId.SMELTER_BLOCK, 1),
    ),
    SettlerProfession.AETHER_TINKER to listOf(
        TradeOffer("a_copper", ItemId.COPPER_INGOT, 4, ItemId.EMERALD_GEM, 1),
        TradeOffer("a_lantern", ItemId.EMERALD_GEM, 1, ItemId.AETHER_LANTERN, 3),
        TradeOffer("a_shard", ItemId.EMERALD_GEM, 3, ItemId.AETHERITE_CRYSTAL, 2),
    ),
    SettlerProfession.WAYFARER to listOf(
        TradeOffer("w_timber", ItemId.OAK_TIMBER, 10, ItemId.EMERALD_GEM, 1),
        TradeOffer("w_glass", ItemId.EMERALD_GEM, 1, ItemId.CLEAR_GLASS_BLOCK, 6),
        TradeOffer("w_blade", ItemId.EMERALD_GEM, 3, ItemId.AETHER_BLADE, 1),
    ),
)

fun greetingFor(profession: SettlerProfession): String = when (profession) {
    SettlerProfession.FARMER -> "Fresh harvest from our irrigated fields. Care to trade grain or berries?"
    SettlerProfession.STONEWRIGHT -> "Deep slate holds rich veins below the hills. Bring me coal or emeralds."
    SettlerProfession.AETHER_TINKER -> "Aetherite hums with clean energy. Let us barter crystals and lanterns."
    SettlerProfession.WAYFARER -> "The frontier stretches far beyond these roads. Stock up before traveling."
}

// ---------------------------------------------------------------------------
// Wildlife
// ---------------------------------------------------------------------------

class CreatureInstance(
    val species: String,
    val limbs: FigureWithLimbs,
    var x: Double,
    var y: Double,
    var z: Double,
    var vy: Double,
    var yaw: Double,
    var state: String, // wander | graze | flee
    var timer: Double,
    var walkPhase: Double,
    var hp: Int = 8,
    var hurtFlash: Double = 0.0,
)

class WildlifeManager {
    private val creatures = ArrayList<CreatureInstance>()
    private val maxCount = 12
    private var spawnCooldown = 1.0

    fun update(
        dt: Double,
        px: Double,
        py: Double,
        pz: Double,
        getBlock: (x: Int, y: Int, z: Int) -> Int,
    ) {
        spawnCooldown -= dt
        if (creatures.size < maxCount && spawnCooldown <= 0) {
            spawnCooldown = 1.4
            trySpawnNear(px, pz, getBlock)
        }

        var i = creatures.size - 1
        while (i >= 0) {
            val c = creatures[i]
            val dist = hypot(c.x - px, c.z - pz)
            if (dist > 54) {
                c.limbs.figure.visible = false
                creatures.removeAt(i)
                i--
                continue
            }

            c.limbs.figure.rootX = c.x
            c.limbs.figure.rootY = c.y
            c.limbs.figure.rootZ = c.z
            c.limbs.figure.rootRY = c.yaw

            // Simplified distance culling beyond 36m
            if (dist > 36) {
                i--
                continue
            }

            c.timer -= dt
            if (dist < 4.5) {
                c.state = "flee"
                c.yaw = atan2(c.x - px, c.z - pz)
                c.timer = 2.0
            } else if (c.timer <= 0) {
                c.state = if (Math.random() < 0.45) "graze" else "wander"
                c.timer = 2.2 + Math.random() * 3.5
                if (c.state == "wander") {
                    c.yaw += (Math.random() - 0.5) * 2.4
                }
            }

            val speed = when (c.state) {
                "flee" -> 4.4
                "wander" -> 1.55
                else -> 0.0
            }
            if (speed > 0) {
                val nx = c.x + sin(c.yaw) * speed * dt
                val nz = c.z + kotlin.math.cos(c.yaw) * speed * dt
                val bx = Math.floor(nx).toInt()
                val bz = Math.floor(nz).toInt()
                val by = Math.floor(c.y).toInt()

                val frontSolid = blockDef(getBlock(bx, by, bz))?.isSolid ?: false
                val aboveClear = !(blockDef(getBlock(bx, by + 1, bz))?.isSolid ?: false)
                val waterCheck = getBlock(bx, by - 1, bz) == BlockId.WATER

                if (!waterCheck) {
                    if (frontSolid && aboveClear) {
                        c.vy = 5.4 // Hop up 1-block ledge
                        c.x = nx
                        c.z = nz
                    } else if (!frontSolid) {
                        c.x = nx
                        c.z = nz
                    } else {
                        c.yaw += Math.PI * 0.7
                    }
                } else {
                    c.yaw += Math.PI * 0.6
                }

                c.walkPhase += dt * (if (c.state == "flee") 14.0 else 7.0)
                val swing = sin(c.walkPhase) * 0.48
                c.limbs.legs[0].rotX = swing
                c.limbs.legs[1].rotX = -swing
                c.limbs.legs[2].rotX = -swing
                c.limbs.legs[3].rotX = swing
                for (h in c.limbs.headParts) h.rotX = 0.0
            } else {
                for (leg in c.limbs.legs) leg.rotX = MathUtils.damp(leg.rotX, 0.0, 8.0, dt)
                for (h in c.limbs.headParts) h.rotX = MathUtils.damp(h.rotX, 0.38, 6.0, dt)
            }

            // Vertical gravity + ground snapping
            c.vy -= 18.0 * dt
            val nextY = c.y + c.vy * dt
            val footBlock = getBlock(Math.floor(c.x).toInt(), Math.floor(nextY - 0.05).toInt(), Math.floor(c.z).toInt())
            if ((blockDef(footBlock)?.isSolid ?: false) && c.vy <= 0) {
                c.y = Math.floor(nextY - 0.05) + 1.0
                c.vy = 0.0
            } else {
                c.y = nextY
            }

            if (c.y < -20 || Math.abs(c.y - py) > 36) {
                c.limbs.figure.visible = false
                creatures.removeAt(i)
            }
            i--
        }
    }

    private fun trySpawnNear(px: Double, pz: Double, getBlock: (x: Int, y: Int, z: Int) -> Int) {
        val angle = Math.random() * Math.PI * 2
        val radius = 14 + Math.random() * 22
        val sx = Math.floor(px + Math.cos(angle) * radius).toInt() + 0.5
        val sz = Math.floor(pz + Math.sin(angle) * radius).toInt() + 0.5

        for (y in 96 downTo 32) {
            val b = getBlock(Math.floor(sx).toInt(), y, Math.floor(sz).toInt())
            val above = getBlock(Math.floor(sx).toInt(), y + 1, Math.floor(sz).toInt())
            if ((b == BlockId.MEADOW_TURF || b == BlockId.SNOWPACK) && above == BlockId.AIR) {
                val species: String = when {
                    b == BlockId.SNOWPACK -> "sheep"
                    else -> {
                        // Minecraft-style passive roster: cows & pigs joined the plains,
                        // chickens scratch around the meadows.
                        when (Math.random()) {
                            in 0.00..0.14 -> "stag"
                            in 0.14..0.32 -> "sheep"
                            in 0.32..0.52 -> "cow"
                            in 0.52..0.64 -> "pig"
                            in 0.64..0.74 -> "chicken"
                            in 0.74..0.86 -> "hare"
                            in 0.86..0.94 -> "wolf"
                            else -> "boar"
                        }
                    }
                }
                val limbs = Figures.buildCreatureFigure(species)
                val c = CreatureInstance(
                    species,
                    limbs,
                    sx,
                    y + 1.0,
                    sz,
                    0.0,
                    Math.random() * Math.PI * 2,
                    "wander",
                    2 + Math.random() * 3,
                    0.0,
                    hp = when (species) {
                        "chicken", "hare" -> 4
                        "wolf" -> 12
                        else -> 8
                    },
                )
                creatures.add(c)
                return
            }
        }
    }

    class AttackDrop(val itemId: Int, val count: Int)

    /** Melee ray hit on passive wildlife; returns the meat drop when killed. */
    fun tryAttack(
        eyeX: Double,
        eyeY: Double,
        eyeZ: Double,
        dirX: Double,
        dirY: Double,
        dirZ: Double,
        damage: Int,
    ): AttackDrop? {
        for (i in creatures.indices) {
            val c = creatures[i]
            val dx = c.x - eyeX
            val dy = c.y + 0.5 - eyeY
            val dz = c.z - eyeZ
            val proj = dx * dirX + dy * dirY + dz * dirZ
            if (proj < 0 || proj > 4.2) continue
            val perpSq = dx * dx + dy * dy + dz * dz - proj * proj
            if (perpSq < 0.55) {
                c.hp -= damage
                c.hurtFlash = 0.25
                c.vy = 3.0
                // Panic flee
                c.state = "flee"
                c.yaw = atan2(c.x - eyeX, c.z - eyeZ)
                c.timer = 2.0
                if (c.hp <= 0) {
                    creatures.removeAt(i)
                    val (itemId, count) = when (c.species) {
                        "cow" -> Pair(ItemId.RAW_BEEF, 2)
                        "pig" -> Pair(ItemId.PORKCHOP, 2)
                        "chicken" -> Pair(ItemId.RAW_CHICKEN, 1)
                        "hare" -> Pair(ItemId.RAW_CHICKEN, 1)
                        "wolf" -> Pair(ItemId.RAW_BEEF, 1)
                        "sheep" -> Pair(ItemId.WOOL_WHITE_ITEM, 1)
                        "boar" -> Pair(ItemId.PORKCHOP, 1)
                        else -> Pair(ItemId.RAW_BEEF, 1)
                    }
                    return AttackDrop(itemId, count)
                }
                return null
            }
        }
        return null
    }

    fun figures(): List<BoxFigure> {
        val out = ArrayList<BoxFigure>(creatures.size)
        for (c in creatures) out.add(c.limbs.figure)
        return out
    }

    fun clear() {
        creatures.clear()
    }
}

// ---------------------------------------------------------------------------
// Settlers
// ---------------------------------------------------------------------------

class SettlerEntity(
    val id: String,
    val name: String,
    val profession: SettlerProfession,
    val homeX: Double,
    val homeZ: Double,
    val limbs: FigureWithLimbs,
    var x: Double,
    var y: Double,
    var z: Double,
    var vy: Double,
    var yaw: Double,
    var walkPhase: Double,
    var state: String, // stroll | idle
    var timer: Double,
)

class SettlerManager {
    private val settlers = LinkedHashMap<String, SettlerEntity>()
    private val loadedRegions = HashSet<String>()

    fun syncSettlementsAround(px: Double, pz: Double, generator: WorldGenerator) {
        val regionBlocks = (SETTLEMENT_GRID_CHUNKS * CHUNK_SIZE).toDouble()
        val prx = Math.floor(px / regionBlocks).toInt()
        val prz = Math.floor(pz / regionBlocks).toInt()

        for (rz in prz - 1..prz + 1) {
            for (rx in prx - 1..prx + 1) {
                val rKey = "$rx,$rz"
                if (loadedRegions.contains(rKey)) continue
                loadedRegions.add(rKey)

                val plan = generator.getSettlementForRegion(rx, rz) ?: continue
                for (spec in plan.settlers) {
                    spawnSettler(spec)
                }
            }
        }
    }

    private fun spawnSettler(spec: SettlerSpawnSpec) {
        if (settlers.containsKey(spec.id)) return
        val limbs = Figures.buildSettlerFigure(spec.profession.label)
        settlers[spec.id] = SettlerEntity(
            spec.id,
            spec.name,
            spec.profession,
            spec.x,
            spec.z,
            limbs,
            spec.x,
            spec.y,
            spec.z,
            0.0,
            Math.random() * Math.PI * 2,
            0.0,
            "idle",
            1 + Math.random() * 2,
        )
    }

    fun update(
        dt: Double,
        px: Double,
        pz: Double,
        getBlock: (x: Int, y: Int, z: Int) -> Int,
    ) {
        for (s in settlers.values) {
            val figure = s.limbs.figure
            val distPlayer = hypot(s.x - px, s.z - pz)
            if (distPlayer > 96) {
                figure.visible = false
                continue
            }
            figure.visible = true

            // Face the player politely if standing right beside them
            if (distPlayer < 4.5) {
                s.yaw = atan2(px - s.x, pz - s.z)
                for (leg in s.limbs.legs) leg.rotX = MathUtils.damp(leg.rotX, 0.0, 8.0, dt)
                for (arm in s.limbs.arms) arm.rotX = MathUtils.damp(arm.rotX, 0.0, 8.0, dt)
            } else {
                s.timer -= dt
                if (s.timer <= 0) {
                    s.state = if (Math.random() < 0.55) "stroll" else "idle"
                    s.timer = 2 + Math.random() * 3.5
                    if (s.state == "stroll") {
                        val distHome = hypot(s.x - s.homeX, s.z - s.homeZ)
                        if (distHome > 14) {
                            s.yaw = atan2(s.homeX - s.x, s.homeZ - s.z)
                        } else {
                            s.yaw += (Math.random() - 0.5) * 2.6
                        }
                    }
                }

                if (s.state == "stroll") {
                    val speed = 1.65
                    val nx = s.x + sin(s.yaw) * speed * dt
                    val nz = s.z + kotlin.math.cos(s.yaw) * speed * dt
                    val bx = Math.floor(nx).toInt()
                    val bz = Math.floor(nz).toInt()
                    val by = Math.floor(s.y).toInt()
                    val frontSolid = blockDef(getBlock(bx, by, bz))?.isSolid ?: false
                    val aboveClear = !(blockDef(getBlock(bx, by + 1, bz))?.isSolid ?: false)
                    val isWater = getBlock(bx, by - 1, bz) == BlockId.WATER

                    if (!isWater) {
                        if (frontSolid && aboveClear) {
                            s.vy = 5.2
                            s.x = nx
                            s.z = nz
                        } else if (!frontSolid) {
                            s.x = nx
                            s.z = nz
                        } else {
                            s.yaw += Math.PI * 0.75
                        }
                    } else {
                        s.yaw += Math.PI * 0.7
                    }

                    s.walkPhase += dt * 7.5
                    val swing = sin(s.walkPhase) * 0.45
                    s.limbs.legs[0].rotX = swing
                    s.limbs.legs[1].rotX = -swing
                    s.limbs.arms[0].rotX = -swing * 0.7
                    s.limbs.arms[1].rotX = swing * 0.7
                } else {
                    for (leg in s.limbs.legs) leg.rotX = MathUtils.damp(leg.rotX, 0.0, 8.0, dt)
                    for (arm in s.limbs.arms) arm.rotX = MathUtils.damp(arm.rotX, 0.0, 8.0, dt)
                }
            }

            // Gravity & ground snap (skip falling if host chunk isn't loaded yet)
            val groundProbe = getBlock(Math.floor(s.x).toInt(), Math.floor(s.y - 1).toInt(), Math.floor(s.z).toInt())
            val chunkLoaded = groundProbe != BlockId.AIR || getBlock(Math.floor(s.x).toInt(), 0, Math.floor(s.z).toInt()) != BlockId.AIR
            if (chunkLoaded) {
                s.vy -= 18.0 * dt
                val nextY = s.y + s.vy * dt
                val foot = getBlock(Math.floor(s.x).toInt(), Math.floor(nextY - 0.05).toInt(), Math.floor(s.z).toInt())
                if ((blockDef(foot)?.isSolid ?: false) && s.vy <= 0) {
                    s.y = Math.floor(nextY - 0.05) + 1.0
                    s.vy = 0.0
                } else {
                    s.y = nextY
                }
            }

            figure.rootX = s.x
            figure.rootY = s.y
            figure.rootZ = s.z
            figure.rootRY = s.yaw
        }
    }

    fun findTargetedSettler(
        eyeX: Double,
        eyeY: Double,
        eyeZ: Double,
        dirX: Double,
        dirY: Double,
        dirZ: Double,
        maxDist: Double,
    ): SettlerEntity? {
        var best: SettlerEntity? = null
        var bestD = maxDist
        for (s in settlers.values) {
            if (!s.limbs.figure.visible) continue
            val dx = s.x - eyeX
            val dy = s.y + 1.0 - eyeY
            val dz = s.z - eyeZ
            val proj = dx * dirX + dy * dirY + dz * dirZ
            if (proj < 0 || proj > bestD) continue
            val perpSq = dx * dx + dy * dy + dz * dz - proj * proj
            if (perpSq < 0.42) {
                best = s
                bestD = proj
            }
        }
        return best
    }

    fun figures(): List<BoxFigure> {
        val out = ArrayList<BoxFigure>(settlers.size)
        for (s in settlers.values) out.add(s.limbs.figure)
        return out
    }

    fun clear() {
        settlers.clear()
        loadedRegions.clear()
    }
}

// ---------------------------------------------------------------------------
// Hostiles — Crag Stalker
// ---------------------------------------------------------------------------

class HostileMob(
    val id: Int,
    val limbs: FigureWithLimbs,
    val isZombie: Boolean,
    var x: Double,
    var y: Double,
    var z: Double,
    var vy: Double,
    var vx: Double,
    var vz: Double,
    var yaw: Double,
    var hp: Int,
    var windup: Double,
    var hitFlash: Double,
    var walkPhase: Double,
)

class HostileManager {
    private val mobs = ArrayList<HostileMob>()
    private var nextId = 1
    private var spawnTimer = 2.0

    fun update(
        dt: Double,
        px: Double,
        py: Double,
        pz: Double,
        isNight: Boolean,
        isSurvival: Boolean,
        getBlock: (x: Int, y: Int, z: Int) -> Int,
        onDamagePlayer: (amount: Int) -> Unit,
    ) {
        spawnTimer -= dt
        val allowHostiles = isSurvival && (isNight || py < 26)
        if (allowHostiles && mobs.size < 5 && spawnTimer <= 0) {
            spawnTimer = 3.5
            trySpawn(px, py, pz, getBlock)
        }

        var i = mobs.size - 1
        while (i >= 0) {
            val m = mobs[i]
            val figure = m.limbs.figure
            val dist = hypot(m.x - px, m.z - pz)

            // Despawn in daylight surface or if far away
            if (dist > 46 || (!isNight && m.y > 30 && dist > 20)) {
                figure.visible = false
                mobs.removeAt(i)
                i--
                continue
            }

            figure.rootX = m.x
            figure.rootY = m.y
            figure.rootZ = m.z
            figure.rootRY = m.yaw

            // Knockback decay
            m.x += m.vx * dt
            m.z += m.vz * dt
            m.vx *= exp(-8.0 * dt)
            m.vz *= exp(-8.0 * dt)

            val dirX = px - m.x
            val dirZ = pz - m.z
            m.yaw = atan2(dirX, dirZ)

            val speed = if (m.isZombie) 2.4 else 2.95
            if (dist < 20 && dist > 1.55) {
                val nx = m.x + sin(m.yaw) * speed * dt
                val nz = m.z + kotlin.math.cos(m.yaw) * speed * dt
                val bx = Math.floor(nx).toInt()
                val bz = Math.floor(nz).toInt()
                val by = Math.floor(m.y).toInt()
                val frontSolid = blockDef(getBlock(bx, by, bz))?.isSolid ?: false
                val aboveClear = !(blockDef(getBlock(bx, by + 1, bz))?.isSolid ?: false)
                if (frontSolid && aboveClear) {
                    m.vy = 5.8
                    m.x = nx
                    m.z = nz
                } else if (!frontSolid) {
                    m.x = nx
                    m.z = nz
                }
                m.walkPhase += dt * 10
                val swing = sin(m.walkPhase) * 0.55
                m.limbs.legs[0].rotX = swing
                m.limbs.legs[1].rotX = -swing
            }

            // Telegraph windup + melee hit
            val windupTime = if (m.isZombie) 0.9 else 0.75
            if (dist <= 1.85 && Math.abs(m.y - py) < 1.8) {
                m.windup += dt
                m.limbs.arms[0].rotX = -1.4
                m.limbs.arms[1].rotX = -1.4
                if (m.windup >= windupTime) {
                    m.windup = 0.0
                    onDamagePlayer(3)
                }
            } else {
                m.windup = Math.max(0.0, m.windup - dt)
                if (m.isZombie) {
                    // Zombie arms stay raised toward the player
                    m.limbs.arms[0].rotX = -1.35
                    m.limbs.arms[1].rotX = -1.35
                } else {
                    m.limbs.arms[0].rotX = -0.7
                    m.limbs.arms[1].rotX = -0.7
                }
            }

            // Gravity
            m.vy -= 18.0 * dt
            val nextY = m.y + m.vy * dt
            val foot = getBlock(Math.floor(m.x).toInt(), Math.floor(nextY - 0.05).toInt(), Math.floor(m.z).toInt())
            if ((blockDef(foot)?.isSolid ?: false) && m.vy <= 0) {
                m.y = Math.floor(nextY - 0.05) + 1.0
                m.vy = 0.0
            } else {
                m.y = nextY
            }
            i--
        }
    }

    class AttackResult(val hit: Boolean, val killed: Boolean, val dropItem: Int, val dropCount: Int, val deathX: Double = 0.0, val deathY: Double = 0.0, val deathZ: Double = 0.0)

    fun tryAttack(
        eyeX: Double,
        eyeY: Double,
        eyeZ: Double,
        dirX: Double,
        dirY: Double,
        dirZ: Double,
        damage: Int,
    ): AttackResult {
        for (i in mobs.indices) {
            val m = mobs[i]
            val dx = m.x - eyeX
            val dy = m.y + 1.0 - eyeY
            val dz = m.z - eyeZ
            val proj = dx * dirX + dy * dirY + dz * dirZ
            if (proj < 0 || proj > 4.2) continue
            val perpSq = dx * dx + dy * dy + dz * dz - proj * proj
            if (perpSq < 0.55) {
                m.hp -= damage
                m.hitFlash = 0.25
                m.vx = dirX * 7.5
                m.vz = dirZ * 7.5
                m.vy = 3.2
                if (m.hp <= 0) {
                    val dx = m.x
                    val dy = m.y
                    val dz = m.z
                    mobs.removeAt(i)
                    if (m.isZombie) {
                        return AttackResult(true, true, ItemId.ROTTEN_FLESH, 1 + (Math.random() * 2).toInt(), dx, dy, dz)
                    }
                    val rare = Math.random() < 0.35
                    return AttackResult(
                        true,
                        true,
                        if (rare) ItemId.AETHERITE_CRYSTAL else ItemId.COAL,
                        if (rare) 1 else 2,
                        dx,
                        dy,
                        dz,
                    )
                }
                return AttackResult(true, false, -1, 0)
            }
        }
        return AttackResult(false, false, -1, 0)
    }

    private fun trySpawn(
        px: Double,
        py: Double,
        pz: Double,
        getBlock: (x: Int, y: Int, z: Int) -> Int,
    ) {
        val ang = Math.random() * Math.PI * 2
        val rad = 14 + Math.random() * 14
        val sx = Math.floor(px + Math.cos(ang) * rad).toInt() + 0.5
        val sz = Math.floor(pz + Math.sin(ang) * rad).toInt() + 0.5

        for (y in minOf(92, Math.floor(py).toInt() + 12) downTo maxOf(0, Math.floor(py).toInt() - 12)) {
            val b = getBlock(Math.floor(sx).toInt(), y, Math.floor(sz).toInt())
            val a1 = getBlock(Math.floor(sx).toInt(), y + 1, Math.floor(sz).toInt())
            val a2 = getBlock(Math.floor(sx).toInt(), y + 2, Math.floor(sz).toInt())
            if ((blockDef(b)?.isSolid ?: false) && a1 == BlockId.AIR && a2 == BlockId.AIR) {
                val isZombie = Math.random() < 0.5
                val limbs = if (isZombie) Figures.buildZombieFigure() else Figures.buildStalkerFigure()
                val m = HostileMob(
                    nextId++,
                    limbs,
                    isZombie,
                    sx,
                    y + 1.0,
                    sz,
                    0.0,
                    0.0,
                    0.0,
                    Math.random() * Math.PI * 2,
                    if (isZombie) 12 else 14,
                    0.0,
                    0.0,
                    0.0,
                )
                mobs.add(m)
                return
            }
        }
    }

    fun figures(): List<BoxFigure> {
        val out = ArrayList<BoxFigure>(mobs.size)
        for (m in mobs) out.add(m.limbs.figure)
        return out
    }

    fun clear() {
        mobs.clear()
    }
}
