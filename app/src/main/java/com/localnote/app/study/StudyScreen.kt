package com.localnote.app.study

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.localnote.app.LocalNoteApplication
import com.localnote.app.domain.Notebook
import com.localnote.app.ui.editor.EditorState
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun StudyScreen(notebook: Notebook, editorState: EditorState, close: () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext as LocalNoteApplication
    val scope = rememberCoroutineScope()
    val row by remember(notebook.id) { app.repository.observeStudy(notebook.id) }.collectAsState(null)
    val content = remember(row) { StudyJson.decode(row?.content) }
    var section by remember { mutableStateOf("Flashcards") }
    var feedback by remember { mutableStateOf<String?>(null) }
    fun change(update: (StudyContent) -> StudyContent) {
        scope.launch {
            try {
                app.repository.editStudy(notebook.id) { StudyJson.encode(update(StudyJson.decode(it))) }
                feedback = null
            } catch (failure: Exception) {
                if (failure is CancellationException) throw failure
                feedback = failure.message ?: "Couldn't save study material."
            }
        }
    }

    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            try {
                val incoming = withContext(Dispatchers.IO) { StudyJson.decode(readJson(context, uri), local = false) }
                change { existing ->
                    val flashcards = existing.flashcards + incoming.flashcards
                    val quiz = existing.quiz + incoming.quiz
                    require(flashcards.size <= 500 && quiz.size <= 500) { "Import would exceed the notebook study limit." }
                    existing.copy(flashcards = flashcards, quiz = quiz, mindMap = incoming.mindMap ?: existing.mindMap)
                }
            } catch (failure: Exception) {
                if (failure is CancellationException) throw failure
                feedback = failure.message ?: "Couldn't open study JSON."
            }
        }
    }
    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri != null) scope.launch {
            try {
                val text = buildNotesPrompt(notebook.title, app.repository.studyNotes(notebook.id))
                withContext(Dispatchers.IO) {
                    requireNotNull(context.contentResolver.openOutputStream(uri, "wt")).bufferedWriter().use { it.write(text) }
                }
                feedback = "Study prompt exported."
            } catch (failure: Exception) {
                if (failure is CancellationException) throw failure
                feedback = "Couldn't export the notes."
            }
        }
    }
    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row {
                    Text("Study", Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall)
                    TextButton(onClick = close) { Text("Close study") }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("Flashcards", "Quiz", "Mind map").forEach { tab ->
                        FilterChip(selected = section == tab, onClick = { section = tab }, label = { Text(tab) })
                    }
                }
                Row {
                    TextButton(onClick = { importer.launch(arrayOf("application/json", "text/plain")) }) { Text("Import JSON") }
                    TextButton(onClick = { exporter.launch("${notebook.title} - study prompt.txt") }) { Text("Export study prompt") }
                }
                feedback?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                when (section) {
                    "Flashcards" -> FlashcardPanel(
                        cards = content.flashcards,
                        storage = app.filesDir,
                        canAttach = editorState.selectionBounds() != null,
                        add = { card, attach ->
                            scope.launch {
                                var image: String? = null
                                try {
                                    if (attach) image = saveCardImage(app.filesDir, editorState)
                                    app.repository.editStudy(notebook.id) { row ->
                                        val material = StudyJson.decode(row)
                                        require(material.flashcards.size < 500) { "This notebook already has 500 flashcards." }
                                        StudyJson.encode(material.copy(flashcards = material.flashcards + card.copy(image = image)))
                                    }
                                    feedback = null
                                } catch (failure: Exception) {
                                    image?.let { java.io.File(app.filesDir, "card-images/$it").delete() }
                                    if (failure is CancellationException) throw failure
                                    feedback = failure.message ?: "Couldn't add the flashcard."
                                }
                            }
                        },
                    ) { operation ->
                        change { material -> material.copy(flashcards = operation(material.flashcards)) }
                    }
                    "Quiz" -> QuizPanel(content.quiz) { question ->
                        change { material ->
                            require(material.quiz.size < 500) { "This notebook already has 500 quiz questions." }
                            material.copy(quiz = material.quiz + question)
                        }
                    }
                    else -> MindMapPanel(content.mindMap) { operation ->
                        change { material -> material.copy(mindMap = operation(material.mindMap)) }
                    }
                }
            }
        }
    }
}

private fun readJson(context: Context, uri: Uri): String {
    val output = ByteArrayOutputStream()
    val stream = requireNotNull(context.contentResolver.openInputStream(uri)) { "Couldn't open the JSON file." }
    stream.use { input ->
        val buffer = ByteArray(8192)
        while (true) {
            val count = input.read(buffer)
            if (count == -1) break
            require(output.size() + count <= StudyJson.MAX_BYTES) { "Study JSON is larger than 1 MiB." }
            output.write(buffer, 0, count)
        }
    }
    return output.toString(Charsets.UTF_8.name())
}
