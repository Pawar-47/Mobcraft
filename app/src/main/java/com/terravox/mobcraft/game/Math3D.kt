package com.terravox.mobcraft.game

import kotlin.math.cos
import kotlin.math.sin

/** 4x4 column-major matrix, OpenGL-style. */
class Mat4 {
    val m = FloatArray(16)

    fun setIdentity() {
        m[0] = 1f; m[1] = 0f; m[2] = 0f; m[3] = 0f
        m[4] = 0f; m[5] = 1f; m[6] = 0f; m[7] = 0f
        m[8] = 0f; m[9] = 0f; m[10] = 1f; m[11] = 0f
        m[12] = 0f; m[13] = 0f; m[14] = 0f; m[15] = 1f
    }

    fun setPerspective(fovyRad: Double, aspect: Double, near: Double, far: Double) {
        val f = 1.0 / Math.tan(fovyRad / 2.0)
        val nf = 1.0 / (near - far)
        setIdentity()
        m[0] = (f / aspect).toFloat()
        m[5] = f.toFloat()
        m[10] = ((far + near) * nf).toFloat()
        m[11] = -1f
        m[14] = ((2.0 * far * near) * nf).toFloat()
        m[15] = 0f
    }

    fun setLookAt(
        eyeX: Double, eyeY: Double, eyeZ: Double,
        cx: Double, cy: Double, cz: Double,
        upX: Double, upY: Double, upZ: Double,
    ) {
        var zx = eyeX - cx
        var zy = eyeY - cy
        var zz = eyeZ - cz
        var len = Math.sqrt(zx * zx + zy * zy + zz * zz)
        if (len < 1e-8) { zx = 0.0; zy = 0.0; zz = 1.0; len = 1.0 }
        zx /= len; zy /= len; zz /= len

        var xx = upY * zz - upZ * zy
        var xy = upZ * zx - upX * zz
        var xz = upX * zy - upY * zx
        len = Math.sqrt(xx * xx + xy * xy + xz * xz)
        if (len < 1e-8) { xx = 1.0; xy = 0.0; xz = 0.0; len = 1.0 }
        xx /= len; xy /= len; xz /= len

        val yx = zy * xz - zz * xy
        val yy = zz * xx - zx * xz
        val yz = zx * xy - zy * xx

        m[0] = xx.toFloat(); m[1] = yx.toFloat(); m[2] = zx.toFloat(); m[3] = 0f
        m[4] = xy.toFloat(); m[5] = yy.toFloat(); m[6] = zy.toFloat(); m[7] = 0f
        m[8] = xz.toFloat(); m[9] = yz.toFloat(); m[10] = zz.toFloat(); m[11] = 0f
        m[12] = (-(xx * eyeX + xy * eyeY + xz * eyeZ)).toFloat()
        m[13] = (-(yx * eyeX + yy * eyeY + yz * eyeZ)).toFloat()
        m[14] = (-(zx * eyeX + zy * eyeY + zz * eyeZ)).toFloat()
        m[15] = 1f
    }

    fun setOrtho(left: Double, right: Double, bottom: Double, top: Double, near: Double, far: Double) {
        setIdentity()
        m[0] = (2.0 / (right - left)).toFloat()
        m[5] = (2.0 / (top - bottom)).toFloat()
        m[10] = (-2.0 / (far - near)).toFloat()
        m[12] = (-(right + left) / (right - left)).toFloat()
        m[13] = (-(top + bottom) / (top - bottom)).toFloat()
        m[14] = (-(far + near) / (far - near)).toFloat()
    }

    fun setFrom(other: Mat4) {
        System.arraycopy(other.m, 0, m, 0, 16)
    }

    companion object {
        /** out = a * b (column-major). */
        fun multiply(out: Mat4, a: Mat4, b: Mat4) {
            val am = a.m
            val bm = b.m
            val om = out.m
            val tmp = if (out === a || out === b) FloatArray(16) else om
            for (col in 0 until 4) {
                for (row in 0 until 4) {
                    var s = 0f
                    for (k in 0 until 4) {
                        s += am[k * 4 + row] * bm[col * 4 + k]
                    }
                    tmp[col * 4 + row] = s
                }
            }
            if (tmp !== om) System.arraycopy(tmp, 0, om, 0, 16)
        }

        /** Compose translation + Y rotation + X rotation + scale (TRS) into out. */
        fun composeTrs(
            out: Mat4,
            tx: Double, ty: Double, tz: Double,
            yaw: Double,
            pitch: Double,
            sx: Double, sy: Double, sz: Double,
        ) {
            val cy = cos(yaw)
            val syw = sin(yaw)
            val cp = cos(pitch)
            val sp = sin(pitch)
            // R = Ry(yaw) * Rx(pitch)
            // Columns:
            val r00 = cy.toDouble(); val r01 = sp * syw; val r02 = cp * syw
            val r10 = 0.0; val r11 = cp; val r12 = -sp
            val r20 = -syw.toDouble(); val r21 = sp * cy; val r22 = cp * cy
            out.m[0] = (r00 * sx).toFloat(); out.m[1] = (r10 * sx).toFloat(); out.m[2] = (r20 * sx).toFloat(); out.m[3] = 0f
            out.m[4] = (r01 * sy).toFloat(); out.m[5] = (r11 * sy).toFloat(); out.m[6] = (r21 * sy).toFloat(); out.m[7] = 0f
            out.m[8] = (r02 * sz).toFloat(); out.m[9] = (r12 * sz).toFloat(); out.m[10] = (r22 * sz).toFloat(); out.m[11] = 0f
            out.m[12] = tx.toFloat(); out.m[13] = ty.toFloat(); out.m[14] = tz.toFloat(); out.m[15] = 1f
        }

        /** Compose pure translation + scale. */
        fun composeTs(out: Mat4, tx: Double, ty: Double, tz: Double, s: Double) {
            setIdentityInternal(out)
            out.m[0] = s.toFloat(); out.m[5] = s.toFloat(); out.m[10] = s.toFloat()
            out.m[12] = tx.toFloat(); out.m[13] = ty.toFloat(); out.m[14] = tz.toFloat()
        }

        /** Compose translation + XYZ Euler rotations (R = Ry * Rx * Rz) + scale. */
        fun composeEuler(
            out: Mat4,
            tx: Double, ty: Double, tz: Double,
            rx: Double, ry: Double, rz: Double,
            sx: Double, sy: Double, sz: Double,
        ) {
            val cx = cos(rx); val sxr = sin(rx)
            val cy = cos(ry); val syr = sin(ry)
            val cz = cos(rz); val szr = sin(rz)
            // R = Ry(y) * Rx(x) * Rz(z)
            val a00 = cy * cz + syr * sxr * szr
            val a01 = -cy * szr + syr * sxr * cz
            val a02 = syr * cx
            val a10 = cx * szr
            val a11 = cx * cz
            val a12 = -sxr
            val a20 = -syr * cz + cy * sxr * szr
            val a21 = syr * szr + cy * sxr * cz
            val a22 = cy * cx
            out.m[0] = (a00 * sx).toFloat(); out.m[1] = (a10 * sx).toFloat(); out.m[2] = (a20 * sx).toFloat(); out.m[3] = 0f
            out.m[4] = (a01 * sy).toFloat(); out.m[5] = (a11 * sy).toFloat(); out.m[6] = (a21 * sy).toFloat(); out.m[7] = 0f
            out.m[8] = (a02 * sz).toFloat(); out.m[9] = (a12 * sz).toFloat(); out.m[10] = (a22 * sz).toFloat(); out.m[11] = 0f
            out.m[12] = tx.toFloat(); out.m[13] = ty.toFloat(); out.m[14] = tz.toFloat(); out.m[15] = 1f
        }

        private fun setIdentityInternal(out: Mat4) {
            out.setIdentity()
        }

        /**
         * out = inverse(a), column-major (the standard 4x4 cofactor inverse). Used by the sky
         * shader to rebuild the view ray per pixel. Returns false if [a] is singular.
         */
        fun invert(out: Mat4, a: Mat4): Boolean {
            val m = a.m
            val inv = FloatArray(16)
            inv[0] = m[5] * m[10] * m[15] - m[5] * m[11] * m[14] - m[9] * m[6] * m[15] +
                m[9] * m[7] * m[14] + m[13] * m[6] * m[11] - m[13] * m[7] * m[10]
            inv[4] = -m[4] * m[10] * m[15] + m[4] * m[11] * m[14] + m[8] * m[6] * m[15] -
                m[8] * m[7] * m[14] - m[12] * m[6] * m[11] + m[12] * m[7] * m[10]
            inv[8] = m[4] * m[9] * m[15] - m[4] * m[11] * m[13] - m[8] * m[5] * m[15] +
                m[8] * m[7] * m[13] + m[12] * m[5] * m[11] - m[12] * m[7] * m[9]
            inv[12] = -m[4] * m[9] * m[14] + m[4] * m[10] * m[13] + m[8] * m[5] * m[14] -
                m[8] * m[6] * m[13] - m[12] * m[5] * m[10] + m[12] * m[6] * m[9]
            inv[1] = -m[1] * m[10] * m[15] + m[1] * m[11] * m[14] + m[9] * m[2] * m[15] -
                m[9] * m[3] * m[14] - m[13] * m[2] * m[11] + m[13] * m[3] * m[10]
            inv[5] = m[0] * m[10] * m[15] - m[0] * m[11] * m[14] - m[8] * m[2] * m[15] +
                m[8] * m[3] * m[14] + m[12] * m[2] * m[11] - m[12] * m[3] * m[10]
            inv[9] = -m[0] * m[9] * m[15] + m[0] * m[11] * m[13] + m[8] * m[1] * m[15] -
                m[8] * m[3] * m[13] - m[12] * m[1] * m[11] + m[12] * m[3] * m[9]
            inv[13] = m[0] * m[9] * m[14] - m[0] * m[10] * m[13] - m[8] * m[1] * m[14] +
                m[8] * m[2] * m[13] + m[12] * m[1] * m[10] - m[12] * m[2] * m[9]
            inv[2] = m[1] * m[6] * m[15] - m[1] * m[7] * m[14] - m[5] * m[2] * m[15] +
                m[5] * m[3] * m[14] + m[13] * m[2] * m[7] - m[13] * m[3] * m[6]
            inv[6] = -m[0] * m[6] * m[15] + m[0] * m[7] * m[14] + m[4] * m[2] * m[15] -
                m[4] * m[3] * m[14] - m[12] * m[2] * m[7] + m[12] * m[3] * m[6]
            inv[10] = m[0] * m[5] * m[15] - m[0] * m[7] * m[13] - m[4] * m[1] * m[15] +
                m[4] * m[3] * m[13] + m[12] * m[1] * m[7] - m[12] * m[3] * m[5]
            inv[14] = -m[0] * m[5] * m[14] + m[0] * m[6] * m[13] + m[4] * m[1] * m[14] -
                m[4] * m[2] * m[13] - m[12] * m[1] * m[6] + m[12] * m[2] * m[5]
            inv[3] = -m[1] * m[6] * m[11] + m[1] * m[7] * m[10] + m[5] * m[2] * m[11] -
                m[5] * m[3] * m[10] - m[9] * m[2] * m[7] + m[9] * m[3] * m[6]
            inv[7] = m[0] * m[6] * m[11] - m[0] * m[7] * m[10] - m[4] * m[2] * m[11] +
                m[4] * m[3] * m[10] + m[8] * m[2] * m[7] - m[8] * m[3] * m[6]
            inv[11] = -m[0] * m[5] * m[11] + m[0] * m[7] * m[9] + m[4] * m[1] * m[11] -
                m[4] * m[3] * m[9] - m[8] * m[1] * m[7] + m[8] * m[3] * m[5]
            inv[15] = m[0] * m[5] * m[10] - m[0] * m[6] * m[9] - m[4] * m[1] * m[10] +
                m[4] * m[2] * m[9] + m[8] * m[1] * m[6] - m[8] * m[2] * m[5]

            var det = m[0] * inv[0] + m[1] * inv[4] + m[2] * inv[8] + m[3] * inv[12]
            if (Math.abs(det) < 1e-12) return false
            det = 1.0f / det
            val om = out.m
            for (i in 0 until 16) om[i] = inv[i] * det
            return true
        }
    }
}

object MathUtils {
    /** THREE.MathUtils.damp equivalent: exponential decay of `current` toward `target`. */
    fun damp(current: Double, target: Double, lambda: Double, dt: Double): Double {
        val k = 1.0 - Math.exp(-lambda * dt)
        return current + (target - current) * k
    }

    fun clamp(v: Double, min: Double, max: Double): Double =
        if (v < min) min else if (v > max) max else v

    fun clamp(v: Float, min: Float, max: Float): Float =
        if (v < min) min else if (v > max) max else v
}
