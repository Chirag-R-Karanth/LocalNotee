package com.localnote.app.pdf

import android.content.ContentResolver
import android.graphics.Matrix
import android.graphics.pdf.PdfDocument
import android.net.Uri
import com.localnote.app.data.LocalNoteRepository
import com.localnote.app.domain.Notebook
import com.localnote.app.ink.BallpointInk
import com.localnote.app.ink.PagePainter
import com.localnote.app.ink.ObjectImages
import com.localnote.app.ink.VectorShape
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

internal suspend fun exportNotebook(
    resolver: ContentResolver,
    repository: LocalNoteRepository,
    pdfPages: PdfPages,
    objectImages: ObjectImages,
    notebook: Notebook,
    destination: Uri,
) = withContext(Dispatchers.IO) {
    val pages = repository.pages(notebook.id).first()
    val painter = PagePainter()
    val transform = Matrix()
    require(pages.isNotEmpty())
    val document = PdfDocument()
    try {
        var outputIndex = 0
        for (page in pages) {
            val source = page.pdfSourceUri ?: notebook.sourcePdfUri
            val background = if (source != null && page.pdfPageIndex != null) {
                pdfPages.bitmap(source, page.pdfPageIndex)
            } else null
            val strokes = repository.strokes(page.id).first().map(BallpointInk::restore)
            val shapes = repository.shapes(page.id).first().map(VectorShape::from)
            val items = repository.items(page.id).first()
            val images = objectImages.load(items)
            val slice = if (page.extendable) 842f else page.height
            var top = 0f
            while (top < page.height) {
                val info = PdfDocument.PageInfo.Builder(
                    page.width.roundToInt().coerceAtLeast(1),
                    minOf(slice, page.height - top).roundToInt().coerceAtLeast(1),
                    ++outputIndex,
                ).create()
                val output = document.startPage(info)
                try {
                    transform.setTranslate(0f, -top)
                    painter.draw(output.canvas, page, background, strokes, shapes, transform, items, images)
                } finally {
                    document.finishPage(output)
                }
                top += slice
            }
        }
        val stream = resolver.openOutputStream(destination, "wt") ?: throw IOException("Couldn't create PDF")
        stream.use(document::writeTo)
    } finally {
        document.close()
    }
}
