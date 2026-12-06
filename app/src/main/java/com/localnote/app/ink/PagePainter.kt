package com.localnote.app.ink

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Rect
import kotlin.math.ceil
import android.os.Build
import androidx.ink.rendering.android.canvas.CanvasStrokeRenderer
import com.localnote.app.data.PageEntity
import com.localnote.app.data.PageItem
import com.localnote.app.domain.InkTool
import com.localnote.app.domain.PageTemplate

internal class PagePainter {
    private val renderer = CanvasStrokeRenderer.create()
    private val special = SpecialPenPainter()
    private val itemPainter = PageItemPainter()
    private val shapePainter = ShapePainter()
    private val bitmapPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val inverted = Paint(Paint.FILTER_BITMAP_FLAG).apply {
        colorFilter = ColorMatrixColorFilter(floatArrayOf(
            -1f, 0f, 0f, 0f, 255f,
            0f, -1f, 0f, 0f, 255f,
            0f, 0f, -1f, 0f, 255f,
            0f, 0f, 0f, 1f, 0f,
        ))
    }
    private val paperPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xffb4bfce.toInt()
        strokeWidth = .65f
    }
    private val multiply = Paint().apply {
        if (Build.VERSION.SDK_INT >= 29) blendMode = android.graphics.BlendMode.MULTIPLY
        else xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.MULTIPLY)
    }
    private val pageBounds = RectF()
    private val strokeBounds = RectF()
    private val clip = Rect()

    fun draw(
        canvas: Canvas,
        page: PageEntity,
        pdf: Bitmap?,
        strokes: List<RenderedStroke>,
        shapes: List<VectorShape>,
        transform: Matrix,
        items: List<PageItem> = emptyList(),
        images: Map<String, Bitmap> = emptyMap(),
        darkPaper: Boolean = false,
        invertPdf: Boolean = false,
    ) {
        pageBounds.set(0f, 0f, page.width, page.height)
        val checkpoint = canvas.save()
        canvas.concat(transform)
        canvas.clipRect(pageBounds)
        val dark = darkPaper && page.pdfPageIndex == null
        val inkLayer = if (dark) canvas.saveLayer(pageBounds, inverted) else null
        canvas.drawColor(if (dark) 0xffe5e0d8.toInt() else 0xffffffff.toInt())
        if (pdf != null) canvas.drawBitmap(pdf, null, pageBounds, if (invertPdf) inverted else bitmapPaint)
        else template(canvas, page)
        for (stroke in strokes) if (stroke.data.stroke.tool == InkTool.Highlighter) drawStroke(canvas, stroke, transform)
        for (stroke in strokes) if (stroke.data.stroke.tool != InkTool.Highlighter) drawStroke(canvas, stroke, transform)
        shapes.forEach { shapePainter.draw(canvas, it) }
        if (inkLayer != null) canvas.restoreToCount(inkLayer)
        items.forEach { itemPainter.draw(canvas, it, images) }
        canvas.restoreToCount(checkpoint)
    }

    private fun drawStroke(canvas: Canvas, stroke: RenderedStroke, transform: Matrix) {
        val bounds = stroke.data.stroke.bounds
        strokeBounds.set(bounds.left, bounds.top, bounds.right, bounds.bottom)
        val outside = if (Build.VERSION.SDK_INT >= 30) canvas.quickReject(strokeBounds)
            else @Suppress("DEPRECATION") canvas.quickReject(strokeBounds, Canvas.EdgeType.AA)
        if (outside) return
        val mesh = stroke.ink
        when {
            mesh == null -> special.draw(canvas, stroke.data.samples, stroke.data.stroke.tool, stroke.data.stroke.style)
            stroke.data.stroke.tool == InkTool.Highlighter -> {
                val layer = canvas.saveLayer(strokeBounds, multiply)
                renderer.draw(canvas, mesh, transform)
                canvas.restoreToCount(layer)
            }
            else -> renderer.draw(canvas, mesh, transform)
        }
    }

    private fun template(canvas: Canvas, page: PageEntity) {
        val style = page.template
        if (style == PageTemplate.Blank) return
        val spacing = if (style == PageTemplate.Dot) 16f else 22f
        if (!canvas.getClipBounds(clip)) return
        val bottom = minOf(page.height, clip.bottom.toFloat())
        var y = (ceil(clip.top / spacing) * spacing).coerceAtLeast(spacing)
        while (y < bottom) {
            if (style == PageTemplate.Dot) {
                var x = (ceil(clip.left / spacing) * spacing).coerceAtLeast(spacing)
                while (x < minOf(page.width, clip.right.toFloat())) {
                    canvas.drawCircle(x, y, 1f, paperPaint)
                    x += spacing
                }
            } else canvas.drawLine(0f, y, page.width, y, paperPaint)
            y += spacing
        }
        if (style == PageTemplate.Grid) {
            var x = spacing
            while (x < page.width) {
                canvas.drawLine(x, 0f, x, page.height, paperPaint)
                x += spacing
            }
        }
        if (style == PageTemplate.Cornell) {
            canvas.drawLine(page.width * .3f, 44f, page.width * .3f, page.height - 110f, paperPaint)
            canvas.drawLine(0f, page.height - 110f, page.width, page.height - 110f, paperPaint)
        }
    }
}
