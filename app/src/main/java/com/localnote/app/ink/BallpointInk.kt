package com.localnote.app.ink

import androidx.ink.brush.Brush
import androidx.ink.brush.InputToolType
import androidx.ink.brush.StockBrushes
import androidx.ink.strokes.MutableStrokeInputBatch
import androidx.ink.strokes.StrokeInput
import com.localnote.app.domain.InkTool
import com.localnote.app.domain.PageRect
import com.localnote.app.domain.SampledStroke
import com.localnote.app.domain.Stroke
import com.localnote.app.domain.StrokeStyle
import java.util.UUID
import androidx.ink.strokes.Stroke as InkStroke

internal data class RenderedStroke(val data: SampledStroke, val ink: InkStroke) {
    val id get() = data.stroke.id
}

internal object BallpointInk {
    private val style = StrokeStyle(0xff202238.toInt(), 2.8f, 1f)
    val brush by lazy { brush(style) }

    fun capture(pageId: String, ink: InkStroke): RenderedStroke {
        val input = StrokeInput()
        val samples = FloatArray(ink.inputs.size * 4)
        var left = Float.POSITIVE_INFINITY
        var top = Float.POSITIVE_INFINITY
        var right = Float.NEGATIVE_INFINITY
        var bottom = Float.NEGATIVE_INFINITY
        for (index in 0 until ink.inputs.size) {
            ink.inputs.populate(index, input)
            val offset = index * 4
            samples[offset] = input.x
            samples[offset + 1] = input.y
            samples[offset + 2] = input.pressure
            samples[offset + 3] = input.elapsedTimeMillis.toFloat()
            left = minOf(left, input.x)
            right = maxOf(right, input.x)
            top = minOf(top, input.y)
            bottom = maxOf(bottom, input.y)
        }
        val radius = style.width / 2
        val stroke = Stroke(
            id = UUID.randomUUID().toString(),
            pageId = pageId,
            tool = InkTool.Ballpoint,
            style = style,
            bounds = PageRect(left - radius, top - radius, right + radius, bottom + radius),
            createdAt = System.currentTimeMillis(),
        )
        return RenderedStroke(SampledStroke(stroke, samples), ink)
    }

    fun restore(data: SampledStroke): RenderedStroke {
        val batch = MutableStrokeInputBatch()
        val samples = data.samples
        for (offset in samples.indices step 4) {
            val x = samples[offset]
            val y = samples[offset + 1]
            val pressure = samples[offset + 2]
            val time = samples[offset + 3]
            if (offset > 0 && x == samples[offset - 4] && y == samples[offset - 3]
                && time == samples[offset - 1]
            ) continue
            batch.add(InputToolType.UNKNOWN, x, y, time.toLong(), pressure = pressure)
        }
        return RenderedStroke(data, InkStroke(brush(data.stroke.style), batch))
    }

    private fun brush(style: StrokeStyle) = Brush.createWithColorIntArgb(
        family = StockBrushes.marker(),
        colorIntArgb = style.color,
        size = style.width,
        epsilon = 0.1f,
    )
}
