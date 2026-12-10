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
    private var tAnrm = 0
    private var tUlightVp = 0
    private var tUchunkOrigin = 0
    private var tUsunDir = 0
    private var tUsunStrength = 0
    private var tUsunShade = 0
    private var tUshadowOn = 0
    private var tUshadow = 0
    private var tUsunColor = 0
    private var tUskyColor = 0
    private var tUgroundColor = 0
    private var tUsurfaceDetail = 0
    private var tUtime = 0
    private var tUwaterMix = 0
    private var tUwaterFresnel = 0
    private var tUwaterSpecular = 0

    // Sun shadow map: opaque terrain drawn from the sun, sampled by the terrain shader
    private val SHADOW_SIZE = 1024
    private val SHADOW_EXTENT = 56.0
    private val SHADOW_DIST = 120.0
    private val SHADOW_RANGE = 64.0
    private val TERRAIN_STRIDE = 44 // pos3 uv2 col3 nrm3 floats
    private var shadowProgram = 0
    private var shUmvp = 0
    private var shApos = 0
    private var shadowFbo = 0
    private var shadowTex = 0
    private var shadowReady = false
    private var shadowActive = false
    private val lightView = Mat4()
    private val lightProj = Mat4()
    private val lightVp = Mat4()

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
    private var kUzenith = 0
    private var kUhorizon = 0
    private var kUhorizonY = 0
    private var kApos = 0
    private var skyQuadVbo = 0
    private var surfaceW = 1
    private var surfaceH = 1

    // ---- Post-processing: scene FBO -> bright pass -> blur -> graded composite
    private var postVsSrc = ""
    private var brightProgram = 0
    private var blurProgram = 0
    private var compositeProgram = 0
    private var sceneFbo = 0
    private var sceneTex = 0
    private var sceneDepthRb = 0
    private var bloomFboA = 0
    private var bloomTexA = 0
    private var bloomFboB = 0
    private var bloomTexB = 0
    private var postW = 0
    private var postH = 0
    private var bloomW = 0
    private var bloomH = 0
    private var postReady = false
    private var postActive = false
    private var sunWorldX = 0.0
    private var sunWorldY = 0.0
    private var sunWorldZ = 0.0
    private var sunAlphaNow = 0f
    private var pSrc = 0
    private var pThreshold = 0
    private var pApos = 0
    private var bApos = 0
    private var pDir = 0
    private var cScene = 0
    private var cBloom = 0
    private var cStrength = 0
    private var cExposure = 0
    private var cContrast = 0
    private var cSaturation = 0
    private var cWarmth = 0
    private var cFilmic = 0
    private var cVignette = 0
    private var cDither = 0
    private var cResolution = 0
    private var cSunScreen = 0
    private var cSharpen = 0
    private var cSplitWarm = 0
    private var cSplitCool = 0
    private var cApos = 0

    /** Creates the sun shadow target (RGBA8 colour + depth renderbuffer). Falls back to no shadows. */
    private fun createShadowTarget() {
        try {
            val tex = IntArray(1)
            GL.glGenTextures(1, tex, 0)
            shadowTex = tex[0]
            GL.glBindTexture(GL.GL_TEXTURE_2D, shadowTex)
            GL.glTexImage2D(GL.GL_TEXTURE_2D, 0, GL.GL_RGBA, SHADOW_SIZE, SHADOW_SIZE, 0, GL.GL_RGBA, GL.GL_UNSIGNED_BYTE, null)
            // Depth is packed into bytes, so sampling must be exact (never interpolated)
            GL.glTexParameteri(GL.GL_TEXTURE_2D, GL.GL_TEXTURE_MIN_FILTER, GL.GL_NEAREST)
            GL.glTexParameteri(GL.GL_TEXTURE_2D, GL.GL_TEXTURE_MAG_FILTER, GL.GL_NEAREST)
            GL.glTexParameteri(GL.GL_TEXTURE_2D, GL.GL_TEXTURE_WRAP_S, GL.GL_CLAMP_TO_EDGE)
            GL.glTexParameteri(GL.GL_TEXTURE_2D, GL.GL_TEXTURE_WRAP_T, GL.GL_CLAMP_TO_EDGE)
            val fbo = IntArray(1)
            GL.glGenFramebuffers(1, fbo, 0)
            shadowFbo = fbo[0]
            GL.glBindFramebuffer(GL.GL_FRAMEBUFFER, shadowFbo)
            GL.glFramebufferTexture2D(GL.GL_FRAMEBUFFER, GL.GL_COLOR_ATTACHMENT0, GL.GL_TEXTURE_2D, shadowTex, 0)
            val rb = IntArray(1)
            GL.glGenRenderbuffers(1, rb, 0)
            GL.glBindRenderbuffer(GL.GL_RENDERBUFFER, rb[0])
            GL.glRenderbufferStorage(GL.GL_RENDERBUFFER, GL.GL_DEPTH_COMPONENT16, SHADOW_SIZE, SHADOW_SIZE)
            GL.glFramebufferRenderbuffer(GL.GL_FRAMEBUFFER, GL.GL_DEPTH_ATTACHMENT, GL.GL_RENDERBUFFER, rb[0])
            val status = GL.glCheckFramebufferStatus(GL.GL_FRAMEBUFFER)
            GL.glBindFramebuffer(GL.GL_FRAMEBUFFER, 0)
            shadowReady = status == GL.GL_FRAMEBUFFER_COMPLETE
            if (!shadowReady) lastError = "shadow map incomplete: $status"
        } catch (t: Throwable) {
            shadowReady = false
            lastError = "shadow map: ${t.message}"
        }
    }

    /** Renders the opaque terrain from the sun into the shadow map, while the sun is up. */
    private fun renderShadowPass() {
        shadowActive = false
        if (!shadowReady || game.sunStrength < 0.05f) return
        // Light camera: orthographic, centred on the player and snapped to shadow texels
        // (approximate in light space, but it stops the shadows from shimmering as you walk)
        val texel = SHADOW_EXTENT * 2.0 / SHADOW_SIZE
        val cx = Math.floor(game.playerX / texel) * texel
        val cy = Math.floor(game.playerY / texel) * texel
        val cz = Math.floor(game.playerZ / texel) * texel
        lightView.setLookAt(
            cx + game.sunDirX * SHADOW_DIST, cy + game.sunDirY * SHADOW_DIST, cz + game.sunDirZ * SHADOW_DIST,
            cx, cy, cz,
            0.0, 1.0, 0.0,
        )
        lightProj.setOrtho(-SHADOW_EXTENT, SHADOW_EXTENT, -SHADOW_EXTENT, SHADOW_EXTENT, 1.0, SHADOW_DIST * 2.0)
        Mat4.multiply(lightVp, lightProj, lightView)
        shadowActive = true

        GL.glBindFramebuffer(GL.GL_FRAMEBUFFER, shadowFbo)
        GL.glViewport(0, 0, SHADOW_SIZE, SHADOW_SIZE)
        GL.glClearColor(1f, 1f, 1f, 1f) // packed depth 1.0 = nothing in the way
        GL.glClear(GL.GL_COLOR_BUFFER_BIT or GL.GL_DEPTH_BUFFER_BIT)
        GL.glDisable(GL.GL_BLEND)
        GL.glDisable(GL.GL_CULL_FACE)
        GL.glDepthMask(true)
        GL.glUseProgram(shadowProgram)
        for (col in columnsGl.values) {
            val ox = col.cx * CHUNK_SIZE.toDouble()
            val oz = col.cz * CHUNK_SIZE.toDouble()
            val mx = ox + 8.0 - game.playerX
            val mz = oz + 8.0 - game.playerZ
            if (mx * mx + mz * mz > SHADOW_RANGE * SHADOW_RANGE) continue
            Mat4.composeTs(tmpMat, ox, 0.0, oz, 1.0)
            Mat4.multiply(scratchMat, lightVp, tmpMat)
            GL.glUniformMatrix4fv(shUmvp, 1, false, scratchMat.m, 0)
            for (sub in col.subs) {
                if (sub.opaqueCount == 0) continue
                GL.glBindBuffer(GL.GL_ARRAY_BUFFER, sub.opaqueVbo)
                GL.glBindBuffer(GL.GL_ELEMENT_ARRAY_BUFFER, sub.opaqueIbo)
                GL.glEnableVertexAttribArray(shApos)
                GL.glVertexAttribPointer(shApos, 3, GL.GL_FLOAT, false, TERRAIN_STRIDE, 0)
                GL.glDrawElements(GL.GL_TRIANGLES, sub.opaqueCount, GL.GL_UNSIGNED_INT, 0)
                GL.glDisableVertexAttribArray(shApos)
            }
        }
        GL.glBindFramebuffer(GL.GL_FRAMEBUFFER, 0)
        GL.glViewport(0, 0, surfaceW, surfaceH)
        GL.glEnable(GL.GL_CULL_FACE)
    }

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
            uniform mat4 uLightVp;
            uniform vec3 uChunkOrigin;
            uniform vec3 uCamPos;
            attribute vec3 aPos;
            attribute vec2 aUv;
            attribute vec3 aCol;
            attribute vec3 aNrm;
            varying vec2 vUv;
            varying vec3 vCol;
            varying vec3 vNrm;
            varying vec3 vLight;
            varying vec3 vView;
            varying vec3 vLocal;
            varying float vFog;
            void main() {
                // aPos is chunk-local, so fog distance must come from the projected vertex,
                // not from aPos vs. the world-space camera position.
                vec4 clip = uMvp * vec4(aPos, 1.0);
                gl_Position = clip;
                vUv = aUv + uUvOffset;
                vCol = aCol;
                vNrm = aNrm;
                // Position in the sun's clip space, for the shadow map lookup
                vLight = (uLightVp * vec4(aPos + uChunkOrigin, 1.0)).xyz * 0.5 + 0.5;
                // World-space view ray and chunk-local position (water fresnel, surface detail)
                vView = (aPos + uChunkOrigin) - uCamPos;
                vLocal = aPos;
                float d = max(0.0, clip.w); // view-space depth (clip.w = -viewZ here)
                vFog = clamp((d - uFogRange.x) / max(0.001, uFogRange.y - uFogRange.x), 0.0, 1.0);
            }
        """.trimIndent()

        val terrainFs = """
            precision highp float;
            uniform sampler2D uTex;
            uniform sampler2D uShadow;
            uniform vec3 uFogColor;
            uniform vec3 uLightMul;
            uniform float uAlpha;
            uniform float uShadowOn;
            uniform vec3 uSunDir;
            uniform vec3 uSunColor;
            uniform vec3 uSkyColor;
            uniform vec3 uGroundColor;
            uniform float uSunStrength;
            uniform float uSunShade;
            uniform float uSurfaceDetail;
            uniform float uTime;
            uniform float uWaterMix;
            uniform float uWaterFresnel;
            uniform float uWaterSpecular;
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
            varying vec3 vNrm;
            varying vec3 vLight;
            varying vec3 vView;
            varying vec3 vLocal;
            varying float vFog;
            // 5-tap shadow lookup with a soft penumbra: the compare is a smooth ramp, not a
            // hard on/off step, so shadow edges fade instead of stair-stepping.
            float shadowVisibility(vec3 l) {
                if (uShadowOn < 0.5) return 1.0;
                if (l.x < 0.0 || l.x > 1.0 || l.y < 0.0 || l.y > 1.0 || l.z > 1.0) return 1.0;
                float vis = 0.0;
                for (int i = -1; i <= 1; i++) {
                    for (int j = -1; j <= 1; j++) {
                        vec2 uv = l.xy + vec2(float(i), float(j)) / 1024.0;
                        float d = dot(texture2D(uShadow, uv), vec4(1.0, 1.0 / 255.0, 1.0 / 65025.0, 1.0 / 16581375.0));
                        float diff = l.z - 0.0026 - d;
                        vis += smoothstep(0.0006, 0.0022, diff);
                    }
                }
                return 1.0 - vis / 9.0;
            }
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
                vec3 n = normalize(vNrm + vec3(0.0001, 0.0001, 0.0001));
                vec3 base = tex.rgb * vCol;

                if (uWaterMix < 0.5) {
                    // Directional sunlight with a soft penumbra, plus hemisphere ambient so the
                    // sunlit side of a block is warm and bright while its underside stays darker.
                    float ndl = max(dot(n, uSunDir), 0.0);
                    float vis = shadowVisibility(vLight);
                    vec3 direct = uSunColor * (0.20 + 0.80 * ndl) * vis * uSunStrength * uSunShade * 0.90;
                    vec3 ambient = mix(uGroundColor, uSkyColor, 0.5 + 0.5 * n.y) * uLightMul * 0.55;
                    // Very subtle micro-variation so large flat surfaces keep some surface detail
                    float micro = 1.0 + (fract(sin(dot(floor(vLocal.xz * 6.0) + vLocal.y, vec2(12.9898, 78.233))) * 43758.5453) - 0.5) * 0.12 * uSurfaceDetail;
                    vec3 c = base * (ambient + direct) * micro;
                    c = grade(c);
                    c = mix(c, filmic(c), uFilmic);
                    gl_FragColor = vec4(mix(c, uFogColor, vFog), tex.a * uAlpha);
                    return;
                }

                // ---- Water surface: view-dependent Fresnel sky reflection, moving ripples and a
                // sharp sun glint, shaded by the sun's shadow map so a shadowed lake goes dark.
                vec3 view = normalize(vView);
                vec3 ripple = vec3(
                    sin(vLocal.x * 0.9 + uTime * 1.6) + sin(vLocal.z * 0.5 - uTime * 0.9),
                    0.0,
                    cos(vLocal.z * 0.8 + uTime * 1.3) + cos(vLocal.x * 0.4 + uTime * 0.7)
                ) * 0.035 * (0.4 + uWaterFresnel);
                vec3 wn = normalize(vec3(0.0, 1.0, 0.0) + ripple);
                float ndl = max(dot(wn, uSunDir), 0.0);
                float vis = shadowVisibility(vLight);
                float fresnel = pow(1.0 - clamp(abs(dot(view, wn)), 0.0, 1.0), 3.0);
                float spec = pow(max(dot(reflect(-uSunDir, wn), view), 0.0), 48.0) * uWaterSpecular;
                vec3 skyReflection = mix(uSkyColor, uGroundColor, 0.15) * (0.85 + 0.3 * uLightMul);
                vec3 water = base * (uSkyColor * 0.55 + uGroundColor * 0.35) * uLightMul;
                water = mix(water, skyReflection, clamp(fresnel * 0.75 * uWaterFresnel, 0.0, 0.85));
                water += uSunColor * spec * ndl * vis * uSunStrength * 1.6;
                vec3 c = grade(water);
                c = mix(c, filmic(c), uFilmic);
                float alphaOut = mix(uAlpha, 1.0, clamp(fresnel * 0.55 * uWaterFresnel, 0.0, 0.55));
                gl_FragColor = vec4(mix(c, uFogColor, vFog), alphaOut * tex.a);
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

        // Sky gradient in SCREEN space: no matrix inverse, no per-pixel world ray. The horizon
        // line comes from the camera pitch, so the sky can never glitch from a bad inverse.
        val skyFs = """
            precision mediump float;
            uniform vec3 uZenith;
            uniform vec3 uHorizon;
            uniform float uHorizonY;
            varying vec2 vNdc;
            void main() {
                float screenY = vNdc.y * 0.5 + 0.5;
                float up = clamp((screenY - uHorizonY) * 2.2, 0.0, 1.0);
                float t = pow(up, 0.65);
                vec3 c = mix(uHorizon, uZenith, t);
                c = mix(c, uHorizon * 1.06, (1.0 - up) * 0.35);
                gl_FragColor = vec4(c, 1.0);
            }
        """.trimIndent()

        terrainProgram = linkProgram(terrainVs, terrainFs)
        solidProgram = linkProgram(solidVs, solidFs)
        lineProgram = linkProgram(lineVs, lineFs)
        skyProgram = linkProgram(skyVs, skyFs)

        // Shadow pass: writes depth into RGBA bytes (no depth-texture support needed on GLES 3.0)
        val shadowVs = """
            uniform mat4 uLightMvp;
            attribute vec3 aPos;
            void main() {
                gl_Position = uLightMvp * vec4(aPos, 1.0);
            }
        """.trimIndent()
        val shadowFs = """
            precision highp float;
            void main() {
                vec4 enc = fract(gl_FragCoord.z * vec4(1.0, 255.0, 65025.0, 16581375.0));
                enc -= enc.yzww * vec4(1.0 / 255.0, 1.0 / 255.0, 1.0 / 255.0, 0.0);
                gl_FragColor = enc;
            }
        """.trimIndent()
        shadowProgram = linkProgram(shadowVs, shadowFs)
        shUmvp = GL.glGetUniformLocation(shadowProgram, "uLightMvp")
        shApos = GL.glGetAttribLocation(shadowProgram, "aPos")
        createShadowTarget()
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
        kUzenith = GL.glGetUniformLocation(skyProgram, "uZenith")
        kUhorizon = GL.glGetUniformLocation(skyProgram, "uHorizon")
        kUhorizonY = GL.glGetUniformLocation(skyProgram, "uHorizonY")
        kApos = GL.glGetAttribLocation(skyProgram, "aPos")

        // ---- Post-processing programs
        val postVs = """
            attribute vec2 aPos;
            varying vec2 vUv;
            void main() {
                vUv = aPos * 0.5 + 0.5;
                gl_Position = vec4(aPos, 0.0, 1.0);
            }
        """.trimIndent()
        postVsSrc = postVs

        val brightFs = """
            precision mediump float;
            uniform sampler2D uSrc;
            uniform float uThreshold;
            varying vec2 vUv;
            void main() {
                vec3 c = texture2D(uSrc, vUv).rgb;
                float l = dot(c, vec3(0.299, 0.587, 0.114));
                float k = smoothstep(uThreshold, uThreshold + 0.30, l);
                gl_FragColor = vec4(c * k, 1.0);
            }
        """.trimIndent()

        val blurFs = """
            precision mediump float;
            uniform sampler2D uSrc;
            uniform vec2 uDir;
            varying vec2 vUv;
            void main() {
                vec3 sum = texture2D(uSrc, vUv).rgb * 0.227;
                sum += texture2D(uSrc, vUv + uDir * 1.0).rgb * 0.316;
                sum += texture2D(uSrc, vUv - uDir * 1.0).rgb * 0.316;
                sum += texture2D(uSrc, vUv + uDir * 2.0).rgb * 0.070;
                sum += texture2D(uSrc, vUv - uDir * 2.0).rgb * 0.070;
                gl_FragColor = vec4(sum, 1.0);
            }
        """.trimIndent()

        // Composite: god rays towards the sun, bloom, tone split, sharpen, then the pack's grade
        val compositeFs = """
            precision mediump float;
            uniform sampler2D uScene;
            uniform sampler2D uBloom;
            uniform float uStrength;
            uniform float uExposure;
            uniform float uContrast;
            uniform float uSaturation;
            uniform float uWarmth;
            uniform float uFilmic;
            uniform float uVignette;
            uniform float uDither;
            uniform float uSharpen;
            uniform float uSplitWarm;
            uniform float uSplitCool;
            uniform vec2 uResolution;
            uniform vec3 uSunScreen;
            varying vec2 vUv;
            vec3 filmic(vec3 x) {
                return clamp((x * (2.51 * x + 0.03)) / (x * (2.43 * x + 0.59) + 0.14), 0.0, 1.0);
            }
            // Real sharpening: an unsharp mask over the scene, so texture detail and block edges
            // gain definition without raising contrast or saturation.
            vec3 sharpenImage(vec3 c) {
                if (uSharpen < 0.01) return c;
                vec2 px = 1.0 / uResolution;
                vec3 blur = (
                    texture2D(uScene, vUv + vec2(px.x, 0.0)).rgb +
                    texture2D(uScene, vUv - vec2(px.x, 0.0)).rgb +
                    texture2D(uScene, vUv + vec2(0.0, px.y)).rgb +
                    texture2D(uScene, vUv - vec2(0.0, px.y)).rgb
                ) * 0.25;
                return c + (c - blur) * uSharpen;
            }
            // Split toning: cool shadows, warm highlights, the depth a colour filter can never give
            vec3 splitTone(vec3 c) {
                float l = dot(c, vec3(0.299, 0.587, 0.114));
                vec3 shadowTint = mix(vec3(1.0), vec3(0.93, 0.98, 1.09), uSplitCool);
                vec3 highTint = mix(vec3(1.0), vec3(1.06, 1.00, 0.92), uSplitWarm);
                return c * mix(shadowTint, highTint, smoothstep(0.25, 0.80, l));
            }
            void main() {
                vec3 c = texture2D(uScene, vUv).rgb;
                if (uSunScreen.z > 0.01) {
                    vec3 rays = vec3(0.0);
                    vec2 delta = (uSunScreen.xy - vUv) * 0.06;
                    vec2 uv = vUv;
                    for (int i = 0; i < 6; i++) {
                        uv += delta;
                        rays += texture2D(uScene, clamp(uv, vec2(0.0), vec2(1.0))).rgb;
                    }
                    rays /= 6.0;
                    float lr = dot(rays, vec3(0.299, 0.587, 0.114));
                    // Light shafts only: the sun's glow itself comes from the sky billboard and
                    // the bloom pass, so this must never add a second, screen-space sun.
                    c += rays * smoothstep(0.72, 1.0, lr) * uSunScreen.z * 0.18;
                }
                c += texture2D(uBloom, vUv).rgb * uStrength;
                c = splitTone(c);
                c *= uExposure;
                float l = dot(c, vec3(0.299, 0.587, 0.114));
                c = mix(vec3(l), c, uSaturation);
                c = clamp((c - 0.5) * uContrast + 0.5, 0.0, 1.5);
                c.r *= 1.0 + uWarmth * 0.12;
                c.g *= 1.0 + uWarmth * 0.02;
                c.b *= 1.0 - uWarmth * 0.12;
                c = mix(c, filmic(c), uFilmic);
                vec2 q = vUv - 0.5;
                c *= 1.0 - uVignette * dot(q, q) * 1.6;
                c = sharpenImage(c);
                float dith = (fract(sin(dot(gl_FragCoord.xy, vec2(12.9898, 78.233))) * 43758.5453) - 0.5) * uDither;
                c += dith;
                gl_FragColor = vec4(clamp(c, 0.0, 1.0), 1.0);
            }
        """.trimIndent()

        brightProgram = linkProgram(postVs, brightFs)
        blurProgram = linkProgram(postVs, blurFs)
        compositeProgram = linkProgram(postVs, compositeFs)
        pSrc = GL.glGetUniformLocation(brightProgram, "uSrc")
        pThreshold = GL.glGetUniformLocation(brightProgram, "uThreshold")
        // Each program gets its own attribute location: linking the same vertex shader three
        // times does not guarantee identical indices, so never share one across programs.
        pApos = GL.glGetAttribLocation(brightProgram, "aPos")
        bApos = GL.glGetAttribLocation(blurProgram, "aPos")
        pDir = GL.glGetUniformLocation(blurProgram, "uDir")
        cScene = GL.glGetUniformLocation(compositeProgram, "uScene")
        cBloom = GL.glGetUniformLocation(compositeProgram, "uBloom")
        cStrength = GL.glGetUniformLocation(compositeProgram, "uStrength")
        cExposure = GL.glGetUniformLocation(compositeProgram, "uExposure")
        cContrast = GL.glGetUniformLocation(compositeProgram, "uContrast")
        cSaturation = GL.glGetUniformLocation(compositeProgram, "uSaturation")
        cWarmth = GL.glGetUniformLocation(compositeProgram, "uWarmth")
        cFilmic = GL.glGetUniformLocation(compositeProgram, "uFilmic")
        cVignette = GL.glGetUniformLocation(compositeProgram, "uVignette")
        cDither = GL.glGetUniformLocation(compositeProgram, "uDither")
        cResolution = GL.glGetUniformLocation(compositeProgram, "uResolution")
        cSunScreen = GL.glGetUniformLocation(compositeProgram, "uSunScreen")
        cSharpen = GL.glGetUniformLocation(compositeProgram, "uSharpen")
        cSplitWarm = GL.glGetUniformLocation(compositeProgram, "uSplitWarm")
        cSplitCool = GL.glGetUniformLocation(compositeProgram, "uSplitCool")
        cApos = GL.glGetAttribLocation(compositeProgram, "aPos")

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
        tAnrm = GL.glGetAttribLocation(terrainProgram, "aNrm")
        tUlightVp = GL.glGetUniformLocation(terrainProgram, "uLightVp")
        tUchunkOrigin = GL.glGetUniformLocation(terrainProgram, "uChunkOrigin")
        tUsunDir = GL.glGetUniformLocation(terrainProgram, "uSunDir")
        tUsunStrength = GL.glGetUniformLocation(terrainProgram, "uSunStrength")
        tUsunShade = GL.glGetUniformLocation(terrainProgram, "uSunShade")
        tUshadowOn = GL.glGetUniformLocation(terrainProgram, "uShadowOn")
        tUshadow = GL.glGetUniformLocation(terrainProgram, "uShadow")
        tUsunColor = GL.glGetUniformLocation(terrainProgram, "uSunColor")
        tUskyColor = GL.glGetUniformLocation(terrainProgram, "uSkyColor")
        tUgroundColor = GL.glGetUniformLocation(terrainProgram, "uGroundColor")
        tUsurfaceDetail = GL.glGetUniformLocation(terrainProgram, "uSurfaceDetail")
        tUtime = GL.glGetUniformLocation(terrainProgram, "uTime")
        tUwaterMix = GL.glGetUniformLocation(terrainProgram, "uWaterMix")
        tUwaterFresnel = GL.glGetUniformLocation(terrainProgram, "uWaterFresnel")
        tUwaterSpecular = GL.glGetUniformLocation(terrainProgram, "uWaterSpecular")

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
    private var haloQuadVbo = 0
    /** One quad per Java moon phase (0 = full … 4 = new). */
    private val moonPhaseVbos = IntArray(8)
    private var cloudQuadVbo = 0
    private var cloudQuadIbo = 0

    /** Upper bound of cloud cells drawn in one frame (grid side is fixed by CloudField). */
    private val maxCloudQuads = (CloudField.VIEW_CELLS * 2 + 1) * (CloudField.VIEW_CELLS * 2 + 1)

    /** Each cloud cell is a box: bottom + top + up to 4 side quads, 6 verts each, 8 floats. */
    private val cloudVerts = FloatArray(maxCloudQuads * 36 * 8)
    /** Floats currently uploaded in the cloud buffer, and when it was last rebuilt. */
    private var cloudVertexCount = 0
    private var cloudBuiltAt = -1.0

    /** Dynamic precipitation buffer: each drop is one line segment (2 verts, 3 floats each). */
    private var rainVbo = 0
    private val rainVerts = FloatArray(Weather.MAX_DROPS * 6)
    private val rainDrops = ArrayList<DoubleArray>(Weather.MAX_DROPS)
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
        val halo = makeQuadTile(146)
        val moonQuads = Array(8) { makeQuadTile(138 + it) }
        val ids = IntArray(10)
        GL.glGenBuffers(10, ids, 0)
        sunQuadVbo = ids[0]
        haloQuadVbo = ids[1]
        for (phase in 0 until 8) moonPhaseVbos[phase] = ids[2 + phase]
        GL.glBindBuffer(GL.GL_ARRAY_BUFFER, sunQuadVbo)
        GL.glBufferData(GL.GL_ARRAY_BUFFER, sun.size * 4, floatBuffer(sun), GL.GL_STATIC_DRAW)
        GL.glBindBuffer(GL.GL_ARRAY_BUFFER, haloQuadVbo)
        GL.glBufferData(GL.GL_ARRAY_BUFFER, halo.size * 4, floatBuffer(halo), GL.GL_STATIC_DRAW)
        for (phase in 0 until 8) {
            GL.glBindBuffer(GL.GL_ARRAY_BUFFER, moonPhaseVbos[phase])
            GL.glBufferData(GL.GL_ARRAY_BUFFER, moonQuads[phase].size * 4, floatBuffer(moonQuads[phase]), GL.GL_STATIC_DRAW)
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

        // Precipitation buffer: rain streaks and snow specks, refilled every wet frame
        run {
            val rids = IntArray(1)
            GL.glGenBuffers(1, rids, 0)
            rainVbo = rids[0]
            GL.glBindBuffer(GL.GL_ARRAY_BUFFER, rainVbo)
            GL.glBufferData(GL.GL_ARRAY_BUFFER, rainVerts.size * 4, null, GL.GL_DYNAMIC_DRAW)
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
        // Sky quads carry no normals and are light sources, so never shade them
        GL.glUniform1f(tUsunShade, 0f)
        // Sun/moon/cloud billboards must stay smooth: no per-block surface detail on them
        GL.glUniform1f(tUsurfaceDetail, 0f)
        GL.glDisableVertexAttribArray(tAnrm)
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

    /**
     * Billboard for a celestial body: it faces the camera, but keeps celestial north (Z) as its up
     * axis, so the sun and moon never spin as they cross the zenith. A camera-facing billboard built
     * from the world up axis degenerates when you look straight up at the noon sun, which is what made
     * the sun look like a spinning wheel.
     */
    private fun celestialBillboard(out: Mat4, cx: Double, cy: Double, cz: Double, size: Double) {
        var fx = cx - game.camX
        var fy = cy - game.camY
        var fz = cz - game.camZ
        val fl = Math.sqrt(fx * fx + fy * fy + fz * fz).coerceAtLeast(1e-6)
        fx /= fl; fy /= fl; fz /= fl
        // right = normalize(cross(north, forward)) with north = (0, 0, 1)
        var rx = -fy
        var ry = fx
        var rz = 0.0
        var rl = Math.sqrt(rx * rx + ry * ry)
        if (rl < 1e-4) {
            // Looking straight along the north axis: fall back to the world up axis
            rx = 1.0; ry = 0.0; rz = 0.0
            rl = 1.0
        }
        rx /= rl; ry /= rl; rz /= rl
        // up = cross(forward, right)
        val ux = fy * rz - fz * ry
        val uy = fz * rx - fx * rz
        val uz = fx * ry - fy * rx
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

    /**
     * Sun colour, hemisphere ambient, water response and surface detail — shared by every terrain
     * draw of the frame, so sunlight, shade and the water surface all follow the same sun.
     */
    private fun applyLightingUniforms() {
        val pack = game.shaderPack()
        GL.glUniform3f(tUsunColor, game.sunLightR, game.sunLightG, game.sunLightB)
        GL.glUniform3f(tUskyColor, game.skyR, game.skyG, game.skyB)
        GL.glUniform3f(
            tUgroundColor,
            game.skyR * 0.42f,
            game.skyG * 0.40f,
            game.skyB * 0.36f,
        )
        GL.glUniform1f(tUsurfaceDetail, pack.surfaceDetail)
        GL.glUniform1f(tUtime, game.cloudTime.toFloat())
        GL.glUniform1f(tUwaterMix, 0f)
        GL.glUniform1f(tUwaterFresnel, pack.waterFresnel)
        GL.glUniform1f(tUwaterSpecular, pack.waterSpecular)
    }

    /** Applies the active shader pack's colour grading to the terrain program. */
    private fun setTerrainGrading() {
        val pack = game.shaderPack()
        // With post-processing on, grading happens once in the composite pass; doing it twice
        // would double the contrast and saturation (which is all the old toggle effectively did).
        val inPass = !postActive
        GL.glUniform1f(tUexposure, if (inPass) pack.exposure else 1f)
        GL.glUniform1f(tUcontrast, if (inPass) pack.contrast else 1f)
        GL.glUniform1f(tUsaturation, if (inPass) pack.saturation else 1f)
        GL.glUniform1f(tUwarmth, if (inPass) pack.warmth else 0f)
        GL.glUniform1f(tUfilmic, if (inPass) pack.filmic else 0f)
        GL.glUniform1f(tUvignette, if (inPass) pack.vignette else 0f)
        GL.glUniform1f(tUdither, if (inPass) pack.dither else 0f)
        GL.glUniform2f(tUresolution, surfaceW.toFloat(), surfaceH.toFloat())
    }

    /** Applies the active shader pack's colour grading to the entity/viewmodel program. */
    private fun setSolidGrading() {
        val pack = game.shaderPack()
        val inPass = !postActive
        GL.glUniform1f(sUexposure, if (inPass) pack.exposure else 1f)
        GL.glUniform1f(sUcontrast, if (inPass) pack.contrast else 1f)
        GL.glUniform1f(sUsaturation, if (inPass) pack.saturation else 1f)
        GL.glUniform1f(sUwarmth, if (inPass) pack.warmth else 0f)
        GL.glUniform1f(sUfilmic, if (inPass) pack.filmic else 0f)
        GL.glUniform1f(sUvignette, if (inPass) pack.vignette else 0f)
        GL.glUniform1f(sUdither, if (inPass) pack.dither else 0f)
        GL.glUniform2f(sUresolution, surfaceW.toFloat(), surfaceH.toFloat())
    }

    // ------------------------------------------------------- post-processing

    /** Creates (or recreates) the scene + bloom render targets for the current surface size. */
    private fun ensurePostTargets(w: Int, h: Int) {
        if (postReady && w == postW && h == postH) return
        destroyPostTargets()
        postW = w
        postH = h
        bloomW = Math.max(1, w / 4)
        bloomH = Math.max(1, h / 4)
        try {
            sceneTex = createColorTexture(w, h)
            sceneFbo = createFbo(sceneTex, withDepth = true)
            bloomTexA = createColorTexture(bloomW, bloomH)
            bloomFboA = createFbo(bloomTexA, withDepth = false)
            bloomTexB = createColorTexture(bloomW, bloomH)
            bloomFboB = createFbo(bloomTexB, withDepth = false)
            postReady = sceneFbo != 0 && bloomFboA != 0 && bloomFboB != 0
        } catch (t: Throwable) {
            lastError = "post targets: ${t.message}"
            postReady = false
        }
        GL.glBindFramebuffer(GL.GL_FRAMEBUFFER, 0)
    }

    private fun createColorTexture(w: Int, h: Int): Int {
        val tex = IntArray(1)
        GL.glGenTextures(1, tex, 0)
        GL.glBindTexture(GL.GL_TEXTURE_2D, tex[0])
        GL.glTexImage2D(GL.GL_TEXTURE_2D, 0, GL.GL_RGBA, w, h, 0, GL.GL_RGBA, GL.GL_UNSIGNED_BYTE, null)
        GL.glTexParameteri(GL.GL_TEXTURE_2D, GL.GL_TEXTURE_MIN_FILTER, GL.GL_LINEAR)
        GL.glTexParameteri(GL.GL_TEXTURE_2D, GL.GL_TEXTURE_MAG_FILTER, GL.GL_LINEAR)
        GL.glTexParameteri(GL.GL_TEXTURE_2D, GL.GL_TEXTURE_WRAP_S, GL.GL_CLAMP_TO_EDGE)
        GL.glTexParameteri(GL.GL_TEXTURE_2D, GL.GL_TEXTURE_WRAP_T, GL.GL_CLAMP_TO_EDGE)
        GL.glBindTexture(GL.GL_TEXTURE_2D, 0)
        return tex[0]
    }

    private fun createFbo(colorTex: Int, withDepth: Boolean): Int {
        val fbo = IntArray(1)
        GL.glGenFramebuffers(1, fbo, 0)
        GL.glBindFramebuffer(GL.GL_FRAMEBUFFER, fbo[0])
        GL.glFramebufferTexture2D(GL.GL_FRAMEBUFFER, GL.GL_COLOR_ATTACHMENT0, GL.GL_TEXTURE_2D, colorTex, 0)
        if (withDepth) {
            val rb = IntArray(1)
            GL.glGenRenderbuffers(1, rb, 0)
            sceneDepthRb = rb[0]
            GL.glBindRenderbuffer(GL.GL_RENDERBUFFER, sceneDepthRb)
            GL.glRenderbufferStorage(GL.GL_RENDERBUFFER, GL.GL_DEPTH_COMPONENT16, postW, postH)
            GL.glFramebufferRenderbuffer(GL.GL_FRAMEBUFFER, GL.GL_DEPTH_ATTACHMENT, GL.GL_RENDERBUFFER, sceneDepthRb)
        }
        val status = GL.glCheckFramebufferStatus(GL.GL_FRAMEBUFFER)
        GL.glBindFramebuffer(GL.GL_FRAMEBUFFER, 0)
        if (status != GL.GL_FRAMEBUFFER_COMPLETE) {
            lastError = "framebuffer incomplete: $status"
            return 0
        }
        return fbo[0]
    }

    private fun destroyPostTargets() {
        if (sceneFbo != 0) GL.glDeleteFramebuffers(1, intArrayOf(sceneFbo), 0)
        if (bloomFboA != 0) GL.glDeleteFramebuffers(1, intArrayOf(bloomFboA), 0)
        if (bloomFboB != 0) GL.glDeleteFramebuffers(1, intArrayOf(bloomFboB), 0)
        if (sceneTex != 0) GL.glDeleteTextures(1, intArrayOf(sceneTex), 0)
        if (bloomTexA != 0) GL.glDeleteTextures(1, intArrayOf(bloomTexA), 0)
        if (bloomTexB != 0) GL.glDeleteTextures(1, intArrayOf(bloomTexB), 0)
        if (sceneDepthRb != 0) GL.glDeleteRenderbuffers(1, intArrayOf(sceneDepthRb), 0)
        sceneFbo = 0; bloomFboA = 0; bloomFboB = 0
        sceneTex = 0; bloomTexA = 0; bloomTexB = 0; sceneDepthRb = 0
        postReady = false
        postW = 0; postH = 0
    }

    /** Draws the fullscreen triangle with the given position attribute location. */
    private fun drawFullscreen(attrib: Int) {
        GL.glBindBuffer(GL.GL_ARRAY_BUFFER, skyQuadVbo)
        GL.glEnableVertexAttribArray(attrib)
        GL.glVertexAttribPointer(attrib, 2, GL.GL_FLOAT, false, 8, 0)
        GL.glDrawArrays(GL.GL_TRIANGLES, 0, 3)
        GL.glDisableVertexAttribArray(attrib)
    }

    /** Projects a world point to screen UV, or null when behind the camera. */
    private fun projectToScreen(x: Double, y: Double, z: Double): DoubleArray? {
        val m = vpMat.m
        val cx = m[0] * x + m[4] * y + m[8] * z + m[12]
        val cy = m[1] * x + m[5] * y + m[9] * z + m[13]
        val cw = m[3] * x + m[7] * y + m[11] * z + m[15]
        if (cw <= 0.0001) return null
        return doubleArrayOf(cx / cw * 0.5 + 0.5, cy / cw * 0.5 + 0.5)
    }

    /** Bright pass, two-pass blur, then the graded composite to the screen. */
    private fun runPostProcess(sunWorldX: Double, sunWorldY: Double, sunAlpha: Float) {
        val pack = game.shaderPack()
        GL.glDisable(GL.GL_DEPTH_TEST)
        GL.glDisable(GL.GL_BLEND)
        GL.glDepthMask(false)

        // 1. Bright pass -> bloom A
        GL.glBindFramebuffer(GL.GL_FRAMEBUFFER, bloomFboA)
        GL.glViewport(0, 0, bloomW, bloomH)
        GL.glUseProgram(brightProgram)
        GL.glActiveTexture(GL.GL_TEXTURE0)
        GL.glBindTexture(GL.GL_TEXTURE_2D, sceneTex)
        GL.glUniform1i(pSrc, 0)
        GL.glUniform1f(pThreshold, 0.75f)
        drawFullscreen(pApos)

        // 2. Horizontal blur A -> B, vertical blur B -> A
        GL.glUseProgram(blurProgram)
        GL.glUniform1i(pSrc, 0)
        GL.glBindFramebuffer(GL.GL_FRAMEBUFFER, bloomFboB)
        GL.glActiveTexture(GL.GL_TEXTURE0)
        GL.glBindTexture(GL.GL_TEXTURE_2D, bloomTexA)
        GL.glUniform2f(pDir, 1f / bloomW, 0f)
        drawFullscreen(bApos)

        GL.glBindFramebuffer(GL.GL_FRAMEBUFFER, bloomFboA)
        GL.glBindTexture(GL.GL_TEXTURE_2D, bloomTexB)
        GL.glUniform2f(pDir, 0f, 1f / bloomH)
        drawFullscreen(bApos)

        // 3. Composite to the screen
        GL.glBindFramebuffer(GL.GL_FRAMEBUFFER, 0)
        GL.glViewport(0, 0, surfaceW, surfaceH)
        GL.glUseProgram(compositeProgram)
        GL.glActiveTexture(GL.GL_TEXTURE0)
        GL.glBindTexture(GL.GL_TEXTURE_2D, sceneTex)
        GL.glUniform1i(cScene, 0)
        GL.glActiveTexture(GL.GL_TEXTURE1)
        GL.glBindTexture(GL.GL_TEXTURE_2D, bloomTexA)
        GL.glUniform1i(cBloom, 1)
        GL.glActiveTexture(GL.GL_TEXTURE0)
        GL.glUniform1f(cStrength, pack.bloomStrength)
        GL.glUniform1f(cExposure, pack.exposure)
        GL.glUniform1f(cContrast, pack.contrast)
        GL.glUniform1f(cSaturation, pack.saturation)
        GL.glUniform1f(cWarmth, pack.warmth)
        GL.glUniform1f(cFilmic, pack.filmic)
        GL.glUniform1f(cVignette, pack.vignette)
        GL.glUniform1f(cDither, pack.dither)
        GL.glUniform1f(cSharpen, pack.sharpen)
        GL.glUniform1f(cSplitWarm, pack.splitWarm)
        GL.glUniform1f(cSplitCool, pack.splitCool)
        GL.glUniform2f(cResolution, surfaceW.toFloat(), surfaceH.toFloat())
        val glow = sunAlpha * pack.sunGlow
        val sunScreen = if (glow > 0.01f) projectToScreen(sunWorldX, sunWorldY, sunWorldZ) else null
        if (sunScreen != null && sunScreen[0] in -0.4..1.4 && sunScreen[1] in -0.4..1.4) {
            GL.glUniform3f(cSunScreen, sunScreen[0].toFloat(), sunScreen[1].toFloat(), glow)
        } else {
            GL.glUniform3f(cSunScreen, 0f, 0f, 0f)
        }
        drawFullscreen(cApos)

        GL.glEnable(GL.GL_DEPTH_TEST)
        GL.glDepthMask(true)
    }

    /** Draws the gradient sky (replaces the flat clear colour). */
    private fun drawSkyGradient() {
        if (skyProgram == 0) return
        GL.glUseProgram(skyProgram)
        GL.glUniform3f(kUzenith, game.skyR, game.skyG, game.skyB)
        // Horizon is the sky colour lifted towards a soft haze
        GL.glUniform3f(
            kUhorizon,
            (game.skyR + (1f - game.skyR) * 0.45f),
            (game.skyG + (1f - game.skyG) * 0.42f),
            (game.skyB + (1f - game.skyB) * 0.30f),
        )
        val horizonY = SkyGradient.horizonScreenY(
            Math.toRadians(game.pitch),
            Math.toRadians(game.getFov()),
        )
        GL.glUniform1f(kUhorizonY, horizonY.toFloat())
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
                    val interleaved = interleave(sub.opaquePositions, sub.opaqueUvs, sub.opaqueColors, sub.opaqueNormals)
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
                    val interleaved = interleave(sub.waterPositions, sub.waterUvs, sub.waterColors, sub.waterNormals)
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

    private fun interleave(pos: FloatArray, uv: FloatArray, col: FloatArray, nrm: FloatArray): FloatArray {
        val vertCount = pos.size / 3
        val out = FloatArray(vertCount * 11)
        for (v in 0 until vertCount) {
            out[v * 11] = pos[v * 3]
            out[v * 11 + 1] = pos[v * 3 + 1]
            out[v * 11 + 2] = pos[v * 3 + 2]
            out[v * 11 + 3] = uv[v * 2]
            out[v * 11 + 4] = uv[v * 2 + 1]
            out[v * 11 + 5] = col[v * 3]
            out[v * 11 + 6] = col[v * 3 + 1]
            out[v * 11 + 7] = col[v * 3 + 2]
            out[v * 11 + 8] = nrm[v * 3]
            out[v * 11 + 9] = nrm[v * 3 + 1]
            out[v * 11 + 10] = nrm[v * 3 + 2]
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

        renderShadowPass()

        // When post-processing is available, the whole scene renders into an offscreen target so
        // bloom and the graded composite can be applied once at the end of the frame.
        ensurePostTargets(surfaceW, surfaceH)
        postActive = postReady
        if (postActive) {
            GL.glBindFramebuffer(GL.GL_FRAMEBUFFER, sceneFbo)
            GL.glViewport(0, 0, postW, postH)
        }

        GL.glClearColor(game.skyR, game.skyG, game.skyB, 1f)
        GL.glClear(GL.GL_COLOR_BUFFER_BIT or GL.GL_DEPTH_BUFFER_BIT)

        // Camera matrices
        val fovRad = Math.toRadians(game.getFov())
        // Far plane must reach the configured render distance, otherwise chunks beyond ~240
        // blocks were clipped away no matter what the slider said.
        val farPlane = Math.max(240.0, game.renderRadius * CHUNK_SIZE * 1.35)
        projMat.setPerspective(fovRad, game.camAspect, 0.1, farPlane)
        viewMat.setLookAt(
            game.camX, game.camY, game.camZ,
            game.camTargetX, game.camTargetY, game.camTargetZ,
            0.0, 1.0, 0.0,
        )
        Mat4.multiply(vpMat, projMat, viewMat)

        // Terrain sunlight: uniforms shared by every terrain draw this frame. Sky, clouds and cracks
        // keep uSunShade at 0 so they are not lit as if they were blocks.
        GL.glUseProgram(terrainProgram)
        GL.glUniformMatrix4fv(tUlightVp, 1, false, lightVp.m, 0)
        GL.glUniform3f(tUsunDir, game.sunDirX.toFloat(), game.sunDirY.toFloat(), game.sunDirZ.toFloat())
        GL.glUniform1f(tUsunStrength, game.sunStrength)
        GL.glUniform1f(tUshadowOn, if (shadowActive) 1f else 0f)
        GL.glActiveTexture(GL.GL_TEXTURE1)
        GL.glBindTexture(GL.GL_TEXTURE_2D, shadowTex)
        GL.glUniform1i(tUshadow, 1)
        GL.glActiveTexture(GL.GL_TEXTURE0)
        GL.glUniform1f(tUsunShade, 0f)
        GL.glUniform3f(tUchunkOrigin, 0f, 0f, 0f)
        applyLightingUniforms()

        // Gradient atmosphere first: it replaces the flat clear colour as the sky
        drawSkyGradient()

        // ---- Sky pass (sun, moon, stars, clouds) — drawn first, depth-write off
        // Java celestial angle: one full turn per day, 0 at sunrise, 0.25 at noon
        val skyAngle = game.timeOfDay * Math.PI * 2
        val sunY = game.sunDirY
        val sunDir = doubleArrayOf(game.sunDirX, game.sunDirY, game.sunDirZ)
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

        // Stars are a fixed field on the celestial sphere: they turn once per day around the
        // north-south axis, in step with the sun and moon (Java's star rotation).
        GL.glUseProgram(lineProgram)
        modelMat.setIdentity()
        val cz = kotlin.math.cos(skyAngle)
        val sz = kotlin.math.sin(skyAngle)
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
                val pack = game.shaderPack()
                // Halo first (large, soft), then a bright core: a sun with a glow, not a wheel
                celestialBillboard(
                    modelMat,
                    game.camX + sunDir[0] * dist,
                    game.camY + sunDir[1] * dist,
                    game.camZ + sunDir[2] * dist,
                    24.0 * (1.6 + 0.9 * pack.sunGlow.toDouble()),
                )
                drawSkyQuad(haloQuadVbo, modelMat, sunAlpha * (0.20f + 0.25f * pack.sunGlow), 1.10f)
                celestialBillboard(
                    modelMat,
                    game.camX + sunDir[0] * dist,
                    game.camY + sunDir[1] * dist,
                    game.camZ + sunDir[2] * dist,
                    22.0,
                )
                // The sun is a light source, not a lit surface: draw it unshaded
                drawSkyQuad(sunQuadVbo, modelMat, sunAlpha, 1f)
                sunWorldX = game.camX + sunDir[0] * dist
                sunWorldY = game.camY + sunDir[1] * dist
                sunWorldZ = game.camZ + sunDir[2] * dist
                sunAlphaNow = sunAlpha
            }
            val moonAlpha = MathUtils.clamp(-sunY * 3.0 + 0.4, 0.0, 1.0).toFloat()
            if (moonAlpha > 0.01) {
                // Java moon phases, drawn with the same stable celestial orientation as the sun
                celestialBillboard(
                    modelMat,
                    game.camX - sunDir[0] * dist,
                    game.camY - sunDir[1] * dist,
                    game.camZ - sunDir[2] * dist,
                    18.0,
                )
                drawSkyQuad(moonPhaseVbos[game.moonPhase()], modelMat, moonAlpha, 0.9f)
            }
        }

        // Cloud layer: soft shaded bodies with per-cell height, drifting slowly. Clouds crawl at
        // 0.9 blocks/s, so the dynamic buffer is rebuilt at most every 100 ms instead of every
        // frame: a tenth of the upload traffic for the same look.
        if (cloudBuiltAt < 0.0 || game.cloudTime - cloudBuiltAt > 0.1) {
            cloudBuiltAt = game.cloudTime
            cloudVertexCount = buildCloudVertices()
        }
        if (cloudVertexCount > 0) {
            GL.glUseProgram(terrainProgram)
            setTerrainGrading()
            applyLightingUniforms()
            // Clouds are lit by the sky alone: no sun shadow, a bright neutral ambient, and the
            // per-face vertex shading baked by buildCloudVertices carries the volume.
            GL.glUniform1f(tUsunShade, 0f)
            GL.glUniform3f(tUskyColor, 1f, 1f, 1f)
            GL.glUniform3f(tUgroundColor, 0.72f, 0.78f, 0.88f)
            GL.glUniform1f(tUsurfaceDetail, 0f)
            GL.glDisableVertexAttribArray(tAnrm)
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
            GL.glBindBuffer(GL.GL_ELEMENT_ARRAY_BUFFER, cloudQuadIbo)
            GL.glEnableVertexAttribArray(tApos)
            GL.glEnableVertexAttribArray(tAuv)
            GL.glEnableVertexAttribArray(tAcol)
            GL.glVertexAttribPointer(tApos, 3, GL.GL_FLOAT, false, 32, 0)
            GL.glVertexAttribPointer(tAuv, 2, GL.GL_FLOAT, false, 32, 12)
            GL.glVertexAttribPointer(tAcol, 3, GL.GL_FLOAT, false, 32, 20)
            GL.glDrawElements(GL.GL_TRIANGLES, cloudVertexCount / 8, GL.GL_UNSIGNED_INT, 0)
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
        applyLightingUniforms()
        GL.glActiveTexture(GL.GL_TEXTURE0)
        GL.glBindTexture(GL.GL_TEXTURE_2D, atlasTexture)
        GL.glUniform1i(tUtex, 0)
        GL.glUniform3f(tUfogColor, game.fogR, game.fogG, game.fogB)
        GL.glUniform2f(tUfogRange, game.fogNear, game.fogFar)
        GL.glUniform3f(tUcamPos, game.camX.toFloat(), game.camY.toFloat(), game.camZ.toFloat())
        GL.glUniform3f(tUlightMul, game.lightMul, game.lightMul, game.lightMul)
        GL.glUniform1f(tUalpha, 1f)
        GL.glUniform2f(tUuvOffset, 0f, 0f)
        GL.glUniform1f(tUsunShade, 1f)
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
            GL.glUniform3f(tUchunkOrigin, (col.cx * CHUNK_SIZE).toFloat(), 0f, (col.cz * CHUNK_SIZE).toFloat())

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
            GL.glUniform1f(tUsunShade, 0f)
            GL.glUniform3f(tUchunkOrigin, 0f, 0f, 0f)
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
        applyLightingUniforms()
        // Water shades itself: fresnel sky reflection, ripples and a sun glint
        GL.glUniform1f(tUwaterMix, 1f)
        GL.glActiveTexture(GL.GL_TEXTURE0)
        GL.glBindTexture(GL.GL_TEXTURE_2D, atlasTexture)
        GL.glUniform1i(tUtex, 0)
        GL.glUniform3f(tUfogColor, game.fogR, game.fogG, game.fogB)
        GL.glUniform2f(tUfogRange, game.fogNear, game.fogFar)
        GL.glUniform3f(tUcamPos, game.camX.toFloat(), game.camY.toFloat(), game.camZ.toFloat())
        GL.glUniform3f(tUlightMul, game.lightMul, game.lightMul, game.lightMul)
        GL.glUniform1f(tUalpha, game.waterAlpha())
        GL.glUniform1f(tUsunShade, 1f)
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
            GL.glUniform3f(tUchunkOrigin, (col.cx * CHUNK_SIZE).toFloat(), 0f, (col.cz * CHUNK_SIZE).toFloat())
            for (sub in col.subs) {
                if (sub.waterCount > 0) {
                    drawTerrainBuffers(sub.waterVbo, sub.waterIbo, sub.waterCount)
                }
            }
        }
        GL.glDepthMask(true)
        GL.glDisable(GL.GL_BLEND)
        GL.glUniform1f(tUwaterMix, 0f)

        // ---- Precipitation pass (rain streaks / snow specks), blended over the wet world
        val precipitation = game.precipitation
        val wet = game.weatherIntensity
        if (precipitation != Precipitation.NONE && wet > 0.02f && !game.isUnderwaterNow) {
            Weather.collectDrops(game.camX, game.camY, game.camZ, game.cloudTime, wet.toDouble(), precipitation, rainDrops)
            val snow = precipitation == Precipitation.SNOW
            GL.glUseProgram(lineProgram)
            GL.glUniformMatrix4fv(lUvp, 1, false, vpMat.m, 0)
            GL.glUniform4f(
                lUcolor,
                if (snow) 0.94f else 0.62f,
                if (snow) 0.96f else 0.72f,
                1f,
                (if (snow) 0.85f else 0.55f) * wet,
            )
            GL.glUniform1f(lUpointSize, 1f)
            GL.glEnable(GL.GL_BLEND)
            GL.glDepthMask(false)
            GL.glLineWidth(if (snow) 1f else 1.5f)
            var vi = 0
            for (d in rainDrops) {
                for (k in 0 until 6) rainVerts[vi++] = d[k].toFloat()
            }
            if (vi > 0) {
                GL.glBindBuffer(GL.GL_ARRAY_BUFFER, rainVbo)
                GL.glBufferSubData(GL.GL_ARRAY_BUFFER, 0, vi * 4, floatBuffer(rainVerts, vi))
                GL.glEnableVertexAttribArray(lApos)
                GL.glVertexAttribPointer(lApos, 3, GL.GL_FLOAT, false, 12, 0)
                GL.glDrawArrays(GL.GL_LINES, 0, vi / 3)
                GL.glDisableVertexAttribArray(lApos)
            }
            GL.glLineWidth(1f)
            GL.glDepthMask(true)
            GL.glDisable(GL.GL_BLEND)
        }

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

        // ---- Post-processing composite to the screen (bloom, god rays, colour grade)
        if (postActive) {
            runPostProcess(sunWorldX, sunWorldY, sunAlphaNow)
        }
    }

    /**
     * Builds the cloud geometry for the current camera cell and uploads it, returning the number of
     * floats written. Each cell is its own shaded box (bright top, dark underside, mid sides) with
     * its own height and thickness, so the layer reads as volume instead of a flat card.
     */
    private fun buildCloudVertices(): Int {
        val list = ArrayList<DoubleArray>(maxCloudQuads)
        CloudField.collect(game.camX, game.camZ, game.cloudTime, list)
        if (list.isEmpty()) return 0
        val uv = tileUv(56)
        val u0 = uv[0].toFloat(); val v0 = uv[1].toFloat(); val u1 = uv[2].toFloat(); val v1 = uv[3].toFloat()
        var vi = 0

        fun pushQuad(
            shade: Float,
            ax: Float, ay: Float, az: Float,
            bx: Float, by: Float, bz: Float,
            cx: Float, cy: Float, cz: Float,
            dx: Float, dy: Float, dz: Float,
        ) {
            if (vi + 48 > cloudVerts.size) return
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
                cloudVerts[vi++] = shade; cloudVerts[vi++] = shade; cloudVerts[vi++] = shade
            }
        }

        for (c in list) {
            val x0 = c[0].toFloat(); val z0 = c[1].toFloat()
            val x1 = c[2].toFloat(); val z1 = c[3].toFloat()
            val yBottom = c[4].toFloat(); val yTop = c[5].toFloat()
            val cellX = c[6].toInt(); val cellZ = c[7].toInt()
            // Top catches the sky, underside stays dark, sides sit between them
            pushQuad(0.96f, x0, yTop, z0, x0, yTop, z1, x1, yTop, z1, x1, yTop, z0)
            pushQuad(0.58f, x0, yBottom, z0, x1, yBottom, z0, x1, yBottom, z1, x0, yBottom, z1)
            // A wall is drawn unless the neighbour already covers this vertical span: then it is
            // hidden inside the merged body, and drawing it again would put the same face in the
            // buffer twice (two blended layers along every seam between cells of equal height).
            if (!CloudField.covers(cellX - 1, cellZ, c[4], c[5])) {
                pushQuad(0.76f, x0, yBottom, z0, x0, yBottom, z1, x0, yTop, z1, x0, yTop, z0)
            }
            if (!CloudField.covers(cellX + 1, cellZ, c[4], c[5])) {
                pushQuad(0.76f, x1, yBottom, z1, x1, yBottom, z0, x1, yTop, z0, x1, yTop, z1)
            }
            if (!CloudField.covers(cellX, cellZ - 1, c[4], c[5])) {
                pushQuad(0.68f, x1, yBottom, z0, x0, yBottom, z0, x0, yTop, z0, x1, yTop, z0)
            }
            if (!CloudField.covers(cellX, cellZ + 1, c[4], c[5])) {
                pushQuad(0.68f, x0, yBottom, z1, x1, yBottom, z1, x1, yTop, z1, x0, yTop, z1)
            }
        }
        GL.glBindBuffer(GL.GL_ARRAY_BUFFER, cloudQuadVbo)
        GL.glBufferSubData(GL.GL_ARRAY_BUFFER, 0, vi * 4, floatBuffer(cloudVerts, vi))
        return vi
    }

    private fun drawTerrainBuffers(vbo: Int, ibo: Int, indexCount: Int) {
        GL.glBindBuffer(GL.GL_ARRAY_BUFFER, vbo)
        GL.glBindBuffer(GL.GL_ELEMENT_ARRAY_BUFFER, ibo)
        GL.glEnableVertexAttribArray(tApos)
        GL.glEnableVertexAttribArray(tAuv)
        GL.glEnableVertexAttribArray(tAcol)
        GL.glEnableVertexAttribArray(tAnrm)
        GL.glVertexAttribPointer(tApos, 3, GL.GL_FLOAT, false, TERRAIN_STRIDE, 0)
        GL.glVertexAttribPointer(tAuv, 2, GL.GL_FLOAT, false, TERRAIN_STRIDE, 12)
        GL.glVertexAttribPointer(tAcol, 3, GL.GL_FLOAT, false, TERRAIN_STRIDE, 20)
        GL.glVertexAttribPointer(tAnrm, 3, GL.GL_FLOAT, false, TERRAIN_STRIDE, 32)
        GL.glDrawElements(GL.GL_TRIANGLES, indexCount, GL.GL_UNSIGNED_INT, 0)
        GL.glDisableVertexAttribArray(tApos)
        GL.glDisableVertexAttribArray(tAuv)
        GL.glDisableVertexAttribArray(tAcol)
        GL.glDisableVertexAttribArray(tAnrm)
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
