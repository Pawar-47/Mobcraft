package com.terravox.mobcraft

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.opengl.GLSurfaceView
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.SeekBar
import android.widget.ScrollView
import android.widget.TextView
import com.terravox.mobcraft.engine.BlockId
import com.terravox.mobcraft.engine.CRAFTING_RECIPES
import com.terravox.mobcraft.engine.ITEM_REGISTRY
import com.terravox.mobcraft.engine.ItemId
import com.terravox.mobcraft.engine.SettlerProfession
import com.terravox.mobcraft.engine.itemDef
import com.terravox.mobcraft.game.Atlas
import com.terravox.mobcraft.game.CameraMode
import com.terravox.mobcraft.game.GameMode
import com.terravox.mobcraft.game.GLRenderer
import com.terravox.mobcraft.game.GraphicsTier
import com.terravox.mobcraft.game.HudSnapshot
import com.terravox.mobcraft.game.InventorySlot
import com.terravox.mobcraft.game.PROFESSION_TRADES
import com.terravox.mobcraft.game.SavedWorldData
import com.terravox.mobcraft.game.ShaderPacks
import com.terravox.mobcraft.game.SfxEngine
import com.terravox.mobcraft.game.VoxelGame
import com.terravox.mobcraft.controls.ControlEditorSheet
import com.terravox.mobcraft.controls.ControlProfileSet
import com.terravox.mobcraft.controls.ControlSink
import com.terravox.mobcraft.controls.ControlStore
import com.terravox.mobcraft.controls.TouchControlsView
import kotlin.math.hypot

class GameActivity : Activity(), VoxelGame.Callbacks {

    private val ui = Handler(Looper.getMainLooper())
    private val sfx = SfxEngine()
    private lateinit var game: VoxelGame
    private lateinit var glView: GLSurfaceView
    private lateinit var renderer: GLRenderer

    private lateinit var root: FrameLayout
    private var titleLayer: LinearLayout? = null
    private var hudLayer: FrameLayout? = null
    private var touchOverlay: TouchOverlay? = null
    private var touchControls: TouchControlsView? = null
    private var controlEditor: ControlEditorSheet? = null
    private lateinit var controlStore: ControlStore
    private var controlProfiles: ControlProfileSet = ControlProfileSet.defaults()
    private var craftLayer: View? = null
    private var tradeLayer: View? = null
    private var deathLayer: View? = null
    private var pauseLayer: View? = null
    private var underwaterTint: View? = null
    private var damageFlash: View? = null
    private var saveNotice: TextView? = null

    private var biomeText: TextView? = null
    private var coordsText: TextView? = null
    private var settlementText: TextView? = null
    private var healthBar: ProgressBar? = null
    private var hungerBar: ProgressBar? = null
    private var targetText: TextView? = null
    private var targetProgress: ProgressBar? = null
    private var hotbarSlots: Array<ItemSlotView?> = arrayOfNulls(9)
    private var sneakButton: Button? = null
    private var talkButton: Button? = null
    private var jumpButton: Button? = null
    private var flyDownButton: Button? = null
    private var cameraButton: Button? = null
    private var fpsText: TextView? = null
    private var titleStatus: TextView? = null

    private lateinit var seedInput: EditText
    private var modeButtonSurvival: Button? = null
    private var modeButtonCreative: Button? = null
    private var continueButton: Button? = null
    private var titleMuteButton: Button? = null

    private var screen = "title" // title | playing
    private var paused = false
    private var showCraft = false
    private var activeSettler: Pair<String, String>? = null
    private var savedWorld: SavedWorldData? = null
    private var selectedMode = GameMode.SURVIVAL
    private var muted = false
    private var lastHealthShown = 20

    private val autosave = object : Runnable {
        override fun run() {
            if (screen == "playing") {
                // Saving walks delta edits and chunk mirrors owned by the GL thread
                game.postAction { game.saveNow() }
                ui.postDelayed(this, 18000)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        installCrashReporter()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        game = VoxelGame(filesDir, this, sfx)
        glView = GLSurfaceView(this)
        glView.setEGLContextClientVersion(3)
        // Opaque RGB888 + 24-bit depth: an alpha surface composites oddly on some GPUs
        glView.setEGLConfigChooser(8, 8, 8, 0, 24, 0)
        glView.setPreserveEGLContextOnPause(true)
        renderer = GLRenderer(game, glView)
        glView.setRenderer(renderer)
        glView.renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY
        game.renderBridge = renderer

        buildUi()
        setSelectedMode(GameMode.SURVIVAL)
        savedWorld = game.loadSavedWorld()
        showTitle(true)
        refreshContinueButton()
        lastCrashSummary()?.let { titleStatus?.text = "previous crash: $it" }
    }

    // ------------------------------------------------------------------ UI

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    /**
     * Records every uncaught exception to filesDir/last_crash.txt. A crash on a worker or the
     * GL thread is also shown on screen (the process is kept alive) so it can be read and reported.
     */
    private fun installCrashReporter() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            val sw = java.io.StringWriter()
            error.printStackTrace(java.io.PrintWriter(sw))
            val trace = sw.toString()
            try {
                java.io.File(filesDir, "last_crash.txt").writeText(trace)
            } catch (ignored: Throwable) {
            }
            if (thread !== Looper.getMainLooper().thread) {
                ui.post { showCrashTrace(trace) }
            } else {
                previous?.uncaughtException(thread, error)
            }
        }
    }

    private fun showCrashTrace(trace: String) {
        val tv = TextView(this).apply {
            text = "CRASH (screenshot this)\n\n$trace"
            setTextIsSelectable(true)
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.BLACK)
            textSize = 8f
            setPadding(dp(6), dp(6), dp(6), dp(6))
        }
        val scroller = ScrollView(this)
        scroller.addView(tv)
        setContentView(scroller)
    }

    private fun lastCrashSummary(): String? {
        val file = java.io.File(filesDir, "last_crash.txt")
        if (!file.exists()) return null
        val first = file.readLines().firstOrNull { it.isNotBlank() && !it.startsWith("java.") && !it.startsWith("\tat ") }
            ?: return "previous crash recorded"
        return first.take(120)
    }

    private fun buildUi() {
        root = FrameLayout(this)
        root.setBackgroundColor(Color.parseColor("#020617"))
        setContentView(root)

        // GL surface first (bottom), then touch overlay (routes stick/look), then layers
        root.addView(glView, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        buildTouchOverlay()
        buildTitleLayer()
        buildHudLayer()
    }

    private fun buildTitleLayer() {
        val layer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(0x99020617.toInt())
            setPadding(dp(24), dp(24), dp(24), dp(24))
        }

        val title = TextView(this).apply {
            text = "MOBCRAFT"
            setTextColor(Color.WHITE)
            textSize = 32f
            gravity = Gravity.CENTER
            letterSpacing = 0.15f
            setShadowLayer(6f, 0f, 2f, Color.parseColor("#38bdf8"))
        }
        val subtitle = TextView(this).apply {
            text = "PROCEDURAL VOXEL FRONTIER — NATIVE ANDROID"
            setTextColor(Color.parseColor("#94a3b8"))
            textSize = 10f
            gravity = Gravity.CENTER
            letterSpacing = 0.2f
        }
        layer.addView(title)
        layer.addView(subtitle, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(2) })

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(16), dp(20), dp(16))
            setBackgroundColor(0xE60f172a.toInt())
        }

        val presetsRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val presets = listOf("TERRA-409", "AETHER-PEAKS", "VERDANT-BASIN")
        for (p in presets) {
            presetsRow.addView(
                Button(this).apply {
                    text = p
                    textSize = 10f
                    isAllCaps = false
                    setOnClickListener { seedInput.setText(p) }
                },
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(4) },
            )
        }
        card.addView(presetsRow)

        seedInput = EditText(this).apply {
            hint = "Enter world seed..."
            setText("TERRA-409")
            setTextSize(14f)
            setSingleLine(true)
        }
        card.addView(seedInput)

        val modeRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        modeButtonSurvival = Button(this).apply {
            text = "SURVIVAL"
            textSize = 11f
            setOnClickListener { setSelectedMode(GameMode.SURVIVAL) }
        }
        modeButtonCreative = Button(this).apply {
            text = "CREATIVE FLIGHT"
            textSize = 11f
            setOnClickListener { setSelectedMode(GameMode.CREATIVE) }
        }
        modeRow.addView(modeButtonSurvival, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(4) })
        modeRow.addView(modeButtonCreative, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        card.addView(modeRow)

        continueButton = Button(this).apply {
            text = "CONTINUE SAVED WORLD"
            textSize = 13f
            setBackgroundColor(Color.parseColor("#10b981"))
            setTextColor(Color.BLACK)
            setOnClickListener { resumeSavedWorld() }
        }
        card.addView(
            continueButton,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(10) },
        )

        val startButton = Button(this).apply {
            text = "ENTER WORLD"
            textSize = 13f
            setBackgroundColor(Color.parseColor("#10b981"))
            setTextColor(Color.BLACK)
            setOnClickListener { startNewWorld() }
        }
        card.addView(
            startButton,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(6) },
        )

        titleMuteButton = Button(this).apply {
            text = if (muted) "SOUND: OFF" else "SOUND: ON"
            textSize = 11f
            isAllCaps = false
            setOnClickListener { toggleMute() }
        }
        card.addView(
            titleMuteButton,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(6) },
        )

        layer.addView(
            card,
            LinearLayout.LayoutParams(dp(360), ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(18) },
        )

        val hint = TextView(this).apply {
            text = "Left stick Move · Drag Look · MINE hold · PLACE · JUMP · SNEAK · CRAFT · TALK near settlers"
            setTextColor(Color.parseColor("#cbd5e1"))
            textSize = 10f
            gravity = Gravity.CENTER
        }
        layer.addView(
            hint,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(16) },
        )

        val status = TextView(this).apply {
            text = "starting world…"
            setTextColor(Color.parseColor("#7dd3fc"))
            textSize = 9f
            gravity = Gravity.CENTER
        }
        titleStatus = status
        layer.addView(
            status,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(4) },
        )

        titleLayer = layer
        root.addView(layer, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
    }

    private fun setSelectedMode(mode: GameMode) {
        selectedMode = mode
        val activeColor = if (mode == GameMode.SURVIVAL) "#10b981" else "#0ea5e9"
        modeButtonSurvival?.setBackgroundColor(if (mode == GameMode.SURVIVAL) Color.parseColor(activeColor) else Color.parseColor("#1e293b"))
        modeButtonSurvival?.setTextColor(if (mode == GameMode.SURVIVAL) Color.BLACK else Color.parseColor("#94a3b8"))
        modeButtonCreative?.setBackgroundColor(if (mode == GameMode.CREATIVE) Color.parseColor(activeColor) else Color.parseColor("#1e293b"))
        modeButtonCreative?.setTextColor(if (mode == GameMode.CREATIVE) Color.BLACK else Color.parseColor("#94a3b8"))
    }

    private fun refreshContinueButton() {
        continueButton?.visibility = if (savedWorld != null) View.VISIBLE else View.GONE
        if (savedWorld != null) {
            continueButton?.text = "CONTINUE SAVED WORLD (${savedWorld!!.seed})"
        }
    }

    private fun buildHudLayer() {
        val layer = FrameLayout(this)

        // Top-left status cluster
        val status = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), dp(8), dp(10), dp(8))
            setBackgroundColor(0xD90f172a.toInt())
        }
        biomeText = TextView(this).apply {
            setTextColor(Color.parseColor("#6ee7b7"))
            textSize = 12f
            text = "—"
        }
        coordsText = TextView(this).apply {
            setTextColor(Color.parseColor("#cbd5e1"))
            textSize = 10f
            text = ""
            typeface = android.graphics.Typeface.MONOSPACE
        }
        settlementText = TextView(this).apply {
            setTextColor(Color.parseColor("#fcd34d"))
            textSize = 10f
            text = ""
            visibility = View.GONE
        }
        healthBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 20
            progress = 20
            progressTintList = android.content.res.ColorStateList.valueOf(Color.parseColor("#f43f5e"))
            layoutDirection = View.LAYOUT_DIRECTION_LTR
        }
        hungerBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 20
            progress = 20
            progressTintList = android.content.res.ColorStateList.valueOf(Color.parseColor("#fbbf24"))
        }
        fpsText = TextView(this).apply {
            setTextColor(Color.parseColor("#64748b"))
            textSize = 9f
        }
        status.addView(biomeText)
        status.addView(coordsText)
        status.addView(settlementText)
        status.addView(healthBar, LinearLayout.LayoutParams(dp(96), dp(10)).apply { topMargin = dp(3) })
        status.addView(hungerBar, LinearLayout.LayoutParams(dp(80), dp(10)).apply { topMargin = dp(3) })
        status.addView(fpsText)

        layer.addView(
            status,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                gravity = Gravity.TOP or Gravity.START
                setMargins(dp(10), dp(10), 0, 0)
            },
        )

        // Top-right controls
        val controls = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        saveNotice = TextView(this).apply {
            setTextColor(Color.parseColor("#6ee7b7"))
            textSize = 11f
            text = "World Saved"
            visibility = View.GONE
            setPadding(dp(8), dp(4), dp(8), dp(4))
            setBackgroundColor(0xCC022c22.toInt())
        }
        controls.addView(saveNotice)
        cameraButton = Button(this).apply {
            text = "1P"
            textSize = 10f
            isAllCaps = false
            setOnClickListener { game.postAction { game.cycleCameraMode() } }
        }
        controls.addView(cameraButton)
        val muteBtn = Button(this).apply {
            text = if (muted) "M" else "S"
            textSize = 10f
            isAllCaps = false
            setOnClickListener { toggleMute() }
        }
        controls.addView(muteBtn)
        val pauseBtn = Button(this).apply {
            text = "II"
            textSize = 10f
            isAllCaps = false
            setOnClickListener {
                paused = true
                game.setPaused(true)
                showPause(true)
            }
        }
        val customizeBtn = Button(this).apply {
            text = "CTRL"
            textSize = 10f
            isAllCaps = false
            setOnClickListener { openControlEditor() }
        }
        controls.addView(customizeBtn)
        controls.addView(pauseBtn)
        layer.addView(
            controls,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                gravity = Gravity.TOP or Gravity.END
                setMargins(0, dp(10), dp(10), 0)
            },
        )

        // Center reticle + target readout
        val center = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
        }
        val reticle = View(this).apply {
            setBackgroundColor(Color.WHITE)
        }
        center.addView(
            reticle,
            LinearLayout.LayoutParams(dp(2), dp(2)).apply { gravity = Gravity.CENTER_HORIZONTAL },
        )
        targetText = TextView(this).apply {
            setTextColor(Color.parseColor("#e2e8f0"))
            textSize = 10f
            gravity = Gravity.CENTER
            visibility = View.GONE
            setBackgroundColor(0xB3020617.toInt())
            setPadding(dp(8), dp(2), dp(8), dp(2))
        }
        center.addView(
            targetText,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(6) },
        )
        targetProgress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progress = 0
            progressTintList = android.content.res.ColorStateList.valueOf(Color.parseColor("#fbbf24"))
            visibility = View.GONE
        }
        center.addView(
            targetProgress,
            LinearLayout.LayoutParams(dp(90), dp(8)).apply { gravity = Gravity.CENTER_HORIZONTAL; topMargin = dp(2) },
        )
        layer.addView(
            center,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                gravity = Gravity.CENTER
            },
        )

        // Bottom hotbar
        val hotbarRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(6), dp(6), dp(6), dp(6))
            setBackgroundColor(0xE60f172a.toInt())
        }
        for (i in 0 until 9) {
            val slot = ItemSlotView(this)
            slot.setOnClickListener { game.postAction { game.selectHotbar(i) } }
            hotbarSlots[i] = slot
            hotbarRow.addView(
                slot,
                LinearLayout.LayoutParams(dp(44), dp(44)).apply { marginEnd = dp(3) },
            )
        }
        val craftBtn = Button(this).apply {
            text = "INV"
            textSize = 11f
            setOnClickListener { openCraft(true) }
        }
        hotbarRow.addView(craftBtn, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(44)).apply { marginStart = dp(4) })
        layer.addView(
            hotbarRow,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                bottomMargin = dp(12)
            },
        )

        underwaterTint = View(this).apply {
            setBackgroundColor(0x40164770.toInt())
            visibility = View.GONE
        }
        layer.addView(underwaterTint, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        damageFlash = View(this).apply {
            setBackgroundColor(0x66f43f5e.toInt())
            visibility = View.GONE
        }
        layer.addView(damageFlash, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        buildDeathLayer(layer)
        buildPauseLayer(layer)

        hudLayer = layer
        root.addView(layer, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        layer.visibility = View.GONE
    }

    private fun buildDeathLayer(parent: ViewGroup) {
        val layer = FrameLayout(this).apply {
            setBackgroundColor(0xB99f1239.toInt())
        }
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(24), dp(20), dp(24), dp(20))
            setBackgroundColor(0xF00f172a.toInt())
        }
        card.addView(
            TextView(this).apply {
                text = "YOU FELL IN THE FRONTIER"
                setTextColor(Color.parseColor("#fda4af"))
                textSize = 16f
                gravity = Gravity.CENTER
            },
        )
        card.addView(
            TextView(this).apply {
                text = "Your world modifications remain intact."
                setTextColor(Color.parseColor("#cbd5e1"))
                textSize = 12f
                gravity = Gravity.CENTER
            },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(6) },
        )
        card.addView(
            Button(this).apply {
                text = "RESPAWN AT SAFE GROUND"
                setBackgroundColor(Color.parseColor("#10b981"))
                setTextColor(Color.BLACK)
                setOnClickListener {
                    game.postAction { game.respawnPlayer() }
                    deathLayer?.visibility = View.GONE
                }
            },
            LinearLayout.LayoutParams(dp(260), ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(14) },
        )
        layer.addView(
            card,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER),
        )
        layer.visibility = View.GONE
        deathLayer = layer
        parent.addView(layer, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
    }

    private fun buildPauseLayer(parent: ViewGroup) {
        val layer = FrameLayout(this).apply {
            setBackgroundColor(0xCC020617.toInt())
        }
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(16), dp(20), dp(16))
            setBackgroundColor(0xF00f172a.toInt())
        }
        card.addView(
            TextView(this).apply {
                text = "PAUSED & ANDROID PROFILE"
                setTextColor(Color.WHITE)
                textSize = 15f
            },
        )

        // ---- Compact graphics settings: shader preset, render distance, device tier
        // ---- Shader packs: several built-in presets, switchable at runtime
        card.addView(
            TextView(this).apply {
                text = "SHADER PACK"
                setTextColor(Color.parseColor("#94a3b8"))
                textSize = 10f
            },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(10) },
        )
        val packRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val packButtons = HashMap<Int, Button>()
        for (pack in ShaderPacks.ALL.withIndex()) {
            val b = Button(this).apply {
                text = pack.value.label
                textSize = 9f
                isAllCaps = false
                setOnClickListener {
                    game.postAction { game.setShaderPack(pack.index) }
                    refreshPackButtons(packButtons, pack.index)
                }
            }
            packButtons[pack.index] = b
            packRow.addView(b, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(3) })
        }
        card.addView(packRow)
        refreshPackButtons(packButtons, game.shaderPackIndex)

        // Camera view toggle lives here (Pocket Edition keeps it in settings, not on the HUD)
        val viewToggle = Button(this).apply {
            textSize = 11f
            isAllCaps = false
            setBackgroundColor(Color.parseColor("#1e293b"))
            setTextColor(Color.parseColor("#94a3b8"))
            setOnClickListener {
                game.postAction { game.cycleCameraMode() }
                text = when (game.cameraMode) {
                    CameraMode.FIRST_PERSON -> "View: First person"
                    CameraMode.THIRD_BACK -> "View: Third person (back)"
                    CameraMode.THIRD_FRONT -> "View: Third person (front)"
                }
            }
            text = when (game.cameraMode) {
                CameraMode.FIRST_PERSON -> "View: First person"
                CameraMode.THIRD_BACK -> "View: Third person (back)"
                CameraMode.THIRD_FRONT -> "View: Third person (front)"
            }
        }
        card.addView(
            viewToggle,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(6) },
        )

        card.addView(
            TextView(this).apply {
                text = "GRAPHICS & FPS TARGET TIER"
                setTextColor(Color.parseColor("#94a3b8"))
                textSize = 10f
            },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(12) },
        )
        val tierRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val tierButtons = HashMap<GraphicsTier, Button>()
        for (tier in listOf(
            GraphicsTier.LOW to "Low (30fps)",
            GraphicsTier.MID to "Mid (60fps)",
            GraphicsTier.HIGH to "Flagship",
        )) {
            val b = Button(this).apply {
                text = tier.second
                textSize = 10f
                isAllCaps = false
                setOnClickListener {
                    game.postAction { game.setGraphicsTier(tier.first) }
                    refreshTierButtons(tierButtons)
                }
            }
            tierButtons[tier.first] = b
            tierRow.addView(b, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(4) })
        }
        card.addView(tierRow)
        refreshTierButtons(tierButtons)

        card.addView(
            TextView(this).apply {
                text = "RENDER DISTANCE"
                setTextColor(Color.parseColor("#94a3b8"))
                textSize = 10f
            },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(10) },
        )
        val radiusLabel = TextView(this).apply {
            text = "${game.renderRadius} Chunks (${game.renderRadius * 16}m)"
            setTextColor(Color.WHITE)
            textSize = 11f
        }
        card.addView(radiusLabel)
        val seek = SeekBar(this).apply {
            max = com.terravox.mobcraft.game.VoxelGame.MAX_RENDER_RADIUS
            min = com.terravox.mobcraft.game.VoxelGame.MIN_RENDER_RADIUS
            progress = game.renderRadius
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar, value: Int, fromUser: Boolean) {
                    if (fromUser) {
                        game.postAction { game.setRenderRadius(value) }
                        radiusLabel.text = "$value Chunks (${value * 16}m)"
                    }
                }

                override fun onStartTrackingTouch(sb: SeekBar) {}
                override fun onStopTrackingTouch(sb: SeekBar) {}
            })
        }
        card.addView(seek, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        val modeRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val modeToggle = Button(this).apply {
            textSize = 11f
            isAllCaps = false
            setOnClickListener {
                val next = if (game.mode == GameMode.SURVIVAL) GameMode.CREATIVE else GameMode.SURVIVAL
                game.postAction { game.setMode(next) }
                text = "Mode: ${if (next == GameMode.SURVIVAL) "Survival" else "Creative"}"
            }
            text = "Mode: Survival"
        }
        val saveBtn = Button(this).apply {
            text = "SAVE"
            textSize = 11f
            isAllCaps = false
            setOnClickListener {
                game.postAction { game.saveNow() }
                saveNotice?.visibility = View.VISIBLE
                ui.postDelayed({ saveNotice?.visibility = View.GONE }, 1800)
            }
        }
        modeRow.addView(modeToggle, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(4) })
        modeRow.addView(saveBtn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        card.addView(modeRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(10) })

        card.addView(
            Button(this).apply {
                text = "RESUME WORLD"
                setBackgroundColor(Color.parseColor("#10b981"))
                setTextColor(Color.BLACK)
                setOnClickListener { resumeGame() }
            },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(12) },
        )
        card.addView(
            Button(this).apply {
                text = "SAVE & RETURN TO TITLE"
                textSize = 11f
                isAllCaps = false
                setOnClickListener {
                    game.postAction { game.saveNow() }
                    leaveToTitle()
                }
            },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(6) },
        )

        // Scrollable so the compact settings panel fits small screens
        val scroller = ScrollView(this).apply { isVerticalScrollBarEnabled = true }
        scroller.addView(card)
        layer.addView(
            scroller,
            FrameLayout.LayoutParams(dp(340), dp(460), Gravity.CENTER),
        )
        layer.visibility = View.GONE
        pauseLayer = layer
        parent.addView(layer, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
    }

    private fun refreshTierButtons(buttons: Map<GraphicsTier, Button>) {
        val current = game.graphicsTier
        for ((tier, b) in buttons) {
            if (tier == current) {
                b.setBackgroundColor(Color.parseColor("#10b981"))
                b.setTextColor(Color.BLACK)
            } else {
                b.setBackgroundColor(Color.parseColor("#1e293b"))
                b.setTextColor(Color.parseColor("#94a3b8"))
            }
        }
    }

    private fun refreshPackButtons(buttons: Map<Int, Button>, current: Int) {
        for ((index, b) in buttons) {
            if (index == current) {
                b.setBackgroundColor(Color.parseColor("#0ea5e9"))
                b.setTextColor(Color.BLACK)
            } else {
                b.setBackgroundColor(Color.parseColor("#1e293b"))
                b.setTextColor(Color.parseColor("#94a3b8"))
            }
        }
    }

    private fun buildTouchOverlay() {
        controlStore = ControlStore(this)
        controlProfiles = controlStore.load()
        val view = TouchControlsView(this, controlSink())
        view.layout = controlProfiles.active
        view.sinkMove = { x, y -> game.setTouchMove(x, y) }
        view.sinkLook = { dx, dy ->
            game.postAction { game.addTouchLook(dx.toDouble(), dy.toDouble()) }
        }
        view.visibility = View.GONE
        touchControls = view
        root.addView(
            view,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT),
        )
    }

    /**
     * The single dispatch point for the controls: a built-in button and a custom button reach the
     * game the same way, through the action they are bound to, so no button carries behaviour.
     */
    private fun controlSink(): ControlSink = object : ControlSink {
        override fun tapWorld() {
            game.tapAction()
        }

        override fun attack() {
            game.postAction { game.attackOnce() }
        }

        override fun mine(held: Boolean) {
            game.postAction { game.setTouchMine(held) }
        }

        override fun place() {
            game.postAction { game.triggerPlaceAction() }
        }

        override fun interact() {
            game.postAction { game.triggerInteract() }
        }

        override fun jump(held: Boolean) {
            game.postAction {
                if (held) game.triggerTouchJump() else game.releaseTouchJump()
            }
        }

        override fun flyDown(held: Boolean) {
            game.postAction { game.setFlyDownHeld(held) }
        }

        override fun sneak(held: Boolean) {
            game.postAction { game.setCrouchHeld(held) }
        }

        override fun sprint(held: Boolean) {
            game.postAction { game.setSprintHeld(held) }
        }

        override fun openInventory() {
            openCraft(!showCraft)
        }

        override fun eat() {
            game.postAction { game.eatHeldFood() }
        }

        override fun dropItem() {
            game.postAction { game.dropHeldItem() }
        }

        override fun stepItem(step: Int) {
            game.postAction { game.selectHotbar(((game.selectedHotbar + step) % 9 + 9) % 9) }
        }

        override fun switchItem() {
            game.postAction { game.switchToNextFilledSlot() }
        }

        override fun equipLight() {
            game.postAction { game.equipLantern() }
        }

        override fun cycleCamera() {
            game.postAction { game.cycleCameraMode() }
        }

        override fun sleep() {
            game.postAction { game.trySleep() }
        }

        override fun pause() {
            paused = true
            game.postAction { game.setPaused(true) }
            showPause(true)
        }
    }

    /** Opens the control customization mode over the live game screen. */
    private fun openControlEditor() {
        val view = touchControls ?: return
        paused = true
        game.postAction { game.setPaused(true) }
        view.releaseAllPresses()
        view.visibility = View.VISIBLE
        val sheet = ControlEditorSheet(this, view, controlStore, controlProfiles) { updated ->
            controlProfiles = updated
            view.layout = updated.active
            view.editing = false
            paused = false
            game.postAction { game.setPaused(false) }
        }
        controlEditor?.let { root.removeView(it.root) }
        controlEditor = sheet
        root.addView(
            sheet.root,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT),
        )
        sheet.show()
    }

    /**
     * Pocket Edition control layer:
     * - visible virtual joystick bottom-left (drag it to move),
     * - drag anywhere else to look around,
     * - TAP the world to act (talk / attack / place) and HOLD it to mine — Bedrock has no
     *   separate MINE/PLACE buttons,
     * - round JUMP bottom-right (hold = jump / fly up), SNEAK toggle beside it, and a
     *   dedicated ▼ button while flying in creative to descend.
     */
    private inner class TouchOverlay(context: Context) : FrameLayout(context) {
        private var stickPointer = -1
        private var stickOriginX = 0f
        private var stickOriginY = 0f
        private var stickDx = 0f
        private var stickDy = 0f
        private var lookPointer = -1
        private var lookX = 0f
        private var lookY = 0f
        private var lookDownAt = 0L
        private var lookMoved = 0f
        private var lookMined = false

        private val longPressMine = Runnable {
            if (lookPointer != -1 && !lookMined && lookMoved < dp(10)) {
                lookMined = true
                game.postAction { game.setTouchMine(true) }
            }
        }

        private val padFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = 0x33E2E8F0
        }
        private val padRing = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = dp(2).toFloat()
            color = 0x66E2E8F0
        }
        private val padKnob = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = 0xB3F8FAFC.toInt()
        }

        init {
            // Sneak toggle (Pocket Edition keeps sneak as a toggle button)
            val sneak = Button(context).apply {
                text = "SNEAK"
                textSize = 9f
                isAllCaps = false
                setBackgroundColor(Color.parseColor("#1e293b"))
                setTextColor(Color.WHITE)
                setOnClickListener {
                    val next = !game.isCrouching
                    game.postAction { game.setCrouch(next) }
                    setBackgroundColor(if (next) Color.parseColor("#b45309") else Color.parseColor("#1e293b"))
                }
            }
            sneakButton = sneak

            // Context-sensitive interact (talks to the settler under the crosshair)
            val talk = Button(context).apply {
                text = "TALK"
                textSize = 10f
                isAllCaps = false
                setBackgroundColor(Color.parseColor("#047857"))
                setTextColor(Color.WHITE)
                visibility = View.GONE
                setOnClickListener { game.postAction { game.triggerInteract() } }
            }
            talkButton = talk

            // Dedicated descend button, shown only while flying (creative)
            val flyDown = Button(context).apply {
                text = "▼"
                textSize = 18f
                isAllCaps = false
                setBackgroundColor(Color.parseColor("#0c4a6e"))
                setTextColor(Color.WHITE)
                visibility = View.GONE
                setOnTouchListener { v, event ->
                    when (event.actionMasked) {
                        MotionEvent.ACTION_DOWN -> {
                            v.setBackgroundColor(Color.parseColor("#1d7ab8"))
                            game.postAction { game.setFlyDownHeld(true) }
                            true
                        }
                        MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                            v.setBackgroundColor(Color.parseColor("#0c4a6e"))
                            game.postAction { game.setFlyDownHeld(false) }
                            true
                        }
                        else -> true
                    }
                }
            }
            flyDownButton = flyDown

            // Round jump button: hold to jump, hold to fly up
            val jump = Button(context).apply {
                text = "JUMP"
                textSize = 12f
                isAllCaps = false
                setBackgroundColor(Color.parseColor("#0c4a6e"))
                setTextColor(Color.WHITE)
                setOnTouchListener { v, event ->
                    when (event.actionMasked) {
                        MotionEvent.ACTION_DOWN -> {
                            v.setBackgroundColor(Color.parseColor("#1d7ab8"))
                            game.postAction { game.triggerTouchJump() }
                            true
                        }
                        MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                            v.setBackgroundColor(Color.parseColor("#0c4a6e"))
                            game.postAction { game.releaseTouchJump() }
                            true
                        }
                        else -> true
                    }
                }
            }
            jumpButton = jump

            // Hold-to-mine button (also available by holding the world, like Bedrock)
            val mine = Button(context).apply {
                text = "MINE"
                textSize = 11f
                isAllCaps = false
                setBackgroundColor(Color.parseColor("#7f1d1d"))
                setTextColor(Color.WHITE)
                setOnTouchListener { v, event ->
                    when (event.actionMasked) {
                        MotionEvent.ACTION_DOWN -> {
                            v.setBackgroundColor(Color.parseColor("#b91c1c"))
                            game.postAction { game.setTouchMine(true) }
                            true
                        }
                        MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                            v.setBackgroundColor(Color.parseColor("#7f1d1d"))
                            game.postAction { game.setTouchMine(false) }
                            true
                        }
                        else -> true
                    }
                }
            }

            val cluster = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.END or Gravity.CENTER_VERTICAL
            }
            cluster.addView(talk, LinearLayout.LayoutParams(dp(64), dp(40)))
            cluster.addView(
                sneak,
                LinearLayout.LayoutParams(dp(64), dp(40)).apply { topMargin = dp(6) },
            )
            cluster.addView(
                flyDown,
                LinearLayout.LayoutParams(dp(64), dp(48)).apply { topMargin = dp(6) },
            )
            cluster.addView(
                mine,
                LinearLayout.LayoutParams(dp(64), dp(44)).apply { topMargin = dp(6) },
            )
            cluster.addView(
                jump,
                LinearLayout.LayoutParams(dp(72), dp(72)).apply { topMargin = dp(8) },
            )
            val params = FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            params.gravity = Gravity.END or Gravity.BOTTOM
            params.marginEnd = dp(14)
            params.bottomMargin = dp(64)
            addView(cluster, params)
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            if (screen != "playing") return
            val cx = dp(84).toFloat()
            val cy = (height - dp(84)).toFloat()
            val r = dp(56).toFloat()
            canvas.drawCircle(cx, cy, r, padFill)
            canvas.drawCircle(cx, cy, r, padRing)
            val knobR = dp(24).toFloat()
            canvas.drawCircle(cx + stickDx * (r - knobR), cy + stickDy * (r - knobR), knobR, padKnob)
        }

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(event: MotionEvent): Boolean {
            if (screen != "playing" || paused || showCraft || activeSettler != null) return false
            val stickCx = dp(84).toFloat()
            val stickCy = (height - dp(84)).toFloat()
            val stickR = dp(66).toFloat()
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                    val idx = event.actionIndex
                    val x = event.getX(idx)
                    val y = event.getY(idx)
                    if (stickPointer == -1 && hypot((x - stickCx).toDouble(), (y - stickCy).toDouble()) < stickR) {
                        stickPointer = event.getPointerId(idx)
                        stickOriginX = x
                        stickOriginY = y
                        stickDx = 0f
                        stickDy = 0f
                    } else if (lookPointer == -1) {
                        lookPointer = event.getPointerId(idx)
                        lookX = x
                        lookY = y
                        lookDownAt = System.currentTimeMillis()
                        lookMoved = 0f
                        lookMined = false
                        postDelayed(longPressMine, 220)
                    }
                    invalidate()
                    return true
                }
                MotionEvent.ACTION_MOVE -> {
                    for (i in 0 until event.pointerCount) {
                        val id = event.getPointerId(i)
                        if (id == stickPointer) {
                            val dx = event.getX(i) - stickOriginX
                            val dy = event.getY(i) - stickOriginY
                            val maxR = dp(42).toFloat()
                            val dist = hypot(dx.toDouble(), dy.toDouble()).toFloat()
                            val clamped = if (dist > maxR) maxR / dist else 1f
                            val nx = dx * clamped / maxR
                            val ny = dy * clamped / maxR
                            stickDx = nx
                            stickDy = ny
                            game.setTouchMove(nx.toDouble(), ny.toDouble())
                            invalidate()
                        } else if (id == lookPointer) {
                            val dx = event.getX(i) - lookX
                            val dy = event.getY(i) - lookY
                            lookMoved += hypot(dx.toDouble(), dy.toDouble()).toFloat()
                            if (lookMoved > dp(10)) removeCallbacks(longPressMine)
                            lookX = event.getX(i)
                            lookY = event.getY(i)
                            game.postAction { game.addTouchLook(dx.toDouble(), dy.toDouble()) }
                        }
                    }
                    return true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP, MotionEvent.ACTION_CANCEL -> {
                    val idx = if (event.actionMasked == MotionEvent.ACTION_POINTER_UP) event.actionIndex else 0
                    val id = event.getPointerId(idx)
                    if (id == stickPointer) {
                        stickPointer = -1
                        stickDx = 0f
                        stickDy = 0f
                        game.setTouchMove(0.0, 0.0)
                        invalidate()
                    } else if (id == lookPointer) {
                        removeCallbacks(longPressMine)
                        lookPointer = -1
                        val wasMining = lookMined
                        game.postAction { game.setTouchMine(false) }
                        // A quick tap without dragging acts; holding mined instead (Bedrock)
                        if (event.actionMasked != MotionEvent.ACTION_CANCEL && !wasMining &&
                            lookMoved < dp(10) && System.currentTimeMillis() - lookDownAt < 250
                        ) {
                            game.tapAction()
                        }
                        lookMined = false
                    }
                    if (event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL) {
                        stickPointer = -1
                        lookPointer = -1
                        stickDx = 0f
                        stickDy = 0f
                        removeCallbacks(longPressMine)
                        game.setTouchMove(0.0, 0.0)
                        game.postAction { game.setTouchMine(false) }
                        invalidate()
                    }
                    return true
                }
            }
            return false
        }
    }

    // -------------------------------------------------------------- screens

    private fun showTitle(show: Boolean) {
        titleLayer?.visibility = if (show) View.VISIBLE else View.GONE
        hudLayer?.visibility = if (show) View.GONE else View.VISIBLE
        touchOverlay?.visibility = View.GONE
        touchControls?.visibility = if (show) View.GONE else View.VISIBLE
        if (show) {
            hideAllModals()
            screen = "title"
        }
    }

    private fun hideAllModals() {
        craftLayer?.visibility = View.GONE
        tradeLayer?.visibility = View.GONE
        deathLayer?.visibility = View.GONE
        pauseLayer?.visibility = View.GONE
    }

    private fun startNewWorld() {
        val seed = seedInput.text.toString().trim().ifEmpty { "TERRA-409" }
        game.clearSavedWorld()
        savedWorld = null
        refreshContinueButton()
        // World creation rewrites chunk maps and the worker; it must happen on the GL thread.
        game.postAction {
            game.resetWorld(seed, selectedMode, null)
            game.setGraphicsTier(GraphicsTier.MID)
            game.setPlayActive(true)
            game.setPaused(false)
        }
        paused = false
        showCraft = false
        activeSettler = null
        screen = "playing"
        showTitle(false)
        ui.removeCallbacks(autosave)
        ui.postDelayed(autosave, 18000)
    }

    private fun resumeSavedWorld() {
        val saved = savedWorld ?: return
        seedInput.setText(saved.seed)
        val savedMode = if (saved.mode == "survival") GameMode.SURVIVAL else GameMode.CREATIVE
        setSelectedMode(savedMode)
        game.postAction {
            game.resetWorld(saved.seed, savedMode, saved)
            game.setGraphicsTier(GraphicsTier.MID)
            game.setPlayActive(true)
            game.setPaused(false)
        }
        paused = false
        showCraft = false
        activeSettler = null
        screen = "playing"
        showTitle(false)
        ui.removeCallbacks(autosave)
        ui.postDelayed(autosave, 18000)
    }

    private fun resumeGame() {
        paused = false
        game.postAction { game.setPaused(false) }
        pauseLayer?.visibility = View.GONE
    }

    private fun leaveToTitle() {
        paused = false
        game.postAction {
            game.setPaused(false)
            game.setPlayActive(false)
        }
        savedWorld = game.loadSavedWorld()
        refreshContinueButton()
        ui.removeCallbacks(autosave)
        showTitle(true)
    }

    private fun openCraft(open: Boolean) {
        showCraft = open
        game.setPaused(open || paused)
        if (open) {
            buildCraftLayer()
            craftLayer?.visibility = View.VISIBLE
        } else {
            craftLayer?.visibility = View.GONE
        }
    }

    private fun closeTrade() {
        activeSettler = null
        tradeLayer?.visibility = View.GONE
        game.setPaused(paused)
    }

    private fun toggleMute() {
        muted = !muted
        sfx.setMuted(muted)
        titleMuteButton?.text = if (muted) "SOUND: OFF" else "SOUND: ON"
    }

    // --------------------------------------------------- crafting/trade modals

    private fun buildCraftLayer() {
        craftLayer?.let { root.removeView(it) }
        val layer = FrameLayout(this).apply {
            setBackgroundColor(0xBF020617.toInt())
        }
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(10), dp(14), dp(10))
            setBackgroundColor(0xF00f172a.toInt())
        }

        val header = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        header.addView(
            TextView(this).apply {
                text = if (game.mode == GameMode.CREATIVE) "CREATIVE CATALOG & PACK" else "FIELD PACK, CRAFTING & SMELTING"
                setTextColor(Color.WHITE)
                textSize = 13f
            },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f),
        )
        header.addView(
            Button(this).apply {
                text = "X"
                textSize = 11f
                isAllCaps = false
                setOnClickListener { openCraft(false) }
            },
        )
        card.addView(header)

        val columns = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        // Left: pack & hotbar grid (click two slots to swap)
        val leftCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        leftCol.addView(
            TextView(this).apply {
                text = "PACK & HOTBAR (TAP TWO SLOTS TO SWAP)"
                setTextColor(Color.parseColor("#94a3b8"))
                textSize = 9f
            },
        )
        val grid = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        var swapSource: Int? = null
        val slotButtons = arrayOfNulls<ItemSlotView>(27)
        fun refreshSlots() {
            for (i in 0 until 27) {
                slotButtons[i]?.bind(game.inventory[i], game.selectedHotbar, selectedSlotIndex = if (swapSource == i) 1 else 0)
            }
        }
        for (row in 0 until 3) {
            val rowLayout = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            for (col in 0 until 9) {
                val idx = row * 9 + col
                val slot = ItemSlotView(this)
                slot.setOnClickListener {
                    if (swapSource == null) {
                        if (game.inventory[idx] != null) {
                            swapSource = idx
                            refreshSlots()
                        }
                    } else {
                        val src = swapSource!!
                        game.postAction { game.swapInventorySlots(src, idx) }
                        swapSource = null
                        refreshSlots()
                    }
                }
                slotButtons[idx] = slot
                rowLayout.addView(slot, LinearLayout.LayoutParams(dp(36), dp(36)).apply { marginEnd = dp(2); bottomMargin = dp(2) })
            }
            grid.addView(rowLayout)
        }
        refreshSlots()
        leftCol.addView(grid)
        columns.addView(
            leftCol,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginEnd = dp(10) },
        )

        // Right: recipes or creative catalog
        val rightCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        rightCol.addView(
            TextView(this).apply {
                text = if (game.mode == GameMode.CREATIVE) "GRANT ITEMS (TAP TO ADD)" else "RECIPES & SMELTING"
                setTextColor(Color.parseColor("#94a3b8"))
                textSize = 9f
            },
        )
        val scroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = true
        }
        val listCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        if (game.mode == GameMode.CREATIVE) {
            // Vanilla-style creative build menu: items grouped into familiar categories, each
            // entry drawn with its real block/item icon in a slot frame (tap the slot to add).
            val categories = listOf(
                "block" to "BUILDING BLOCKS",
                "resource" to "ORES & MATERIALS",
                "tool" to "TOOLS",
                "food" to "FOOD",
            )
            for ((cat, title) in categories) {
                val entries = ITEM_REGISTRY.filterNotNull().filter { it.category == cat }
                if (entries.isEmpty()) continue
                listCol.addView(
                    TextView(this).apply {
                        text = title
                        setTextColor(Color.parseColor("#fcd34d"))
                        textSize = 9f
                        setPadding(dp(2), dp(6), dp(2), dp(3))
                    },
                )
                var rowLayout = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                var inRow = 0
                for (def in entries) {
                    val cell = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
                    val icon = ItemSlotView(this)
                    val grantCount = if (def.maxStack > 1) 16 else 1
                    icon.bind(InventorySlot(def.id, grantCount, -1), 0, 0)
                    icon.setOnClickListener {
                        game.postAction { game.giveItem(def.id, grantCount) }
                        sfx.playCraft()
                        ui.postDelayed({ refreshSlots() }, 50)
                    }
                    cell.addView(icon, LinearLayout.LayoutParams(dp(38), dp(38)))
                    cell.addView(
                        TextView(this).apply {
                            text = def.name
                            setTextColor(Color.parseColor("#cbd5e1"))
                            textSize = 7f
                            gravity = Gravity.CENTER
                            maxLines = 1
                            ellipsize = android.text.TextUtils.TruncateAt.END
                        },
                        LinearLayout.LayoutParams(dp(38), ViewGroup.LayoutParams.WRAP_CONTENT),
                    )
                    rowLayout.addView(cell, LinearLayout.LayoutParams(dp(42), ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginEnd = dp(2) })
                    inRow++
                    if (inRow == 5) {
                        listCol.addView(rowLayout)
                        rowLayout = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                        inRow = 0
                    }
                }
                if (inRow > 0) listCol.addView(rowLayout)
            }
        } else {
            val hasBench = game.mode == GameMode.CREATIVE || game.countOf(ItemId.CRAFT_BENCH) > 0 || game.hasNearbyBlock(BlockId.CRAFT_BENCH, 6)
            val hasSmelter = game.mode == GameMode.CREATIVE || game.countOf(ItemId.SMELTER_BLOCK) > 0 || game.hasNearbyBlock(BlockId.SMELTER, 6)
            for (recipe in CRAFTING_RECIPES) {
                val craftable = (!recipe.requiresBench || hasBench) && (!recipe.requiresSmelter || hasSmelter) &&
                    recipe.ingredients.all { ing -> game.countOf(ing.item) >= ing.count }
                val outDef = itemDef(recipe.output)!!
                val ingText = recipe.ingredients.joinToString(" · ") { ing ->
                    "${itemDef(ing.item)?.name} (${game.countOf(ing.item)}/${ing.count})"
                }
                val badge = when {
                    recipe.requiresBench && !hasBench -> "Need Bench"
                    recipe.requiresSmelter && !hasSmelter -> "Need Smelter"
                    craftable -> if (recipe.requiresSmelter) "Smelt" else "Craft"
                    else -> "Locked"
                }
                val b = Button(this).apply {
                    textSize = 10f
                    isAllCaps = false
                    isEnabled = craftable
                    text = "${outDef.name} ×${recipe.outputCount}  [$badge]\n$ingText"
                    setOnClickListener {
                        game.postAction {
                            if (game.consumeItems(recipe.ingredients.map { Pair(it.item, it.count) })) {
                                game.giveItem(recipe.output, recipe.outputCount)
                                sfx.playCraft()
                                ui.post { buildCraftLayer() } // rebuild to refresh counts
                            }
                        }
                    }
                }
                listCol.addView(b, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(2) })
            }
        }
        scroll.addView(listCol)
        rightCol.addView(
            scroll,
            LinearLayout.LayoutParams(dp(280), dp(220)),
        )
        columns.addView(rightCol)
        card.addView(columns)

        layer.addView(
            card,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER),
        )
        craftLayer = layer
        root.addView(layer, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
    }

    private fun buildTradeLayer(name: String, profession: SettlerProfession) {
        tradeLayer?.let { root.removeView(it) }
        val layer = FrameLayout(this).apply {
            setBackgroundColor(0xBF020617.toInt())
        }
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(10), dp(16), dp(10))
            setBackgroundColor(0xF00f172a.toInt())
        }
        val header = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val headerCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        headerCol.addView(
            TextView(this).apply {
                text = name
                setTextColor(Color.WHITE)
                textSize = 14f
            },
        )
        headerCol.addView(
            TextView(this).apply {
                text = profession.label
                setTextColor(Color.parseColor("#34d399"))
                textSize = 10f
            },
        )
        header.addView(headerCol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        header.addView(
            Button(this).apply {
                text = "X"
                textSize = 11f
                isAllCaps = false
                setOnClickListener { closeTrade() }
            },
        )
        card.addView(header)

        card.addView(
            TextView(this).apply {
                text = "\u201C${com.terravox.mobcraft.game.greetingFor(profession)}\u201D"
                setTextColor(Color.parseColor("#94a3b8"))
                textSize = 11f
                setPadding(dp(6), dp(8), dp(6), dp(8))
            },
        )

        val offers = PROFESSION_TRADES[profession] ?: emptyList()
        for (offer in offers) {
            val giveDef = itemDef(offer.giveItem)
            val recDef = itemDef(offer.receiveItem)
            val have = game.countOf(offer.giveItem)
            val affordable = have >= offer.giveCount
            val b = Button(this).apply {
                textSize = 10f
                isAllCaps = false
                isEnabled = affordable
                text = "${giveDef?.name} $have/${offer.giveCount} → ${recDef?.name} ×${offer.receiveCount}  [Barter]"
                setOnClickListener {
                    game.postAction {
                        if (game.consumeItems(listOf(Pair(offer.giveItem, offer.giveCount)))) {
                            game.giveItem(offer.receiveItem, offer.receiveCount)
                            sfx.playCraft()
                            ui.post { buildTradeLayer(name, profession) }
                        }
                    }
                }
            }
            card.addView(b, LinearLayout.LayoutParams(dp(300), ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(2) })
        }

        layer.addView(
            card,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER),
        )
        tradeLayer = layer
        root.addView(layer, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
    }

    // -------------------------------------------------------------- callbacks

    override fun onHudUpdate(hud: HudSnapshot) {
        ui.post {
            titleStatus?.text = game.debugStatus()
            if (screen != "playing") return@post
            biomeText?.text = "${hud.biomeName} · ${hud.timeOfDayLabel}"
            coordsText?.text = "XYZ ${hud.x}, ${hud.y}, ${hud.z} · ${hud.fps} FPS · ${hud.loadedChunks} Chunks"
            fpsText?.text = "Graphics: ${game.graphicsTier.name.lowercase()} · Radius ${game.renderRadius} · ${game.debugStatus()}${
                renderer.lastError?.let { " · GL ERR $it" } ?: ""
            }"
            healthBar?.progress = hud.health
            healthBar?.visibility = if (game.mode == GameMode.SURVIVAL) View.VISIBLE else View.GONE
            hungerBar?.progress = hud.hunger
            hungerBar?.visibility = if (game.mode == GameMode.SURVIVAL) View.VISIBLE else View.GONE
            // Minecraft-style red damage flash when health drops
            val lastHp = lastHealthShown
            if (hud.health < lastHp && game.mode == GameMode.SURVIVAL) {
                damageFlash?.visibility = View.VISIBLE
                damageFlash?.animate()?.setDuration(350)?.alpha(0f)?.withEndAction {
                    damageFlash?.visibility = View.GONE
                    damageFlash?.alpha = 1f
                }?.start()
            }
            lastHealthShown = hud.health
            if (hud.nearestSettlementDist >= 0) {
                settlementText?.text = "Settlement ${hud.nearestSettlementDist}m ${hud.nearestSettlementBearing}"
                settlementText?.visibility = View.VISIBLE
            } else {
                settlementText?.visibility = View.GONE
            }
            underwaterTint?.visibility = if (hud.isUnderwater) View.VISIBLE else View.GONE
            val modalOpen = paused || showCraft || activeSettler != null
            // The customizable controls follow the game: no input while a modal is open, and the
            // contextual buttons dim when they have nothing to act on
            touchControls?.interactive = screen == "playing" && !modalOpen
            touchControls?.refreshIndicators(
                crouching = hud.crouching,
                creative = game.isCreative(),
                settlerNear = hud.targetedSettlerName != null,
                cameraLabel = when (hud.cameraMode) {
                    CameraMode.FIRST_PERSON -> "1P"
                    CameraMode.THIRD_BACK -> "3B"
                    CameraMode.THIRD_FRONT -> "3F"
                },
            )
            if (!modalOpen) {
                val target = hud.targetedSettlerName
                if (target != null) {
                    targetText?.text = "TALK · $target (${hud.targetedSettlerProfession})"
                    targetText?.setTextColor(Color.parseColor("#6ee7b7"))
                    targetText?.visibility = View.VISIBLE
                    targetProgress?.visibility = View.GONE
                    talkButton?.visibility = View.VISIBLE
                } else if (hud.targetName != null) {
                    targetText?.text = hud.targetName
                    targetText?.setTextColor(Color.parseColor("#e2e8f0"))
                    targetText?.visibility = View.VISIBLE
                    if (hud.targetProgress > 0.02) {
                        targetProgress?.visibility = View.VISIBLE
                        targetProgress?.progress = (Math.min(1.0, hud.targetProgress) * 100).toInt()
                    } else {
                        targetProgress?.visibility = View.GONE
                    }
                    talkButton?.visibility = View.GONE
                } else {
                    targetText?.visibility = View.GONE
                    targetProgress?.visibility = View.GONE
                    talkButton?.visibility = View.GONE
                }
            }
            cameraButton?.text = when (hud.cameraMode) {
                CameraMode.FIRST_PERSON -> "1P"
                CameraMode.THIRD_BACK -> "3P-B"
                CameraMode.THIRD_FRONT -> "3P-F"
            }
            // Pocket Edition: JUMP becomes the fly-up control while flying; ▼ descends
            jumpButton?.text = if (game.isCreative()) "▲" else "JUMP"
            flyDownButton?.visibility = if (game.isCreative()) View.VISIBLE else View.GONE
            sneakButton?.setBackgroundColor(if (hud.crouching) Color.parseColor("#b45309") else Color.parseColor("#1e293b"))
            if (hud.isDead) {
                deathLayer?.visibility = View.VISIBLE
            } else {
                deathLayer?.visibility = View.GONE
            }
        }
    }

    override fun onInventoryChange(slots: Array<InventorySlot?>, selectedIdx: Int) {
        ui.post {
            for (i in 0 until 9) {
                hotbarSlots[i]?.bind(slots[i], selectedIdx, selectedSlotIndex = if (i == selectedIdx) 1 else 0)
            }
        }
    }

    override fun onInteractSettler(name: String, profession: String) {
        ui.post {
            if (screen != "playing") return@post
            showCraft = false
            craftLayer?.visibility = View.GONE
            activeSettler = Pair(name, profession)
            game.setPaused(true)
            buildTradeLayer(name, SettlerProfession.fromLabel(profession))
            tradeLayer?.visibility = View.VISIBLE
        }
    }

    override fun onToggleInventory() {
        ui.post {
            if (screen != "playing") return@post
            if (activeSettler != null) {
                closeTrade()
                return@post
            }
            if (paused) {
                paused = false
                game.setPaused(false)
                pauseLayer?.visibility = View.GONE
                return@post
            }
            openCraft(!showCraft)
        }
    }

    override fun onPauseRequest() {
        ui.post {
            if (screen != "playing") return@post
            if (activeSettler != null) {
                closeTrade()
                return@post
            }
            if (showCraft) {
                openCraft(false)
                game.setPaused(paused)
                return@post
            }
            paused = !paused
            game.setPaused(paused)
            if (paused) showPause(true) else pauseLayer?.visibility = View.GONE
        }
    }

    private fun showPause(show: Boolean) {
        pauseLayer?.visibility = if (show) View.VISIBLE else View.GONE
    }

    // -------------------------------------------------------------- lifecycle

    override fun onResume() {
        super.onResume()
        glView.onResume()
    }

    override fun onPause() {
        super.onPause()
        glView.onPause()
        if (screen == "playing") {
            game.postAction { game.saveNow() }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        ui.removeCallbacks(autosave)
        game.shutdown()
    }

    private var backPressedAt = 0L

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (screen == "playing") {
            onPauseRequest()
        } else {
            val now = System.currentTimeMillis()
            if (now - backPressedAt < 2000) {
                super.onBackPressed()
            } else {
                backPressedAt = now
            }
        }
    }
}

/**
 * Inventory slot widget: atlas-tile icon or vector icon, count badge, durability bar,
 * and hotbar selection highlight.
 */
class ItemSlotView(context: Context) : View(context) {
    private var slot: InventorySlot? = null
    private var selected: Int = 0 // 1 = highlighted
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 24f
        isFakeBoldText = true
    }
    private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val iconPaint = Paint(Paint.FILTER_BITMAP_FLAG)

    init {
        textPaint.textSize = resources.displayMetrics.density * 10
    }

    fun bind(slot: InventorySlot?, selectedIdx: Int, selectedSlotIndex: Int) {
        this.slot = slot
        this.selected = selectedSlotIndex
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        fillPaint.color = if (selected == 1) 0xFF1e293b.toInt() else 0xCC020617.toInt()
        canvas.drawRoundRect(0f, 0f, w, h, dp(5).toFloat(), dp(5).toFloat(), fillPaint)
        borderPaint.color = if (selected == 1) 0xFFfbbf24.toInt() else 0xFF334155.toInt()
        borderPaint.strokeWidth = dp(if (selected == 1) 2 else 1).toFloat()
        canvas.drawRoundRect(1f, 1f, w - 1f, h - 1f, dp(5).toFloat(), dp(5).toFloat(), borderPaint)

        val s = slot ?: return
        val def = itemDef(s.itemId) ?: return

        // Icon
        val iconSize = w * 0.66f
        val cx = w / 2f
        val cy = h / 2f - dp(3)
        drawIcon(canvas, def, cx - iconSize / 2, cy - iconSize / 2, iconSize)

        // Count badge
        if (s.count > 1) {
            canvas.drawText("${s.count}", w - dp(14), h - dp(3), textPaint)
        }

        // Durability bar
        if (s.durability >= 0 && def.maxDurability > 0) {
            val frac = (s.durability.toDouble() / def.maxDurability).coerceIn(0.0, 1.0)
            barPaint.color = 0xFF020617.toInt()
            canvas.drawRect(dp(3), h - dp(5), w - dp(3), h - dp(2), barPaint)
            barPaint.color = 0xFF34d399.toInt()
            canvas.drawRect(dp(3), h - dp(5), dp(3) + ((w - dp(6)) * frac).toFloat(), h - dp(2), barPaint)
        }
    }

    private fun dp(v: Int): Float = v * resources.displayMetrics.density

    private fun drawIcon(canvas: Canvas, def: com.terravox.mobcraft.engine.ItemDef, x: Float, y: Float, size: Float) {
        if (def.atlasTile >= 0) {
            val tile = Atlas.tileBitmap(def.atlasTile)
            canvas.drawBitmap(tile, null, android.graphics.RectF(x, y, x + size, y + size), iconPaint)
            return
        }
        val color = def.color
        fillPaint.color = color
        borderPaint.color = 0xFF1a1d24.toInt()
        borderPaint.strokeWidth = dp(1).toFloat()
        val path = Path()
        when (def.toolKind) {
            "pickaxe" -> {
                fillPaint.strokeWidth = 0f
                fillPaint.color = 0xFF8a6038.toInt()
                path.moveTo(x + size * 0.25f, y + size * 0.78f)
                path.lineTo(x + size * 0.66f, y + size * 0.34f)
                fillPaint.style = Paint.Style.STROKE
                fillPaint.strokeWidth = dp(3).toFloat()
                canvas.drawPath(path, fillPaint)
                fillPaint.style = Paint.Style.FILL
                fillPaint.color = color
                path.reset()
                path.moveTo(x + size * 0.34f, y + size * 0.22f)
                path.quadTo(x + size * 0.72f, y + size * 0.34f, x + size * 0.78f, y + size * 0.6f)
                path.lineTo(x + size * 0.66f, y + size * 0.62f)
                path.quadTo(x + size * 0.56f, y + size * 0.4f, x + size * 0.34f, y + size * 0.32f)
                path.close()
                canvas.drawPath(path, fillPaint)
            }
            "axe" -> {
                fillPaint.style = Paint.Style.STROKE
                fillPaint.strokeWidth = dp(3).toFloat()
                fillPaint.color = 0xFF8a6038.toInt()
                path.reset()
                path.moveTo(x + size * 0.25f, y + size * 0.8f)
                path.lineTo(x + size * 0.7f, y + size * 0.3f)
                canvas.drawPath(path, fillPaint)
                fillPaint.style = Paint.Style.FILL
                fillPaint.color = color
                path.reset()
                path.moveTo(x + size * 0.47f, y + size * 0.22f)
                path.lineTo(x + size * 0.75f, y + size * 0.31f)
                path.lineTo(x + size * 0.69f, y + size * 0.56f)
                path.lineTo(x + size * 0.47f, y + size * 0.44f)
                path.close()
                canvas.drawPath(path, fillPaint)
            }
            "sword" -> {
                fillPaint.style = Paint.Style.STROKE
                fillPaint.strokeWidth = dp(3).toFloat()
                fillPaint.color = 0xFF8a6038.toInt()
                path.reset()
                path.moveTo(x + size * 0.22f, y + size * 0.8f)
                path.lineTo(x + size * 0.38f, y + size * 0.64f)
                canvas.drawPath(path, fillPaint)
                fillPaint.style = Paint.Style.FILL
                fillPaint.color = color
                path.reset()
                path.moveTo(x + size * 0.38f, y + size * 0.62f)
                path.lineTo(x + size * 0.78f, y + size * 0.22f)
                path.lineTo(x + size * 0.82f, y + size * 0.34f)
                path.lineTo(x + size * 0.5f, y + size * 0.66f)
                path.close()
                canvas.drawPath(path, fillPaint)
            }
            else -> {
                when (def.id) {
                    ItemId.AETHERITE_CRYSTAL, ItemId.DIAMOND_GEM, ItemId.EMERALD_GEM -> {
                        path.reset()
                        path.moveTo(x + size * 0.5f, y + size * 0.1f)
                        path.lineTo(x + size * 0.82f, y + size * 0.42f)
                        path.lineTo(x + size * 0.5f, y + size * 0.9f)
                        path.lineTo(x + size * 0.18f, y + size * 0.42f)
                        path.close()
                        canvas.drawPath(path, fillPaint)
                        canvas.drawPath(path, borderPaint)
                    }
                    ItemId.COPPER_INGOT, ItemId.IRON_INGOT, ItemId.GOLD_INGOT -> {
                        path.reset()
                        path.moveTo(x + size * 0.2f, y + size * 0.6f)
                        path.lineTo(x + size * 0.4f, y + size * 0.3f)
                        path.lineTo(x + size * 0.84f, y + size * 0.3f)
                        path.lineTo(x + size * 0.64f, y + size * 0.6f)
                        path.close()
                        canvas.drawPath(path, fillPaint)
                        canvas.drawRect(x + size * 0.2f, y + size * 0.6f, x + size * 0.64f, y + size * 0.78f, fillPaint)
                        canvas.drawPath(path, borderPaint)
                    }
                    ItemId.WILD_BERRY -> {
                        canvas.drawCircle(x + size * 0.4f, y + size * 0.58f, size * 0.2f, fillPaint)
                        fillPaint.color = 0xFFe65c73.toInt()
                        canvas.drawCircle(x + size * 0.64f, y + size * 0.55f, size * 0.16f, fillPaint)
                        borderPaint.color = 0xFF4f8f3d.toInt()
                        fillPaint.style = Paint.Style.STROKE
                        fillPaint.strokeWidth = dp(2).toFloat()
                        path.reset()
                        path.moveTo(x + size * 0.44f, y + size * 0.36f)
                        path.lineTo(x + size * 0.54f, y + size * 0.22f)
                        path.lineTo(x + size * 0.64f, y + size * 0.32f)
                        canvas.drawPath(path, fillPaint)
                        fillPaint.style = Paint.Style.FILL
                    }
                    ItemId.STICK -> {
                        fillPaint.style = Paint.Style.STROKE
                        fillPaint.strokeWidth = dp(4).toFloat()
                        path.reset()
                        path.moveTo(x + size * 0.25f, y + size * 0.78f)
                        path.lineTo(x + size * 0.75f, y + size * 0.25f)
                        canvas.drawPath(path, fillPaint)
                        fillPaint.style = Paint.Style.FILL
                    }
                    else -> {
                        // Raw mineral chunk
                        path.reset()
                        path.moveTo(x + size * 0.28f, y + size * 0.3f)
                        path.lineTo(x + size * 0.6f, y + size * 0.18f)
                        path.lineTo(x + size * 0.82f, y + size * 0.44f)
                        path.lineTo(x + size * 0.7f, y + size * 0.8f)
                        path.lineTo(x + size * 0.3f, y + size * 0.76f)
                        path.lineTo(x + size * 0.2f, y + size * 0.5f)
                        path.close()
                        canvas.drawPath(path, fillPaint)
                        canvas.drawPath(path, borderPaint)
                    }
                }
            }
        }
    }
}
