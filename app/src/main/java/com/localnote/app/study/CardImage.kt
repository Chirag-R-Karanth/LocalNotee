package com.localnote.app.study

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import com.localnote.app.ink.PagePainter
import com.localnote.app.ui.editor.EditorState
import java.io.File
import java.util.UUID
import kotlin.math.ceil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal suspend fun saveCardImage(storage: File, state: EditorState): String? = withContext(Dispatchers.IO) {
    val page = state.page ?: return@withContext null
    val region = state.selectionBounds() ?: return@withContext null
    val left = region.left.coerceIn(0f, page.width)
    val top = region.top.coerceIn(0f, page.height)
    val width = region.right.coerceIn(left, page.width) - left
    val height = region.bottom.coerceIn(top, page.height) - top
    if (width < 1 || height < 1) return@withContext null
    val scale = (640f / maxOf(width, height)).coerceAtMost(3f)
    val bitmap = Bitmap.createBitmap(ceil(width * scale).toInt(), ceil(height * scale).toInt(), Bitmap.Config.ARGB_8888)
    val filename = "${UUID.randomUUID()}.png"
    val directory = File(storage, "card-images")
    check(directory.isDirectory || directory.mkdirs())
    val file = File(directory, filename)
    try {
        val transform = Matrix().apply {
            setTranslate(-left, -top)
            postScale(scale, scale)
        }
        PagePainter().draw(Canvas(bitmap), page, state.pdf, state.strokes, state.shapes, transform, state.items, state.images)
        check(file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) })
    } catch (failure: Exception) {
        file.delete()
        throw failure
    } finally {
        bitmap.recycle()
    }
    filename
}
