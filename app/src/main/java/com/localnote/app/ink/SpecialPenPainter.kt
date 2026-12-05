package com.localnote.app.ink

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import com.localnote.app.domain.InkTool
import com.localnote.app.domain.StrokeStyle
import kotlin.math.ceil
import kotlin.math.sin
import kotlin.math.sqrt

internal class SpecialPenPainter {
    private val path = Path()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }

    fun draw(canvas: Canvas, samples: FloatArray, tool: InkTool, style: StrokeStyle, offset: Int = 0) {
        if (samples.isEmpty()) return
        paint.color = style.color
        paint.alpha = (style.opacity * 255).toInt()
        val radius = style.width / 2
        if (samples.size == 4) {
            canvas.drawCircle(samples[0], samples[1], radius, paint)
            return
        }
        for (i in 4 until samples.size step 4) {
            val x = samples[i - 4]
            val y = samples[i - 3]
            val dx = samples[i] - x
            val dy = samples[i + 1] - y
            if (tool == InkTool.Calligraphy) {
                // Sweep the two ends of a fixed 35-degree nib along the sampled path.
                val nx = radius * .81915f
                val ny = radius * .57358f
                path.rewind()
                path.moveTo(x - nx, y - ny)
                path.lineTo(x + nx, y + ny)
                path.lineTo(x + dx + nx, y + dy + ny)
                path.lineTo(x + dx - nx, y + dy - ny)
                path.close()
                canvas.drawPath(path, paint)
                paint.strokeWidth = style.width * .14f
                canvas.drawLine(x, y, x + dx, y + dy, paint)
            } else {
                val length = sqrt(dx * dx + dy * dy)
                if (length == 0f) continue
                val steps = ceil(length * 2).toInt().coerceIn(1, 768)
                for (step in 0 until steps) {
                    val t = step.toFloat() / steps
                    val jitter = sin(((i + offset) * 0.81 + step * 7.17)).toFloat()
                    val shift = jitter * radius
                    paint.alpha = ((.48f + .38f * kotlin.math.abs(jitter)) * style.opacity * 255).toInt()
                    canvas.drawCircle(
                        x + dx * t - dy / length * shift,
                        y + dy * t + dx / length * shift,
                        (.28f + .24f * kotlin.math.abs(jitter)) * radius,
                        paint,
                    )
                }
            }
        }
    }
}
