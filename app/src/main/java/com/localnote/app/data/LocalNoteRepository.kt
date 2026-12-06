package com.localnote.app.data

import androidx.room.withTransaction
import com.localnote.app.domain.Notebook
import com.localnote.app.domain.PageTemplate
import com.localnote.app.domain.SampledStroke
import com.localnote.app.domain.Stroke
import com.localnote.app.domain.StrokeEdit
import com.localnote.app.domain.StrokeStyle
import java.io.File
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

class LocalNoteRepository(database: LocalNoteDatabase, storage: File) {
    private val db = database
    private val audioDirectory = File(storage, "audio")
    private val files = StrokeFiles(File(storage, "ink"))
    private val fileLock = Mutex()
    private var collected = false

    internal val backup = NotebookBackup(db, storage, files, ::pageWrite)

    internal val pageActions = PageActions(db, files, ::pageWrite)

    private suspend fun pageWrite(action: suspend () -> Unit) = editFiles(action)

    val notebooks: Flow<List<Notebook>> = db.notebooks().observeAll().map { rows ->
        rows.map(NotebookEntity::toDomain)
    }

    fun searchNotes(query: String) = db.noteSearch().search(query)
    suspend fun studyNotes(id: String) = db.noteSearch().notes(id)

    fun observeStudy(id: String) = db.study().observe(id)
    suspend fun editStudy(id: String, transform: (String?) -> String) = db.withTransaction {
        db.study().save(StudyEntity(id, transform(db.study().find(id)?.content)))
    }

    fun observeAudio(notebookId: String) = db.objects().observeAudio(notebookId)
    suspend fun saveAudio(clip: AudioClipEntity) = db.objects().save(clip)
    suspend fun deleteAudio(clip: AudioClipEntity) = editFiles { db.objects().delete(clip) }

    fun pages(notebookId: String) = db.pages().observeForNotebook(notebookId)

    suspend fun createNotebook(title: String): String {
        val cleanTitle = validatedTitle(title)
        val id = UUID.randomUUID().toString()
        val now = System.currentTimeMillis()
        db.withTransaction {
            db.notebooks().insert(NotebookEntity(id, cleanTitle, now, now, null, DEFAULT_COVER))
            db.pages().insert(
                PageEntity(UUID.randomUUID().toString(), id, 0, A4_WIDTH, A4_HEIGHT, PageTemplate.Blank, null),
            )
        }
        return id
    }

    suspend fun moveNotebook(id: String, folder: String) = db.notebooks().move(id, folder.trim().take(80))

    suspend fun favoriteNotebook(id: String) = db.notebooks().favorite(id)

    suspend fun markOpened(id: String) = db.notebooks().markOpened(id, System.currentTimeMillis())

    suspend fun renameNotebook(id: String, title: String) {
        db.notebooks().rename(id, validatedTitle(title), System.currentTimeMillis())
    }

    suspend fun deleteNotebook(id: String) = editFiles {
        val audio = db.objects().observeAudio(id).first()
        val obsolete = db.withTransaction {
            val references = db.strokes().referencesForNotebook(id)
            db.notebooks().delete(id)
            references
        }
        files.remove(obsolete)
        audio.forEach { clip ->
            val file = File(clip.filePath)
            if (file.parentFile == audioDirectory) file.delete()
        }
    }

    fun strokes(pageId: String): Flow<List<SampledStroke>> =
        db.strokes().observeForPage(pageId).map { rows ->
            withContext(Dispatchers.IO) {
                fileLock.withLock {
                    // A newer transaction can replace rows while an observer waits for the file lock.
                    val stillCurrent = db.strokes().referencesForPage(pageId).toHashSet()
                    rows.mapNotNull { row ->
                        if (row.pointsBlobRef !in stillCurrent) return@mapNotNull null
                        SampledStroke(
                            Stroke(
                                row.id, row.pageId, row.tool, StrokeStyle(row.color, row.width, row.opacity),
                                row.bounds, row.createdAt, row.audioClipId, row.audioOffsetMs,
                            ),
                            files.read(row.pointsBlobRef),
                        )
                    }
                }
            }
        }

    internal fun shapes(pageId: String) = db.objects().observeShapes(pageId)

    internal fun items(page: String): Flow<List<PageItem>> = db.objects().run {
        combine(observeStickies(page), observeTextBoxes(page), observeImages(page)) { stickies, texts, images ->
            stickies.map(PageItem::Sticky) + texts.map(PageItem::Text) + images.map(PageItem::Image)
        }
    }

    internal fun bookmarks(notebookId: String) = db.objects().observeBookmarks(notebookId)
    internal fun comments(notebookId: String) = db.objects().observeComments(notebookId)

    internal suspend fun toggleBookmark(notebookId: String, pageId: String, title: String) = editFiles {
        db.withTransaction {
            if (!db.pages().exists(pageId)) return@withTransaction
            val old = db.objects().observeBookmarks(notebookId).first().firstOrNull { it.pageId == pageId }
            if (old == null) db.objects().save(BookmarkEntity(UUID.randomUUID().toString(), notebookId, pageId, title))
            else db.objects().delete(old)
        }
    }

    internal suspend fun saveDrawing(edits: List<StrokeEdit>, shapes: List<ShapeEdit>, items: List<ItemEdit>) = editFiles {
        // A notebook can be deleted while its editor still has a flush queued.
        val changesByPage = edits.groupBy(StrokeEdit::pageId).filterKeys { db.pages().exists(it) }
        val shapesByPage = shapes.groupBy { it.shape.pageId }.filterKeys { db.pages().exists(it) }
        val itemsByPage = items.groupBy { it.item.pageId }.filterKeys { db.pages().exists(it) }
        if (changesByPage.isEmpty() && shapesByPage.isEmpty() && itemsByPage.isEmpty()) return@editFiles
        val availableAudio = mutableMapOf<String, Boolean>()
        val additions = changesByPage.values.flatten().filterIsInstance<StrokeEdit.Save>().map { edit ->
            val stroke = edit.value.stroke
            val audioId = stroke.audioClipId?.takeIf { id ->
                availableAudio.getOrPut(id) { db.objects().hasAudio(id) }
            }
            StrokeEntity(
                stroke.id, stroke.pageId, stroke.tool, stroke.style.color, stroke.style.width,
                stroke.style.opacity, files.write(edit.value.samples), stroke.bounds, stroke.createdAt,
                audioId, stroke.audioOffsetMs.takeIf { audioId != null },
            )
        }
        val obsolete = db.withTransaction {
            val now = System.currentTimeMillis()
            val references = changesByPage.flatMap { (pageId, changes) ->
                changes.map(StrokeEdit::id).chunked(SQL_BATCH_SIZE).flatMap { ids ->
                    val previous = db.strokes().referencesForStrokes(pageId, ids)
                    db.strokes().deleteAll(pageId, ids)
                    previous
                }.also { db.notebooks().touchByPage(pageId, now) }
            }
            db.strokes().insertAll(additions)
            for ((page, changes) in shapesByPage) {
                for (edit in changes) when (edit) {
                    is ShapeEdit.Save -> db.objects().save(edit.shape)
                    is ShapeEdit.Remove -> db.objects().delete(edit.shape)
                }
                db.notebooks().touchByPage(page, now)
            }
            for ((page, changes) in itemsByPage) {
                for (edit in changes) db.objects().applyItem(edit)
                db.notebooks().touchByPage(page, now)
            }
            references
        }
        files.remove(obsolete)
    }

    private suspend fun ObjectsDao.applyItem(edit: ItemEdit) {
        when (val item = edit.item) {
            is PageItem.Sticky -> if (edit.remove) delete(item.row) else save(item.row)
            is PageItem.Text -> if (edit.remove) delete(item.row) else save(item.row)
            is PageItem.Image -> if (edit.remove) delete(item.row) else save(item.row)
        }
    }

    private suspend fun <T> editFiles(action: suspend () -> T): T = withContext(Dispatchers.IO) {
        fileLock.withLock {
            withContext(NonCancellable) {
                if (!collected) {
                    files.collectOrphans(db.strokes().allReferences().toSet())
                    collected = true
                }
                action()
            }
        }
    }

    private fun validatedTitle(title: String): String =
        title.trim().also { require(it.isNotEmpty() && it.length <= MAX_TITLE_LENGTH) }

    companion object {
        const val MAX_TITLE_LENGTH = 120
        private const val DEFAULT_COVER = 0xff6853a2.toInt()
        private const val A4_WIDTH = 595.28f
        private const val A4_HEIGHT = 841.89f
        private const val SQL_BATCH_SIZE = 500
    }
}
