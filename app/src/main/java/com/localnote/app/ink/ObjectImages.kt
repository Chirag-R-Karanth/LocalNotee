package com.localnote.app.ink

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.LruCache
import com.localnote.app.data.PageItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal class ObjectImages(private val resolver: ContentResolver) {
    private val mutex = Mutex()
    private val cache = object : LruCache<String, Bitmap>(16 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }

    suspend fun load(items: List<PageItem>): Map<String, Bitmap> = withContext(Dispatchers.IO) {
        mutex.withLock {
            buildMap {
                items.filterIsInstance<PageItem.Image>().forEach { item ->
                    val key = item.row.uri
                    val bitmap = cache.get(key) ?: runCatching { decode(Uri.parse(key)) }.getOrNull()?.also { cache.put(key, it) }
                    if (bitmap != null) put(key, bitmap)
                }
            }
        }
    }

    private fun decode(uri: Uri): Bitmap? {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
        if (options.outWidth <= 0 || options.outHeight <= 0) return null
        options.inJustDecodeBounds = false
        while (maxOf(options.outWidth, options.outHeight) / options.inSampleSize.coerceAtLeast(1) > 1600) {
            options.inSampleSize = options.inSampleSize.coerceAtLeast(1) * 2
        }
        return resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
    }
}
