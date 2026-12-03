package com.localnote.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.localnote.app.ui.library.LibraryScreen
import com.localnote.app.ui.library.LibraryViewModel
import com.localnote.app.ui.theme.LocalNoteTheme

class MainActivity : ComponentActivity() {
    private val library by viewModels<LibraryViewModel>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val state by library.state.collectAsState()
            LocalNoteTheme {
                LibraryScreen(state, library::create, library::rename, library::delete, library::clearError)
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
