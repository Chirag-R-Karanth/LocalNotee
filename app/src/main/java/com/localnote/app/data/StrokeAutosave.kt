package com.localnote.app.data

import androidx.annotation.MainThread
import com.localnote.app.domain.SampledStroke
import com.localnote.app.domain.StrokeEdit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Coalesces pending edits by stroke and keeps failed edits available for retry. */
@MainThread
class StrokeAutosave(
    private val repository: LocalNoteRepository,
    private val scope: CoroutineScope,
) {
    private val pending = LinkedHashMap<String, StrokeEdit>()
    private val pendingShapes = LinkedHashMap<String, ShapeEdit>()
    private val pendingItems = LinkedHashMap<String, ItemEdit>()
    private val writeLock = Mutex()
    private var timer: Job? = null
    private val failure = MutableStateFlow<Throwable?>(null)
    val error = failure.asStateFlow()

    fun enqueue(edit: StrokeEdit) {
        pending[edit.id] = when (edit) {
            is StrokeEdit.Remove -> edit
            is StrokeEdit.Save -> StrokeEdit.Save(
                SampledStroke(edit.value.stroke, edit.value.samples.copyOf()),
            )
        }
        schedule()
    }

    internal fun enqueue(edit: ShapeEdit) {
        pendingShapes[edit.shape.id] = edit
        schedule()
    }

    internal fun enqueue(edit: ItemEdit) {
        pendingItems[edit.item.id] = edit
        schedule()
    }

    private fun schedule() {
        if (timer == null) {
            timer = scope.launch {
                delay(AUTOSAVE_INTERVAL_MS)
                timer = null
                persist()
            }
        }
    }

    fun flush() {
        timer?.cancel()
        timer = null
        scope.launch { persist() }
    }

    suspend fun awaitFlushed() = persist()

    private suspend fun persist() = writeLock.withLock {
        if (pending.isEmpty() && pendingShapes.isEmpty() && pendingItems.isEmpty()) return@withLock
        val shapes = pendingShapes.values.toList()
        val items = pendingItems.values.toList()
        val batch = pending.values.toList()
        try {
            repository.saveDrawing(batch, shapes, items)
            items.forEach { edit ->
                if (pendingItems[edit.item.id] === edit) pendingItems.remove(edit.item.id)
            }
            shapes.forEach { edit ->
                if (pendingShapes[edit.shape.id] === edit) pendingShapes.remove(edit.shape.id)
            }
            batch.forEach { edit ->
                if (pending[edit.id] === edit) pending.remove(edit.id)
            }
            failure.value = null
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            failure.value = error
        }
    }

    private companion object {
        const val AUTOSAVE_INTERVAL_MS = 400L
    }
}
