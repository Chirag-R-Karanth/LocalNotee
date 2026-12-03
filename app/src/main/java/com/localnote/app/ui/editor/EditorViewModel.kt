package com.localnote.app.ui.editor

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.localnote.app.LocalNoteApplication
import com.localnote.app.data.PageEntity
import com.localnote.app.domain.Notebook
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
    val strokes: List<RenderedStroke> = emptyList(),
    val fingerDraw: Boolean = true,
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val loadFailed: Boolean = false,
)

internal class EditorViewModel(application: Application) : AndroidViewModel(application) {
    private val localNote = application as LocalNoteApplication
    private val mutableState = MutableStateFlow(EditorState())
    private val undoHistory = ArrayDeque<AddStroke>()
    private val redoHistory = ArrayDeque<AddStroke>()
    private var loading: Job? = null
    val state = mutableState.asStateFlow()
    val saveError = localNote.strokeAutosave.error

    fun open(notebook: Notebook) {
        loading?.cancel()
        undoHistory.clear()
        redoHistory.clear()
        mutableState.update { EditorState(notebook = notebook, fingerDraw = it.fingerDraw) }
        loading = viewModelScope.launch {
            try {
                localNote.strokeAutosave.awaitFlushed()
                val page = localNote.repository.pages(notebook.id).first().first()
                val saved = localNote.repository.strokes(page.id).first()
                val strokes = withContext(Dispatchers.Default) { saved.map(BallpointInk::restore) }
                mutableState.update { it.copy(page = page, strokes = strokes) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.e("LocalNote", "Opening the notebook failed", error)
                mutableState.update { it.copy(loadFailed = true) }
            }
        }
    }

    fun close() {
        loading?.cancel()
        localNote.strokeAutosave.flush()
        mutableState.update { it.copy(notebook = null) }
    }

    fun add(stroke: RenderedStroke): List<RenderedStroke> {
        val current = mutableState.value
        if (current.page?.id != stroke.data.stroke.pageId) return current.strokes
        redoHistory.clear()
        val command = AddStroke(stroke)
        undoHistory.addLast(command)
        val next = current.strokes + stroke
        mutableState.value = current.copy(strokes = next, canUndo = true, canRedo = false)
        localNote.strokeAutosave.enqueue(command.apply())
        return next
    }

    fun undo() {
        val command = undoHistory.removeLastOrNull() ?: return
        redoHistory.addLast(command)
        mutableState.update {
            it.copy(strokes = it.strokes.dropLast(1), canUndo = undoHistory.isNotEmpty(), canRedo = true)
        }
        localNote.strokeAutosave.enqueue(command.revert())
    }

    fun redo() {
        val command = redoHistory.removeLastOrNull() ?: return
        undoHistory.addLast(command)
        mutableState.update {
            it.copy(strokes = it.strokes + command.stroke, canUndo = true, canRedo = redoHistory.isNotEmpty())
        }
        localNote.strokeAutosave.enqueue(command.apply())
    }

    fun toggleFingerDraw() = mutableState.update { it.copy(fingerDraw = !it.fingerDraw) }

    fun retrySave() = localNote.strokeAutosave.flush()

    private class AddStroke(val stroke: RenderedStroke) {
        fun apply() = StrokeEdit.Save(stroke.data)
        fun revert() = StrokeEdit.Remove(stroke.id, stroke.data.stroke.pageId)
    }
}
