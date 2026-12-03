package com.localnote.app.ink

import android.content.Context
import android.graphics.Matrix
import android.os.Build
import android.view.MotionEvent
import android.widget.FrameLayout
import androidx.ink.authoring.InProgressStrokeId
import androidx.ink.authoring.InProgressStrokesFinishedListener
import androidx.ink.authoring.InProgressStrokesView
import androidx.ink.strokes.Stroke
import com.localnote.app.R
import com.localnote.app.data.PageEntity
import kotlin.math.hypot

internal class InkPageView(
    context: Context,
    private val page: PageEntity,
    private val onStroke: (RenderedStroke) -> List<RenderedStroke>,
) : FrameLayout(context) {
    private val viewport = Viewport(page.width, page.height)
    private val dry = DryInkView(context, page)
    private val live = InProgressStrokesView(context)
    private val viewToPage = Matrix()
    private var drawingPointer: Int? = null
    private var drawingStylus = false
    private var stylusHover = false
    private var gesture: Pinch? = null
    private var multiTouch = false
    var fingerDraw = true

    init {
        contentDescription = context.getString(R.string.drawing_canvas)
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
        addView(dry, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        addView(live, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        live.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        live.addFinishedStrokesListener(object : InProgressStrokesFinishedListener {
            override fun onStrokesFinished(strokes: Map<InProgressStrokeId, Stroke>) {
                strokes.values.forEach { stroke ->
                    if (stroke.inputs.size > 0) dry.update(onStroke(BallpointInk.capture(page.id, stroke)))
                }
                live.removeFinishedStrokes(strokes.keys)
            }
        })
    }

    fun show(strokes: List<RenderedStroke>) = dry.update(strokes)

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
                if (event.isStylus(index) || eligibleFinger(event, index)) start(event, index)
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                if (event.isStylus(index)) {
                    if (drawingStylus) return true
                    cancel(event)
                    gesture = null
                    start(event, index)
                } else if (!drawingStylus && !stylusHover && event.pointerCount == 2) {
                    cancel(event)
                    multiTouch = true
                    gesture = pinch(event)
                }
            }
            MotionEvent.ACTION_MOVE -> {
                val active = drawingPointer
                if (active != null && event.findPointerIndex(active) >= 0) {
                    live.addToStroke(event, active)
                } else if (multiTouch && !stylusHover) {
                    val previous = gesture
                    val current = pinch(event)
                    gesture = current
                    if (previous != null && current != null) {
                        viewport.move(previous.x, previous.y, current.x, current.y, current.span / previous.span)
                        dry.place(viewport)
                    }
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                if (id == drawingPointer) {
                    if (Build.VERSION.SDK_INT >= 33 && event.flags and MotionEvent.FLAG_CANCELED != 0) {
                        cancel(event)
                    } else {
                        live.finishStroke(event, id)
                        drawingPointer = null
                        drawingStylus = false
                    }
                }
                gesture = null
                if (event.actionMasked == MotionEvent.ACTION_UP) performClick()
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
        live.startStroke(event, id, BallpointInk.brush, viewToPage)
        drawingPointer = id
        drawingStylus = event.isStylus(index)
    }

    private fun cancel(event: MotionEvent) {
        drawingPointer?.let { live.cancelStroke(event, it) }
        drawingPointer = null
        drawingStylus = false
    }

    private fun eligibleFinger(event: MotionEvent, index: Int) =
        !stylusHover && fingerDraw && event.getToolType(index) == MotionEvent.TOOL_TYPE_FINGER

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
