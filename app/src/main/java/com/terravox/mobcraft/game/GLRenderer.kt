package com.terravox.mobcraft.game

import android.opengl.GLES30 as GL
import android.opengl.GLSurfaceView
import android.opengl.GLUtils
import com.terravox.mobcraft.engine.CHUNK_SIZE
import com.terravox.mobcraft.engine.MeshedColumn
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
    private var tUuvOffset = 0
    private var tUexposure = 0
    private var tUcontrast = 0
    private var tUsaturation = 0
    private var tUwarmth = 0
    private var tUfilmic = 0
    private var tUvignette = 0
    private var tUdither = 0
    private var tUresolution = 0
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
    private var sUexposure = 0
    private var sUcontrast = 0
    private var sUsaturation = 0
    private var sUwarmth = 0
    private var sUfilmic = 0
    private var sUvignette = 0
    private var sUdither = 0
    private var sUresolution = 0
    private var sApos = 0
    private var sAnormal = 0

    // Line uniforms/attribs
    private var lUvp = 0
    private var lUcolor = 0
    private var lUpointSize = 0
    private var lApos = 0

    // Sky gradient program: a fullscreen pass that rebuilds the view ray per pixel
    private var skyProgram = 0
    private var kUinvVp = 0
    private var kUcamPos = 0
    private var kUzenith = 0
    private var kUhorizon = 0
    private var kApos = 0
    private var skyQuadVbo = 0
    private var surfaceW = 1
    private var surfaceH = 1
    private val invVpMat = Mat4()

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
            uniform vec2 uFogRange;
            uniform vec2 uUvOffset;
            attribute vec3 aPos;
            attribute vec2 aUv;
            attribute vec3 aCol;
            varying vec2 vUv;
            varying vec3 vCol;
            varying float vFog;
            void main() {
                // aPos is chunk-local, so fog distance must come from the projected vertex,
                // not from aPos vs. the world-space camera position.
                vec4 clip = uMvp * vec4(aPos, 1.0);
                gl_Position = clip;
                vUv = aUv + uUvOffset;
                vCol = aCol;
                float d = max(0.0, clip.w); // view-space depth (clip.w = -viewZ here)
                vFog = clamp((d - uFogRange.x) / max(0.001, uFogRange.y - uFogRange.x), 0.0, 1.0);
            }
        """.trimIndent()

        val terrainFs = """
            precision mediump float;
            uniform sampler2D uTex;
            uniform vec3 uFogColor;
            uniform vec3 uLightMul;
            uniform float uAlpha;
            // Shader-pack colour grading (exposure, contrast, saturation, warm/cool balance)
            uniform float uExposure;
            uniform float uContrast;
            uniform float uSaturation;
            uniform float uWarmth;
            uniform float uFilmic;
            uniform float uVignette;
            uniform float uDither;
            uniform vec2 uResolution;
            varying vec2 vUv;
            varying vec3 vCol;
            varying float vFog;
            vec3 grade(vec3 c) {
                c *= uExposure;
                float l = dot(c, vec3(0.299, 0.587, 0.114));
                c = mix(vec3(l), c, uSaturation);
                c = clamp((c - 0.5) * uContrast + 0.5, 0.0, 1.5);
                c.r *= 1.0 + uWarmth * 0.12;
                c.g *= 1.0 + uWarmth * 0.02;
                c.b *= 1.0 - uWarmth * 0.12;
                return c;
            }
            vec3 filmic(vec3 x) {
                return clamp((x * (2.51 * x + 0.03)) / (x * (2.43 * x + 0.59) + 0.14), 0.0, 1.0);
            }
            void main() {
                vec4 tex = texture2D(uTex, vUv);
                if (tex.a < 0.02) discard;
                vec3 c = grade(tex.rgb * vCol * uLightMul);
                c = mix(c, filmic(c), uFilmic);
                if (uVignette > 0.001) {
                    vec2 q = gl_FragCoord.xy / uResolution - 0.5;
                    c *= 1.0 - uVignette * dot(q, q) * 1.6;
                }
                float dith = (fract(sin(dot(gl_FragCoord.xy, vec2(12.9898, 78.233))) * 43758.5453) - 0.5) * uDither;
                c += dith;
                gl_FragColor = vec4(mix(c, uFogColor, vFog), tex.a * uAlpha);
            }
        """.trimIndent()

        val solidVs = """
            uniform mat4 uMvp;
            uniform vec2 uFogRange;
            attribute vec3 aPos;
            attribute vec3 aNormal;
            varying vec3 vNormal;
            varying float vFog;
            void main() {
                vec4 clip = uMvp * vec4(aPos, 1.0);
                gl_Position = clip;
                vNormal = aNormal;
                float d = max(0.0, clip.w);
                vFog = clamp((d - uFogRange.x) / max(0.001, uFogRange.y - uFogRange.x), 0.0, 1.0);
            }
        """.trimIndent()

        val solidFs = """
            precision mediump float;
            uniform vec3 uColor;
            uniform vec3 uLightMul;
            uniform vec3 uFogColor;
            uniform float uExposure;
            uniform float uContrast;
            uniform float uSaturation;
            uniform float uWarmth;
            uniform float uFilmic;
            uniform float uVignette;
            uniform float uDither;
            uniform vec2 uResolution;
            varying vec3 vNormal;
            varying float vFog;
            vec3 grade(vec3 c) {
                c *= uExposure;
                float l = dot(c, vec3(0.299, 0.587, 0.114));
                c = mix(vec3(l), c, uSaturation);
                c = clamp((c - 0.5) * uContrast + 0.5, 0.0, 1.5);
                c.r *= 1.0 + uWarmth * 0.12;
                c.g *= 1.0 + uWarmth * 0.02;
                c.b *= 1.0 - uWarmth * 0.12;
                return c;
            }
            vec3 filmic(vec3 x) {
                return clamp((x * (2.51 * x + 0.03)) / (x * (2.43 * x + 0.59) + 0.14), 0.0, 1.0);
            }
            void main() {
                vec3 n = normalize(vNormal);
                float shade = 0.74;
                if (n.y > 0.5) shade = 1.0;
                else if (n.y < -0.5) shade = 0.58;
                else if (n.x > 0.5) shade = 0.86;
                else if (n.x < -0.5) shade = 0.80;
                else if (n.z > 0.5) shade = 0.92;
                vec3 c = grade(uColor * shade * uLightMul);
                c = mix(c, filmic(c), uFilmic);
                if (uVignette > 0.001) {
                    vec2 q = gl_FragCoord.xy / uResolution - 0.5;
                    c *= 1.0 - uVignette * dot(q, q) * 1.6;
                }
                float dith = (fract(sin(dot(gl_FragCoord.xy, vec2(12.9898, 78.233))) * 43758.5453) - 0.5) * uDither;
                c += dith;
                gl_FragColor = vec4(mix(c, uFogColor, vFog), 1.0);
            }
        """.trimIndent()

        val lineVs = """
            uniform mat4 uMvp;
            uniform float uPointSize;
            attribute vec3 aPos;
            void main() {
                gl_Position = uMvp * vec4(aPos, 1.0);
                gl_PointSize = uPointSize;
            }
        """.trimIndent()

        val lineFs = """
            precision mediump float;
            uniform vec4 uColor;
            void main() { gl_FragColor = uColor; }
        """.trimIndent()

        val skyVs = """
            attribute vec2 aPos;
            varying vec2 vNdc;
            void main() {
                vNdc = aPos;
                gl_Position = vec4(aPos, 0.999, 1.0);
            }
        """.trimIndent()

        // Sky gradient: rebuilds the view direction from the inverse view-projection, so the
        // sky is a real zenith-to-horizon gradient instead of one flat clear colour.
        val skyFs = """
            precision mediump float;
            uniform mat4 uInvVp;
            uniform vec3 uCamPos;
            uniform vec3 uZenith;
            uniform vec3 uHorizon;
            varying vec2 vNdc;
            void main() {
                vec4 farPoint = uInvVp * vec4(vNdc, 1.0, 1.0);
                vec3 dir = normalize(farPoint.xyz / farPoint.w - uCamPos);
                float up = clamp(dir.y, 0.0, 1.0);
                float t = pow(up, 0.6);
                vec3 c = mix(uHorizon, uZenith, t);
                // Soft haze band right at the horizon
                c = mix(c, uHorizon * 1.06, (1.0 - up) * 0.35);
                gl_FragColor = vec4(c, 1.0);
            }
        """.trimIndent()

        terrainProgram = linkProgram(terrainVs, terrainFs)
        solidProgram = linkProgram(solidVs, solidFs)
        lineProgram = linkProgram(lineVs, lineFs)
        skyProgram = linkProgram(skyVs, skyFs)
        run {
            // Fullscreen triangle pair in clip space
            val quad = floatArrayOf(
                -1f, -1f, 3f, -1f, -1f, 3f,
            )
            val ids = IntArray(1)
            GL.glGenBuffers(1, ids, 0)
            skyQuadVbo = ids[0]
            GL.glBindBuffer(GL.GL_ARRAY_BUFFER, skyQuadVbo)
            GL.glBufferData(GL.GL_ARRAY_BUFFER, quad.size * 4, floatBuffer(quad), GL.GL_STATIC_DRAW)
        }
        kUinvVp = GL.glGetUniformLocation(skyProgram, "uInvVp")
        kUcamPos = GL.glGetUniformLocation(skyProgram, "uCamPos")
        kUzenith = GL.glGetUniformLocation(skyProgram, "uZenith")
        kUhorizon = GL.glGetUniformLocation(skyProgram, "uHorizon")
        kApos = GL.glGetAttribLocation(skyProgram, "aPos")

        tUvp = GL.glGetUniformLocation(terrainProgram, "uMvp")
        tUtex = GL.glGetUniformLocation(terrainProgram, "uTex")
        tUfogColor = GL.glGetUniformLocation(terrainProgram, "uFogColor")
        tUfogRange = GL.glGetUniformLocation(terrainProgram, "uFogRange")
        tUcamPos = GL.glGetUniformLocation(terrainProgram, "uCamPos")
        tUlightMul = GL.glGetUniformLocation(terrainProgram, "uLightMul")
        tUalpha = GL.glGetUniformLocation(terrainProgram, "uAlpha")
        tUuvOffset = GL.glGetUniformLocation(terrainProgram, "uUvOffset")
        tUexposure = GL.glGetUniformLocation(terrainProgram, "uExposure")
        tUcontrast = GL.glGetUniformLocation(terrainProgram, "uContrast")
        tUsaturation = GL.glGetUniformLocation(terrainProgram, "uSaturation")
        tUwarmth = GL.glGetUniformLocation(terrainProgram, "uWarmth")
        tUfilmic = GL.glGetUniformLocation(terrainProgram, "uFilmic")
        tUvignette = GL.glGetUniformLocation(terrainProgram, "uVignette")
        tUdither = GL.glGetUniformLocation(terrainProgram, "uDither")
        tUresolution = GL.glGetUniformLocation(terrainProgram, "uResolution")
        tApos = GL.glGetAttribLocation(terrainProgram, "aPos")
        tAuv = GL.glGetAttribLocation(terrainProgram, "aUv")
        tAcol = GL.glGetAttribLocation(terrainProgram, "aCol")

        sUvp = GL.glGetUniformLocation(solidProgram, "uMvp")
        sUcolor = GL.glGetUniformLocation(solidProgram, "uColor")
        sUlightMul = GL.glGetUniformLocation(solidProgram, "uLightMul")
        sUfogColor = GL.glGetUniformLocation(solidProgram, "uFogColor")
        sUfogRange = GL.glGetUniformLocation(solidProgram, "uFogRange")
        sUcamPos = GL.glGetUniformLocation(solidProgram, "uCamPos")
        sUexposure = GL.glGetUniformLocation(solidProgram, "uExposure")
        sUcontrast = GL.glGetUniformLocation(solidProgram, "uContrast")
        sUsaturation = GL.glGetUniformLocation(solidProgram, "uSaturation")
        sUwarmth = GL.glGetUniformLocation(solidProgram, "uWarmth")
        sUfilmic = GL.glGetUniformLocation(solidProgram, "uFilmic")
        sUvignette = GL.glGetUniformLocation(solidProgram, "uVignette")
        sUdither = GL.glGetUniformLocation(solidProgram, "uDither")
        sUresolution = GL.glGetUniformLocation(solidProgram, "uResolution")
        sApos = GL.glGetAttribLocation(solidProgram, "aPos")
        sAnormal = GL.glGetAttribLocation(solidProgram, "aNormal")

        lUvp = GL.glGetUniformLocation(lineProgram, "uMvp")
        lUcolor = GL.glGetUniformLocation(lineProgram, "uColor")
        lUpointSize = GL.glGetUniformLocation(lineProgram, "uPointSize")
        lApos = GL.glGetAttribLocation(lineProgram, "aPos")

        createStaticGeometry()
        createAtlasTexture()

        // A (re)created GL context has none of the old buffers: drop the cache and make the
        // game re-request every chunk it still believes it has.
        columnsGl.clear()
        uploadQueue.clear()
        game.onGlContextLost()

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
        val edges = intArrayOf(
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
        createSkyAndOverlayGeometry()
    }

    // --------------------------------------------------- sky & overlay geometry

    private var sunQuadVbo = 0
    private var moonQuadVbo = 0
    private var cloudQuadVbo = 0
    private var cloudQuadIbo = 0

    /** Upper bound of cloud cells drawn in one frame (grid side is fixed by CloudField). */
    private val maxCloudQuads = (CloudField.VIEW_CELLS * 2 + 1) * (CloudField.VIEW_CELLS * 2 + 1)

    /** Each cloud cell is a box: bottom + top + up to 4 side quads, 6 verts each, 8 floats. */
    private val cloudVerts = FloatArray(maxCloudQuads * 36 * 8)
    private var crackCubeVbo = 0
    private var crackCubeIbo = 0
    private var starVbo = 0
    private val starCount = 120
    private var crackCubeIndexCount = 0

    private fun tileUv(tile: Int): DoubleArray = com.terravox.mobcraft.engine.AtlasMapping.tileUv(tile)

    /** Builds a camera-facing quad (6 verts) in terrain format for an atlas tile. */
    private fun makeQuadTile(tile: Int): FloatArray {
        val uv = tileUv(tile)
        val u0 = uv[0].toFloat(); val v0 = uv[1].toFloat(); val u1 = uv[2].toFloat(); val v1 = uv[3].toFloat()
        val verts = FloatArray(6 * 8)
        val xs = floatArrayOf(-0.5f, 0.5f, 0.5f, -0.5f)
        val ys = floatArrayOf(-0.5f, -0.5f, 0.5f, 0.5f)
        val us = floatArrayOf(u0, u1, u1, u0)
        val vs = floatArrayOf(v0, v0, v1, v1)
        val order = intArrayOf(0, 1, 2, 0, 2, 3)
        for (i in 0 until 6) {
            val c = order[i]
            verts[i * 8] = xs[c]
            verts[i * 8 + 1] = ys[c]
            verts[i * 8 + 2] = 0f
            verts[i * 8 + 3] = us[c]
            verts[i * 8 + 4] = vs[c]
            verts[i * 8 + 5] = 1f; verts[i * 8 + 6] = 1f; verts[i * 8 + 7] = 1f
        }
        return verts
    }

    private fun createSkyAndOverlayGeometry() {
        val sun = makeQuadTile(52)
        val moon = makeQuadTile(53)
        val ids = IntArray(2)
        GL.glGenBuffers(2, ids, 0)
        sunQuadVbo = ids[0]
        moonQuadVbo = ids[1]
        for ((vbo, data) in listOf(Pair(sunQuadVbo, sun), Pair(moonQuadVbo, moon))) {
            GL.glBindBuffer(GL.GL_ARRAY_BUFFER, vbo)
            GL.glBufferData(GL.GL_ARRAY_BUFFER, data.size * 4, floatBuffer(data), GL.GL_STATIC_DRAW)
        }

        // Dynamic cloud buffer: room for every grid cell (6 verts x 8 floats each), filled per
        // frame and drawn with a single call. Sequential indices cover the whole capacity.
        run {
            val cids = IntArray(2)
            GL.glGenBuffers(2, cids, 0)
            cloudQuadVbo = cids[0]
            cloudQuadIbo = cids[1]
            GL.glBindBuffer(GL.GL_ARRAY_BUFFER, cloudQuadVbo)
            GL.glBufferData(GL.GL_ARRAY_BUFFER, cloudVerts.size * 4, null, GL.GL_DYNAMIC_DRAW)
            val indexCount = maxCloudQuads * 36
            val indices = IntArray(indexCount) { it }
            GL.glBindBuffer(GL.GL_ELEMENT_ARRAY_BUFFER, cloudQuadIbo)
            GL.glBufferData(GL.GL_ELEMENT_ARRAY_BUFFER, indexCount * 4, intBuffer(indices), GL.GL_STATIC_DRAW)
        }

        // Crack overlay cube (24 verts with crack-tile UVs, 36 indices)
        val uv = tileUv(48)
        val u0 = uv[0].toFloat(); val v0 = uv[1].toFloat(); val u1 = uv[2].toFloat(); val v1 = uv[3].toFloat()
        val faces = arrayOf(
            arrayOf(floatArrayOf(0f, 1f, 0f), floatArrayOf(-0.5f, 0.5f, -0.5f), floatArrayOf(-0.5f, 0.5f, 0.5f), floatArrayOf(0.5f, 0.5f, 0.5f), floatArrayOf(0.5f, 0.5f, -0.5f)),
            arrayOf(floatArrayOf(0f, -1f, 0f), floatArrayOf(-0.5f, -0.5f, 0.5f), floatArrayOf(-0.5f, -0.5f, -0.5f), floatArrayOf(0.5f, -0.5f, -0.5f), floatArrayOf(0.5f, -0.5f, 0.5f)),
            arrayOf(floatArrayOf(1f, 0f, 0f), floatArrayOf(0.5f, -0.5f, 0.5f), floatArrayOf(0.5f, -0.5f, -0.5f), floatArrayOf(0.5f, 0.5f, -0.5f), floatArrayOf(0.5f, 0.5f, 0.5f)),
            arrayOf(floatArrayOf(-1f, 0f, 0f), floatArrayOf(-0.5f, -0.5f, -0.5f), floatArrayOf(-0.5f, -0.5f, 0.5f), floatArrayOf(-0.5f, 0.5f, 0.5f), floatArrayOf(-0.5f, 0.5f, -0.5f)),
            arrayOf(floatArrayOf(0f, 0f, 1f), floatArrayOf(-0.5f, -0.5f, 0.5f), floatArrayOf(0.5f, -0.5f, 0.5f), floatArrayOf(0.5f, 0.5f, 0.5f), floatArrayOf(-0.5f, 0.5f, 0.5f)),
            arrayOf(floatArrayOf(0f, 0f, -1f), floatArrayOf(0.5f, -0.5f, -0.5f), floatArrayOf(-0.5f, -0.5f, -0.5f), floatArrayOf(-0.5f, 0.5f, -0.5f), floatArrayOf(0.5f, 0.5f, -0.5f)),
        )
        val faceUvs = arrayOf(floatArrayOf(u0, v0), floatArrayOf(u1, v0), floatArrayOf(u1, v1), floatArrayOf(u0, v1))
        val crackVerts = FloatArray(24 * 8)
        val crackIndices = IntArray(36)
        var vi = 0
        var ii = 0
        for (f in faces) {
            val base = vi / 8
            for (c in 1..4) {
                val p = f[c]
                val fu = faceUvs[c - 1]
                crackVerts[vi++] = p[0]; crackVerts[vi++] = p[1]; crackVerts[vi++] = p[2]
                crackVerts[vi++] = fu[0]; crackVerts[vi++] = fu[1]
                crackVerts[vi++] = 1f; crackVerts[vi++] = 1f; crackVerts[vi++] = 1f
            }
            crackIndices[ii++] = base; crackIndices[ii++] = base + 1; crackIndices[ii++] = base + 2
            crackIndices[ii++] = base; crackIndices[ii++] = base + 2; crackIndices[ii++] = base + 3
        }
        crackCubeIndexCount = 36
        val cids = IntArray(2)
        GL.glGenBuffers(2, cids, 0)
        crackCubeVbo = cids[0]
        crackCubeIbo = cids[1]
        GL.glBindBuffer(GL.GL_ARRAY_BUFFER, crackCubeVbo)
        GL.glBufferData(GL.GL_ARRAY_BUFFER, crackVerts.size * 4, floatBuffer(crackVerts), GL.GL_STATIC_DRAW)
        GL.glBindBuffer(GL.GL_ELEMENT_ARRAY_BUFFER, crackCubeIbo)
        GL.glBufferData(GL.GL_ELEMENT_ARRAY_BUFFER, crackIndices.size * 4, intBuffer(crackIndices), GL.GL_STATIC_DRAW)

        // Fixed star field on a sphere
        val rng = com.terravox.mobcraft.noise.SeededRandom(4242)
        val stars = FloatArray(starCount * 3)
        for (i in 0 until starCount) {
            val theta = rng.next() * Math.PI * 2
            val z = rng.next() * 2.0 - 1.0
            val r = Math.sqrt((1.0 - z * z).coerceAtLeast(0.0))
            stars[i * 3] = (Math.cos(theta) * r * 180.0).toFloat()
            stars[i * 3 + 1] = (z * 180.0).toFloat()
            stars[i * 3 + 2] = (Math.sin(theta) * r * 180.0).toFloat()
        }
        val sids = IntArray(1)
        GL.glGenBuffers(1, sids, 0)
        starVbo = sids[0]
        GL.glBindBuffer(GL.GL_ARRAY_BUFFER, starVbo)
        GL.glBufferData(GL.GL_ARRAY_BUFFER, stars.size * 4, floatBuffer(stars), GL.GL_STATIC_DRAW)
        GL.glBindBuffer(GL.GL_ARRAY_BUFFER, 0)
        GL.glBindBuffer(GL.GL_ELEMENT_ARRAY_BUFFER, 0)
    }

    private fun drawSkyQuad(vbo: Int, model: Mat4, alpha: Float, light: Float) {
        Mat4.multiply(tmpMat, vpMat, model)
        GL.glUniformMatrix4fv(tUvp, 1, false, tmpMat.m, 0)
        GL.glUniform1f(tUalpha, alpha)
        GL.glUniform3f(tUlightMul, light, light, light)
        GL.glBindBuffer(GL.GL_ARRAY_BUFFER, vbo)
        GL.glEnableVertexAttribArray(tApos)
        GL.glEnableVertexAttribArray(tAuv)
        GL.glEnableVertexAttribArray(tAcol)
        GL.glVertexAttribPointer(tApos, 3, GL.GL_FLOAT, false, 32, 0)
        GL.glVertexAttribPointer(tAuv, 2, GL.GL_FLOAT, false, 32, 12)
        GL.glVertexAttribPointer(tAcol, 3, GL.GL_FLOAT, false, 32, 20)
        GL.glDrawArrays(GL.GL_TRIANGLES, 0, 6)
        GL.glDisableVertexAttribArray(tApos)
        GL.glDisableVertexAttribArray(tAuv)
        GL.glDisableVertexAttribArray(tAcol)
    }

    /** Fills a billboard model matrix (right/up/forward columns + translation). */
    private fun billboardMatrix(out: Mat4, cx: Double, cy: Double, cz: Double, size: Double) {
        var fx = game.camTargetX - game.camX
        var fy = game.camTargetY - game.camY
        var fz = game.camTargetZ - game.camZ
        val fl = Math.sqrt(fx * fx + fy * fy + fz * fz).coerceAtLeast(1e-6)
        fx /= fl; fy /= fl; fz /= fl
        // right = normalize(cross(forward, up))
        var rx = fy * 0.0 - fz * 1.0
        var ry = fz * 0.0 - fx * 0.0
        var rz = fx * 1.0 - fy * 0.0
        var rl = Math.sqrt(rx * rx + ry * ry + rz * rz).coerceAtLeast(1e-6)
        rx /= rl; ry /= rl; rz /= rl
        // up = cross(right, forward)
        val ux = ry * fz - rz * fy
        val uy = rz * fx - rx * fz
        val uz = rx * fy - ry * fx
        val m = out.m
        m[0] = (rx * size).toFloat(); m[1] = (ry * size).toFloat(); m[2] = (rz * size).toFloat(); m[3] = 0f
        m[4] = (ux * size).toFloat(); m[5] = (uy * size).toFloat(); m[6] = (uz * size).toFloat(); m[7] = 0f
        m[8] = (fx * size).toFloat(); m[9] = (fy * size).toFloat(); m[10] = (fz * size).toFloat(); m[11] = 0f
        m[12] = cx.toFloat(); m[13] = cy.toFloat(); m[14] = cz.toFloat(); m[15] = 1f
    }

    private fun floatBuffer(arr: FloatArray): FloatBuffer =
        ByteBuffer.allocateDirect(arr.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply {
            put(arr); position(0)
        }

    /** Applies the active shader pack's colour grading to the terrain program. */
    private fun setTerrainGrading() {
        val pack = game.shaderPack()
        GL.glUniform1f(tUexposure, pack.exposure)
        GL.glUniform1f(tUcontrast, pack.contrast)
        GL.glUniform1f(tUsaturation, pack.saturation)
        GL.glUniform1f(tUwarmth, pack.warmth)
        GL.glUniform1f(tUfilmic, pack.filmic)
        GL.glUniform1f(tUvignette, pack.vignette)
        GL.glUniform1f(tUdither, pack.dither)
        GL.glUniform2f(tUresolution, surfaceW.toFloat(), surfaceH.toFloat())
    }

    /** Applies the active shader pack's colour grading to the entity/viewmodel program. */
    private fun setSolidGrading() {
        val pack = game.shaderPack()
        GL.glUniform1f(sUexposure, pack.exposure)
        GL.glUniform1f(sUcontrast, pack.contrast)
        GL.glUniform1f(sUsaturation, pack.saturation)
        GL.glUniform1f(sUwarmth, pack.warmth)
        GL.glUniform1f(sUfilmic, pack.filmic)
        GL.glUniform1f(sUvignette, pack.vignette)
        GL.glUniform1f(sUdither, pack.dither)
        GL.glUniform2f(sUresolution, surfaceW.toFloat(), surfaceH.toFloat())
    }

    /** Draws the gradient sky (replaces the flat clear colour). */
    private fun drawSkyGradient() {
        if (skyProgram == 0) return
        if (!Mat4.invert(invVpMat, vpMat)) return
        GL.glUseProgram(skyProgram)
        GL.glUniformMatrix4fv(kUinvVp, 1, false, invVpMat.m, 0)
        GL.glUniform3f(kUcamPos, game.camX.toFloat(), game.camY.toFloat(), game.camZ.toFloat())
        GL.glUniform3f(kUzenith, game.skyR, game.skyG, game.skyB)
        // Horizon is the sky colour lifted towards a soft haze
        GL.glUniform3f(
            kUhorizon,
            (game.skyR + (1f - game.skyR) * 0.45f),
            (game.skyG + (1f - game.skyG) * 0.42f),
            (game.skyB + (1f - game.skyB) * 0.30f),
        )
        GL.glDisable(GL.GL_DEPTH_TEST)
        GL.glDepthMask(false)
        GL.glBindBuffer(GL.GL_ARRAY_BUFFER, skyQuadVbo)
        GL.glEnableVertexAttribArray(kApos)
        GL.glVertexAttribPointer(kApos, 2, GL.GL_FLOAT, false, 8, 0)
        GL.glDrawArrays(GL.GL_TRIANGLES, 0, 3)
        GL.glDisableVertexAttribArray(kApos)
        GL.glEnable(GL.GL_DEPTH_TEST)
        GL.glDepthMask(true)
    }

    /** Wraps the first [count] floats of [arr] (used for the per-frame cloud buffer). */
    private fun floatBuffer(arr: FloatArray, count: Int): FloatBuffer =
        ByteBuffer.allocateDirect(count * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply {
            put(arr, 0, count); position(0)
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
        surfaceW = Math.max(1, width)
        surfaceH = Math.max(1, height)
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
        // One bad frame must never kill the render thread (and with it, the game)
        try {
            drawFrameInternal()
        } catch (t: Throwable) {
            lastError = "${t::class.java.simpleName}: ${t.message}"
            GL.glClearColor(0.35f, 0.02f, 0.06f, 1f)
            GL.glClear(GL.GL_COLOR_BUFFER_BIT or GL.GL_DEPTH_BUFFER_BIT)
        }
    }

    /** Last render-thread error, shown in the on-screen status line (null when healthy). */
    @Volatile
    var lastError: String? = null
        private set

    private fun drawFrameInternal() {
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

        // Gradient atmosphere first: it replaces the flat clear colour as the sky
        drawSkyGradient()

        // ---- Sky pass (sun, moon, stars, clouds) — drawn first, depth-write off
        val sunAngle = (game.timeOfDay - 0.25) * Math.PI * 2
        val sunY = kotlin.math.sin(sunAngle)
        val sunX = kotlin.math.cos(sunAngle)
        val daylight = MathUtils.clamp(sunY * 1.6 + 0.35, 0.0, 1.0)
        val nightFactor = MathUtils.clamp(-sunY * 2.4, 0.0, 1.0)
        GL.glUseProgram(terrainProgram)
        setTerrainGrading()
        GL.glActiveTexture(GL.GL_TEXTURE0)
        GL.glBindTexture(GL.GL_TEXTURE_2D, atlasTexture)
        GL.glUniform1i(tUtex, 0)
        GL.glUniform3f(tUfogColor, game.fogR, game.fogG, game.fogB)
        GL.glUniform2f(tUfogRange, 9000f, 9500f)
        GL.glUniform3f(tUcamPos, game.camX.toFloat(), game.camY.toFloat(), game.camZ.toFloat())
        GL.glUniform2f(tUuvOffset, 0f, 0f)
        GL.glDepthMask(false)
        GL.glDisable(GL.GL_CULL_FACE)
        // Sun/moon/cloud tiles are translucent: blending must be on for the sky pass
        GL.glEnable(GL.GL_BLEND)

        // Stars rotate with the sun around the Z axis
        GL.glUseProgram(lineProgram)
        modelMat.setIdentity()
        val cz = kotlin.math.cos(sunAngle)
        val sz = kotlin.math.sin(sunAngle)
        modelMat.m[0] = cz.toFloat(); modelMat.m[4] = (-sz).toFloat()
        modelMat.m[1] = sz.toFloat(); modelMat.m[5] = cz.toFloat()
        modelMat.m[12] = game.camX.toFloat(); modelMat.m[13] = game.camY.toFloat(); modelMat.m[14] = game.camZ.toFloat()
        Mat4.multiply(tmpMat, vpMat, modelMat)
        GL.glUniformMatrix4fv(lUvp, 1, false, tmpMat.m, 0)
        GL.glUniform4f(lUcolor, 1f, 1f, 1f, (nightFactor * 0.9).toFloat())
        GL.glUniform1f(lUpointSize, 2f)
        GL.glBindBuffer(GL.GL_ARRAY_BUFFER, starVbo)
        GL.glEnableVertexAttribArray(lApos)
        GL.glVertexAttribPointer(lApos, 3, GL.GL_FLOAT, false, 12, 0)
        GL.glDrawArrays(GL.GL_POINTS, 0, starCount)
        GL.glDisableVertexAttribArray(lApos)

        // Sun & moon billboards
        GL.glUseProgram(terrainProgram)
        setTerrainGrading()
        run {
            val dist = 170.0
            val sunAlpha = MathUtils.clamp(sunY * 3.0 + 0.4, 0.0, 1.0).toFloat()
            if (sunAlpha > 0.01) {
                // Shader packs with a sun halo draw a larger, faint disc behind the sun
                val pack = game.shaderPack()
                if (pack.sunGlow > 0.02f) {
                    billboardMatrix(
                        modelMat,
                        game.camX + sunX * dist,
                        game.camY + sunY * dist,
                        game.camZ + 0.15 * dist,
                        26.0 * (1.0 + 1.8 * pack.sunGlow.toDouble()),
                    )
                    drawSkyQuad(sunQuadVbo, modelMat, sunAlpha * 0.28f * pack.sunGlow, 1.05f)
                }
                billboardMatrix(modelMat, game.camX + sunX * dist, game.camY + sunY * dist, game.camZ + 0.15 * dist, 26.0)
                drawSkyQuad(sunQuadVbo, modelMat, sunAlpha, 1f)
            }
            val moonAlpha = MathUtils.clamp(-sunY * 3.0 + 0.4, 0.0, 1.0).toFloat()
            if (moonAlpha > 0.01) {
                billboardMatrix(modelMat, game.camX - sunX * dist, game.camY - sunY * dist, game.camZ - 0.15 * dist, 20.0)
                drawSkyQuad(moonQuadVbo, modelMat, moonAlpha, 0.9f)
            }
        }

        // Vanilla-style clouds: clustered square cells with real thickness (bottom, top and
        // sides), slowly drifting. The previous billboard-puff implementation is gone.
        val cloudList = ArrayList<DoubleArray>(maxCloudQuads)
        CloudField.collect(game.camX, game.camZ, game.cloudTime, cloudList)
        if (cloudList.isNotEmpty()) {
            val uv = tileUv(56)
            val u0 = uv[0].toFloat(); val v0 = uv[1].toFloat(); val u1 = uv[2].toFloat(); val v1 = uv[3].toFloat()
            var vi = 0

            fun pushQuad(
                ax: Float, ay: Float, az: Float,
                bx: Float, by: Float, bz: Float,
                cx: Float, cy: Float, cz: Float,
                dx: Float, dy: Float, dz: Float,
            ) {
                val xs = floatArrayOf(ax, bx, cx, ax, cx, dx)
                val ys = floatArrayOf(ay, by, cy, ay, cy, dy)
                val zs = floatArrayOf(az, bz, cz, az, cz, dz)
                val us = floatArrayOf(u0, u1, u1, u0, u1, u0)
                val vs = floatArrayOf(v0, v0, v1, v0, v1, v1)
                for (k in 0 until 6) {
                    cloudVerts[vi++] = xs[k]
                    cloudVerts[vi++] = ys[k]
                    cloudVerts[vi++] = zs[k]
                    cloudVerts[vi++] = us[k]
                    cloudVerts[vi++] = vs[k]
                    cloudVerts[vi++] = 1f; cloudVerts[vi++] = 1f; cloudVerts[vi++] = 1f
                }
            }

            val yTop = CloudField.ALTITUDE.toFloat()
            val yBottom = (CloudField.ALTITUDE - CloudField.THICKNESS).toFloat()
            val drift = CloudField.driftOffset(game.cloudTime)
            for (c in cloudList) {
                val x0 = c[0].toFloat(); val z0 = c[1].toFloat()
                val x1 = c[2].toFloat(); val z1 = c[3].toFloat()
                // Bottom and top slabs
                pushQuad(x0, yBottom, z0, x1, yBottom, z0, x1, yBottom, z1, x0, yBottom, z1)
                pushQuad(x0, yTop, z0, x0, yTop, z1, x1, yTop, z1, x1, yTop, z0)
                // Side skirts only where the neighbouring cell has no cloud (undo the drift)
                val cxCell = Math.round((c[0] - drift) / CloudField.CELL).toInt()
                val czCell = Math.round(c[1] / CloudField.CELL).toInt()
                if (!CloudField.hasCloud(cxCell - 1, czCell)) {
                    pushQuad(x0, yBottom, z0, x0, yBottom, z1, x0, yTop, z1, x0, yTop, z0)
                }
                if (!CloudField.hasCloud(cxCell + 1, czCell)) {
                    pushQuad(x1, yBottom, z1, x1, yBottom, z0, x1, yTop, z0, x1, yTop, z1)
                }
                if (!CloudField.hasCloud(cxCell, czCell - 1)) {
                    pushQuad(x1, yBottom, z0, x0, yBottom, z0, x0, yTop, z0, x1, yTop, z0)
                }
                if (!CloudField.hasCloud(cxCell, czCell + 1)) {
                    pushQuad(x0, yBottom, z1, x1, yBottom, z1, x1, yTop, z1, x0, yTop, z1)
                }
            }
            GL.glUseProgram(terrainProgram)
        setTerrainGrading()
            setTerrainGrading()
            GL.glActiveTexture(GL.GL_TEXTURE0)
            GL.glBindTexture(GL.GL_TEXTURE_2D, atlasTexture)
            GL.glUniform1i(tUtex, 0)
            GL.glUniform3f(tUfogColor, game.fogR, game.fogG, game.fogB)
            GL.glUniform2f(tUfogRange, 9000f, 9500f)
            GL.glUniform3f(tUcamPos, game.camX.toFloat(), game.camY.toFloat(), game.camZ.toFloat())
            // Clouds follow the day/night cycle: bright white by day, dim blue-grey at night
            val pack = game.shaderPack()
            val cloudLight = pack.cloudBrightness * (0.22f + daylight.toFloat() * 0.86f)
            GL.glUniform3f(tUlightMul, cloudLight, cloudLight, cloudLight * 1.04f)
            GL.glUniform1f(tUalpha, 0.92f)
            GL.glUniform2f(tUuvOffset, 0f, 0f)
            GL.glUniformMatrix4fv(tUvp, 1, false, vpMat.m, 0)
            GL.glEnable(GL.GL_BLEND)
            GL.glDepthMask(false)
            // Cloud boxes are seen from both sides
            GL.glDisable(GL.GL_CULL_FACE)
            GL.glBindBuffer(GL.GL_ARRAY_BUFFER, cloudQuadVbo)
            GL.glBufferSubData(GL.GL_ARRAY_BUFFER, 0, vi * 4, floatBuffer(cloudVerts, vi))
            GL.glBindBuffer(GL.GL_ELEMENT_ARRAY_BUFFER, cloudQuadIbo)
            GL.glEnableVertexAttribArray(tApos)
            GL.glEnableVertexAttribArray(tAuv)
            GL.glEnableVertexAttribArray(tAcol)
            GL.glVertexAttribPointer(tApos, 3, GL.GL_FLOAT, false, 32, 0)
            GL.glVertexAttribPointer(tAuv, 2, GL.GL_FLOAT, false, 32, 12)
            GL.glVertexAttribPointer(tAcol, 3, GL.GL_FLOAT, false, 32, 20)
            GL.glDrawElements(GL.GL_TRIANGLES, vi / 8, GL.GL_UNSIGNED_INT, 0)
            GL.glDisableVertexAttribArray(tApos)
            GL.glDisableVertexAttribArray(tAuv)
            GL.glDisableVertexAttribArray(tAcol)
            GL.glEnable(GL.GL_CULL_FACE)
        }
        GL.glDepthMask(true)
        GL.glEnable(GL.GL_CULL_FACE)

        // ---- Opaque terrain pass
        GL.glUseProgram(terrainProgram)
        setTerrainGrading()
        GL.glActiveTexture(GL.GL_TEXTURE0)
        GL.glBindTexture(GL.GL_TEXTURE_2D, atlasTexture)
        GL.glUniform1i(tUtex, 0)
        GL.glUniform3f(tUfogColor, game.fogR, game.fogG, game.fogB)
        GL.glUniform2f(tUfogRange, game.fogNear, game.fogFar)
        GL.glUniform3f(tUcamPos, game.camX.toFloat(), game.camY.toFloat(), game.camZ.toFloat())
        GL.glUniform3f(tUlightMul, game.lightMul, game.lightMul, game.lightMul)
        GL.glUniform1f(tUalpha, 1f)
        GL.glUniform2f(tUuvOffset, 0f, 0f)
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
        setSolidGrading()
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

        // Minecraft-style item drop entities (spinning, bobbing mini-cubes)
        for (d in game.itemDrops) {
            val def = com.terravox.mobcraft.engine.itemDef(d.itemId) ?: continue
            val bob = Math.sin(d.age * 3.0) * 0.06 + 0.25
            Mat4.composeTrs(modelMat, d.x, d.y + bob, d.z, d.spin, 0.0, 0.25, 0.25, 0.25)
            Mat4.multiply(tmpMat, vpMat, modelMat)
            GL.glUniformMatrix4fv(sUvp, 1, false, tmpMat.m, 0)
            val r = ((def.color shr 16) and 255) / 255f
            val g = ((def.color shr 8) and 255) / 255f
            val b = (def.color and 255) / 255f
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
            GL.glUniform1f(lUpointSize, 1f)
            GL.glBindBuffer(GL.GL_ARRAY_BUFFER, lineVbo)
            GL.glEnableVertexAttribArray(lApos)
            GL.glVertexAttribPointer(lApos, 3, GL.GL_FLOAT, false, 12, 0)
            GL.glDrawArrays(GL.GL_LINES, 0, 24)
            GL.glDisableVertexAttribArray(lApos)
        }

        // ---- Mining crack overlay (Minecraft-style progressive cracks on the target block)
        val progress = game.getMiningProgress()
        if (game.highlightVisible && progress > 0.03) {
            val stage = 1 + Math.min(3, (progress * 4).toInt())
            GL.glUseProgram(terrainProgram)
        setTerrainGrading()
            GL.glActiveTexture(GL.GL_TEXTURE0)
            GL.glBindTexture(GL.GL_TEXTURE_2D, atlasTexture)
            GL.glUniform1i(tUtex, 0)
            GL.glUniform3f(tUfogColor, game.fogR, game.fogG, game.fogB)
            GL.glUniform2f(tUfogRange, 9000f, 9500f)
            GL.glUniform3f(tUcamPos, game.camX.toFloat(), game.camY.toFloat(), game.camZ.toFloat())
            GL.glUniform3f(tUlightMul, 1f, 1f, 1f)
            GL.glUniform1f(tUalpha, 0.85f)
            GL.glUniform2f(tUuvOffset, (stage - 1) / 16f, 0f)
            GL.glEnable(GL.GL_BLEND)
            GL.glDepthMask(false)
            Mat4.composeTs(modelMat, game.highlightX, game.highlightY, game.highlightZ, 1.002)
            Mat4.multiply(tmpMat, vpMat, modelMat)
            GL.glUniformMatrix4fv(tUvp, 1, false, tmpMat.m, 0)
            GL.glBindBuffer(GL.GL_ARRAY_BUFFER, crackCubeVbo)
            GL.glBindBuffer(GL.GL_ELEMENT_ARRAY_BUFFER, crackCubeIbo)
            GL.glEnableVertexAttribArray(tApos)
            GL.glEnableVertexAttribArray(tAuv)
            GL.glEnableVertexAttribArray(tAcol)
            GL.glVertexAttribPointer(tApos, 3, GL.GL_FLOAT, false, 32, 0)
            GL.glVertexAttribPointer(tAuv, 2, GL.GL_FLOAT, false, 32, 12)
            GL.glVertexAttribPointer(tAcol, 3, GL.GL_FLOAT, false, 32, 20)
            GL.glDrawElements(GL.GL_TRIANGLES, crackCubeIndexCount, GL.GL_UNSIGNED_INT, 0)
            GL.glDisableVertexAttribArray(tApos)
            GL.glDisableVertexAttribArray(tAuv)
            GL.glDisableVertexAttribArray(tAcol)
            GL.glDepthMask(true)
        }

        // ---- Water pass (translucent, depth-write off)
        GL.glUseProgram(terrainProgram)
        setTerrainGrading()
        GL.glActiveTexture(GL.GL_TEXTURE0)
        GL.glBindTexture(GL.GL_TEXTURE_2D, atlasTexture)
        GL.glUniform1i(tUtex, 0)
        GL.glUniform3f(tUfogColor, game.fogR, game.fogG, game.fogB)
        GL.glUniform2f(tUfogRange, game.fogNear, game.fogFar)
        GL.glUniform3f(tUcamPos, game.camX.toFloat(), game.camY.toFloat(), game.camZ.toFloat())
        GL.glUniform3f(tUlightMul, game.lightMul, game.lightMul, game.lightMul)
        GL.glUniform1f(tUalpha, game.waterAlpha())
        if (game.shaderPack().animatedWater) {
            // Flowing surface: slide the water tile UVs along a slow sine wave
            val wave = Math.sin(game.cloudTime * 0.7) * 0.02
            val wave2 = Math.cos(game.cloudTime * 0.9) * 0.015
            GL.glUniform2f(tUuvOffset, wave.toFloat(), wave2.toFloat())
        } else {
            GL.glUniform2f(tUuvOffset, 0f, 0f)
        }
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
        setSolidGrading()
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
