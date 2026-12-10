package com.terravox.mobcraft.controls

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import kotlin.math.hypot

/**
 * The customizable on-screen controls, inspired by Pocket Edition's Split Controls:
 *
 * - movement stays on the visible stick in the bottom-left corner,
 * - the camera stays on the empty screen area (drag to look),
 * - every gameplay action is a dedicated button drawn on the right, and the player owns that
 *   layout: any button can be moved, resized, faded, relabelled and bound to any
 *   [GameAction] through the one [ActionDispatcher].
 *
 * One view handles every pointer, so moving, looking and holding an action button at the same
 * time works: a pointer that lands on a button never becomes the look drag, and the stick keeps
 * its own pointer. In editor mode nothing is ever dispatched, so buttons cannot fire while a
 * layout is being arranged.
 */
class TouchControlsView(
    context: Context,
    private val sink: ControlSink,
) : View(context) {
    /** The layout being played. The editor edits this same object. */
    var layout: ControlLayout = ControlLayout.defaultLayout()
        set(value) {
            field = value
            releaseAllPresses()
            invalidate()
        }

    /** True only while the game accepts gameplay input. */
    var interactive = false
        set(value) {
            field = value
            if (!value) releaseAllPresses()
            invalidate()
        }

    /** True while the layout is being customized: buttons drag instead of firing. */
    var editing = false
        set(value) {
            field = value
            releaseAllPresses()
            invalidate()
        }

    var selectedId: String? = null
        set(value) {
            field = value
            invalidate()
        }

    /** Told when the editor selects another button, so its panel can follow. */
    var onSelectionChanged: ((String?) -> Unit)? = null

    /** Selects a button for the editor, telling the panel to follow. */
    fun select(id: String?) {
        selectedId = id
        onSelectionChanged?.invoke(id)
        invalidate()
    }

    val dispatcher = ActionDispatcher(sink)

    private var creative = false
    private var settlerNear = false
    private var crouching = false
    private var cameraLabel = ""

    private val density = resources.displayMetrics.density
    private fun dp(value: Float): Float = value * density
    private fun now(): Double = System.nanoTime() / 1e9

    // ---- Pointer ownership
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

    private val buttonPointers = HashMap<Int, String>()
    private var pressedId: String? = null

    // ---- Editor dragging
    private var dragPointer = -1
    private var dragId: String? = null
    private var dragOffsetX = 0f
    private var dragOffsetY = 0f
    private var pinchPointer = -1
    private var pinchStartDistance = 0f
    private var pinchStartSize = 0f

    private val longPressMine = Runnable {
        if (lookPointer != -1 && !lookMined && lookMoved < dp(10f)) {
            lookMined = true
            dispatcher.press(GameAction.MINE, now())
        }
    }

    /** Repeated actions (attack, interact) keep firing while their button is held. */
    private val repeatTicker = object : Runnable {
        override fun run() {
            dispatcher.tick(now())
            postDelayed(this, 45)
        }
    }

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        color = Color.WHITE
        isFakeBoldText = true
    }
    private val rect = RectF()

    init {
        isClickable = true
        isFocusable = true
        setBackgroundColor(Color.TRANSPARENT)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        removeCallbacks(repeatTicker)
        postDelayed(repeatTicker, 45)
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(repeatTicker)
        removeCallbacks(longPressMine)
        super.onDetachedFromWindow()
    }

    // ---------------------------------------------------------------- state

    /** Game state the buttons reflect: sneak highlight, creative-only and settler-only actions. */
    fun refreshIndicators(crouching: Boolean, creative: Boolean, settlerNear: Boolean, cameraLabel: String) {
        val changed = this.crouching != crouching || this.creative != creative ||
            this.settlerNear != settlerNear || this.cameraLabel != cameraLabel
        this.crouching = crouching
        this.creative = creative
        this.settlerNear = settlerNear
        this.cameraLabel = cameraLabel
        if (changed) invalidate()
    }

    /** Lets go of every held control, e.g. when a modal opens over the game. */
    fun releaseAllPresses() {
        removeCallbacks(longPressMine)
        dispatcher.releaseAll()
        buttonPointers.clear()
        pressedId = null
        stickPointer = -1
        lookPointer = -1
        dragPointer = -1
        dragId = null
        pinchPointer = -1
        stickDx = 0f
        stickDy = 0f
        invalidate()
    }

    // ---------------------------------------------------------------- drawing

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (width == 0 || height == 0) return
        drawStick(canvas)
        for (button in layout.buttons) {
            if (button.visible) drawButton(canvas, button)
        }
        if (editing) drawEditorOverlay(canvas)
    }

    private fun drawStick(canvas: Canvas) {
        val cx = dp(84f)
        val cy = height - dp(84f)
        val r = dp(56f)
        fill.color = 0x33E2E8F0
        canvas.drawCircle(cx, cy, r, fill)
        ring.strokeWidth = dp(2f)
        ring.color = 0x66E2E8F0
        canvas.drawCircle(cx, cy, r, ring)
        val knobR = dp(24f)
        fill.color = 0xB3F8FAFC.toInt()
        canvas.drawCircle(cx + stickDx * (r - knobR), cy + stickDy * (r - knobR), knobR, fill)
    }

    private fun drawButton(canvas: Canvas, button: ControlButton) {
        val cx = button.x * width
        val cy = button.y * height
        val r = dp(button.size * 0.5f)
        val held = pressedId == button.id || dispatcher.isHeld(button.action) ||
            (button.action == GameAction.SNEAK && crouching)
        val contextDim = (button.action == GameAction.FLY_DOWN && !creative) ||
            (button.action == GameAction.INTERACT && !settlerNear)
        val alpha = (button.alpha * 255f * (if (contextDim) 0.55f else 1f)).toInt().coerceIn(0, 255)

        fill.color = tint(button.action)
        fill.alpha = if (held) (alpha * 1.15f).toInt().coerceIn(0, 255) else alpha
        ring.strokeWidth = dp(2f)
        ring.color = if (held) Color.WHITE else 0xFFB6C2D2.toInt()
        ring.alpha = (alpha * (if (held) 0.95f else 0.5f)).toInt().coerceIn(0, 255)
        when (button.shape) {
            ButtonShape.CIRCLE -> {
                canvas.drawCircle(cx, cy, r, fill)
                canvas.drawCircle(cx, cy, r, ring)
            }
            ButtonShape.ROUNDED -> {
                rect.set(cx - r, cy - r, cx + r, cy + r)
                canvas.drawRoundRect(rect, r * 0.35f, r * 0.35f, fill)
                canvas.drawRoundRect(rect, r * 0.35f, r * 0.35f, ring)
            }
            ButtonShape.SQUARE -> {
                rect.set(cx - r, cy - r, cx + r, cy + r)
                canvas.drawRect(rect, fill)
                canvas.drawRect(rect, ring)
            }
        }

        val label = if (button.action == GameAction.CAMERA && cameraLabel.isNotEmpty()) {
            cameraLabel
        } else {
            button.label
        }
        textPaint.color = Color.WHITE
        textPaint.alpha = (alpha * 1.2f).toInt().coerceIn(0, 255)
        textPaint.textSize = dp(Math.max(9f, button.size * 0.23f))
        val baseline = cy - (textPaint.ascent() + textPaint.descent()) * 0.5f
        if (button.glyph.isNotEmpty()) {
            textPaint.textSize = dp(Math.max(8f, button.size * 0.20f))
            canvas.drawText(
                button.glyph,
                cx,
                baseline - textPaint.textSize * 0.85f,
                textPaint,
            )
            textPaint.textSize = dp(Math.max(8f, button.size * 0.20f))
        }
        canvas.drawText(label, cx, baseline, textPaint)
    }

    private fun drawEditorOverlay(canvas: Canvas) {
        val selected = selectedId?.let { layout.button(it) }
        for (button in layout.buttons) {
            val cx = button.x * width
            val cy = button.y * height
            val r = dp(button.size * 0.5f)
            val isSelected = selected != null && selected.id == button.id
            ring.strokeWidth = dp(if (isSelected) 3f else 1f)
            ring.color = if (isSelected) 0xFF38BDF8.toInt() else 0x8038BDF8.toInt()
            ring.alpha = 255
            canvas.drawCircle(cx, cy, r, ring)
            if (!button.visible) {
                fill.color = 0x40F87171
                fill.alpha = 255
                canvas.drawCircle(cx, cy, dp(5f), fill)
            }
        }
    }

    private fun tint(action: GameAction): Int = when (action) {
        GameAction.ATTACK, GameAction.MINE -> 0xC0B91C1C.toInt()
        GameAction.PLACE -> 0xC015803D.toInt()
        GameAction.INTERACT, GameAction.EAT, GameAction.EQUIP_LIGHT -> 0xC0047878.toInt()
        GameAction.JUMP, GameAction.FLY_DOWN -> 0xC00C4A6E.toInt()
        GameAction.SNEAK, GameAction.SPRINT -> 0xC0924B0C.toInt()
        GameAction.OPEN_INVENTORY -> 0xC0473C8C.toInt()
        GameAction.PAUSE -> 0xC0554B4B.toInt()
        GameAction.NONE -> 0xC03F3F46.toInt()
        else -> 0xC01E293B.toInt()
    }

    // ---------------------------------------------------------------- input

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (editing) return onEditorTouch(event)
        if (!interactive) {
            if (event.actionMasked == MotionEvent.ACTION_DOWN) releaseAllPresses()
            return false
        }
        val stickCx = dp(84f)
        val stickCy = height - dp(84f)
        val stickR = dp(66f)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val index = event.actionIndex
                val id = event.getPointerId(index)
                val x = event.getX(index)
                val y = event.getY(index)
                val button = layout.hit(x, y, width, height, density)
                if (button != null) {
                    // A button press never becomes a look drag: this pointer belongs to the button
                    buttonPointers[id] = button.id
                    pressedId = button.id
                    dispatcher.press(button.action, now())
                } else if (stickPointer == -1 && hypot((x - stickCx).toDouble(), (y - stickCy).toDouble()) < stickR) {
                    stickPointer = id
                    stickOriginX = x
                    stickOriginY = y
                    stickDx = 0f
                    stickDy = 0f
                } else if (lookPointer == -1) {
                    lookPointer = id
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
                    val x = event.getX(i)
                    val y = event.getY(i)
                    if (id == stickPointer) {
                        val dx = x - stickOriginX
                        val dy = y - stickOriginY
                        val maxR = dp(42f)
                        val dist = hypot(dx.toDouble(), dy.toDouble()).toFloat()
                        val clamp = if (dist > maxR) maxR / dist else 1f
                        stickDx = dx * clamp / maxR
                        stickDy = dy * clamp / maxR
                        sinkMove(stickDx.toDouble(), stickDy.toDouble())
                        invalidate()
                    } else if (id == lookPointer) {
                        val dx = x - lookX
                        val dy = y - lookY
                        lookMoved += hypot(dx.toDouble(), dy.toDouble()).toFloat()
                        if (lookMoved > dp(10f)) removeCallbacks(longPressMine)
                        lookX = x
                        lookY = y
                        sinkLook(dx, dy)
                    } else {
                        val heldId = buttonPointers[id] ?: continue
                        val button = layout.button(heldId) ?: continue
                        // Sliding off the button lets go of it, so nothing sticks down
                        val cx = button.x * width
                        val cy = button.y * height
                        val r = dp(button.size * 0.5f + 14f)
                        if (hypot((x - cx).toDouble(), (y - cy).toDouble()) > r) {
                            releasePointer(id)
                        }
                    }
                }
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP, MotionEvent.ACTION_CANCEL -> {
                val index = if (event.actionMasked == MotionEvent.ACTION_POINTER_UP) event.actionIndex else 0
                val id = event.getPointerId(index)
                val quickTap = id == lookPointer && event.actionMasked != MotionEvent.ACTION_CANCEL &&
                    !lookMined && lookMoved < dp(10f) && System.currentTimeMillis() - lookDownAt < 250
                if (id == stickPointer) {
                    stickPointer = -1
                    stickDx = 0f
                    stickDy = 0f
                    sinkMove(0.0, 0.0)
                } else if (id == lookPointer) {
                    removeCallbacks(longPressMine)
                    lookPointer = -1
                    if (lookMined) dispatcher.release(GameAction.MINE)
                    lookMined = false
                } else {
                    releasePointer(id)
                }
                if (event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL) {
                    releaseAllPresses()
                }
                // A quick tap on the world keeps the context-sensitive tap: talk, attack or place
                if (quickTap) sink.tapWorld()
                invalidate()
                return true
            }
            MotionEvent.ACTION_OUTSIDE -> {
                releaseAllPresses()
                return true
            }
        }
        return false
    }

    private fun releasePointer(id: Int) {
        val heldId = buttonPointers.remove(id) ?: return
        val button = layout.button(heldId) ?: return
        if (buttonPointers.values.none { it == heldId }) {
            dispatcher.release(button.action)
            if (pressedId == heldId) pressedId = null
        }
        invalidate()
    }

    private fun onEditorTouch(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val index = event.actionIndex
                val id = event.getPointerId(index)
                val x = event.getX(index)
                val y = event.getY(index)
                val button = layout.hit(x, y, width, height, density)
                if (button != null && dragId == null) {
                    selectedId = button.id
                    dragPointer = id
                    dragId = button.id
                    dragOffsetX = button.x * width - x
                    dragOffsetY = button.y * height - y
                    pinchPointer = -1
                    onSelectionChanged?.invoke(selectedId)
                } else if (button == null && dragId == null) {
                    selectedId = null
                    onSelectionChanged?.invoke(null)
                } else if (dragId != null && pinchPointer == -1) {
                    // A second finger on the dragged button resizes it
                    pinchPointer = id
                    pinchStartDistance = pointerDistance(event, dragPointer, pinchPointer)
                    pinchStartSize = dragId?.let { layout.button(it)?.size } ?: 52f
                }
                invalidate()
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val dragIndex = pointerIndex(event, dragPointer)
                val dragId = this.dragId
                if (dragIndex >= 0 && dragId != null) {
                    if (pinchPointer != -1) {
                        val distance = pointerDistance(event, dragPointer, pinchPointer)
                        if (pinchStartDistance > 1f) {
                            val scale = distance / pinchStartDistance
                            layout.resize(dragId, pinchStartSize * scale)
                        }
                    } else {
                        layout.move(
                            dragId,
                            (event.getX(dragIndex) + dragOffsetX) / width,
                            (event.getY(dragIndex) + dragOffsetY) / height,
                        )
                    }
                    invalidate()
                }
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP, MotionEvent.ACTION_CANCEL -> {
                val index = if (event.actionMasked == MotionEvent.ACTION_POINTER_UP) event.actionIndex else 0
                val id = event.getPointerId(index)
                if (id == pinchPointer) pinchPointer = -1
                if (id == dragPointer) {
                    dragPointer = -1
                    dragId = null
                    pinchPointer = -1
                }
                if (event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL) {
                    dragPointer = -1
                    dragId = null
                    pinchPointer = -1
                }
                invalidate()
                return true
            }
        }
        return false
    }

    private fun pointerIndex(event: MotionEvent, id: Int): Int {
        if (id == -1) return -1
        for (i in 0 until event.pointerCount) {
            if (event.getPointerId(i) == id) return i
        }
        return -1
    }

    private fun pointerDistance(event: MotionEvent, a: Int, b: Int): Float {
        val ia = pointerIndex(event, a)
        val ib = pointerIndex(event, b)
        if (ia < 0 || ib < 0) return 0f
        return hypot(
            (event.getX(ia) - event.getX(ib)).toDouble(),
            (event.getY(ia) - event.getY(ib)).toDouble(),
        ).toFloat()
    }

    // The game calls are handed in as lambdas so this view never needs a VoxelGame reference
    var sinkMove: (Double, Double) -> Unit = { _, _ -> }
    var sinkLook: (Float, Float) -> Unit = { _, _ -> }
}

/**
 * The Control Customization screen: a live preview of the real gameplay screen (the controls view
 * stays visible behind this panel and is edited in place) plus everything a player can change:
 * profiles, per-button position, size, opacity, shape, visibility, label and bound action, and the
 * import/export text of the whole set.
 */
class ControlEditorSheet(
    private val activity: Activity,
    private val controls: TouchControlsView,
    private val store: ControlStore,
    private var profiles: ControlProfileSet,
    private val onDone: (ControlProfileSet) -> Unit,
) {
    val root: FrameLayout = FrameLayout(activity)

    private lateinit var card: LinearLayout
    private lateinit var selectionText: TextView
    private lateinit var labelInput: EditText
    private lateinit var sizeBar: SeekBar
    private lateinit var alphaBar: SeekBar
    private lateinit var spacingBar: SeekBar
    private lateinit var sizeText: TextView
    private lateinit var alphaText: TextView
    private lateinit var spacingText: TextView
    private lateinit var shapeButton: Button
    private lateinit var visibleButton: Button
    private lateinit var profileRow: LinearLayout
    private lateinit var actionRow: LinearLayout
    private lateinit var ioText: EditText
    private var syncing = false

    init {
        root.setBackgroundColor(0x22000000.toInt())
        // Not clickable: a touch outside the panel must reach the controls view behind it, so the
        // layout is arranged on the live gameplay screen itself rather than on a picture of it.
        root.isClickable = false
        build()
        controls.onSelectionChanged = { refreshSelection() }
    }

    fun show() {
        controls.editing = true
        controls.select(profiles.active.buttons.firstOrNull()?.id)
        refreshProfiles()
        refreshSelection()
        root.visibility = View.VISIBLE
    }

    fun hide() {
        root.visibility = View.GONE
        controls.editing = false
        controls.onSelectionChanged = null
    }

    // ------------------------------------------------------------- building

    private fun build() {
        card = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14f), dp(10f), dp(14f), dp(14f))
            setBackgroundColor(0xF00B1220.toInt())
        }

        val header = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
        header.addView(
            textView("CONTROL CUSTOMIZATION", 13f, 0xFFE2E8F0.toInt(), bold = true),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f),
        )
        header.addView(
            button("DONE", 0xFF10B981.toInt()) {
                store.save(profiles)
                onDone(profiles)
                hide()
            },
        )
        card.addView(header)

        card.addView(hint("Drag a button to move it, pinch it to resize it. Nothing fires while you edit."))

        card.addView(sectionTitle("PROFILE"))
        profileRow = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
        card.addView(scroll(profileRow))

        val saveAs = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
        val nameInput = EditText(activity).apply {
            hint = "Profile name"
            textSize = 11f
            setTextColor(0xFFE2E8F0.toInt())
        }
        saveAs.addView(nameInput, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        saveAs.addView(
            button("SAVE AS", 0xFF0EA5E9.toInt()) {
                val name = nameInput.text.toString().trim().ifEmpty { "Custom" }
                val copy = profiles.active.copy(name)
                profiles.add(copy)
                controls.layout = copy
                store.save(profiles)
                nameInput.setText("")
                refreshProfiles()
                refreshSelection()
            },
        )
        card.addView(saveAs)

        card.addView(sectionTitle("BUTTON"))
        selectionText = textView("No button selected", 12f, 0xFF94A3B8.toInt())
        card.addView(selectionText)

        val ops = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
        ops.addView(button("ADD", 0xFF0EA5E9.toInt()) {
            val added = controls.layout.addBlank()
            controls.select(added.id)
            onSelectionChangedRefresh()
        })
        ops.addView(button("DUPLICATE", 0xFF0EA5E9.toInt()) {
            val id = controls.selectedId ?: return@button
            controls.layout.duplicate(id)?.let { controls.select(it.id) }
            onSelectionChangedRefresh()
        })
        ops.addView(button("DELETE", 0xFFEF4444.toInt()) {
            val id = controls.selectedId ?: return@button
            controls.layout.remove(id)
            controls.select(controls.layout.buttons.firstOrNull()?.id)
            onSelectionChangedRefresh()
        })
        card.addView(ops)

        val resetRow = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
        resetRow.addView(button("RESET BUTTON", 0xFF334155.toInt()) {
            controls.selectedId?.let { controls.layout.resetButton(it) }
            controls.invalidate()
            refreshSelection()
        })
        resetRow.addView(button("RESET LAYOUT", 0xFF334155.toInt()) {
            val fresh = ControlLayout.defaultLayout()
            profiles.layouts[profiles.activeIndex] = fresh
            controls.layout = fresh
            controls.select(fresh.buttons.firstOrNull()?.id)
            store.save(profiles)
            refreshProfiles()
            onSelectionChangedRefresh()
        })
        card.addView(resetRow)

        card.addView(sectionTitle("LABEL AND ICON"))
        val labelRow = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
        labelInput = EditText(activity).apply {
            hint = "Label (TORCH, MINE, EAT…)"
            textSize = 11f
            setTextColor(0xFFE2E8F0.toInt())
        }
        labelRow.addView(labelInput, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        labelRow.addView(button("APPLY", 0xFF10B981.toInt()) {
            val id = controls.selectedId ?: return@button
            val name = labelInput.text.toString().trim()
            if (name.isNotEmpty()) {
                controls.layout.button(id)?.label = name
                controls.invalidate()
            }
            refreshSelection()
        })
        card.addView(labelRow)

        val glyphRow = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
        glyphRow.addView(button("ICON", 0xFF334155.toInt()) {
            val id = controls.selectedId ?: return@button
            val button = controls.layout.button(id) ?: return@button
            button.glyph = when (button.glyph) {
                "" -> "*"
                "*" -> ">"
                ">" -> "<"
                "<" -> "!"
                else -> ""
            }
            controls.invalidate()
            refreshSelection()
        })
        shapeButton = button("SHAPE", 0xFF334155.toInt()) {
            val id = controls.selectedId ?: return@button
            val button = controls.layout.button(id) ?: return@button
            button.shape = when (button.shape) {
                ButtonShape.CIRCLE -> ButtonShape.ROUNDED
                ButtonShape.ROUNDED -> ButtonShape.SQUARE
                ButtonShape.SQUARE -> ButtonShape.CIRCLE
            }
            controls.invalidate()
            refreshSelection()
        }
        glyphRow.addView(shapeButton)
        visibleButton = button("VISIBLE", 0xFF334155.toInt()) {
            val id = controls.selectedId ?: return@button
            val button = controls.layout.button(id) ?: return@button
            button.visible = !button.visible
            controls.invalidate()
            refreshSelection()
        }
        glyphRow.addView(visibleButton)
        card.addView(glyphRow)

        card.addView(sectionTitle("ACTION TO BIND"))
        actionRow = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
        card.addView(scroll(actionRow))
        for (action in GameAction.values()) {
            actionRow.addView(button(action.label, 0xFF1E293B.toInt()) {
                val id = controls.selectedId ?: return@button
                controls.layout.button(id)?.let {
                    it.action = action
                    controls.layout.clamp(it)
                    controls.invalidate()
                    refreshSelection()
                }
            })
        }

        card.addView(sectionTitle("SIZE, OPACITY AND SPACING"))
        sizeText = textView("Size", 11f, 0xFF94A3B8.toInt())
        sizeBar = seekBar(ControlLayout.MIN_SIZE.toInt(), ControlLayout.MAX_SIZE.toInt(), 52) { value ->
            if (!syncing) {
                controls.selectedId?.let { controls.layout.resize(it, value.toFloat()) }
                controls.invalidate()
                sizeText.text = "Size: $value dp"
            }
        }
        card.addView(sizeText)
        card.addView(sizeBar)

        alphaText = textView("Opacity", 11f, 0xFF94A3B8.toInt())
        alphaBar = seekBar(
            (ControlLayout.MIN_ALPHA * 100).toInt(),
            100,
            72,
        ) { value ->
            if (!syncing) {
                controls.selectedId?.let { id ->
                    controls.layout.button(id)?.let {
                        it.alpha = value / 100f
                        controls.layout.clamp(it)
                    }
                }
                controls.invalidate()
                alphaText.text = "Opacity: $value%"
            }
        }
        card.addView(alphaText)
        card.addView(alphaBar)

        spacingText = textView("Spacing", 11f, 0xFF94A3B8.toInt())
        spacingBar = seekBar(0, 16, controls.layout.spacing.toInt()) { value ->
            if (!syncing) {
                controls.layout.spacing = value.toFloat()
                spacingText.text = "Spacing: $value dp of touch gap"
            }
        }
        card.addView(spacingText)
        card.addView(spacingBar)

        card.addView(sectionTitle("IMPORT / EXPORT"))
        ioText = EditText(activity).apply {
            textSize = 9f
            setTextColor(0xFF94A3B8.toInt())
            setBackgroundColor(0xFF111827.toInt())
            setPadding(dp(6f), dp(4f), dp(6f), dp(4f))
            maxLines = 4
        }
        card.addView(ioText)
        val ioRow = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
        ioRow.addView(button("EXPORT", 0xFF334155.toInt()) {
            ioText.setText(ControlProfileSet.encode(profiles))
        })
        ioRow.addView(button("IMPORT", 0xFF0EA5E9.toInt()) {
            val decoded = ControlProfileSet.decode(ioText.text.toString())
            if (decoded != null) {
                profiles = decoded
                controls.layout = profiles.active
                store.save(profiles)
                refreshProfiles()
                refreshSelection()
            } else {
                ioText.setText("Unreadable layout text")
            }
        })
        card.addView(ioRow)

        val scroller = ScrollView(activity).apply {
            isVerticalScrollBarEnabled = true
            addView(card)
        }
        root.addView(
            scroller,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(320f),
                Gravity.BOTTOM,
            ),
        )
    }

    // ------------------------------------------------------------- refresh

    private fun refreshProfiles() {
        profileRow.removeAllViews()
        for ((index, layout) in profiles.layouts.withIndex()) {
            val active = index == profiles.activeIndex
            profileRow.addView(
                button(layout.name, if (active) 0xFF0EA5E9.toInt() else 0xFF1E293B.toInt()) {
                    profiles.activeIndex = index
                    controls.layout = profiles.active
                    controls.select(profiles.active.buttons.firstOrNull()?.id)
                    store.save(profiles)
                    refreshProfiles()
                    onSelectionChangedRefresh()
                },
            )
        }
        if (profiles.layouts.size > 1) {
            profileRow.addView(button("DELETE PROFILE", 0xFFEF4444.toInt()) {
                if (profiles.removeAt(profiles.activeIndex)) {
                    controls.layout = profiles.active
                    controls.select(profiles.active.buttons.firstOrNull()?.id)
                    store.save(profiles)
                    refreshProfiles()
                    onSelectionChangedRefresh()
                }
            })
        }
    }

    private fun onSelectionChangedRefresh() {
        refreshSelection()
        controls.invalidate()
    }

    private fun refreshSelection() {
        val id = controls.selectedId
        val button = id?.let { controls.layout.button(it) }
        if (button == null) {
            selectionText.text = "No button selected: tap one on the screen"
            labelInput.setText("")
            shapeButton.text = "SHAPE"
            visibleButton.text = "VISIBLE"
            return
        }
        selectionText.text = "Selected: ${button.label} → ${button.action.label}"
        syncing = true
        labelInput.setText(button.label)
        sizeBar.progress = button.size.toInt()
        alphaBar.progress = (button.alpha * 100).toInt()
        spacingBar.progress = controls.layout.spacing.toInt()
        sizeText.text = "Size: ${button.size.toInt()} dp"
        alphaText.text = "Opacity: ${(button.alpha * 100).toInt()}%"
        spacingText.text = "Spacing: ${controls.layout.spacing.toInt()} dp of touch gap"
        shapeButton.text = "SHAPE: ${button.shape.name}"
        visibleButton.text = if (button.visible) "VISIBLE" else "HIDDEN"
        syncing = false
    }

    // ------------------------------------------------------------- widgets

    private fun dp(value: Float): Int = (value * activity.resources.displayMetrics.density).toInt()

    private fun textView(text: String, size: Float, color: Int, bold: Boolean = false): TextView =
        TextView(activity).apply {
            this.text = text
            textSize = size
            setTextColor(color)
            if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
            setPadding(dp(2f), dp(2f), dp(2f), dp(2f))
        }

    private fun hint(text: String): TextView = textView(text, 10f, 0xFF64748B.toInt()).apply {
        setPadding(dp(2f), dp(2f), dp(2f), dp(6f))
    }

    private fun sectionTitle(text: String): TextView =
        textView(text, 10f, 0xFF38BDF8.toInt(), bold = true).apply {
            setPadding(dp(2f), dp(8f), dp(2f), dp(2f))
        }

    private fun button(text: String, color: Int, onClick: () -> Unit): Button =
        Button(activity).apply {
            this.text = text
            textSize = 10f
            isAllCaps = false
            setBackgroundColor(color)
            setTextColor(Color.WHITE)
            setPadding(dp(8f), 0, dp(8f), 0)
            setOnClickListener { onClick() }
        }

    private fun seekBar(min: Int, max: Int, value: Int, onChange: (Int) -> Unit): SeekBar =
        SeekBar(activity).apply {
            this.min = min
            this.max = max
            progress = value.coerceIn(min, max)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar?, progress: Int, fromUser: Boolean) {
                    if (fromUser) onChange(progress)
                }

                override fun onStartTrackingTouch(bar: SeekBar?) {}

                override fun onStopTrackingTouch(bar: SeekBar?) {}
            })
        }

    private fun scroll(content: LinearLayout): HorizontalScrollView =
        HorizontalScrollView(activity).apply {
            isHorizontalScrollBarEnabled = false
            addView(content)
        }
}
