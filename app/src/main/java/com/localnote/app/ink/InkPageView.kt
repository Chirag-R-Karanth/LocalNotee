package com.localnote.app.ink

import android.content.Context
import android.graphics.Matrix
import android.graphics.RectF
import android.os.Build
import android.view.MotionEvent
import android.widget.FrameLayout
import androidx.ink.authoring.InProgressStrokeId
import androidx.ink.authoring.InProgressStrokesFinishedListener
import androidx.ink.authoring.InProgressStrokesView
import androidx.ink.strokes.Stroke
import com.localnote.app.R
import com.localnote.app.data.PageEntity
import com.localnote.app.domain.InkTool
import com.localnote.app.domain.StrokeStyle
import com.localnote.app.domain.ShapeType
import com.localnote.app.domain.PageRect
import kotlin.math.hypot

internal class InkPageView(
    context: Context,
    private var page: PageEntity,
    private val onObjectTap: (InkPoint) -> Unit,
    private val onGrow: (String, Float) -> Unit,
    private val onScratch: (List<InkPoint>, Float) -> List<RenderedStroke>?,
    private val onErase: (List<InkPoint>, EraserMode) -> List<RenderedStroke>,
    private val onShape: (VectorShape) -> List<VectorShape>,
    private val onSelect: (List<InkPoint>) -> Unit,
    private val onMove: (Float, Float) -> Unit,
    private val onHistoryGesture: (Int) -> Unit,
    private val onStroke: (RenderedStroke) -> List<RenderedStroke>,
) : FrameLayout(context) {
    private val viewport = Viewport(page.width, page.height, page.extendable)
    private val dry = DryInkView(context, page)
    private val live = InProgressStrokesView(context)
    private val viewToPage = Matrix()
    private var drawingPointer: Int? = null
    private var drawingStylus = false
    private var stylusHover = false
    private var gesture: Pinch? = null
    private var multiTouch = false
    var fingerDraw = true
    var palmRejection = true
    private val suppressFinger get() = palmRejection && stylusHover
    private var specialSurface: SpecialPenSurface? = null
    var tool = InkTool.Ballpoint
        set(value) {
            field = value
            updateSpecialSurface()
        }
    var style = BallpointInk.preset(tool)
    var eraser: EraserMode? = null
        set(value) {
            field = value
            updateSpecialSurface()
        }
    private var eraseGesture: EraserMode? = null
    private val erasePoints = mutableListOf<InkPoint>()
    var shapeTool: ShapeType? = null
        set(value) {
            field = value
            updateSpecialSurface()
        }
    var shapeOptions = ShapeOptions()
    var lasso = false
        set(value) {
            field = value
            updateSpecialSurface()
        }
    var objectInput = false
    private var activeObject = false
    var historyGestures = true
    private var activeShapeTool: ShapeType? = null
    private var lastScratchCheck = 0L
    private var gestureStart = 0L
    private var activeSpecial = false
    private val specialSamples = mutableListOf<Float>()
    private var activeLasso = false
    private var moveSelection = false
    private var shapeOrigin: InkPoint? = null
    private var snapped: RecognizedShape? = null
    private var holdAnchor: InkPoint? = null
    private var selectionBounds: PageRect? = null
    private var tapCount = 0
    private val tapPositions = mutableMapOf<Int, InkPoint>()
    private var tapStart = 0L
    private var gestureMoved = false
    private val hold = Runnable { snap() }
    private val mapped = FloatArray(2)
    private data class ActiveBrush(val tool: InkTool, val style: StrokeStyle, val recolored: Boolean)
    private val activeBrushes = mutableMapOf<InProgressStrokeId, ActiveBrush>()
    private var activeStroke: InProgressStrokeId? = null

    init {
        contentDescription = context.getString(R.string.drawing_canvas)
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
        addView(dry, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        addView(live, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        live.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        live.addFinishedStrokesListener(object : InProgressStrokesFinishedListener {
            override fun onStrokesFinished(strokes: Map<InProgressStrokeId, Stroke>) {
                strokes.forEach { (id, stroke) ->
                    val settings = activeBrushes.remove(id)
                    if (settings != null && stroke.inputs.size > 0) {
                        val captured = BallpointInk.capture(page.id, stroke, settings.tool, settings.style)
                        val stored = if (settings.recolored) BallpointInk.restore(captured.data) else captured
                        dry.update(onStroke(stored))
                    }
                }
                live.removeFinishedStrokes(strokes.keys)
            }
        })
    }

    fun setPaperAppearance(darkPaper: Boolean, invertPdf: Boolean) {
        if (dry.darkPaper == darkPaper && dry.invertPdf == invertPdf) return
        dry.darkPaper = darkPaper
        dry.invertPdf = invertPdf
        dry.invalidate()
    }

    fun updatePaper(newPage: PageEntity) {
        if (newPage.height >= page.height) {
            page = newPage
            dry.page = newPage
            viewport.grow(newPage.height)
        }
    }

    fun show(
        strokes: List<RenderedStroke>, shapes: List<VectorShape>, selection: PageRect?,
        pdf: android.graphics.Bitmap?, items: List<com.localnote.app.data.PageItem>,
        images: Map<String, android.graphics.Bitmap>,
    ) {
        dry.items = items
        dry.images = images
        dry.pdf = pdf
        selectionBounds = selection
        dry.shapes = shapes
        dry.selection = selection?.let { RectF(it.left - 4, it.top - 4, it.right + 4, it.bottom + 4) }
        dry.update(strokes)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        live.eagerInit()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        viewport.resize(w, h)
        dry.place(viewport)
    }

    override fun onInterceptTouchEvent(event: MotionEvent): Boolean = true

    override fun onHoverEvent(event: MotionEvent): Boolean {
        if (!event.isStylus(0)) return super.onHoverEvent(event)
        stylusHover = event.actionMasked != MotionEvent.ACTION_HOVER_EXIT
        return true
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val index = event.actionIndex
        val id = event.getPointerId(index)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent.requestDisallowInterceptTouchEvent(true)
                multiTouch = false
                tapStart = event.eventTime
                tapCount = 1
                tapPositions.clear()
                tapPositions[id] = InkPoint(event.getX(index), event.getY(index))
                gestureMoved = false
                if (event.isStylus(index) || eligibleFinger(event, index)) start(event, index)
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                if (event.isStylus(index)) {
                    if (drawingStylus) return true
                    cancel(event)
                    gesture = null
                    start(event, index)
                } else if (!drawingStylus && !suppressFinger && event.pointerCount >= 2) {
                    tapCount = maxOf(tapCount, event.pointerCount)
                    tapPositions[id] = InkPoint(event.getX(index), event.getY(index))
                    cancel(event)
                    multiTouch = true
                    gesture = pinch(event)
                }
            }
            MotionEvent.ACTION_MOVE -> {
                for (pointer in 0 until event.pointerCount) {
                    val origin = tapPositions[event.getPointerId(pointer)] ?: continue
                    val position = InkPoint(event.getX(pointer), event.getY(pointer))
                    if ((position - origin).length() > 8f) gestureMoved = true
                }
                val active = drawingPointer
                if (active != null && event.findPointerIndex(active) >= 0) {
                    val pointer = event.findPointerIndex(active)
                    collectPath(event, pointer)
                    if (activeStroke != null) live.addToStroke(event, active)
                    checkScratch(event.eventTime)
                    updatePreview()
                } else if (multiTouch && !suppressFinger) {
                    val previous = gesture
                    val current = pinch(event)
                    gesture = current
                    if (previous != null && current != null) {
                        if ((InkPoint(current.x, current.y) - InkPoint(previous.x, previous.y)).length() > 2f ||
                            kotlin.math.abs(current.span - previous.span) > 2f
                        ) gestureMoved = true
                        if (gestureMoved) {
                            viewport.move(previous.x, previous.y, current.x, current.y, current.span / previous.span)
                            if (viewport.nearBottom()) {
                                page = page.copy(height = page.height + 841.89f)
                                dry.page = page
                                viewport.grow(page.height)
                                onGrow(page.id, page.height)
                            }
                            dry.place(viewport)
                        }
                    }
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                if (id == drawingPointer) {
                    if (Build.VERSION.SDK_INT >= 33 && event.flags and MotionEvent.FLAG_CANCELED != 0) {
                        cancel(event)
                    } else {
                        finishGesture(event, index, id)
                        drawingPointer = null
                        drawingStylus = false
                    }
                }
                gesture = null
                if (event.actionMasked == MotionEvent.ACTION_UP) {
                    if (historyGestures && multiTouch && !gestureMoved &&
                        tapCount in 2..3 && event.eventTime - tapStart < 260
                    ) onHistoryGesture(tapCount)
                    performClick()
                }
            }
            MotionEvent.ACTION_CANCEL -> {
                cancel(event)
                multiTouch = false
                gesture = null
            }
        }
        return true
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    private fun start(event: MotionEvent, index: Int) {
        if (!viewport.contains(event.getX(index), event.getY(index))) return
        if (!dry.transform.invert(viewToPage)) return
        val id = event.getPointerId(index)
        requestUnbufferedDispatch(event)
        gestureStart = event.eventTime
        lastScratchCheck = event.eventTime
        activeObject = objectInput
        eraseGesture = eraser.takeUnless { activeObject }
        activeShapeTool = shapeTool.takeUnless { activeObject }
        activeLasso = lasso && !activeObject
        activeSpecial = BallpointInk.isSpecial(tool) && eraser == null && shapeTool == null && !lasso && !activeObject
        collectPath(event, index)
        shapeOrigin = erasePoints.first()
        moveSelection = (activeLasso || activeObject) && selectionBounds?.let { bounds ->
            val point = erasePoints.first()
            point.x in (bounds.left - 5)..(bounds.right + 5) &&
                point.y in (bounds.top - 5)..(bounds.bottom + 5)
        } == true
        if (activeSpecial) {
            dry.liveTool = tool
            dry.liveStyle = style
            previewSpecial()
            holdAnchor = erasePoints.first()
            postDelayed(hold, 500)
        } else if (eraseGesture == null && activeShapeTool == null && !activeLasso && !activeObject) {
            val display = dry.displayStyle(style)
            val strokeId = live.startStroke(event, id, BallpointInk.brush(tool, display), viewToPage)
            activeStroke = strokeId
            activeBrushes[strokeId] = ActiveBrush(tool, style, display != style)
            holdAnchor = erasePoints.first()
            if (tool != InkTool.Highlighter) postDelayed(hold, 500)
        }
        drawingPointer = id
        drawingStylus = event.isStylus(index)
    }

    private fun cancel(event: MotionEvent) {
        activeStroke?.let {
            live.cancelStroke(it, event)
            activeBrushes.remove(it)
        }
        clearGesture()
        drawingPointer = null
        drawingStylus = false
    }

    private fun collectPath(event: MotionEvent, index: Int) {
        fun append(x: Float, y: Float, pressure: Float, time: Long) {
            mapped[0] = x
            mapped[1] = y
            viewToPage.mapPoints(mapped)
            val point = InkPoint(mapped[0], mapped[1])
            if (erasePoints.lastOrNull() != point) {
                erasePoints += point
                if (activeSpecial) {
                    specialSamples += point.x
                    specialSamples += point.y
                    specialSamples += pressure.coerceIn(0f, 1f)
                    specialSamples += (time - event.downTime).toFloat().coerceAtLeast(0f)
                }
            }
            val anchor = holdAnchor
            if ((activeStroke != null || activeSpecial) && anchor != null && tool != InkTool.Highlighter && (point - anchor).length() > 3f) {
                holdAnchor = point
                removeCallbacks(hold)
                postDelayed(hold, 500)
            }
        }
        for (history in 0 until event.historySize) {
            append(event.getHistoricalX(index, history), event.getHistoricalY(index, history),
                event.getHistoricalPressure(index, history), event.getHistoricalEventTime(history))
        }
        append(event.getX(index), event.getY(index), event.getPressure(index), event.eventTime)
    }

    private fun checkScratch(time: Long) {
        if (tool == InkTool.Highlighter || (activeStroke == null && !activeSpecial) ||
            erasePoints.size < 6 || time - lastScratchCheck < 32 || time - gestureStart > 650
        ) return
        lastScratchCheck = time
        val updated = onScratch(erasePoints, (time - gestureStart).toFloat()) ?: return
        activeStroke?.let { id ->
            live.cancelStroke(id)
            activeBrushes.remove(id)
        }
        clearGesture()
        dry.update(updated)
    }

    private fun snap() {
        val id = activeStroke
        if (id == null && !activeSpecial) return
        val shape = ShapeRecognizer.recognize(erasePoints) ?: return
        if (id != null) {
            live.cancelStroke(id)
            activeBrushes.remove(id)
        }
        activeSpecial = false
        dry.liveSpecial = null
        activeStroke = null
        snapped = shape
        holdAnchor = erasePoints.last()
        updatePreview()
    }

    private fun updatePreview() {
        val origin = shapeOrigin ?: return
        val endpoint = erasePoints.last()
        if (activeLasso) dry.trace = erasePoints
        if (activeSpecial) {
            previewSpecial()
        }
        val detected = snapped
        val explicit = activeShapeTool
        val shape = when {
            detected != null -> {
                val movement = endpoint - (holdAnchor ?: endpoint)
                if (movement.length() < 2f) detected
                else if (detected.type == ShapeType.Line || detected.type == ShapeType.Arrow) {
                    val a = detected.outline.first()
                    val end = detected.outline.last()
                    detected.copy(outline = ShapeRecognizer.outline(
                        detected.type, a, InkPoint(end.x + movement.x, end.y + movement.y), shapeOptions.constrain,
                    ))
                } else {
                    val bounds = detected.outline.envelope() ?: return
                    val w = (bounds.right - bounds.left).coerceAtLeast(1f)
                    val h = (bounds.bottom - bounds.top).coerceAtLeast(1f)
                    val sx = ((w + movement.x) / w).coerceAtLeast(.15f)
                    val sy = if (shapeOptions.constrain) sx else ((h + movement.y) / h).coerceAtLeast(.15f)
                    detected.copy(outline = detected.outline.map {
                        InkPoint(bounds.left + (it.x - bounds.left) * sx, bounds.top + (it.y - bounds.top) * sy)
                    })
                }
            }
            explicit != null && (endpoint - origin).length() > 2f ->
                RecognizedShape(explicit, ShapeRecognizer.outline(explicit, origin, endpoint, shapeOptions.constrain), 1f)
            else -> null
        }
        dry.preview = shape?.let { VectorShape.create(page.id, it, style, shapeOptions, "preview") }
        if (activeLasso || shape != null) dry.invalidate()
    }

    private fun finishGesture(event: MotionEvent, index: Int, pointer: Int) {
        collectPath(event, index)
        updatePreview()
        val mode = eraseGesture
        val shape = dry.preview
        val d = erasePoints.last() - erasePoints.first()
        when {
            mode != null -> dry.update(onErase(erasePoints.toList(), mode))
            (activeLasso || activeObject) && moveSelection && d.length() > 4f -> onMove(d.x, d.y)
            activeObject && d.length() <= 8f -> {
                val point = erasePoints.last()
                // Finish dispatching the gesture before an object action can open a system activity.
                post { if (isAttachedToWindow) onObjectTap(point) }
            }
            activeObject -> Unit
            activeLasso -> onSelect(erasePoints.toList())
            shape != null -> dry.shapes = onShape(shape.copy(id = java.util.UUID.randomUUID().toString()))
            activeSpecial -> dry.update(onStroke(BallpointInk.captureSpecial(page.id, tool, style, specialSamples.toFloatArray())))
            activeStroke != null -> live.finishStroke(event, pointer)
        }
        clearGesture()
    }

    private fun clearGesture() {
        removeCallbacks(hold)
        activeStroke = null
        eraseGesture = null
        activeShapeTool = null
        activeLasso = false
        activeObject = false
        snapped = null
        holdAnchor = null
        shapeOrigin = null
        erasePoints.clear()
        dry.preview = null
        dry.liveSpecial = null
        if (Build.VERSION.SDK_INT >= 29) specialSurface?.clearStroke()
        activeSpecial = false
        specialSamples.clear()
        dry.trace = emptyList()
        dry.invalidate()
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(hold)
        super.onDetachedFromWindow()
    }

    private fun updateSpecialSurface() {
        if (Build.VERSION.SDK_INT < 29) return
        if (BallpointInk.isSpecial(tool) && eraser == null && shapeTool == null && !lasso) {
            if (specialSurface == null) {
                specialSurface = SpecialPenSurface(context).also {
                    addView(it, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
                }
            }
        } else {
            specialSurface?.let { removeView(it) }
            specialSurface = null
        }
    }

    private fun previewSpecial() {
        val rendered = Build.VERSION.SDK_INT >= 29 &&
            specialSurface?.render(specialSamples, dry.transform, tool, dry.displayStyle(style)) == true
        dry.liveSpecial = if (rendered) null else specialSamples.toFloatArray()
        dry.postInvalidateOnAnimation()
    }

    private fun eligibleFinger(event: MotionEvent, index: Int) =
        !suppressFinger && (fingerDraw || objectInput || lasso) && event.getToolType(index) == MotionEvent.TOOL_TYPE_FINGER

    private fun MotionEvent.isStylus(index: Int): Boolean =
        getToolType(index) == MotionEvent.TOOL_TYPE_STYLUS || getToolType(index) == MotionEvent.TOOL_TYPE_ERASER

    private fun pinch(event: MotionEvent): Pinch? {
        if (event.pointerCount != 2 || event.isStylus(0) || event.isStylus(1)) return null
        val ax = event.getX(0)
        val ay = event.getY(0)
        val bx = event.getX(1)
        val by = event.getY(1)
        return Pinch((ax + bx) / 2, (ay + by) / 2, hypot(ax - bx, ay - by).coerceAtLeast(1f))
    }

    private data class Pinch(val x: Float, val y: Float, val span: Float)
}
