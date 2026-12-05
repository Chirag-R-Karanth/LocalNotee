package com.localnote.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.localnote.app.ui.editor.EditorScreen
import com.localnote.app.ui.editor.EditorViewModel
import com.localnote.app.ui.library.LibraryScreen
import com.localnote.app.ui.library.LibraryViewModel
import com.localnote.app.ui.theme.LocalNoteTheme

class MainActivity : ComponentActivity() {
    private val library by viewModels<LibraryViewModel>()
    private val editor by viewModels<EditorViewModel>()

    private val importPdf = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) library.importPdf(uri)
    }
    private val createPdf = registerForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        if (uri != null) editor.export(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val libraryState by library.state.collectAsState()
            val editorState by editor.state.collectAsState()
            val saveError by editor.saveError.collectAsState()
            LocalNoteTheme {
                if (editorState.notebook == null) {
                    LibraryScreen(
                        libraryState, editor::open, library::create, { importPdf.launch(arrayOf("application/pdf")) },
                        library::rename, library::delete,
                        library::clearError,
                    )
                } else {
                    EditorScreen(editorState, saveError != null, editor, libraryState.notebooks) { name -> createPdf.launch(name) }
                }
            }
        }
    }

    override fun onPause() {
        super.onPause()
        (application as LocalNoteApplication).strokeAutosave.flush()
    }

    override fun onStop() {
        super.onStop()
        (application as LocalNoteApplication).strokeAutosave.flush()
    }
}
