package com.terravox.mobcraft.game

import com.terravox.mobcraft.engine.GENERATOR_VERSION
import com.terravox.mobcraft.engine.VoxelEdit
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Delta-only incremental persistence — the Android file port of the prototype's
 * IndexedDB snapshot (persistence.ts). Base procedural terrain is never persisted; only
 * (seed, generatorVersion), player state, and the Dirty Chunk Delta Map are serialized,
 * guarded by an FNV-1a checksum and an atomic .tmp -> final rename (survives process kills).
 */
class SavedWorldData(
    val seed: String,
    val mode: String, // survival | creative
    val playerX: Double,
    val playerY: Double,
    val playerZ: Double,
    val health: Int,
    val hunger: Int,
    val timeOfDay: Double,
    val inventory: Array<InventorySlot?>,
    val deltas: Map<String, List<VoxelEdit>>,
    val savedAt: Long,
    val checksum: Long,
)

class InventorySlot(
    val itemId: Int,
    var count: Int,
    var durability: Int, // -1 = not a tool
)

object Persistence {
    private const val ACTIVE_KEY = "world.json"

    /** FNV-1a over the canonical save string — same polynomial as the prototype. */
    fun computeChecksum(payload: String): Long {
        var h = 0x811c9dc5.toInt()
        for (ch in payload) {
            h = h xor ch.code
            h *= 0x01000193
        }
        return (h.toLong() and 0xFFFFFFFFL)
    }

    /** Canonical, order-stable JSON of the save payload without the checksum. */
    fun serializePayload(d: SavedWorldData): String {
        val sb = StringBuilder()
        sb.append('{')
        sb.append("\"version\":1,")
        sb.append("\"generatorVersion\":").append(GENERATOR_VERSION).append(',')
        sb.append("\"seed\":\"").append(jsonEscape(d.seed)).append("\",")
        sb.append("\"mode\":\"").append(d.mode).append("\",")
        sb.append("\"playerPos\":{\"x\":").append(fmt(d.playerX)).append(",\"y\":").append(fmt(d.playerY))
            .append(",\"z\":").append(fmt(d.playerZ)).append("},")
        sb.append("\"health\":").append(d.health).append(',')
        sb.append("\"hunger\":").append(d.hunger).append(',')
        sb.append("\"timeOfDay\":").append(fmt(d.timeOfDay)).append(',')
        sb.append("\"inventory\":[")
        for (i in d.inventory.indices) {
            if (i > 0) sb.append(',')
            val s = d.inventory[i]
            if (s == null) {
                sb.append("null")
            } else {
                sb.append("{\"itemId\":").append(s.itemId)
                    .append(",\"count\":").append(s.count)
                if (s.durability >= 0) sb.append(",\"durability\":").append(s.durability)
                sb.append('}')
            }
        }
        sb.append("],")
        sb.append("\"deltas\":{")
        var first = true
        for ((key, edits) in d.deltas) {
            if (!first) sb.append(',')
            first = false
            sb.append('"').append(key).append("\":[")
            for ((j, e) in edits.withIndex()) {
                if (j > 0) sb.append(',')
                sb.append("{\"x\":").append(e.x).append(",\"y\":").append(e.y)
                    .append(",\"z\":").append(e.z).append(",\"blockId\":").append(e.blockId).append('}')
            }
            sb.append(']')
        }
        sb.append("},")
        sb.append("\"savedAt\":").append(d.savedAt)
        sb.append('}')
        return sb.toString()
    }

    private fun fmt(v: Double): String = if (v == Math.floor(v) && Math.abs(v) < 1e15) {
        v.toLong().toString()
    } else {
        v.toString()
    }

    private fun jsonEscape(s: String): String {
        val sb = StringBuilder()
        for (ch in s) {
            when (ch) {
                '\\' -> sb.append("\\\\")
                '"' -> sb.append("\\\"")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    fun saveWorldSnapshot(input: SavedWorldData, filesDir: File): Boolean {
        return try {
            val record = "{\"checksum\":" + input.checksum + ",\"data\":" + serializePayload(input) + "}"
            val target = File(filesDir, ACTIVE_KEY)
            val tmp = File(filesDir, "world.json.tmp")
            tmp.writeText(record)
            if (target.exists()) target.delete()
            tmp.renameTo(target) || target.exists()
        } catch (e: Exception) {
            false
        }
    }

    fun loadWorldSnapshot(filesDir: File): SavedWorldData? {
        return try {
            val target = File(filesDir, ACTIVE_KEY)
            if (!target.exists()) return null
            val root = JSONObject(target.readText())
            val checksum = root.getLong("checksum")
            val data = root.getJSONObject("data")
            val rebuilt = SavedWorldData(
                seed = data.getString("seed"),
                mode = data.getString("mode"),
                playerX = data.getJSONObject("playerPos").getDouble("x"),
                playerY = data.getJSONObject("playerPos").getDouble("y"),
                playerZ = data.getJSONObject("playerPos").getDouble("z"),
                health = data.getInt("health"),
                hunger = data.getInt("hunger"),
                timeOfDay = data.getDouble("timeOfDay"),
                inventory = arrayOfNulls(0),
                deltas = emptyMap(),
                savedAt = data.getLong("savedAt"),
                checksum = 0,
            )

            // Rehydrate the inventory and deltas BEFORE checksumming: the checksum covers them.
            val inventoryRaw = data.getJSONArray("inventory")
            val inventory = arrayOfNulls<InventorySlot>(inventoryRaw.length())
            for (i in 0 until inventoryRaw.length()) {
                if (inventoryRaw.isNull(i)) {
                    inventory[i] = null
                } else {
                    val s = inventoryRaw.getJSONObject(i)
                    inventory[i] = InventorySlot(
                        s.getInt("itemId"),
                        s.getInt("count"),
                        if (s.has("durability")) s.getInt("durability") else -1,
                    )
                }
            }
            val deltasRaw = data.getJSONObject("deltas")
            val deltas = HashMap<String, MutableList<VoxelEdit>>()
            for (key in deltasRaw.keys()) {
                val arr: JSONArray = deltasRaw.getJSONArray(key)
                val list = ArrayList<VoxelEdit>(arr.length())
                for (i in 0 until arr.length()) {
                    val e = arr.getJSONObject(i)
                    list.add(VoxelEdit(e.getInt("x"), e.getInt("y"), e.getInt("z"), e.getInt("blockId")))
                }
                deltas[key] = list
            }

            val full = SavedWorldData(
                rebuilt.seed,
                rebuilt.mode,
                rebuilt.playerX,
                rebuilt.playerY,
                rebuilt.playerZ,
                rebuilt.health,
                rebuilt.hunger,
                rebuilt.timeOfDay,
                inventory,
                deltas,
                rebuilt.savedAt,
                checksum,
            )
            if (computeChecksum(serializePayload(full)) != checksum) {
                return null // Reject corrupted save
            }
            full
        } catch (e: Exception) {
            null
        }
    }

    fun clearWorldSnapshot(filesDir: File) {
        try {
            File(filesDir, ACTIVE_KEY).delete()
            File(filesDir, "world.json.tmp").delete()
        } catch (e: Exception) {
            // ignore
        }
    }
}
