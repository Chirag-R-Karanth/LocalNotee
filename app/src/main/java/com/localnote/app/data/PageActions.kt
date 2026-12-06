package com.localnote.app.data

import androidx.room.withTransaction
import com.localnote.app.domain.PageTemplate
import com.localnote.app.domain.PageRect
import java.util.UUID
import kotlinx.coroutines.flow.first

internal enum class PaperSize(val width: Float, val height: Float) {
    A4(595.28f, 841.89f),
    Letter(612f, 792f),
    Infinite(595.28f, 1683.78f),
}

internal class PageActions(
    private val db: LocalNoteDatabase,
    private val files: StrokeFiles,
    private val write: suspend (suspend () -> Unit) -> Unit,
) {
    suspend fun importPdf(title: String, uri: String, dimensions: List<Pair<Int, Int>>) = write {
        require(dimensions.isNotEmpty() && dimensions.all { it.first > 0 && it.second > 0 })
        val id = newId()
        val now = System.currentTimeMillis()
        db.withTransaction {
            db.notebooks().insert(NotebookEntity(id, title.trim().take(120).ifBlank { "PDF" }, now, now, uri, 0xff496575.toInt()))
            db.pages().insertAll(dimensions.mapIndexed { i, (w, h) ->
                PageEntity(newId(), id, i, w.toFloat(), h.toFloat(), PageTemplate.Blank, i, uri)
            })
        }
    }

    suspend fun importImages(images: List<ImportedPageImage>) = write {
        require(images.isNotEmpty() && images.size <= 100)
        val id = newId()
        val now = System.currentTimeMillis()
        db.withTransaction {
            db.notebooks().insert(NotebookEntity(id, images.first().name.take(120), now, now, null, 0xff4a7162.toInt()))
            images.forEachIndexed { index, image ->
                val scale = 842f / maxOf(image.width, image.height)
                val width = (image.width * scale).coerceAtLeast(1f)
                val height = (image.height * scale).coerceAtLeast(1f)
                val page = newId()
                db.pages().insert(PageEntity(page, id, index, width, height, PageTemplate.Blank, null))
                db.objects().save(ImageObjectEntity(newId(), page, PageRect(0f, 0f, width, height), image.uri, 0f))
            }
        }
    }

    suspend fun add(notebookId: String, after: String?, size: PaperSize, template: PageTemplate): String {
        val id = newId()
        write {
            db.withTransaction {
                val order = db.pages().list(notebookId).map(PageEntity::id).toMutableList()
                db.pages().insert(PageEntity(
                    id, notebookId, order.size, size.width, size.height, template, null,
                    extendable = size == PaperSize.Infinite,
                ))
                val index = order.indexOf(after)
                order.add(if (index < 0) order.size else index + 1, id)
                setOrder(notebookId, order)
                touch(id)
            }
        }
        return id
    }

    suspend fun copy(sourceId: String, destination: String): String {
        val id = newId()
        write {
            val source = checkNotNull(db.pages().find(sourceId))
            val sameNotebook = destination == source.notebookId
            val strokes = db.strokes().list(sourceId).map {
                it.copy(
                    id = newId(), pageId = id, pointsBlobRef = files.write(files.read(it.pointsBlobRef)),
                    audioClipId = it.audioClipId.takeIf { sameNotebook },
                    audioOffsetMs = it.audioOffsetMs.takeIf { sameNotebook },
                )
            }
            val objects = db.objects()
            val shapes = objects.observeShapes(sourceId).first()
            val text = objects.observeTextBoxes(sourceId).first()
            val stickies = objects.observeStickies(sourceId).first()
            val images = objects.observeImages(sourceId).first()
            val uri = source.pdfSourceUri ?: db.notebooks().pdfSource(source.notebookId)
            db.withTransaction {
                val order = db.pages().list(destination).map(PageEntity::id).toMutableList()
                db.pages().insert(source.copy(id = id, notebookId = destination, index = order.size, pdfSourceUri = uri))
                db.strokes().insertAll(strokes)
                shapes.forEach { objects.save(it.copy(id = newId(), pageId = id)) }
                text.forEach { objects.save(it.copy(id = newId(), pageId = id)) }
                stickies.forEach { objects.save(it.copy(id = newId(), pageId = id)) }
                images.forEach { objects.save(it.copy(id = newId(), pageId = id)) }
                val index = order.indexOf(sourceId)
                order.add(if (index < 0) order.size else index + 1, id)
                setOrder(destination, order)
                touch(id)
            }
        }
        return id
    }

    suspend fun move(notebookId: String, id: String, offset: Int) = write {
        db.withTransaction {
            val order = db.pages().list(notebookId).map(PageEntity::id).toMutableList()
            val start = order.indexOf(id)
            if (start < 0) return@withTransaction
            val end = (start + offset).coerceIn(order.indices)
            if (start != end) {
                order.add(end, order.removeAt(start))
                setOrder(notebookId, order)
                touch(id)
            }
        }
    }

    suspend fun delete(notebookId: String, id: String) = write {
        val obsolete = db.withTransaction {
            val order = db.pages().list(notebookId).map(PageEntity::id)
            if (order.size <= 1 || id !in order) return@withTransaction emptyList()
            val refs = db.strokes().referencesForPage(id)
            db.pages().delete(id)
            val remaining = order - id
            setOrder(notebookId, remaining)
            touch(remaining.first())
            refs
        }
        files.remove(obsolete)
    }

    suspend fun grow(id: String, height: Float) = write { db.pages().grow(id, height) }

    suspend fun template(id: String, value: PageTemplate) = write {
        db.withTransaction {
            db.pages().setTemplate(id, value)
            touch(id)
        }
    }

    private suspend fun setOrder(notebookId: String, ids: List<String>) {
        db.pages().stageOrder(notebookId)
        ids.forEachIndexed { index, id -> db.pages().setIndex(id, index) }
    }

    private suspend fun touch(id: String) = db.notebooks().touchByPage(id, System.currentTimeMillis())

    private fun newId() = UUID.randomUUID().toString()
}

internal data class ImportedPageImage(val name: String, val uri: String, val width: Int, val height: Int)
