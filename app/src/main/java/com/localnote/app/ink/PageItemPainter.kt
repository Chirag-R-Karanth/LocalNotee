package com.localnote.app.ink

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import com.localnote.app.data.PageItem

internal class PageItemPainter {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()

    fun draw(canvas: Canvas, item: PageItem, images: Map<String, Bitmap>) {
        val bounds = item.rect
        rect.set(bounds.left, bounds.top, bounds.right, bounds.bottom)
        val saved = canvas.save()
        when (item) {
            is PageItem.Sticky -> {
                paint.color = item.row.color
                canvas.drawRoundRect(rect, 7f, 7f, paint)
                val label = if (item.row.collapsed) "…" else item.row.text
                drawText(canvas, label, 13f, 0xff26231f.toInt())
            }
            is PageItem.Text -> {
                canvas.rotate(item.row.style.rotation, rect.centerX(), rect.centerY())
                drawText(canvas, item.row.text, item.row.style.size, item.row.style.color)
            }
            is PageItem.Image -> {
                canvas.rotate(item.row.rotation, rect.centerX(), rect.centerY())
                val bitmap = images[item.row.uri]
                if (bitmap != null) canvas.drawBitmap(bitmap, null, rect, paint)
                else {
                    paint.color = 0xffe5e7eb.toInt()
                    canvas.drawRect(rect, paint)
                    drawText(canvas, "Image unavailable", 12f, 0xff202238.toInt())
                }
            }
        }
        canvas.restoreToCount(saved)
    }

    private fun drawText(canvas: Canvas, text: String, size: Float, color: Int) {
        canvas.clipRect(rect)
        canvas.translate(rect.left + 6, rect.top + 6)
        textPaint.color = color
        textPaint.textSize = size
        val width = (rect.width() - 12).toInt().coerceAtLeast(1)
        StaticLayout.Builder.obtain(text, 0, text.length, textPaint, width)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setIncludePad(false)
            .build().draw(canvas)
    }
}
