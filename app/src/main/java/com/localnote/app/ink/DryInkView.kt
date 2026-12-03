package com.localnote.app.ink

import android.content.Context
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.RectF
import android.view.View
import androidx.ink.rendering.android.canvas.CanvasStrokeRenderer
import com.localnote.app.data.PageEntity

internal class DryInkView(context: Context, private val page: PageEntity) : View(context) {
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
        this.strokes = strokes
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
            renderer.draw(canvas, stroke.ink, transform)
        }
        canvas.restoreToCount(saved)
    }
}
