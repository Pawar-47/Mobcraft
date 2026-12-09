package com.terravox.mobcraft.engine

import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.LinkedBlockingQueue

/** One meshed column delivered back to the render/game thread. */
class MeshedColumn(
    val cx: Int,
    val cz: Int,
    val voxels: ByteArray,
    val biomes: ByteArray,
    val meshes: List<SubChunkMesh>,
)

private sealed class WorkerCommand {
    class Init(val seed: String, val initialDeltas: Map<String, List<VoxelEdit>>) : WorkerCommand()
    class EnsureAndMesh(val cx: Int, val cz: Int) : WorkerCommand()
    class ApplyEdit(val cx: Int, val cz: Int, val edit: VoxelEdit) : WorkerCommand()
    class UnloadColumn(val cx: Int, val cz: Int) : WorkerCommand()
    object Quit : WorkerCommand()
}

/**
 * Background worker mirroring worldWorker.ts: deterministic terrain/cave/ore generation plus
 * neighbor-aware face-culled mesh extraction, off the render thread, with zero cross-thread
 * locks during mesh construction (1-voxel-apron neighbor columns are generated up front).
 */
class ChunkWorker {
    private val queue = LinkedBlockingQueue<WorkerCommand>()
    val results = ConcurrentLinkedQueue<MeshedColumn>()

    private var generator: WorldGenerator? = null
    private val columnCache = HashMap<String, ColumnBuffer>()
    private val dirtyEdits = HashMap<String, MutableList<VoxelEdit>>()
    private lateinit var thread: Thread
    @Volatile
    private var running = false

    fun start(seed: String, initialDeltas: Map<String, List<VoxelEdit>>) {
        running = true
        thread = Thread({
            queue.add(WorkerCommand.Init(seed, initialDeltas))
            runLoop()
        }, "terravox-chunk-worker")
        thread.isDaemon = false
        thread.priority = Thread.NORM_PRIORITY - 1
        thread.start()
    }

    private fun runLoop() {
        while (running) {
            val cmd = try {
                queue.take()
            } catch (e: InterruptedException) {
                continue
            }
            when (cmd) {
                is WorkerCommand.Init -> {
                    generator = WorldGenerator(cmd.seed)
                    columnCache.clear()
                    dirtyEdits.clear()
                    for ((k, v) in cmd.initialDeltas) {
                        dirtyEdits[k] = v.toMutableList()
                    }
                }
                is WorkerCommand.EnsureAndMesh -> meshAndPost(cmd.cx, cmd.cz)
                is WorkerCommand.ApplyEdit -> {
                    val key = columnKey(cmd.cx, cmd.cz)
                    val list = dirtyEdits.getOrPut(key) { ArrayList() }
                    val existingIdx = list.indexOfFirst { it.x == cmd.edit.x && it.y == cmd.edit.y && it.z == cmd.edit.z }
                    if (existingIdx >= 0) list[existingIdx] = cmd.edit else list.add(cmd.edit)
                    dirtyEdits[key] = list

                    val col = getOrGenerateColumn(cmd.cx, cmd.cz)
                    val yIdx = cmd.edit.y - WORLD_MIN_Y
                    if (yIdx in 0 until WORLD_HEIGHT) {
                        col.voxels[(yIdx * CHUNK_SIZE + cmd.edit.z) * CHUNK_SIZE + cmd.edit.x] = cmd.edit.blockId.toByte()
                    }

                    meshAndPost(cmd.cx, cmd.cz)
                    // Remesh neighbor columns if edit touched a chunk border
                    if (cmd.edit.x == 0) meshAndPost(cmd.cx - 1, cmd.cz)
                    if (cmd.edit.x == 15) meshAndPost(cmd.cx + 1, cmd.cz)
                    if (cmd.edit.z == 0) meshAndPost(cmd.cx, cmd.cz - 1)
                    if (cmd.edit.z == 15) meshAndPost(cmd.cx, cmd.cz + 1)
                }
                is WorkerCommand.UnloadColumn -> columnCache.remove(columnKey(cmd.cx, cmd.cz))
                WorkerCommand.Quit -> return
            }
        }
    }

    private fun getOrGenerateColumn(cx: Int, cz: Int): ColumnBuffer {
        val key = columnKey(cx, cz)
        columnCache[key]?.let { return it }
        val gen = checkNotNull(generator).generateColumnBuffer(cx, cz, dirtyEdits[key])
        columnCache[key] = gen
        return gen
    }

    private fun meshAndPost(cx: Int, cz: Int) {
        val center = getOrGenerateColumn(cx, cz)
        val px = getOrGenerateColumn(cx + 1, cz).voxels
        val nx = getOrGenerateColumn(cx - 1, cz).voxels
        val pz = getOrGenerateColumn(cx, cz + 1).voxels
        val nz = getOrGenerateColumn(cx, cz - 1).voxels

        val meshes = buildColumnSubChunkMeshes(
            ColumnNeighbors(center.voxels, center.biomes, px, nx, pz, nz),
        )

        // Clone voxel buffer for main-thread physics/raycast mirror
        results.add(
            MeshedColumn(
                cx,
                cz,
                center.voxels.copyOf(),
                center.biomes.copyOf(),
                meshes,
            ),
        )
    }

    fun ensureAndMesh(cx: Int, cz: Int) {
        queue.add(WorkerCommand.EnsureAndMesh(cx, cz))
    }

    fun applyEdit(cx: Int, cz: Int, edit: VoxelEdit) {
        queue.add(WorkerCommand.ApplyEdit(cx, cz, edit))
    }

    fun unloadColumn(cx: Int, cz: Int) {
        queue.add(WorkerCommand.UnloadColumn(cx, cz))
    }

    fun shutdown() {
        running = false
        queue.add(WorkerCommand.Quit)
        if (this::thread.isInitialized) {
            thread.interrupt()
        }
    }
}
