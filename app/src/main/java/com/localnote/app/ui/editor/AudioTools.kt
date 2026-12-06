package com.localnote.app.ui.editor

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import com.localnote.app.LocalNoteApplication
import com.localnote.app.audio.AudioPlayer
import com.localnote.app.audio.RecordingService
import com.localnote.app.audio.importAudio
import com.localnote.app.data.AudioClipEntity
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun AudioTools(
    notebookId: String,
    clips: List<AudioClipEntity>,
    player: AudioPlayer,
    listening: Boolean,
    onListening: (Boolean) -> Unit,
    message: (String) -> Unit,
) {
    val context = LocalContext.current
    val app = context.applicationContext as LocalNoteApplication
    val scope = rememberCoroutineScope()
    val recording by RecordingService.recording.collectAsState()
    val recordingError by RecordingService.error.collectAsState()
    val playbackError by player.error.collectAsState()
    val playback by player.playback.collectAsState()
    var showing by remember { mutableStateOf(false) }

    fun start() {
        try {
            player.stop()
            RecordingService.start(context, notebookId)
        } catch (_: Exception) { message("Couldn't start microphone recording.") }
    }

    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) start()
        else message("Microphone permission is required to record.")
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            var clip: AudioClipEntity? = null
            try {
                clip = importAudio(app, notebookId, uri)
                app.repository.saveAudio(clip)
                message("Audio attached.")
            } catch (failure: Exception) {
                clip?.let { File(it.filePath).delete() }
                if (failure is CancellationException) throw failure
                message("Couldn't attach the audio file.")
            }
        }
    }
    LaunchedEffect(recordingError) { recordingError?.let(message) }
    LaunchedEffect(playbackError) { playbackError?.let(message) }
    Row {
        TextButton(onClick = {
            if (recording != null) RecordingService.stop(context)
            else {
                val needed = buildList {
                    if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                        add(Manifest.permission.RECORD_AUDIO)
                    }
                    if (Build.VERSION.SDK_INT >= 33 &&
                        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                        add(Manifest.permission.POST_NOTIFICATIONS)
                    }
                }
                if (needed.isEmpty()) start() else permissions.launch(needed.toTypedArray())
            }
        }) { Text(if (recording == null) "Record" else "Stop recording") }
        TextButton(onClick = { showing = true }) { Text("Audio") }
        if (playback != null) TextButton(onClick = player::stop) { Text("Stop playback") }
        if (listening) TextButton(onClick = { onListening(false) }) { Text("Done listening") }
    }
    if (showing) AlertDialog(
        onDismissRequest = { showing = false },
        title = { Text("Notebook audio") },
        text = {
            LazyColumn {
                item {
                    TextButton(onClick = { showing = false; picker.launch(arrayOf("audio/*")) }) { Text("Attach audio file") }
                    if (clips.isNotEmpty()) TextButton(
                        enabled = recording == null,
                        onClick = { showing = false; onListening(true) },
                    ) { Text("Play from a stroke") }
                    if (clips.isEmpty()) Text("No recordings or attachments yet.")
                }
                items(clips, key = { it.id }) { clip ->
                    val seconds = clip.durationMs / 1000L
                    TextButton(enabled = recording == null, onClick = { showing = false; player.play(clip) }) {
                        val kind = if (clip.filePath.endsWith(".m4a")) "Recording" else "Attachment"
                        val date = java.text.DateFormat.getDateTimeInstance().format(java.util.Date(clip.startedAt))
                        Text("$kind · $date · ${seconds / 60}m ${seconds % 60}s")
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { showing = false }) { Text("Close") } },
    )
}
