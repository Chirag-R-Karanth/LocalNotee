package com.localnote.app.ink

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.View
import com.localnote.app.data.PageEntity
import com.localnote.app.domain.InkTool

internal class DryInkView(context: Context, var page: PageEntity) : View(context) {
    private val pagePainter = PagePainter()
    private val specialPainter = SpecialPenPainter()
    private val shapePainter = ShapePainter()
    private val overlayPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xff315ca6.toInt()
        style = Paint.Style.STROKE
        strokeWidth = 1.5f
        pathEffect = DashPathEffect(floatArrayOf(6f, 4f), 0f)
    }
    private val overlay = Path()
    var darkPaper = false
    var invertPdf = false
    var pdf: Bitmap? = null
    var items = emptyList<com.localnote.app.data.PageItem>()
    var images = emptyMap<String, Bitmap>()
    var liveSpecial: FloatArray? = null
    var liveTool = InkTool.Pencil
    var liveStyle = BallpointInk.preset(liveTool)
    var preview: VectorShape? = null
    var shapes: List<VectorShape> = emptyList()
    var selection: RectF? = null
    var trace: List<InkPoint> = emptyList()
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
        this.strokes = strokes
        invalidate()
    }

    fun displayStyle(style: com.localnote.app.domain.StrokeStyle): com.localnote.app.domain.StrokeStyle =
        if (darkPaper && page.pdfPageIndex == null) style.copy(color = style.color xor 0x00ffffff) else style

    override fun onDraw(canvas: Canvas) {
        canvas.drawColor(if (darkPaper) 0xff111720.toInt() else 0xffe8edf1.toInt())
        pagePainter.draw(canvas, page, pdf, strokes, shapes, transform, items, images, darkPaper, invertPdf)
        val saved = canvas.save()
        canvas.concat(transform)
        canvas.clipRect(0f, 0f, page.width, page.height)
        liveSpecial?.let { specialPainter.draw(canvas, it, liveTool, displayStyle(liveStyle)) }
        preview?.let { shapePainter.draw(canvas, it.copy(style = displayStyle(it.style))) }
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
