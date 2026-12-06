package com.localnote.app.pdf

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.util.LruCache
import android.provider.OpenableColumns
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal class PdfPages(private val resolver: ContentResolver) {
    private data class Key(val uri: String, val index: Int, val maxSide: Int)
    private val lock = Mutex()
    private val cache = object : LruCache<Key, Bitmap>(24 * 1024 * 1024) {
        override fun sizeOf(key: Key, value: Bitmap) = value.byteCount
    }

    suspend fun describe(uri: Uri): Pair<String, List<Pair<Int, Int>>> = withContext(Dispatchers.IO) {
        val name = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        } ?: "PDF"
        val dimensions = renderer(uri) { pdf ->
            List(pdf.pageCount) { index -> pdf.openPage(index).use { it.width to it.height } }
        }
        name.removeSuffix(".pdf") to dimensions
    }

    suspend fun outline(uri: String): List<OutlineEntry> = withContext(Dispatchers.IO) {
        resolver.openInputStream(Uri.parse(uri))?.use { PdfOutline.read(it.boundedBytes(16 * 1024 * 1024)) }
            ?: emptyList()
    }

    suspend fun bitmap(uri: String, index: Int, maxSide: Int = 1800): Bitmap = withContext(Dispatchers.IO) {
        lock.withLock {
            val key = Key(uri, index, maxSide)
            cache.get(key)?.let { return@withLock it }
            val result = renderer(Uri.parse(uri)) { pdf ->
                pdf.openPage(index).use { page ->
                    val scale = maxSide.toFloat() / maxOf(page.width, page.height)
                    Bitmap.createBitmap(
                        (page.width * scale).toInt().coerceAtLeast(1),
                        (page.height * scale).toInt().coerceAtLeast(1),
                        Bitmap.Config.ARGB_8888,
                    ).apply {
                        eraseColor(Color.WHITE)
                        val matrix = Matrix().apply { setScale(scale, scale) }
                        page.render(this, null, matrix, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    }
                }
            }
            cache.put(key, result)
            result
        }
    }

    private fun <T> renderer(uri: Uri, action: (PdfRenderer) -> T): T {
        val fd = resolver.openFileDescriptor(uri, "r") ?: throw IOException("Couldn't open PDF")
        val renderer = try {
            PdfRenderer(fd)
        } catch (error: Exception) {
            fd.close()
            throw error
        }
        return renderer.use(action)
    }
}
