package com.localnote.app.ink

import com.localnote.app.domain.SampledStroke

internal data class ScratchConfig(
    val reversals: Int = 4,
    val durationMs: Float = 650f,
    val sampleSpacing: Float = 5f,
    val maxWidth: Float = 100f,
    val maxHeight: Float = 65f,
    val proximity: Float = 8f,
    val overlap: Float = .60f,
)

internal class ScratchDetector(private val config: ScratchConfig = ScratchConfig()) {
    fun targets(scribble: FloatArray, existing: List<SampledStroke>): Set<String> =
        targets(scribble.points(), scribble.lastOrNull() ?: 0f, existing)

    fun targets(points: List<InkPoint>, durationMs: Float, existing: List<SampledStroke>): Set<String> {
        if (existing.isEmpty() || points.size < config.reversals + 2 || durationMs > config.durationMs) return emptySet()
        val bounds = points.envelope() ?: return emptySet()
        if (bounds.right - bounds.left > config.maxWidth || bounds.bottom - bounds.top > config.maxHeight) return emptySet()
        val simplified = mutableListOf(points.first())
        points.drop(1).forEach { if ((it - simplified.last()).length() >= config.sampleSpacing) simplified += it }
        val segments = simplified.zipWithNext { a, b -> b - a }
        val reversals = segments.zipWithNext().count { (a, b) ->
            a.dot(b) < -.35f * a.length() * b.length()
        }
        if (reversals < config.reversals) return emptySet()

        val path = EraserPath(points, config.proximity)
        return existing.filter { stroke ->
            val samples = stroke.samples.points()
            val measured = samples.zipWithNext().flatMap { (a, b) ->
                val steps = ((b - a).length() / config.sampleSpacing).toInt().coerceIn(1, 128)
                List(steps) { i ->
                    val t = i.toFloat() / steps
                    InkPoint(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t)
                }
            } + samples.last()
            measured.count(path::touches).toFloat() / measured.size >= config.overlap
        }.mapTo(mutableSetOf()) { it.stroke.id }
    }
}
