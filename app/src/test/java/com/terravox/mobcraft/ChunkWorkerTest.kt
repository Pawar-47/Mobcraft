package com.terravox.mobcraft

import com.terravox.mobcraft.engine.ChunkWorker
import com.terravox.mobcraft.engine.MeshedColumn
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Regression test for the on-device "empty world" fault: a mesh request issued immediately
 * after the worker starts must still be served (the worker's Init command must be enqueued
 * before the thread begins consuming commands).
 */
class ChunkWorkerTest {
    @Test
    fun workerServesRequestQueuedImmediatelyAfterStart() {
        val worker = ChunkWorker()
        worker.start("TERRA-409", emptyMap())
        // Same order the GL thread uses: start(), then request a column on the next frame.
        worker.ensureAndMesh(0, 0)

        val deadline = System.currentTimeMillis() + 180_000
        var meshed: MeshedColumn? = null
        while (System.currentTimeMillis() < deadline) {
            meshed = worker.results.poll()
            if (meshed != null) break
            if (!worker.isAlive()) break
            Thread.sleep(20)
        }
        val error = worker.lastError
        worker.shutdown()

        assertNull("Worker reported an error: $error", error)
        assertNotNull("Worker never produced a meshed column", meshed)
        assertTrue("Worker produced a column with no geometry", meshed!!.meshes.isNotEmpty())
    }
}
