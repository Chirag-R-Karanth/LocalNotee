package com.localnote.app.ink

import android.content.Context
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.PixelFormat
import android.view.SurfaceView
import androidx.annotation.RequiresApi
import androidx.graphics.lowlatency.CanvasFrontBufferedRenderer
import com.localnote.app.domain.InkTool
import com.localnote.app.domain.StrokeStyle

/** Uses the same paint implementation on the front buffer and the committed page. */
@RequiresApi(29)
internal class SpecialPenSurface(context: Context) : SurfaceView(context) {
    private data class Segment(
        val samples: FloatArray, val offset: Int, val transform: Matrix,
        val tool: InkTool, val style: StrokeStyle,
    )

    private var renderer: CanvasFrontBufferedRenderer<Segment>? = null
    private var rendered = 0

    init {
        setZOrderOnTop(true)
        holder.setFormat(PixelFormat.TRANSLUCENT)
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        renderer = CanvasFrontBufferedRenderer(this, object : CanvasFrontBufferedRenderer.Callback<Segment> {
            private val painter = SpecialPenPainter()

            override fun onDrawFrontBufferedLayer(canvas: Canvas, width: Int, height: Int, param: Segment) {
                val save = canvas.save()
                canvas.concat(param.transform)
                painter.draw(canvas, param.samples, param.tool, param.style, param.offset)
                canvas.restoreToCount(save)
            }

            override fun onDrawMultiBufferedLayer(canvas: Canvas, width: Int, height: Int, params: Collection<Segment>) = Unit
        })
    }

    fun render(samples: List<Float>, matrix: Matrix, tool: InkTool, style: StrokeStyle): Boolean {
        val buffer = renderer ?: return false
        if (!buffer.isValid() || !holder.surface.isValid) return false
        if (samples.size == rendered) return true
        val offset = (rendered - 4).coerceAtLeast(0)
        val segment = FloatArray(samples.size - offset) { samples[it + offset] }
        buffer.renderFrontBufferedLayer(Segment(segment, offset, Matrix(matrix), tool, style))
        rendered = samples.size
        return true
    }

    fun clearStroke() {
        renderer?.cancel()
        rendered = 0
    }

    override fun onDetachedFromWindow() {
        renderer?.release(true)
        renderer = null
        rendered = 0
        super.onDetachedFromWindow()
    }
}
