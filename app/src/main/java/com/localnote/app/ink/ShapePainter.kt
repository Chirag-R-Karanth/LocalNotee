package com.localnote.app.ink

import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import com.localnote.app.domain.ShapeType

internal class ShapePainter {
    private val path = Path()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val dash = DashPathEffect(floatArrayOf(10f, 7f), 0f)

    fun draw(canvas: Canvas, shape: VectorShape) {
        val points = shape.points
        path.rewind()
        path.moveTo(points.first().x, points.first().y)
        for (p in points.drop(1)) path.lineTo(p.x, p.y)
        if (shape.closed) path.close()
        if (shape.closed && shape.fillColor != null) {
            paint.color = shape.fillColor
            paint.style = Paint.Style.FILL
            canvas.drawPath(path, paint)
        }
        paint.color = shape.style.color
        paint.alpha = (shape.style.opacity * 255).toInt()
        paint.strokeWidth = shape.style.width
        paint.style = Paint.Style.STROKE
        paint.strokeJoin = Paint.Join.ROUND
        paint.pathEffect = if (shape.options.dashed) dash else null
        canvas.drawPath(path, paint)
        paint.pathEffect = null
        if (shape.type == ShapeType.Arrow && shape.options.head != ArrowHead.None) {
            head(canvas, points.first(), points.last(), shape)
            if (shape.options.doubleHead) head(canvas, points.last(), points.first(), shape)
        }
    }

    private fun head(canvas: Canvas, start: InkPoint, tip: InkPoint, shape: VectorShape) {
        val d = tip - start
        val length = d.length()
        if (length < 1f) return
        val size = minOf(length * .42f, maxOf(10f, shape.style.width * 4f))
        val x = d.x / length * size
        val y = d.y / length * size
        path.rewind()
        path.moveTo(tip.x - x - y * .5f, tip.y - y + x * .5f)
        path.lineTo(tip.x, tip.y)
        path.lineTo(tip.x - x + y * .5f, tip.y - y - x * .5f)
        if (shape.options.head == ArrowHead.Filled) {
            path.close()
            paint.style = Paint.Style.FILL
        } else paint.style = Paint.Style.STROKE
        canvas.drawPath(path, paint)
    }
}
