package com.localnote.app.ink

import com.localnote.app.domain.PageRect
import com.localnote.app.domain.SampledStroke

internal class LassoGeometry(private val polygon: List<InkPoint>) {
    fun includes(points: List<InkPoint>): Boolean {
        if (polygon.size < 3 || points.isEmpty()) return false
        if (points.any(::contains)) return true
        val outline = EraserPath(polygon + polygon.first(), 0f)
        return points.zipWithNext().any { (a, b) -> outline.touches(a, b) }
    }

    private fun contains(p: InkPoint): Boolean {
        var inside = false
        var previous = polygon.last()
        for (current in polygon) {
            if ((current.y > p.y) != (previous.y > p.y) &&
                p.x < (previous.x - current.x) * (p.y - current.y) / (previous.y - current.y) + current.x
            ) inside = !inside
            previous = current
        }
        return inside
    }
}

internal fun List<InkPoint>.envelope(): PageRect? = if (isEmpty()) null else PageRect(
    minOf { it.x }, minOf { it.y }, maxOf { it.x }, maxOf { it.y },
)

internal fun SampledStroke.transform(
    id: String = stroke.id,
    page: String = stroke.pageId,
    color: Int = stroke.style.color,
    widthScale: Float = 1f,
    move: (InkPoint) -> InkPoint,
): SampledStroke {
    val data = samples.copyOf()
    for (i in data.indices step 4) {
        val point = move(InkPoint(data[i], data[i + 1]))
        data[i] = point.x
        data[i + 1] = point.y
    }
    val style = stroke.style.copy(color = color, width = (stroke.style.width * widthScale).coerceIn(.5f, 128f))
    return SampledStroke(
        stroke.copy(
            id = id, pageId = page, style = style, bounds = data.bounds(style.width / 2),
            audioClipId = stroke.audioClipId.takeIf { page == stroke.pageId },
            audioOffsetMs = stroke.audioOffsetMs.takeIf { page == stroke.pageId },
        ),
        data,
    )
}
