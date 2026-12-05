package com.localnote.app.ink

import com.localnote.app.domain.PageRect
import com.localnote.app.domain.SampledStroke
import java.util.UUID
import kotlin.math.ceil
import kotlin.math.hypot

internal enum class EraserMode { Stroke, Partial }

internal data class InkPoint(val x: Float, val y: Float) {
    operator fun minus(other: InkPoint) = InkPoint(x - other.x, y - other.y)
    fun dot(other: InkPoint) = x * other.x + y * other.y
    fun length() = hypot(x, y)
}

internal fun FloatArray.point(index: Int) = InkPoint(this[index * 4], this[index * 4 + 1])
internal fun FloatArray.points() = List(size / 4, ::point)

internal fun FloatArray.bounds(radius: Float): PageRect {
    val points = points()
    return PageRect(
        points.minOf { it.x } - radius, points.minOf { it.y } - radius,
        points.maxOf { it.x } + radius, points.maxOf { it.y } + radius,
    )
}

internal class EraserPath(private val path: List<InkPoint>, private val radius: Float) {
    private val segments = path.zipWithNext()
    fun touches(point: InkPoint): Boolean = touches(point, point)

    fun touches(a: InkPoint, b: InkPoint): Boolean {
        if (path.size == 1) return distance(path.first(), a, b) <= radius
        return segments.any { (c, d) ->
            if (maxOf(a.x, b.x) + radius < minOf(c.x, d.x) || maxOf(c.x, d.x) + radius < minOf(a.x, b.x) ||
                maxOf(a.y, b.y) + radius < minOf(c.y, d.y) || maxOf(c.y, d.y) + radius < minOf(a.y, b.y)
            ) return@any false
            intersects(a, b, c, d) ||
                minOf(distance(a, c, d), distance(b, c, d), distance(c, a, b), distance(d, a, b)) <= radius
        }
    }

    private fun distance(p: InkPoint, a: InkPoint, b: InkPoint): Float {
        val v = b - a
        val square = v.dot(v)
        val t = if (square == 0f) 0f else ((p - a).dot(v) / square).coerceIn(0f, 1f)
        return (p - InkPoint(a.x + v.x * t, a.y + v.y * t)).length()
    }

    private fun intersects(a: InkPoint, b: InkPoint, c: InkPoint, d: InkPoint): Boolean {
        fun cross(p: InkPoint, q: InkPoint) = p.x * q.y - p.y * q.x
        val u = b - a
        val v = d - c
        val determinant = cross(u, v)
        if (determinant == 0f) return false
        return cross(c - a, v) / determinant in 0f..1f &&
            cross(c - a, u) / determinant in 0f..1f
    }
}

internal fun eraseStroke(stroke: SampledStroke, path: List<InkPoint>, mode: EraserMode): List<SampledStroke> {
    val samples = stroke.samples
    val points = samples.points()
    val eraser = EraserPath(path, 9f + stroke.stroke.style.width / 2)
    if (points.size == 1) return if (eraser.touches(points.first())) emptyList() else listOf(stroke)
    if (points.zipWithNext().none { (a, b) -> eraser.touches(a, b) }) return listOf(stroke)
    if (mode == EraserMode.Stroke) return emptyList()

    val fragments = mutableListOf<SampledStroke>()
    val kept = mutableListOf<Float>()
    fun finish() {
        if (kept.isEmpty()) return
        val data = kept.toFloatArray()
        fragments += SampledStroke(
            stroke.stroke.copy(id = UUID.randomUUID().toString(), bounds = data.bounds(stroke.stroke.style.width / 2)),
            data,
        )
        kept.clear()
    }
    fun sample(index: Int, fraction: Float) {
        val start = index * 4
        val x = samples[start] + (samples[start + 4] - samples[start]) * fraction
        val y = samples[start + 1] + (samples[start + 5] - samples[start + 1]) * fraction
        if (eraser.touches(InkPoint(x, y))) {
            finish()
        } else {
            kept += x
            kept += y
            for (component in 2..3) {
                val a = samples[start + component]
                val b = samples[start + 4 + component]
                kept += a + (b - a) * fraction
            }
        }
    }
    for (index in 0 until points.lastIndex) {
        val a = points[index]
        val b = points[index + 1]
        val steps = if (eraser.touches(a, b)) ceil((b - a).length() / 2f).toInt().coerceIn(1, 1024) else 1
        for (step in 0 until steps) sample(index, step.toFloat() / steps)
    }
    sample(points.lastIndex - 1, 1f)
    finish()
    return fragments
}
