package com.localnote.app.ui.editor

import android.app.Application
import android.os.SystemClock
import com.localnote.app.audio.RecordingService
import android.graphics.Bitmap
import com.localnote.app.data.ItemEdit
import com.localnote.app.data.PageItem
import com.localnote.app.data.BookmarkEntity
import com.localnote.app.data.StickyNoteEntity
import com.localnote.app.data.TextBoxEntity
import com.localnote.app.data.ImageObjectEntity
import com.localnote.app.domain.TextStyle
import com.localnote.app.ink.corners
import android.net.Uri
import com.localnote.app.data.PaperSize
import com.localnote.app.domain.PageTemplate
import com.localnote.app.pdf.exportNotebook
import com.localnote.app.pdf.OutlineEntry
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.localnote.app.LocalNoteApplication
import com.localnote.app.data.PageEntity
import com.localnote.app.data.ShapeEdit
import com.localnote.app.domain.ShapeType
import com.localnote.app.ink.ShapeOptions
import com.localnote.app.ink.VectorShape
import com.localnote.app.domain.Notebook
import com.localnote.app.domain.SampledStroke
import com.localnote.app.domain.InkTool
import com.localnote.app.domain.StrokeStyle
import com.localnote.app.ink.EraserMode
import com.localnote.app.ink.InkPoint
import com.localnote.app.ink.ScratchDetector
import com.localnote.app.ink.eraseStroke
import com.localnote.app.ink.envelope
import com.localnote.app.ink.points
import com.localnote.app.ink.transform
import com.localnote.app.ink.LassoGeometry
import com.localnote.app.domain.PageRect
import java.util.UUID
import com.localnote.app.domain.StrokeEdit
import com.localnote.app.ink.BallpointInk
import com.localnote.app.ink.RenderedStroke
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal data class EditorState(
    val notebook: Notebook? = null,
    val page: PageEntity? = null,
    val pages: List<PageEntity> = emptyList(),
    val pdf: Bitmap? = null,
    val pageBusy: Boolean = false,
    val pageMessage: String? = null,
    val continuous: Boolean = false,
    val strokes: List<RenderedStroke> = emptyList(),
    val shapes: List<VectorShape> = emptyList(),
    val items: List<PageItem> = emptyList(),
    val images: Map<String, Bitmap> = emptyMap(),
    val bookmarks: List<BookmarkEntity> = emptyList(),
    val comments: List<StickyNoteEntity> = emptyList(),
    val outline: List<OutlineEntry> = emptyList(),
    val shapeTool: ShapeType? = null,
    val shapeOptions: ShapeOptions = ShapeOptions(),
    val lasso: Boolean = false,
    val selection: Set<String> = emptySet(),
    val tool: InkTool = InkTool.Ballpoint,
    val eraser: EraserMode? = null,
    val presets: Map<InkTool, StrokeStyle> = InkTool.entries.associateWith(BallpointInk::preset),
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val loadFailed: Boolean = false,
) {
    fun selectionBounds(): PageRect? = (
        strokes.filter { it.id in selection }.flatMap { it.data.samples.points() } +
            shapes.filter { it.id in selection }.flatMap { it.points } +
            items.filter { it.id in selection }.flatMap { it.rect.corners() }
        ).envelope()
}

internal class EditorViewModel(application: Application) : AndroidViewModel(application) {
    private val localNote = application as LocalNoteApplication
    private val mutableState = MutableStateFlow(EditorState())
    private val undoHistory = ArrayDeque<Edit>()
    private val redoHistory = ArrayDeque<Edit>()
    private val scratch = ScratchDetector()
    private var clipboard = Drawing(emptyList(), emptyList(), emptyList())
    private var loadingOutline: Job? = null
    private var loadingImages: Job? = null
    private var loading: Job? = null
    val state = mutableState.asStateFlow()
    val saveError = localNote.strokeAutosave.error

    fun open(notebook: Notebook, pageId: String? = null) {
        loadingOutline?.cancel()
        viewModelScope.launch { localNote.repository.markOpened(notebook.id) }
        mutableState.update { it.copy(notebook = notebook, pages = emptyList(), continuous = false, outline = emptyList()) }
        loadPage(notebook, pageId)
        notebook.sourcePdfUri?.let { source ->
            loadingOutline = viewModelScope.launch {
                try {
                    val entries = localNote.pdfPages.outline(source)
                    mutableState.update { it.copy(outline = entries) }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    Log.w("LocalNote", "Couldn't read the PDF outline", error)
                }
            }
        }
    }

    fun openPage(pageId: String) {
        val current = mutableState.value
        if (current.pageBusy) return
        val notebook = current.notebook ?: return
        mutableState.update { it.copy(continuous = false) }
        if (current.page?.id != pageId) loadPage(notebook, pageId)
    }

    private fun loadPage(notebook: Notebook, pageId: String? = null) {
        loading?.cancel()
        loadingImages?.cancel()
        undoHistory.clear()
        redoHistory.clear()
        mutableState.update {
            it.copy(
                page = null, pdf = null, strokes = emptyList(), shapes = emptyList(), items = emptyList(), images = emptyMap(), selection = emptySet(),
                canUndo = false, canRedo = false, loadFailed = false,
            )
        }
        loading = viewModelScope.launch {
            try {
                localNote.strokeAutosave.awaitFlushed()
                val pages = localNote.repository.pages(notebook.id).first()
                val page = pages.firstOrNull { it.id == pageId } ?: pages.first()
                val saved = localNote.repository.strokes(page.id).first()
                val shapes = localNote.repository.shapes(page.id).first().map(VectorShape::from)
                val items = localNote.repository.items(page.id).first()
                val images = localNote.objectImages.load(items)
                val bookmarks = localNote.repository.bookmarks(notebook.id).first()
                val comments = localNote.repository.comments(notebook.id).first()
                val strokes = withContext(Dispatchers.Default) { saved.map(BallpointInk::restore) }
                val background = try {
                    pdf(page, notebook)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    Log.e("LocalNote", "Reading PDF page failed", error)
                    mutableState.update { it.copy(pageMessage = "The source PDF is unavailable.") }
                    null
                }
                mutableState.update { it.copy(
                    page = page, pages = pages, strokes = strokes, shapes = shapes, pdf = background,
                    items = items, images = images, bookmarks = bookmarks, comments = comments,
                ) }
                for (neighbor in pages.subList((page.index - 1).coerceAtLeast(0), (page.index + 2).coerceAtMost(pages.size))) {
                    if (neighbor.id != page.id) {
                        try {
                            pdf(neighbor, notebook)
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (error: Exception) {
                            Log.w("LocalNote", "Couldn't prefetch PDF page", error)
                        }
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.e("LocalNote", "Opening the notebook failed", error)
                mutableState.update { it.copy(loadFailed = true) }
            }
        }
    }

    private suspend fun pdf(page: PageEntity, notebook: Notebook): Bitmap? {
        val source = page.pdfSourceUri ?: notebook.sourcePdfUri ?: return null
        val index = page.pdfPageIndex ?: return null
        return localNote.pdfPages.bitmap(source, index)
    }

    suspend fun thumbnail(page: PageEntity, maxSide: Int): Bitmap {
        val current = mutableState.value
        val source = page.pdfSourceUri ?: current.notebook?.sourcePdfUri
        val pdf = if (source != null && page.pdfPageIndex != null) {
            localNote.pdfPages.bitmap(source, page.pdfPageIndex, maxSide)
        } else null
        val strokes = if (current.page?.id == page.id) current.strokes else
            withContext(Dispatchers.Default) { localNote.repository.strokes(page.id).first().map(BallpointInk::restore) }
        val shapes = if (current.page?.id == page.id) current.shapes else
            localNote.repository.shapes(page.id).first().map(VectorShape::from)
        val items = if (current.page?.id == page.id) current.items else localNote.repository.items(page.id).first()
        val images = localNote.objectImages.load(items)
        return withContext(Dispatchers.Default) {
            val scale = maxSide / maxOf(page.width, page.height)
            Bitmap.createBitmap(
                (page.width * scale).toInt().coerceAtLeast(1),
                (page.height * scale).toInt().coerceAtLeast(1),
                Bitmap.Config.ARGB_8888,
            ).also { bitmap ->
                val transform = android.graphics.Matrix().apply { setScale(scale, scale) }
                com.localnote.app.ink.PagePainter().draw(android.graphics.Canvas(bitmap), page, pdf, strokes, shapes, transform, items, images)
            }
        }
    }

    fun growPage(pageId: String, height: Float) {
        mutableState.update { current ->
            current.copy(
                page = current.page?.let { if (it.id == pageId) it.copy(height = maxOf(it.height, height)) else it },
                pages = current.pages.map { if (it.id == pageId) it.copy(height = maxOf(it.height, height)) else it },
            )
        }
        viewModelScope.launch {
            try {
                localNote.repository.pageActions.grow(pageId, height)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.e("LocalNote", "Growing the page failed", error)
                mutableState.update { it.copy(pageMessage = "Couldn't extend the page.") }
            }
        }
    }

    fun addPage(size: PaperSize, template: PageTemplate) = pageAction("Couldn't add the page.") { notebook, page ->
        val id = localNote.repository.pageActions.add(notebook.id, page.id, size, template)
        loadPage(notebook, id)
    }

    fun duplicatePage(destination: String? = null) = pageAction("Couldn't copy the page.") { notebook, page ->
        val id = localNote.repository.pageActions.copy(page.id, destination ?: notebook.id)
        if (destination == null || destination == notebook.id) loadPage(notebook, id)
        else mutableState.update { it.copy(pageMessage = "Page copied.") }
    }

    fun movePage(pageId: String, offset: Int) = pageAction("Couldn't reorder pages.") { notebook, _ ->
        localNote.repository.pageActions.move(notebook.id, pageId, offset)
        val pages = localNote.repository.pages(notebook.id).first()
        mutableState.update { current ->
            current.copy(pages = pages, page = pages.firstOrNull { it.id == current.page?.id })
        }
    }

    fun deletePage() = pageAction("Couldn't delete the page.") { notebook, page ->
        val pages = mutableState.value.pages
        if (pages.size <= 1) return@pageAction
        val next = pages.getOrNull(page.index + 1) ?: pages[page.index - 1]
        localNote.repository.pageActions.delete(notebook.id, page.id)
        loadPage(notebook, next.id)
    }

    fun template(value: PageTemplate) = pageAction("Couldn't change the template.") { notebook, page ->
        localNote.repository.pageActions.template(page.id, value)
        val pages = localNote.repository.pages(notebook.id).first()
        mutableState.update { it.copy(pages = pages, page = pages.first { row -> row.id == page.id }) }
    }

    fun export(destination: Uri, stickyAnnotations: Boolean = false) = pageAction("Couldn't export the PDF.") { notebook, _ ->
        exportNotebook(localNote.contentResolver, localNote.repository, localNote.pdfPages, localNote.objectImages, notebook, destination, localNote.cacheDir, stickyAnnotations)
        mutableState.update { it.copy(pageMessage = "PDF exported.") }
    }

    fun exportPng(destination: Uri) = pageAction("Couldn't export the PNG.") { _, page ->
        val image = thumbnail(page, 2400)
        try {
            withContext(Dispatchers.IO) {
                val stream = requireNotNull(localNote.contentResolver.openOutputStream(destination, "wt"))
                check(stream.use { image.compress(Bitmap.CompressFormat.PNG, 100, it) })
            }
            showPageMessage("Page PNG exported.")
        } finally {
            image.recycle()
        }
    }

    fun toggleContinuous() = mutableState.update { it.copy(continuous = !it.continuous) }
    fun showPageMessage(message: String) = mutableState.update { it.copy(pageMessage = message) }
    fun clearPageMessage() = mutableState.update { it.copy(pageMessage = null) }

    private fun pageAction(message: String, action: suspend (Notebook, PageEntity) -> Unit) {
        val current = mutableState.value
        val notebook = current.notebook ?: return
        val page = current.page ?: return
        if (current.pageBusy) return
        mutableState.update { it.copy(pageBusy = true, pageMessage = null) }
        viewModelScope.launch {
            try {
                localNote.strokeAutosave.awaitFlushed()
                check(localNote.strokeAutosave.error.value == null)
                action(notebook, page)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.e("LocalNote", message, error)
                mutableState.update { it.copy(pageMessage = message) }
            } finally {
                mutableState.update { it.copy(pageBusy = false) }
            }
        }
    }

    fun close() {
        if (mutableState.value.pageBusy) return
        loadingOutline?.cancel()
        loading?.cancel()
        localNote.strokeAutosave.flush()
        mutableState.update { it.copy(notebook = null) }
    }

    fun add(stroke: RenderedStroke): List<RenderedStroke> {
        val current = mutableState.value
        if (current.page?.id != stroke.data.stroke.pageId) return current.strokes
        val targets = if (stroke.data.stroke.tool == InkTool.Highlighter) emptySet()
            else scratch.targets(stroke.data.samples, current.strokes.map(RenderedStroke::data))
        if (targets.isNotEmpty()) return edit(current.strokes.filterNot { it.id in targets })
        val recording = RecordingService.recording.value?.takeIf { it.clip.notebookId == current.notebook?.id }
        val saved = if (recording == null) stroke else stroke.copy(data = SampledStroke(
            stroke.data.stroke.copy(
                audioClipId = recording.clip.id,
                audioOffsetMs = (SystemClock.elapsedRealtime() - recording.startedElapsed -
                    (stroke.data.samples.lastOrNull()?.toLong() ?: 0L)).coerceAtLeast(0L),
            ),
            stroke.data.samples,
        ))
        return edit(current.strokes + saved)
    }

    fun scratch(path: List<InkPoint>, duration: Float): List<RenderedStroke>? {
        val strokes = mutableState.value.strokes
        val targets = scratch.targets(path, duration, strokes.map(RenderedStroke::data))
        if (targets.isEmpty()) return null
        return edit(strokes.filterNot { it.id in targets })
    }

    fun erase(path: List<InkPoint>, mode: EraserMode): List<RenderedStroke> {
        val current = mutableState.value.strokes
        if (path.isEmpty()) return current
        return edit(current.flatMap { stroke ->
            eraseStroke(stroke.data, path, mode).map {
                if (it === stroke.data) stroke else BallpointInk.restore(it)
            }
        })
    }

    fun add(shape: VectorShape): List<VectorShape> {
        val current = mutableState.value
        if (current.page?.id != shape.pageId) return current.shapes
        val shapes = current.shapes + shape
        edit(current.strokes, shapes)
        return shapes
    }

    private fun edit(
        next: List<RenderedStroke>,
        shapes: List<VectorShape> = mutableState.value.shapes,
        items: List<PageItem> = mutableState.value.items,
    ): List<RenderedStroke> {
        val current = mutableState.value
        val before = Drawing(current.strokes, current.shapes, current.items)
        val after = Drawing(next, shapes, items)
        if (before == after) return current.strokes
        undoHistory.addLast(Edit(before, after))
        redoHistory.clear()
        apply(before, after)
        return next
    }

    fun undo() {
        val command = undoHistory.removeLastOrNull() ?: return
        redoHistory.addLast(command)
        apply(command.after, command.before)
    }

    fun redo() {
        val command = redoHistory.removeLastOrNull() ?: return
        undoHistory.addLast(command)
        apply(command.before, command.after)
    }

    private fun apply(before: Drawing, after: Drawing) {
        val previous = before.strokes.associateBy(RenderedStroke::id)
        val next = after.strokes.associateBy(RenderedStroke::id)
        for ((id, stroke) in previous) {
            if (id !in next) localNote.strokeAutosave.enqueue(StrokeEdit.Remove(id, stroke.data.stroke.pageId))
        }
        for ((id, stroke) in next) {
            if (previous[id] !== stroke) localNote.strokeAutosave.enqueue(StrokeEdit.Save(stroke.data))
        }
        val oldShapes = before.shapes.associateBy(VectorShape::id)
        val newShapes = after.shapes.associateBy(VectorShape::id)
        for ((id, shape) in oldShapes) {
            if (id !in newShapes) localNote.strokeAutosave.enqueue(ShapeEdit.Remove(shape.entity()))
        }
        for ((id, shape) in newShapes) {
            if (oldShapes[id] != shape) localNote.strokeAutosave.enqueue(ShapeEdit.Save(shape.entity()))
        }
        val oldItems = before.items.associateBy(PageItem::id)
        val newItems = after.items.associateBy(PageItem::id)
        for ((id, item) in oldItems) if (id !in newItems) localNote.strokeAutosave.enqueue(ItemEdit(item, remove = true))
        for ((id, item) in newItems) if (oldItems[id] != item) localNote.strokeAutosave.enqueue(ItemEdit(item))
        mutableState.update {
            it.copy(
                strokes = after.strokes, shapes = after.shapes, items = after.items,
                selection = it.selection.filterTo(mutableSetOf()) { id -> id in next || id in newShapes || id in newItems },
                canUndo = undoHistory.isNotEmpty(), canRedo = redoHistory.isNotEmpty(),
            )
        }
        if (before.items != after.items) {
            loadingImages?.cancel()
            loadingImages = viewModelScope.launch {
                val images = localNote.objectImages.load(after.items)
                mutableState.update { it.copy(images = images) }
            }
        }
    }

    fun select(tool: InkTool?, eraser: EraserMode?) = mutableState.update {
        it.copy(tool = tool ?: it.tool, eraser = eraser, shapeTool = null, lasso = false, selection = emptySet())
    }

    fun selectShape(type: ShapeType) = mutableState.update {
        it.copy(shapeTool = type, eraser = null, lasso = false, selection = emptySet())
    }

    fun shapeOptions(options: ShapeOptions) = mutableState.update { it.copy(shapeOptions = options) }

    fun selectLasso() = mutableState.update { it.copy(lasso = true, eraser = null, shapeTool = null) }

    fun lasso(path: List<InkPoint>) = mutableState.update { current ->
        val geometry = LassoGeometry(path)
        val strokes = current.strokes.filter { geometry.includes(it.data.samples.points()) }.map(RenderedStroke::id)
        val shapes = current.shapes.filter {
            geometry.includes(if (it.closed) it.points + it.points.first() else it.points)
        }.map(VectorShape::id)
        val items = current.items.filter { geometry.includes(it.rect.corners()) }.map(PageItem::id)
        current.copy(selection = (strokes + shapes + items).toSet())
    }

    fun moveSelection(dx: Float, dy: Float) = transformSelection { InkPoint(it.x + dx, it.y + dy) }

    fun resizeSelection(factor: Float) {
        val bounds = mutableState.value.selectionBounds() ?: return
        val x = (bounds.right + bounds.left) / 2
        val y = (bounds.bottom + bounds.top) / 2
        transformSelection(scale = factor) { InkPoint(x + (it.x - x) * factor, y + (it.y - y) * factor) }
    }

    fun rotateSelection() {
        val bounds = mutableState.value.selectionBounds() ?: return
        val x = (bounds.right + bounds.left) / 2
        val y = (bounds.bottom + bounds.top) / 2
        transformSelection(rotation = 90f) { InkPoint(x - (it.y - y), y + (it.x - x)) }
    }

    fun recolorSelection() = transformSelection(color = mutableState.value.presets.getValue(mutableState.value.tool).color) { it }

    private fun transformSelection(color: Int? = null, scale: Float = 1f, rotation: Float = 0f, move: (InkPoint) -> InkPoint) {
        val current = mutableState.value
        edit(
            current.strokes.map { stroke ->
                if (stroke.id !in current.selection) stroke else BallpointInk.restore(
                    stroke.data.transform(color = color ?: stroke.data.stroke.style.color, widthScale = scale, move = move),
                )
            },
            current.shapes.map { shape ->
                if (shape.id !in current.selection) shape else shape.copy(
                    points = shape.points.map(move),
                    style = shape.style.copy(color = color ?: shape.style.color, width = (shape.style.width * scale).coerceIn(.5f, 128f)),
                )
            },
            current.items.map { item ->
                if (item.id !in current.selection) item else item.transform(color = color, scale = scale, rotation = rotation, move = move)
            },
        )
    }

    fun deleteSelection() {
        val current = mutableState.value
        edit(
            current.strokes.filterNot { it.id in current.selection },
            current.shapes.filterNot { it.id in current.selection },
            current.items.filterNot { it.id in current.selection },
        )
    }

    fun copySelection() { clipboard = selectedDrawing() }
    fun pasteSelection() = insertCopy(clipboard)
    fun duplicateSelection() = insertCopy(selectedDrawing())

    private fun selectedDrawing(): Drawing {
        val current = mutableState.value
        return Drawing(
            current.strokes.filter { it.id in current.selection },
            current.shapes.filter { it.id in current.selection },
            current.items.filter { it.id in current.selection },
        )
    }

    private fun insertCopy(source: Drawing) {
        val current = mutableState.value
        val page = current.page?.id ?: return
        if (source.strokes.isEmpty() && source.shapes.isEmpty() && source.items.isEmpty()) return
        val offset: (InkPoint) -> InkPoint = { InkPoint(it.x + 12, it.y + 12) }
        val strokes = source.strokes.map {
            BallpointInk.restore(it.data.transform(id = UUID.randomUUID().toString(), page = page, move = offset))
        }
        val shapes = source.shapes.map {
            it.copy(id = UUID.randomUUID().toString(), pageId = page, points = it.points.map(offset))
        }
        val items = source.items.map { it.transform(id = UUID.randomUUID().toString(), page = page, move = offset) }
        edit(current.strokes + strokes, current.shapes + shapes, current.items + items)
        mutableState.update {
            it.copy(selection = (strokes.map(RenderedStroke::id) + shapes.map(VectorShape::id) + items.map(PageItem::id)).toSet())
        }
    }

    fun saveItem(item: PageItem) {
        val current = mutableState.value
        if (current.page?.id != item.pageId) return
        val items = if (current.items.any { it.id == item.id }) {
            current.items.map { if (it.id == item.id) item else it }
        } else current.items + item
        edit(current.strokes, current.shapes, items)
    }

    fun addSticky(point: InkPoint, text: String, color: Int) {
        val page = mutableState.value.page ?: return
        val rect = placement(page, point, 172f, 112f)
        saveItem(PageItem.Sticky(StickyNoteEntity(UUID.randomUUID().toString(), page.id, rect.left, rect.top, text, color, false)))
    }

    fun addText(point: InkPoint, text: String) {
        val page = mutableState.value.page ?: return
        val rect = placement(page, point, 180f, 90f)
        saveItem(PageItem.Text(TextBoxEntity(UUID.randomUUID().toString(), page.id, rect, text, TextStyle(0xff202238.toInt(), 16f))))
    }

    fun addImage(point: InkPoint, uri: Uri, pageId: String) {
        val page = mutableState.value.page?.takeIf { it.id == pageId } ?: return
        val candidate = PageItem.Image(ImageObjectEntity(
            UUID.randomUUID().toString(), page.id, placement(page, point, 180f, 140f), uri.toString(), 0f,
        ))
        viewModelScope.launch {
            val bitmap = localNote.objectImages.load(listOf(candidate))[uri.toString()]
            if (bitmap == null) {
                showPageMessage("Couldn't open the image.")
                return@launch
            }
            val factor = 180f / maxOf(bitmap.width, bitmap.height)
            val rect = placement(page, point, bitmap.width * factor, bitmap.height * factor)
            saveItem(PageItem.Image(candidate.row.copy(rect = rect)))
        }
    }

    private fun placement(page: PageEntity, point: InkPoint, width: Float, height: Float): PageRect {
        val w = minOf(width.coerceAtLeast(10f), page.width)
        val h = minOf(height.coerceAtLeast(10f), page.height)
        val x = point.x.coerceIn(0f, page.width - w)
        val y = point.y.coerceIn(0f, page.height - h)
        return PageRect(x, y, x + w, y + h)
    }

    fun selectItem(id: String) = mutableState.update { it.copy(selection = setOf(id)) }

    fun clearSelection() = mutableState.update { it.copy(selection = emptySet()) }

    fun toggleBookmark() = pageAction("Couldn't update bookmark.") { notebook, page ->
        localNote.repository.toggleBookmark(notebook.id, page.id, "Page ${page.index + 1}")
        val bookmarks = localNote.repository.bookmarks(notebook.id).first()
        mutableState.update { it.copy(bookmarks = bookmarks) }
    }

    fun refreshComments() {
        val notebook = mutableState.value.notebook ?: return
        viewModelScope.launch {
            localNote.strokeAutosave.awaitFlushed()
            val comments = localNote.repository.comments(notebook.id).first()
            mutableState.update { it.copy(comments = comments) }
        }
    }

    fun setStyle(style: StrokeStyle) = mutableState.update {
        it.copy(presets = it.presets + (it.tool to style))
    }

    fun toggleHistoryGestures() = localNote.settings.update { it.copy(historyGestures = !it.historyGestures) }

    fun toggleFingerDraw() = localNote.settings.update { it.copy(fingerDraw = !it.fingerDraw) }

    fun retrySave() = localNote.strokeAutosave.flush()

    private data class Drawing(val strokes: List<RenderedStroke>, val shapes: List<VectorShape>, val items: List<PageItem>)
    private data class Edit(val before: Drawing, val after: Drawing)
}
