package com.terravox.mobcraft

import com.terravox.mobcraft.game.Mat4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tests for the matrix inverse that the premium sky pass depends on: the sky shader rebuilds a
 * view ray from the inverse view-projection per pixel, so a wrong inverse flips or skews the
 * whole sky gradient.
 */
class Math3DTest {
    private fun mul(m: Mat4, x: Double, y: Double, z: Double, w: Double): DoubleArray {
        val a = m.m
        return doubleArrayOf(
            (a[0] * x + a[4] * y + a[8] * z + a[12] * w).toDouble(),
            (a[1] * x + a[5] * y + a[9] * z + a[13] * w).toDouble(),
            (a[2] * x + a[6] * y + a[10] * z + a[14] * w).toDouble(),
            (a[3] * x + a[7] * y + a[11] * z + a[15] * w).toDouble(),
        )
    }

    @Test
    fun invertIdentityIsIdentity() {
        val a = Mat4().apply { setIdentity() }
        val out = Mat4()
        assertTrue(Mat4.invert(out, a))
        for (i in 0 until 16) {
            val expected = if (i % 5 == 0) 1.0 else 0.0
            assertEquals("element $i", expected, out.m[i].toDouble(), 1e-6)
        }
    }

    @Test
    fun invertUndoesTheViewProjection() {
        val p = Mat4().apply { setPerspective(Math.toRadians(70.0), 1.6, 0.1, 240.0) }
        val v = Mat4().apply { setLookAt(10.0, 20.0, 30.0, 12.0, 18.0, 26.0, 0.0, 1.0, 0.0) }
        val vp = Mat4()
        Mat4.multiply(vp, p, v)

        val inv = Mat4()
        assertTrue(Mat4.invert(inv, vp))

        val id = Mat4()
        Mat4.multiply(id, vp, inv)
        for (i in 0 until 16) {
            val expected = if (i % 5 == 0) 1.0 else 0.0
            assertEquals("element $i", expected, id.m[i].toDouble(), 1e-4)
        }
    }

    @Test
    fun skyRayAtTopOfScreenPointsUp() {
        val p = Mat4().apply { setPerspective(Math.toRadians(70.0), 1.6, 0.1, 240.0) }
        val v = Mat4().apply { setLookAt(0.0, 0.0, 0.0, 0.0, 0.0, -1.0, 0.0, 1.0, 0.0) }
        val vp = Mat4()
        Mat4.multiply(vp, p, v)
        val inv = Mat4()
        assertTrue(Mat4.invert(inv, vp))

        // Exactly what the sky shader does for the top-centre pixel
        val far = mul(inv, 0.0, 1.0, 1.0, 1.0)
        val w = far[3]
        assertTrue("w must be non-zero ahead of the camera", Math.abs(w) > 1e-6)
        val dirY = far[1] / w
        val dirZ = far[2] / w
        assertTrue("top of the screen must look upward (y > 0.5), was $dirY", dirY > 0.5)
        assertTrue("camera looks along -Z, ray must too, was $dirZ", dirZ < 0.0)
    }
}
