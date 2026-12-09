package com.terravox.mobcraft.game

import android.opengl.GLES30 as GL
import android.opengl.GLSurfaceView
import android.opengl.GLUtils
import com.terravox.mobcraft.engine.CHUNK_SIZE
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.IntBuffer
import kotlin.math.sqrt

/**
 * OpenGL ES 3.0 renderer: face-culled terrain with vertex AO (baked in vertex colors),
 * translucent water pass, box figures (entities/particles/viewmodel/avatar), target
 * highlight, atmospheric fog and day/night lighting — the native replacement for the
 * prototype's Three.js renderer, with the 3-uploads-per-frame chunk budget preserved.
 */
class GLRenderer(
    private val game: VoxelGame,
    private val surfaceView: GLSurfaceView,
) : GLSurfaceView.Renderer, RenderBridge {

    // ---------------------------------------------------------------- programs

    private var terrainProgram = 0
    private var solidProgram = 0
    private var lineProgram = 0
    private var atlasTexture = 0

    // Terrain uniforms/attribs
    private var tUvp = 0
    private var tUtex = 0
    private var tUfogColor = 0
    private var tUfogRange = 0
    private var tUcamPos = 0
    private var tUlightMul = 0
    private var tUalpha = 0
    private var tApos = 0
    private var tAuv = 0
    private var tAcol = 0

    // Solid uniforms/attribs
    private var sUvp = 0
    private var sUcolor = 0
    private var sUlightMul = 0
    private var sUfogColor = 0
    private var sUfogRange = 0
    private var sUcamPos = 0
    private var sApos = 0
    private var sAnormal = 0

    // Line uniforms/attribs
    private var lUvp = 0
    private var lUcolor = 0
    private var lApos = 0

    // ---------------------------------------------------------------- geometry

    private var cubeVbo = 0
    private var cubeIbo = 0
    private var cubeIndexCount = 0
    private var lineVbo = 0
    private var lineIndexCount = 0

    // Column GL state
    private class SubGl(
        val opaqueVbo: Int,
        val opaqueIbo: Int,
        val opaqueCount: Int,
        val waterVbo: Int,
        val waterIbo: Int,
        val waterCount: Int,
    )

    private class ColumnGl(
        val cx: Int,
        val cz: Int,
        val subs: MutableList<SubGl> = ArrayList(),
    )

    private val columnsGl = HashMap<String, ColumnGl>()
    private val uploadQueue = ArrayList<MeshedColumn>()

    // Frame matrices (preallocated)
    private val projMat = Mat4()
    private val viewMat = Mat4()
    private val vpMat = Mat4()
    private val tmpMat = Mat4()
    private val modelMat = Mat4()
    private val scratchMat = Mat4()
    private val entityMat = Mat4()

    // ---------------------------------------------------------------- shaders

    private fun compileShader(type: Int, src: String): Int {
        val shader = GL.glCreateShader(type)
        GL.glShaderSource(shader, src)
        GL.glCompileShader(shader)
        val status = IntArray(1)
        GL.glGetShaderiv(shader, GL.GL_COMPILE_STATUS, status, 0)
        if (status[0] == 0) {
            val log = GL.glGetShaderInfoLog(shader)
            throw IllegalStateException("Shader compile failed: $log")
        }
        return shader
    }

    private fun linkProgram(vsSrc: String, fsSrc: String): Int {
        val vs = compileShader(GL.GL_VERTEX_SHADER, vsSrc)
        val fs = compileShader(GL.GL_FRAGMENT_SHADER, fsSrc)
        val program = GL.glCreateProgram()
        GL.glAttachShader(program, vs)
        GL.glAttachShader(program, fs)
        GL.glLinkProgram(program)
        val status = IntArray(1)
        GL.glGetProgramiv(program, GL.GL_LINK_STATUS, status, 0)
        if (status[0] == 0) {
            val log = GL.glGetProgramInfoLog(program)
            throw IllegalStateException("Program link failed: $log")
        }
        GL.glDeleteShader(vs)
        GL.glDeleteShader(fs)
        return program
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        val terrainVs = """
            uniform mat4 uMvp;
            uniform vec3 uCamPos;
            uniform vec2 uFogRange;
            attribute vec3 aPos;
            attribute vec2 aUv;
            attribute vec3 aCol;
            varying vec2 vUv;
            varying vec3 vCol;
            varying float vFog;
            void main() {
                gl_Position = uMvp * vec4(aPos, 1.0);
                vUv = aUv;
                vCol = aCol;
                float d = distance(aPos, uCamPos);
                vFog = clamp((d - uFogRange.x) / max(0.001, uFogRange.y - uFogRange.x), 0.0, 1.0);
            }
        """.trimIndent()

        val terrainFs = """
            precision mediump float;
            uniform sampler2D uTex;
            uniform vec3 uFogColor;
            uniform vec3 uLightMul;
            uniform float uAlpha;
            varying vec2 vUv;
            varying vec3 vCol;
            varying float vFog;
            void main() {
                vec4 tex = texture2D(uTex, vUv);
                if (tex.a < 0.02) discard;
                vec3 c = tex.rgb * vCol * uLightMul;
                gl_FragColor = vec4(mix(c, uFogColor, vFog), tex.a * uAlpha);
            }
        """.trimIndent()

        val solidVs = """
            uniform mat4 uMvp;
            uniform vec3 uCamPos;
            uniform vec2 uFogRange;
            attribute vec3 aPos;
            attribute vec3 aNormal;
            varying vec3 vNormal;
            varying float vFog;
            void main() {
                gl_Position = uMvp * vec4(aPos, 1.0);
                vNormal = aNormal;
                float d = distance(aPos, uCamPos);
                vFog = clamp((d - uFogRange.x) / max(0.001, uFogRange.y - uFogRange.x), 0.0, 1.0);
            }
        """.trimIndent()

        val solidFs = """
            precision mediump float;
            uniform vec3 uColor;
            uniform vec3 uLightMul;
            uniform vec3 uFogColor;
            varying vec3 vNormal;
            varying float vFog;
            void main() {
                vec3 n = normalize(vNormal);
                float shade = 0.74;
                if (n.y > 0.5) shade = 1.0;
                else if (n.y < -0.5) shade = 0.58;
                else if (n.x > 0.5) shade = 0.86;
                else if (n.x < -0.5) shade = 0.80;
                else if (n.z > 0.5) shade = 0.92;
                vec3 c = uColor * shade * uLightMul;
                gl_FragColor = vec4(mix(c, uFogColor, vFog), 1.0);
            }
        """.trimIndent()

        val lineVs = """
            uniform mat4 uMvp;
            attribute vec3 aPos;
            void main() { gl_Position = uMvp * vec4(aPos, 1.0); }
        """.trimIndent()

        val lineFs = """
            precision mediump float;
            uniform vec4 uColor;
            void main() { gl_FragColor = uColor; }
        """.trimIndent()

        terrainProgram = linkProgram(terrainVs, terrainFs)
        solidProgram = linkProgram(solidVs, solidFs)
        lineProgram = linkProgram(lineVs, lineFs)

        tUvp = GL.glGetUniformLocation(terrainProgram, "uMvp")
        tUtex = GL.glGetUniformLocation(terrainProgram, "uTex")
        tUfogColor = GL.glGetUniformLocation(terrainProgram, "uFogColor")
        tUfogRange = GL.glGetUniformLocation(terrainProgram, "uFogRange")
        tUcamPos = GL.glGetUniformLocation(terrainProgram, "uCamPos")
        tUlightMul = GL.glGetUniformLocation(terrainProgram, "uLightMul")
        tUalpha = GL.glGetUniformLocation(terrainProgram, "uAlpha")
        tApos = GL.glGetAttribLocation(terrainProgram, "aPos")
        tAuv = GL.glGetAttribLocation(terrainProgram, "aUv")
        tAcol = GL.glGetAttribLocation(terrainProgram, "aCol")

        sUvp = GL.glGetUniformLocation(solidProgram, "uMvp")
        sUcolor = GL.glGetUniformLocation(solidProgram, "uColor")
        sUlightMul = GL.glGetUniformLocation(solidProgram, "uLightMul")
        sUfogColor = GL.glGetUniformLocation(solidProgram, "uFogColor")
        sUfogRange = GL.glGetUniformLocation(solidProgram, "uFogRange")
        sUcamPos = GL.glGetUniformLocation(solidProgram, "uCamPos")
        sApos = GL.glGetAttribLocation(solidProgram, "aPos")
        sAnormal = GL.glGetAttribLocation(solidProgram, "aNormal")

        lUvp = GL.glGetUniformLocation(lineProgram, "uMvp")
        lUcolor = GL.glGetUniformLocation(lineProgram, "uColor")
        lApos = GL.glGetAttribLocation(lineProgram, "aPos")

        createStaticGeometry()
        createAtlasTexture()

        GL.glEnable(GL.GL_DEPTH_TEST)
        GL.glEnable(GL.GL_CULL_FACE)
        GL.glCullFace(GL.GL_BACK)
        GL.glEnable(GL.GL_BLEND)
        GL.glBlendFunc(GL.GL_SRC_ALPHA, GL.GL_ONE_MINUS_SRC_ALPHA)
        GL.glClearColor(0.53f, 0.78f, 0.96f, 1f)
    }

    private fun createStaticGeometry() {
        // Unit cube, 24 verts (pos 3 + normal 3), face shades baked into normals usage
        val faces = arrayOf(
            // normal, then 4 corners
            arrayOf(floatArrayOf(0f, 1f, 0f), floatArrayOf(-0.5f, 0.5f, -0.5f), floatArrayOf(-0.5f, 0.5f, 0.5f), floatArrayOf(0.5f, 0.5f, 0.5f), floatArrayOf(0.5f, 0.5f, -0.5f)), // top
            arrayOf(floatArrayOf(0f, -1f, 0f), floatArrayOf(-0.5f, -0.5f, 0.5f), floatArrayOf(-0.5f, -0.5f, -0.5f), floatArrayOf(0.5f, -0.5f, -0.5f), floatArrayOf(0.5f, -0.5f, 0.5f)), // bottom
            arrayOf(floatArrayOf(1f, 0f, 0f), floatArrayOf(0.5f, -0.5f, 0.5f), floatArrayOf(0.5f, -0.5f, -0.5f), floatArrayOf(0.5f, 0.5f, -0.5f), floatArrayOf(0.5f, 0.5f, 0.5f)), // +x
            arrayOf(floatArrayOf(-1f, 0f, 0f), floatArrayOf(-0.5f, -0.5f, -0.5f), floatArrayOf(-0.5f, -0.5f, 0.5f), floatArrayOf(-0.5f, 0.5f, 0.5f), floatArrayOf(-0.5f, 0.5f, -0.5f)), // -x
            arrayOf(floatArrayOf(0f, 0f, 1f), floatArrayOf(-0.5f, -0.5f, 0.5f), floatArrayOf(0.5f, -0.5f, 0.5f), floatArrayOf(0.5f, 0.5f, 0.5f), floatArrayOf(-0.5f, 0.5f, 0.5f)), // +z
            arrayOf(floatArrayOf(0f, 0f, -1f), floatArrayOf(0.5f, -0.5f, -0.5f), floatArrayOf(-0.5f, -0.5f, -0.5f), floatArrayOf(-0.5f, 0.5f, -0.5f), floatArrayOf(0.5f, 0.5f, -0.5f)), // -z
        )
        val verts = FloatArray(24 * 6)
        val indices = IntArray(36)
        var vi = 0
        var ii = 0
        for (f in faces) {
            val n = f[0]
            val base = vi / 6
            for (c in 1..4) {
                val p = f[c]
                verts[vi++] = p[0]; verts[vi++] = p[1]; verts[vi++] = p[2]
                verts[vi++] = n[0]; verts[vi++] = n[1]; verts[vi++] = n[2]
            }
            indices[ii++] = base; indices[ii++] = base + 1; indices[ii++] = base + 2
            indices[ii++] = base; indices[ii++] = base + 2; indices[ii++] = base + 3
        }
        cubeIndexCount = 36

        val vbo = IntArray(1)
        GL.glGenBuffers(1, vbo, 0)
        cubeVbo = vbo[0]
        GL.glBindBuffer(GL.GL_ARRAY_BUFFER, cubeVbo)
        GL.glBufferData(GL.GL_ARRAY_BUFFER, verts.size * 4, floatBuffer(verts), GL.GL_STATIC_DRAW)
        val ibo = IntArray(1)
        GL.glGenBuffers(1, ibo, 0)
        cubeIbo = ibo[0]
        GL.glBindBuffer(GL.GL_ELEMENT_ARRAY_BUFFER, cubeIbo)
        GL.glBufferData(GL.GL_ELEMENT_ARRAY_BUFFER, indices.size * 4, intBuffer(indices), GL.GL_STATIC_DRAW)

        // Line cube (12 edges)
        val lo = -0.5f
        val hi = 0.5f
        val corners = arrayOf(
            floatArrayOf(lo, lo, lo), floatArrayOf(hi, lo, lo), floatArrayOf(hi, lo, hi), floatArrayOf(lo, lo, hi),
            floatArrayOf(lo, hi, lo), floatArrayOf(hi, hi, lo), floatArrayOf(hi, hi, hi), floatArrayOf(lo, hi, hi),
        )
        val edges = arrayOf(
            0, 1, 1, 2, 2, 3, 3, 0,
            4, 5, 5, 6, 6, 7, 7, 4,
            0, 4, 1, 5, 2, 6, 3, 7,
        )
        val lineVerts = FloatArray(8 * 3)
        for (i in 0 until 8) {
            lineVerts[i * 3] = corners[i][0]
            lineVerts[i * 3 + 1] = corners[i][1]
            lineVerts[i * 3 + 2] = corners[i][2]
        }
        lineIndexCount = edges.size
        val lvbo = IntArray(1)
        GL.glGenBuffers(1, lvbo, 0)
        lineVbo = lvbo[0]
        GL.glBindBuffer(GL.GL_ARRAY_BUFFER, lineVbo)
        GL.glBufferData(GL.GL_ARRAY_BUFFER, lineVerts.size * 4, floatBuffer(lineVerts), GL.GL_STATIC_DRAW)
        val libo = IntArray(1)
        GL.glGenBuffers(1, libo, 0)
        GL.glBindBuffer(GL.GL_ELEMENT_ARRAY_BUFFER, libo[0])
        GL.glBufferData(GL.GL_ELEMENT_ARRAY_BUFFER, edges.size * 4, intBuffer(edges), GL.GL_STATIC_DRAW)
        GL.glBindBuffer(GL.GL_ELEMENT_ARRAY_BUFFER, 0)

        GL.glBindBuffer(GL.GL_ARRAY_BUFFER, 0)
    }

    private fun floatBuffer(arr: FloatArray): FloatBuffer =
        ByteBuffer.allocateDirect(arr.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply {
            put(arr); position(0)
        }

    private fun intBuffer(arr: IntArray): IntBuffer =
        ByteBuffer.allocateDirect(arr.size * 4).order(ByteOrder.nativeOrder()).asIntBuffer().apply {
            put(arr); position(0)
        }

    private fun createAtlasTexture() {
        val tex = IntArray(1)
        GL.glGenTextures(1, tex, 0)
        atlasTexture = tex[0]
        GL.glBindTexture(GL.GL_TEXTURE_2D, atlasTexture)
        GL.glTexParameteri(GL.GL_TEXTURE_2D, GL.GL_TEXTURE_MIN_FILTER, GL.GL_NEAREST)
        GL.glTexParameteri(GL.GL_TEXTURE_2D, GL.GL_TEXTURE_MAG_FILTER, GL.GL_NEAREST)
        GL.glTexParameteri(GL.GL_TEXTURE_2D, GL.GL_TEXTURE_WRAP_S, GL.GL_CLAMP_TO_EDGE)
        GL.glTexParameteri(GL.GL_TEXTURE_2D, GL.GL_TEXTURE_WRAP_T, GL.GL_CLAMP_TO_EDGE)
        GLUtils.texImage2D(GL.GL_TEXTURE_2D, 0, Atlas.getBitmap(), 0)
        GL.glBindTexture(GL.GL_TEXTURE_2D, 0)
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        GL.glViewport(0, 0, width, height)
        if (height > 0) {
            game.camAspect = width.toDouble() / height.toDouble()
        }
    }

    // -------------------------------------------------------------- mesh mgmt

    override fun enqueueMesh(column: MeshedColumn) {
        uploadQueue.add(column)
    }

    override fun removeColumn(cx: Int, cz: Int) {
        val key = "${cx},${cz}"
        val col = columnsGl.remove(key) ?: return
        for (sub in col.subs) {
            if (sub.opaqueVbo != 0) {
                GL.glDeleteBuffers(1, intArrayOf(sub.opaqueVbo), 0)
                GL.glDeleteBuffers(1, intArrayOf(sub.opaqueIbo), 0)
            }
            if (sub.waterVbo != 0) {
                GL.glDeleteBuffers(1, intArrayOf(sub.waterVbo), 0)
                GL.glDeleteBuffers(1, intArrayOf(sub.waterIbo), 0)
            }
        }
    }

    private fun flushUploadQueue() {
        val budget = 3
        var uploaded = 0
        while (uploaded < budget && uploadQueue.isNotEmpty()) {
            val data = uploadQueue.removeAt(0)
            val key = "${data.cx},${data.cz}"
            removeColumn(data.cx, data.cz)
            val colGl = ColumnGl(data.cx, data.cz)
            for (sub in data.meshes) {
                var opaqueVbo = 0
                var opaqueIbo = 0
                var opaqueCount = 0
                if (sub.opaqueIndices.isNotEmpty()) {
                    val interleaved = interleave(sub.opaquePositions, sub.opaqueUvs, sub.opaqueColors)
                    val ids = IntArray(2)
                    GL.glGenBuffers(2, ids, 0)
                    opaqueVbo = ids[0]
                    opaqueIbo = ids[1]
                    GL.glBindBuffer(GL.GL_ARRAY_BUFFER, opaqueVbo)
                    GL.glBufferData(GL.GL_ARRAY_BUFFER, interleaved.size * 4, floatBuffer(interleaved), GL.GL_STATIC_DRAW)
                    GL.glBindBuffer(GL.GL_ELEMENT_ARRAY_BUFFER, opaqueIbo)
                    GL.glBufferData(GL.GL_ELEMENT_ARRAY_BUFFER, sub.opaqueIndices.size * 4, intBuffer(sub.opaqueIndices), GL.GL_STATIC_DRAW)
                    opaqueCount = sub.opaqueIndices.size
                }
                var waterVbo = 0
                var waterIbo = 0
                var waterCount = 0
                if (sub.waterIndices.isNotEmpty()) {
                    val interleaved = interleave(sub.waterPositions, sub.waterUvs, sub.waterColors)
                    val ids = IntArray(2)
                    GL.glGenBuffers(2, ids, 0)
                    waterVbo = ids[0]
                    waterIbo = ids[1]
                    GL.glBindBuffer(GL.GL_ARRAY_BUFFER, waterVbo)
                    GL.glBufferData(GL.GL_ARRAY_BUFFER, interleaved.size * 4, floatBuffer(interleaved), GL.GL_STATIC_DRAW)
                    GL.glBindBuffer(GL.GL_ELEMENT_ARRAY_BUFFER, waterIbo)
                    GL.glBufferData(GL.GL_ELEMENT_ARRAY_BUFFER, sub.waterIndices.size * 4, intBuffer(sub.waterIndices), GL.GL_STATIC_DRAW)
                    waterCount = sub.waterIndices.size
                }
                if (opaqueCount > 0 || waterCount > 0) {
                    colGl.subs.add(SubGl(opaqueVbo, opaqueIbo, opaqueCount, waterVbo, waterIbo, waterCount))
                }
            }
            GL.glBindBuffer(GL.GL_ARRAY_BUFFER, 0)
            GL.glBindBuffer(GL.GL_ELEMENT_ARRAY_BUFFER, 0)
            columnsGl[key] = colGl
            uploaded++
        }
    }

    private fun interleave(pos: FloatArray, uv: FloatArray, col: FloatArray): FloatArray {
        val vertCount = pos.size / 3
        val out = FloatArray(vertCount * 8)
        for (v in 0 until vertCount) {
            out[v * 8] = pos[v * 3]
            out[v * 8 + 1] = pos[v * 3 + 1]
            out[v * 8 + 2] = pos[v * 3 + 2]
            out[v * 8 + 3] = uv[v * 2]
            out[v * 8 + 4] = uv[v * 2 + 1]
            out[v * 8 + 5] = col[v * 3]
            out[v * 8 + 6] = col[v * 3 + 1]
            out[v * 8 + 7] = col[v * 3 + 2]
        }
        return out
    }

    // ------------------------------------------------------------------ frame

    override fun onDrawFrame(gl: GL10?) {
        val now = System.nanoTime()
        game.tick(now)
        flushUploadQueue()

        GL.glClearColor(game.skyR, game.skyG, game.skyB, 1f)
        GL.glClear(GL.GL_COLOR_BUFFER_BIT or GL.GL_DEPTH_BUFFER_BIT)

        // Camera matrices
        val fovRad = Math.toRadians(game.getFov())
        projMat.setPerspective(fovRad, game.camAspect, 0.1, 240.0)
        viewMat.setLookAt(
            game.camX, game.camY, game.camZ,
            game.camTargetX, game.camTargetY, game.camTargetZ,
            0.0, 1.0, 0.0,
        )
        Mat4.multiply(vpMat, projMat, viewMat)

        // ---- Opaque terrain pass
        GL.glUseProgram(terrainProgram)
        GL.glActiveTexture(GL.GL_TEXTURE0)
        GL.glBindTexture(GL.GL_TEXTURE_2D, atlasTexture)
        GL.glUniform1i(tUtex, 0)
        GL.glUniform3f(tUfogColor, game.fogR, game.fogG, game.fogB)
        GL.glUniform2f(tUfogRange, game.fogNear, game.fogFar)
        GL.glUniform3f(tUcamPos, game.camX.toFloat(), game.camY.toFloat(), game.camZ.toFloat())
        GL.glUniform3f(tUlightMul, game.lightMul, game.lightMul, game.lightMul)
        GL.glUniform1f(tUalpha, 1f)
        GL.glDepthMask(true)
        GL.glDisable(GL.GL_BLEND)

        val cullLimit = game.fogFar + 28.0
        for ((key, col) in columnsGl) {
            val colCenterX = col.cx * CHUNK_SIZE + 8.0
            val colCenterZ = col.cz * CHUNK_SIZE + 8.0
            val dx = colCenterX - game.camX
            val dz = colCenterZ - game.camZ
            val distSq = dx * dx + dz * dz
            if (distSq > cullLimit * cullLimit) continue

            val dist = sqrt(distSq)
            if (dist > game.fogFar * 1.35) continue

            Mat4.composeTs(tmpMat, col.cx * CHUNK_SIZE.toDouble(), 0.0, col.cz * CHUNK_SIZE.toDouble(), 1.0)
            Mat4.multiply(modelMat, vpMat, tmpMat)
            GL.glUniformMatrix4fv(tUvp, 1, false, modelMat.m, 0)

            for (sub in col.subs) {
                if (sub.opaqueCount > 0) {
                    drawTerrainBuffers(sub.opaqueVbo, sub.opaqueIbo, sub.opaqueCount)
                }
            }
        }

        // ---- Entities pass
        GL.glUseProgram(solidProgram)
        GL.glUniformMatrix4fv(sUvp, 1, false, vpMat.m, 0)
        GL.glUniform3f(sUfogColor, game.fogR, game.fogG, game.fogB)
        GL.glUniform2f(sUfogRange, game.fogNear, game.fogFar)
        GL.glUniform3f(sUcamPos, game.camX.toFloat(), game.camY.toFloat(), game.camZ.toFloat())
        GL.glUniform3f(sUlightMul, game.lightMul, game.lightMul, game.lightMul)
        GL.glBindBuffer(GL.GL_ARRAY_BUFFER, cubeVbo)
        GL.glBindBuffer(GL.GL_ELEMENT_ARRAY_BUFFER, cubeIbo)
        GL.glEnableVertexAttribArray(sApos)
        GL.glEnableVertexAttribArray(sAnormal)
        GL.glVertexAttribPointer(sApos, 3, GL.GL_FLOAT, false, 24, 0)
        GL.glVertexAttribPointer(sAnormal, 3, GL.GL_FLOAT, false, 24, 12)

        val figures = ArrayList<BoxFigure>(16)
        game.worldFigures(figures)
        for (fig in figures) {
            if (!fig.visible) continue
            Mat4.composeTrs(entityMat, fig.rootX, fig.rootY, fig.rootZ, fig.rootRY, fig.rootRX, 1.0, 1.0, 1.0)
            drawFigure(fig, entityMat)
        }

        // Break particles (scaled shaded cubes)
        for (p in game.particleList) {
            if (!p.active) continue
            val s = Math.min(1.0, p.life * 2.4) * 0.16
            Mat4.composeTs(modelMat, p.x, p.y, p.z, s)
            Mat4.multiply(tmpMat, vpMat, modelMat)
            GL.glUniformMatrix4fv(sUvp, 1, false, tmpMat.m, 0)
            val r = ((p.color shr 16) and 255) / 255f
            val g = ((p.color shr 8) and 255) / 255f
            val b = (p.color and 255) / 255f
            GL.glUniform3f(sUcolor, r, g, b)
            GL.glDrawElements(GL.GL_TRIANGLES, cubeIndexCount, GL.GL_UNSIGNED_INT, 0)
        }

        GL.glDisableVertexAttribArray(sApos)
        GL.glDisableVertexAttribArray(sAnormal)

        // ---- Target highlight (wireframe cube)
        if (game.highlightVisible) {
            GL.glUseProgram(lineProgram)
            Mat4.composeTs(modelMat, game.highlightX, game.highlightY, game.highlightZ, 1.004)
            Mat4.multiply(tmpMat, vpMat, modelMat)
            GL.glUniformMatrix4fv(lUvp, 1, false, tmpMat.m, 0)
            GL.glUniform4f(lUcolor, 1f, 1f, 1f, 0.85f)
            GL.glBindBuffer(GL.GL_ARRAY_BUFFER, lineVbo)
            GL.glEnableVertexAttribArray(lApos)
            GL.glVertexAttribPointer(lApos, 3, GL.GL_FLOAT, false, 12, 0)
            GL.glDrawArrays(GL.GL_LINES, 0, 24)
            GL.glDisableVertexAttribArray(lApos)
        }

        // ---- Water pass (translucent, depth-write off)
        GL.glUseProgram(terrainProgram)
        GL.glActiveTexture(GL.GL_TEXTURE0)
        GL.glBindTexture(GL.GL_TEXTURE_2D, atlasTexture)
        GL.glUniform1i(tUtex, 0)
        GL.glUniform3f(tUfogColor, game.fogR, game.fogG, game.fogB)
        GL.glUniform2f(tUfogRange, game.fogNear, game.fogFar)
        GL.glUniform3f(tUcamPos, game.camX.toFloat(), game.camY.toFloat(), game.camZ.toFloat())
        GL.glUniform3f(tUlightMul, game.lightMul, game.lightMul, game.lightMul)
        GL.glUniform1f(tUalpha, 0.76f)
        GL.glEnable(GL.GL_BLEND)
        GL.glDepthMask(false)
        for ((_, col) in columnsGl) {
            val colCenterX = col.cx * CHUNK_SIZE + 8.0
            val colCenterZ = col.cz * CHUNK_SIZE + 8.0
            val dx = colCenterX - game.camX
            val dz = colCenterZ - game.camZ
            val distSq = dx * dx + dz * dz
            if (distSq > cullLimit * cullLimit) continue

            Mat4.composeTs(tmpMat, col.cx * CHUNK_SIZE.toDouble(), 0.0, col.cz * CHUNK_SIZE.toDouble(), 1.0)
            Mat4.multiply(modelMat, vpMat, tmpMat)
            GL.glUniformMatrix4fv(tUvp, 1, false, modelMat.m, 0)
            for (sub in col.subs) {
                if (sub.waterCount > 0) {
                    drawTerrainBuffers(sub.waterVbo, sub.waterIbo, sub.waterCount)
                }
            }
        }
        GL.glDepthMask(true)
        GL.glDisable(GL.GL_BLEND)

        // ---- First-person viewmodel (own depth range so it never clips into walls)
        val vm = game.viewModel()
        if (vm.visible) {
            GL.glClear(GL.GL_DEPTH_BUFFER_BIT)
            GL.glUseProgram(solidProgram)
            GL.glUniformMatrix4fv(sUvp, 1, false, projMat.m, 0)
            GL.glUniform3f(sUfogColor, game.fogR, game.fogG, game.fogB)
            GL.glUniform2f(sUfogRange, 9000f, 9500f)
            GL.glUniform3f(sUcamPos, 0f, 0f, 0f)
            GL.glUniform3f(sUlightMul, game.lightMul, game.lightMul, game.lightMul)
            GL.glBindBuffer(GL.GL_ARRAY_BUFFER, cubeVbo)
            GL.glBindBuffer(GL.GL_ELEMENT_ARRAY_BUFFER, cubeIbo)
            GL.glEnableVertexAttribArray(sApos)
            GL.glEnableVertexAttribArray(sAnormal)
            GL.glVertexAttribPointer(sApos, 3, GL.GL_FLOAT, false, 24, 0)
            GL.glVertexAttribPointer(sAnormal, 3, GL.GL_FLOAT, false, 24, 12)
            // Root pose is camera-relative: view = identity
            Mat4.composeEuler(
                entityMat,
                vm.rootX, vm.rootY, vm.rootZ,
                vm.rootRX, vm.rootRY, vm.rootRZ,
                1.0, 1.0, 1.0,
            )
            drawFigure(vm, entityMat)
            GL.glDisableVertexAttribArray(sApos)
            GL.glDisableVertexAttribArray(sAnormal)
        }
    }

    private fun drawTerrainBuffers(vbo: Int, ibo: Int, indexCount: Int) {
        GL.glBindBuffer(GL.GL_ARRAY_BUFFER, vbo)
        GL.glBindBuffer(GL.GL_ELEMENT_ARRAY_BUFFER, ibo)
        GL.glEnableVertexAttribArray(tApos)
        GL.glEnableVertexAttribArray(tAuv)
        GL.glEnableVertexAttribArray(tAcol)
        GL.glVertexAttribPointer(tApos, 3, GL.GL_FLOAT, false, 32, 0)
        GL.glVertexAttribPointer(tAuv, 2, GL.GL_FLOAT, false, 32, 12)
        GL.glVertexAttribPointer(tAcol, 3, GL.GL_FLOAT, false, 32, 20)
        GL.glDrawElements(GL.GL_TRIANGLES, indexCount, GL.GL_UNSIGNED_INT, 0)
        GL.glDisableVertexAttribArray(tApos)
        GL.glDisableVertexAttribArray(tAuv)
        GL.glDisableVertexAttribArray(tAcol)
    }

    private fun drawFigure(fig: BoxFigure, entityMat: Mat4) {
        for (part in fig.parts) {
            if (!part.visible) continue
            Figures.computePartMatrix(modelMat, entityMat, fig, part, scratchMat)
            Mat4.multiply(tmpMat, vpMat, modelMat)
            GL.glUniformMatrix4fv(sUvp, 1, false, tmpMat.m, 0)
            val r = ((part.color shr 16) and 255) / 255f
            val g = ((part.color shr 8) and 255) / 255f
            val b = (part.color and 255) / 255f
            GL.glUniform3f(sUcolor, r, g, b)
            GL.glDrawElements(GL.GL_TRIANGLES, cubeIndexCount, GL.GL_UNSIGNED_INT, 0)
        }
    }
}
