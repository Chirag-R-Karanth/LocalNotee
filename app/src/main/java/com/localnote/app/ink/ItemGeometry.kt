package com.localnote.app.ink

import com.localnote.app.data.PageItem
import com.localnote.app.domain.PageRect

internal fun PageRect.corners(): List<InkPoint> = listOf(
    InkPoint(left, top), InkPoint(right, top), InkPoint(right, bottom), InkPoint(left, bottom),
)

internal fun PageItem.transform(
    id: String = this.id,
    page: String = pageId,
    color: Int? = null,
    scale: Float = 1f,
    rotation: Float = 0f,
    move: (InkPoint) -> InkPoint,
): PageItem {
    val bounds = rect
    val center = move(InkPoint((bounds.left + bounds.right) / 2, (bounds.top + bounds.bottom) / 2))
    val sx = ((bounds.right - bounds.left) * scale / 2).coerceIn(10f, 1600f)
    val sy = ((bounds.bottom - bounds.top) * scale / 2).coerceIn(10f, 1600f)
    val out = PageRect(center.x - sx, center.y - sy, center.x + sx, center.y + sy)
    return when (this) {
        is PageItem.Sticky -> {
            val anchor = move(InkPoint(row.x, row.y))
            PageItem.Sticky(row.copy(
                id = id, pageId = page, x = anchor.x, y = anchor.y,
                color = color ?: row.color,
            ))
        }
        is PageItem.Text -> PageItem.Text(row.copy(
            id = id, pageId = page, rect = out,
            style = row.style.copy(
                color = color ?: row.style.color, size = (row.style.size * scale).coerceIn(8f, 100f),
                rotation = (row.style.rotation + rotation) % 360f,
            ),
        ))
        is PageItem.Image -> PageItem.Image(row.copy(
            id = id, pageId = page, rect = out, rotation = (row.rotation + rotation) % 360f,
        ))
    }
}
