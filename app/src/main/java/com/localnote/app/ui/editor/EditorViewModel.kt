package com.localnote.app.ui.editor

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import com.localnote.app.data.PaperSize
import com.localnote.app.domain.PageTemplate
import com.localnote.app.pdf.exportNotebook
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
    val shapeTool: ShapeType? = null,
    val shapeOptions: ShapeOptions = ShapeOptions(),
    val lasso: Boolean = false,
    val historyGestures: Boolean = true,
    val selection: Set<String> = emptySet(),
    val fingerDraw: Boolean = true,
    val tool: InkTool = InkTool.Ballpoint,
    val eraser: EraserMode? = null,
    val presets: Map<InkTool, StrokeStyle> = InkTool.entries.associateWith(BallpointInk::preset),
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val loadFailed: Boolean = false,
) {
    fun selectionBounds(): PageRect? = (
        strokes.filter { it.id in selection }.flatMap { it.data.samples.points() } +
            shapes.filter { it.id in selection }.flatMap { it.points }
        ).envelope()
}

internal class EditorViewModel(application: Application) : AndroidViewModel(application) {
    private val localNote = application as LocalNoteApplication
    private val mutableState = MutableStateFlow(EditorState())
    private val undoHistory = ArrayDeque<Edit>()
    private val redoHistory = ArrayDeque<Edit>()
    private val scratch = ScratchDetector()
    private var clipboard = Drawing(emptyList(), emptyList())
    private var loading: Job? = null
    val state = mutableState.asStateFlow()
    val saveError = localNote.strokeAutosave.error

    fun open(notebook: Notebook) {
        mutableState.update { it.copy(notebook = notebook, pages = emptyList(), continuous = false) }
        loadPage(notebook)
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
        undoHistory.clear()
        redoHistory.clear()
        mutableState.update {
            it.copy(
                page = null, pdf = null, strokes = emptyList(), shapes = emptyList(), selection = emptySet(),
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
                mutableState.update { it.copy(page = page, pages = pages, strokes = strokes, shapes = shapes, pdf = background) }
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
        return withContext(Dispatchers.Default) {
            val scale = maxSide / maxOf(page.width, page.height)
            Bitmap.createBitmap(
                (page.width * scale).toInt().coerceAtLeast(1),
                (page.height * scale).toInt().coerceAtLeast(1),
                Bitmap.Config.ARGB_8888,
            ).also { bitmap ->
                val transform = android.graphics.Matrix().apply { setScale(scale, scale) }
                com.localnote.app.ink.PagePainter().draw(android.graphics.Canvas(bitmap), page, pdf, strokes, shapes, transform)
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

    fun export(destination: Uri) = pageAction("Couldn't export the PDF.") { notebook, _ ->
        exportNotebook(localNote.contentResolver, localNote.repository, localNote.pdfPages, notebook, destination)
        mutableState.update { it.copy(pageMessage = "PDF exported.") }
    }

    fun toggleContinuous() = mutableState.update { it.copy(continuous = !it.continuous) }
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
        loading?.cancel()
        localNote.strokeAutosave.flush()
        mutableState.update { it.copy(notebook = null) }
    }

    fun add(stroke: RenderedStroke): List<RenderedStroke> {
        val current = mutableState.value
        if (current.page?.id != stroke.data.stroke.pageId) return current.strokes
        val targets = if (stroke.data.stroke.tool == InkTool.Highlighter) emptySet()
            else scratch.targets(stroke.data.samples, current.strokes.map(RenderedStroke::data))
        return edit(if (targets.isEmpty()) current.strokes + stroke else current.strokes.filterNot { it.id in targets })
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

    private fun edit(next: List<RenderedStroke>, shapes: List<VectorShape> = mutableState.value.shapes): List<RenderedStroke> {
        val current = mutableState.value
        val before = Drawing(current.strokes, current.shapes)
        val after = Drawing(next, shapes)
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
        mutableState.update {
            it.copy(
                strokes = after.strokes, shapes = after.shapes,
                selection = it.selection.filterTo(mutableSetOf()) { id -> id in next || id in newShapes },
                canUndo = undoHistory.isNotEmpty(), canRedo = redoHistory.isNotEmpty(),
            )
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
        current.copy(selection = (strokes + shapes).toSet())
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
        transformSelection { InkPoint(x - (it.y - y), y + (it.x - x)) }
    }

    fun recolorSelection() = transformSelection(color = mutableState.value.presets.getValue(mutableState.value.tool).color) { it }

    private fun transformSelection(color: Int? = null, scale: Float = 1f, move: (InkPoint) -> InkPoint) {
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
        )
    }

    fun deleteSelection() {
        val current = mutableState.value
        edit(current.strokes.filterNot { it.id in current.selection }, current.shapes.filterNot { it.id in current.selection })
    }

    fun copySelection() { clipboard = selectedDrawing() }
    fun pasteSelection() = insertCopy(clipboard)
    fun duplicateSelection() = insertCopy(selectedDrawing())

    private fun selectedDrawing(): Drawing {
        val current = mutableState.value
        return Drawing(current.strokes.filter { it.id in current.selection }, current.shapes.filter { it.id in current.selection })
    }

    private fun insertCopy(source: Drawing) {
        val current = mutableState.value
        val page = current.page?.id ?: return
        if (source.strokes.isEmpty() && source.shapes.isEmpty()) return
        val offset: (InkPoint) -> InkPoint = { InkPoint(it.x + 12, it.y + 12) }
        val strokes = source.strokes.map {
            BallpointInk.restore(it.data.transform(id = UUID.randomUUID().toString(), page = page, move = offset))
        }
        val shapes = source.shapes.map {
            it.copy(id = UUID.randomUUID().toString(), pageId = page, points = it.points.map(offset))
        }
        edit(current.strokes + strokes, current.shapes + shapes)
        mutableState.update { it.copy(selection = (strokes.map(RenderedStroke::id) + shapes.map(VectorShape::id)).toSet()) }
    }

    fun setStyle(style: StrokeStyle) = mutableState.update {
        it.copy(presets = it.presets + (it.tool to style))
    }

    fun toggleHistoryGestures() = mutableState.update { it.copy(historyGestures = !it.historyGestures) }

    fun toggleFingerDraw() = mutableState.update { it.copy(fingerDraw = !it.fingerDraw) }

    fun retrySave() = localNote.strokeAutosave.flush()

    private data class Drawing(val strokes: List<RenderedStroke>, val shapes: List<VectorShape>)
    private data class Edit(val before: Drawing, val after: Drawing)
}
