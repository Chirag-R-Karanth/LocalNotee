package com.localnote.app.ink

import kotlin.math.min

/** Page placement in view pixels, with zoom measured relative to fit-to-page. */
internal class Viewport(
    private val pageWidth: Float,
    private var pageHeight: Float,
    private val extendable: Boolean = false,
) {
    private var viewWidth = 0f
    private var viewHeight = 0f
    private var fit = 1f
    var zoom = 1f
        private set
    var x = 0f
        private set
    var y = 0f
        private set
    val scale get() = fit * zoom

    fun resize(width: Int, height: Int) {
        viewWidth = width.toFloat()
        viewHeight = height.toFloat()
        fit = (if (extendable) viewWidth / pageWidth else min(viewWidth / pageWidth, viewHeight / pageHeight)).coerceAtLeast(0.001f)
        x = (viewWidth - pageWidth * scale) / 2
        y = if (extendable) 0f else (viewHeight - pageHeight * scale) / 2
    }

    fun move(fromX: Float, fromY: Float, toX: Float, toY: Float, factor: Float) {
        val oldScale = scale
        zoom = (zoom * factor).coerceIn(0.5f, 8f)
        val ratio = scale / oldScale
        x = clamp(toX - (fromX - x) * ratio, viewWidth, pageWidth * scale)
        y = clamp(toY - (fromY - y) * ratio, viewHeight, pageHeight * scale)
    }

    fun grow(height: Float) {
        if (height > pageHeight) pageHeight = height
    }

    fun nearBottom(): Boolean = extendable && y + pageHeight * scale <= viewHeight + 150f * scale

    fun contains(px: Float, py: Float): Boolean =
        px in x..(x + pageWidth * scale) && py in y..(y + pageHeight * scale)

    private fun clamp(origin: Float, viewport: Float, page: Float): Float =
        if (page <= viewport) (viewport - page) / 2 else origin.coerceIn(viewport - page, 0f)
}
