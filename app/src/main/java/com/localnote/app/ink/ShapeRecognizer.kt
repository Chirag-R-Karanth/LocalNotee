package com.localnote.app.ink

import com.localnote.app.domain.ShapeType
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

internal data class RecognizedShape(val type: ShapeType, val outline: List<InkPoint>, val confidence: Float)

internal object ShapeRecognizer {
    fun recognize(points: List<InkPoint>): RecognizedShape? {
        if (points.size < 2) return null
        val first = points.first()
        val last = points.last()
        val extent = maxOf(points.maxOf { it.x } - points.minOf { it.x }, points.maxOf { it.y } - points.minOf { it.y })
        if (extent < 10f) return null
        val corners = simplify(points, extent * .08f)
        if ((last - first).length() > extent * .24f) {
            if (corners.size == 2) return RecognizedShape(ShapeType.Line, listOf(first, last), .94f)
            if (corners.size == 5 && (corners[1] - corners[3]).length() < extent * .15f) {
                return RecognizedShape(ShapeType.Arrow, listOf(first, corners[1]), .8f)
            }
            return null
        }

        val closed = simplify(points.dropLast(1) + first, extent * .09f).dropLast(1)
        val simplified = closed.filterIndexed { i, p ->
            val a = p - closed[(i + closed.size - 1) % closed.size]
            val b = closed[(i + 1) % closed.size] - p
            a.dot(b) < .90f * a.length() * b.length()
        }
        if (simplified.size == 3) return RecognizedShape(ShapeType.Triangle, simplified, .9f)
        if (simplified.size == 4 && simplified.indices.all { i ->
                val a = simplified[(i + 1) % 4] - simplified[i]
                val b = simplified[(i + 2) % 4] - simplified[(i + 1) % 4]
                abs(a.dot(b)) <= .35f * a.length() * b.length()
            }) return RecognizedShape(ShapeType.Rectangle, simplified, .89f)
        val a = InkPoint(points.minOf { it.x }, points.minOf { it.y })
        val b = InkPoint(points.maxOf { it.x }, points.maxOf { it.y })
        val rx = (b.x - a.x) / 2
        val ry = (b.y - a.y) / 2
        if (rx > 4f && ry > 4f) {
            val normalized = points.map { InkPoint(abs((it.x - a.x - rx) / rx), abs((it.y - a.y - ry) / ry)) }
            val circleError = normalized.map { abs(it.x * it.x + it.y * it.y - 1f) }.average()
            if (circleError < .18) return RecognizedShape(ShapeType.Ellipse, outline(ShapeType.Ellipse, a, b), .87f)
            val rectangleError = normalized.map {
                val x2 = it.x * it.x
                val y2 = it.y * it.y
                abs(x2 * x2 + y2 * y2 - 1f)
            }.average()
            if (rectangleError < .19 && rectangleError < circleError * .75) {
                return RecognizedShape(ShapeType.RoundedRectangle, outline(ShapeType.RoundedRectangle, a, b), .79f)
            }
        }
        return if (simplified.size in 4..9) RecognizedShape(ShapeType.Polygon, simplified, .71f) else null
    }

    private fun simplify(points: List<InkPoint>, threshold: Float): List<InkPoint> {
        val result = sortedSetOf(0, points.lastIndex)
        val pending = ArrayDeque<Pair<Int, Int>>()
        pending.add(0 to points.lastIndex)
        while (pending.isNotEmpty()) {
            val (first, last) = pending.removeLast()
            if (last - first < 2) continue
            val origin = points[first]
            val vector = points[last] - origin
            val squared = vector.dot(vector)
            var largest = threshold
            var index = -1
            for (i in first + 1 until last) {
                val delta = points[i] - origin
                val t = if (squared == 0f) 0f else (delta.dot(vector) / squared).coerceIn(0f, 1f)
                val distance = InkPoint(delta.x - vector.x * t, delta.y - vector.y * t).length()
                if (distance > largest) {
                    largest = distance
                    index = i
                }
            }
            if (index >= 0) {
                result += index
                pending.add(first to index)
                pending.add(index to last)
            }
        }
        return result.map(points::get)
    }

    fun outline(type: ShapeType, a: InkPoint, b: InkPoint, constrain: Boolean = false): List<InkPoint> {
        if (type == ShapeType.Line || type == ShapeType.Arrow) {
            if (!constrain) return listOf(a, b)
            val d = b - a
            val angle = (atan2(d.y, d.x) / (PI / 4)).roundToInt() * PI / 4
            return listOf(a, InkPoint(a.x + d.length() * cos(angle).toFloat(), a.y + d.length() * sin(angle).toFloat()))
        }
        val dx = b.x - a.x
        val dy = b.y - a.y
        val adjusted = if (constrain) {
            val extent = maxOf(abs(dx), abs(dy))
            InkPoint(a.x + if (dx < 0) -extent else extent, a.y + if (dy < 0) -extent else extent)
        } else b
        val l = minOf(a.x, adjusted.x)
        val r = maxOf(a.x, adjusted.x)
        val t = minOf(a.y, adjusted.y)
        val bottom = maxOf(a.y, adjusted.y)
        return when (type) {
            ShapeType.Ellipse -> List(64) { i ->
                val angle = i * PI / 32
                InkPoint((l + r + (r - l) * cos(angle)).toFloat() / 2, (t + bottom + (bottom - t) * sin(angle)).toFloat() / 2)
            }
            ShapeType.RoundedRectangle -> {
                val radius = minOf(r - l, bottom - t) / 5
                listOf(InkPoint(r - radius, t + radius), InkPoint(r - radius, bottom - radius),
                    InkPoint(l + radius, bottom - radius), InkPoint(l + radius, t + radius)).flatMapIndexed { i, p ->
                    List(9) { j ->
                        val angle = (i - 1) * PI / 2 + j * PI / 16
                        InkPoint(p.x + radius * cos(angle).toFloat(), p.y + radius * sin(angle).toFloat())
                    }
                }
            }
            ShapeType.Triangle -> listOf(InkPoint((l + r) / 2, t), InkPoint(r, bottom), InkPoint(l, bottom))
            else -> listOf(InkPoint(l, t), InkPoint(r, t), InkPoint(r, bottom), InkPoint(l, bottom))
        }
    }
}
