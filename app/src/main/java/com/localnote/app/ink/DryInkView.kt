package com.localnote.app.ink

import android.content.Context
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.RectF
import android.view.View
import androidx.ink.rendering.android.canvas.CanvasStrokeRenderer
import com.localnote.app.data.PageEntity

internal class DryInkView(context: Context, private val page: PageEntity) : View(context) {
    private val specialPainter = SpecialPenPainter()
    private val multiply = android.graphics.Paint().apply {
        if (android.os.Build.VERSION.SDK_INT >= 29) blendMode = android.graphics.BlendMode.MULTIPLY
        else xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.MULTIPLY)
    }
    var liveSpecial: FloatArray? = null
    var liveTool = com.localnote.app.domain.InkTool.Pencil
    var liveStyle = BallpointInk.preset(liveTool)
    private val painter = ShapePainter()
    private val overlayPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xff315ca6.toInt()
        style = android.graphics.Paint.Style.STROKE
        strokeWidth = 1.5f
        pathEffect = android.graphics.DashPathEffect(floatArrayOf(6f, 4f), 0f)
    }
    private val overlay = android.graphics.Path()
    var preview: VectorShape? = null
    var shapes: List<VectorShape> = emptyList()
    var selection: RectF? = null
    var trace: List<InkPoint> = emptyList()
    private val renderer = CanvasStrokeRenderer.create()
    private val pageRect = RectF(0f, 0f, page.width, page.height)
    val transform = Matrix()
    private var strokes = emptyList<RenderedStroke>()

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    fun place(viewport: Viewport) {
        transform.setScale(viewport.scale, viewport.scale)
        transform.postTranslate(viewport.x, viewport.y)
        invalidate()
    }

    fun update(strokes: List<RenderedStroke>) {
        val (highlights, ink) = strokes.partition { it.data.stroke.tool == com.localnote.app.domain.InkTool.Highlighter }
        this.strokes = highlights + ink
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        canvas.drawColor(0xffeae8ef.toInt())
        val saved = canvas.save()
        canvas.concat(transform)
        canvas.clipRect(pageRect)
        canvas.drawColor(0xffffffff.toInt())
        for (stroke in strokes) {
            val bounds = stroke.data.stroke.bounds
            if (canvas.quickReject(bounds.left, bounds.top, bounds.right, bounds.bottom, Canvas.EdgeType.AA)) continue
            val mesh = stroke.ink
            if (mesh == null) {
                specialPainter.draw(canvas, stroke.data.samples, stroke.data.stroke.tool, stroke.data.stroke.style)
            } else if (stroke.data.stroke.tool == com.localnote.app.domain.InkTool.Highlighter) {
                val layer = canvas.saveLayer(RectF(bounds.left, bounds.top, bounds.right, bounds.bottom), multiply)
                renderer.draw(canvas, mesh, transform)
                canvas.restoreToCount(layer)
            } else renderer.draw(canvas, mesh, transform)
        }
        liveSpecial?.let { specialPainter.draw(canvas, it, liveTool, liveStyle) }
        shapes.forEach { painter.draw(canvas, it) }
        preview?.let { painter.draw(canvas, it) }
        selection?.let { canvas.drawRect(it, overlayPaint) }
        if (trace.isNotEmpty()) {
            overlay.rewind()
            overlay.moveTo(trace.first().x, trace.first().y)
            for (point in trace.drop(1)) overlay.lineTo(point.x, point.y)
            canvas.drawPath(overlay, overlayPaint)
        }
        canvas.restoreToCount(saved)
    }
}
