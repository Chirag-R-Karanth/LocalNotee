package com.localnote.app.ui.library

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.annotation.StringRes
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.localnote.app.LocalNoteApplication
import com.localnote.app.R
import com.localnote.app.domain.Notebook
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class LibraryState(
    val notebooks: List<Notebook> = emptyList(),
    val loading: Boolean = true,
    val saving: Boolean = false,
    @StringRes val error: Int? = null,
)

class LibraryViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = (application as LocalNoteApplication).repository
    private val mutableState = MutableStateFlow(LibraryState())
    val state = mutableState.asStateFlow()

    init {
        viewModelScope.launch {
            repository.notebooks.catch { error ->
                Log.e(TAG, "Reading notebook library failed", error)
                mutableState.update { it.copy(loading = false, error = R.string.library_load_error) }
            }.collect { notebooks ->
                mutableState.update { it.copy(notebooks = notebooks, loading = false) }
            }
        }
    }

    fun importPdf(uri: Uri) = mutate {
        val app = getApplication<LocalNoteApplication>()
        app.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        val (title, dimensions) = app.pdfPages.describe(uri)
        repository.pageActions.importPdf(title, uri.toString(), dimensions)
    }

    fun create(title: String) = mutate { repository.createNotebook(title) }

    fun rename(id: String, title: String) = mutate { repository.renameNotebook(id, title) }

    fun delete(id: String) = mutate { repository.deleteNotebook(id) }

    fun clearError() = mutableState.update { it.copy(error = null) }

    private fun mutate(action: suspend () -> Unit) {
        if (mutableState.value.saving) return
        mutableState.update { it.copy(saving = true, error = null) }
        viewModelScope.launch {
            try {
                action()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.e(TAG, "Updating notebook library failed", error)
                mutableState.update { it.copy(error = R.string.library_write_error) }
            } finally {
                mutableState.update { it.copy(saving = false) }
            }
        }
    }

    private companion object {
        const val TAG = "LocalNote"
    }
}
