package com.localnote.app.ui.editor

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.FileProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import com.localnote.app.data.PageItem
import com.localnote.app.ink.InkPoint
import java.io.File
import java.util.UUID
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import com.localnote.app.domain.Notebook
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import com.localnote.app.LocalNoteApplication
import com.localnote.app.audio.AudioPlayer
import com.localnote.app.study.StudyScreen
import com.localnote.app.ui.Settings
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.localnote.app.R
import com.localnote.app.ink.InkPageView
import com.localnote.app.ink.EraserMode
import com.localnote.app.domain.InkTool
import com.localnote.app.domain.ShapeType
import com.localnote.app.ink.ArrowHead

@Composable
internal fun EditorScreen(
    state: EditorState,
    saveFailed: Boolean,
    editor: EditorViewModel,
    notebooks: List<Notebook>,
    settings: Settings,
    openSettings: () -> Unit,
    export: (String, Boolean) -> Unit,
) {
    val notebook = state.notebook ?: return
    val context = LocalContext.current
    var study by remember(notebook.id) { mutableStateOf(false) }
    if (study) StudyScreen(notebook, state) { study = false }
    val app = context.applicationContext as LocalNoteApplication
    val scope = rememberCoroutineScope()
    val png = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/png")) { uri ->
        if (uri != null) editor.exportPng(uri)
    }
    val backup = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri != null) scope.launch {
            try {
                app.strokeAutosave.awaitFlushed()
                app.repository.backup.export(notebook.id, context.contentResolver, uri)
                editor.showPageMessage("Notebook backup saved.")
            } catch (failure: Exception) {
                if (failure is CancellationException) throw failure
                editor.showPageMessage(failure.message ?: "Couldn't save the notebook backup.")
            }
        }
    }
    val player = remember(notebook.id) { AudioPlayer(context) }
    DisposableEffect(player) { onDispose { player.stop() } }
    val playback by player.playback.collectAsState()
    val clipRows by remember(notebook.id) { app.repository.observeAudio(notebook.id) }.collectAsState(emptyList())
    val clips = clipRows.filter { it.durationMs > 0L }
    var listening by remember(notebook.id) { mutableStateOf(false) }
    val playingStroke = playback?.let { playing ->
        state.strokes.asSequence().map { it.data.stroke }
            .filter { it.audioClipId == playing.clipId && it.audioOffsetMs?.let { ms -> ms <= playing.positionMs } == true }
            .maxByOrNull { it.audioOffsetMs ?: 0L }
    }
    var itemMode by remember(notebook.id) { mutableStateOf<ItemMode?>(null) }
    var textDraft by remember { mutableStateOf<TextDraft?>(null) }
    var pendingImage by remember(notebook.id) { mutableStateOf<Uri?>(null) }
    var photo by remember { mutableStateOf<Pair<File, Uri>?>(null) }
    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            try {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                pendingImage = uri
                itemMode = ItemMode.Files
            } catch (_: Exception) {
                editor.showPageMessage("Couldn't keep access to the image.")
            }
        }
    }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { accepted ->
        val capture = photo
        photo = null
        if (accepted && capture != null) {
            pendingImage = capture.second
            itemMode = ItemMode.Camera
        } else capture?.first?.delete()
    }
    val changeItemMode: (ItemMode?) -> Unit = { mode ->
        pendingImage = null
        itemMode = null
        listening = false
        when (mode) {
            ItemMode.Files -> imagePicker.launch(arrayOf("image/*"))
            ItemMode.Camera -> {
                try {
                    val directory = File(context.filesDir, "photos").apply { mkdirs() }
                    val file = File(directory, "${UUID.randomUUID()}.jpg")
                    val uri = FileProvider.getUriForFile(context, "${context.packageName}.photos", file)
                    photo = file to uri
                    camera.launch(uri)
                } catch (_: Exception) {
                    photo?.first?.delete()
                    photo = null
                    editor.showPageMessage("Couldn't open the camera.")
                }
            }
            else -> itemMode = mode
        }
    }
    val tapObject by rememberUpdatedState<(InkPoint) -> Unit>({ point ->
        val page = state.page
        if (listening) {
            val stroke = state.strokes.asReversed().asSequence().map { it.data.stroke }.firstOrNull {
                val bounds = it.bounds
                it.audioClipId != null && point.x in (bounds.left - 12f)..(bounds.right + 12f) &&
                    point.y in (bounds.top - 12f)..(bounds.bottom + 12f)
            }
            val clip = clips.firstOrNull { it.id == stroke?.audioClipId }
            if (clip != null) player.play(clip, stroke?.audioOffsetMs ?: 0L)
            else editor.showPageMessage("Tap a stroke linked to a recording.")
        } else if (page != null) when (itemMode) {
            ItemMode.Sticky, ItemMode.Text -> {
                textDraft = TextDraft(point, null, itemMode == ItemMode.Sticky)
                itemMode = null
            }
            ItemMode.Files, ItemMode.Camera -> {
                pendingImage?.let { editor.addImage(point, it, page.id) }
                pendingImage = null
                itemMode = null
            }
            ItemMode.Select -> {
                val item = state.items.lastOrNull {
                    val rect = it.rect
                    point.x in rect.left..rect.right && point.y in rect.top..rect.bottom
                }
                if (item == null) editor.clearSelection() else editor.selectItem(item.id)
            }
            null -> Unit
        }
    })
    BackHandler(onBack = editor::close)
    textDraft?.let { ObjectTextDialog(it, editor) { textDraft = null } }
    val messages = remember { SnackbarHostState() }
    LaunchedEffect(state.pageMessage) {
        state.pageMessage?.let {
            messages.showSnackbar(it)
            editor.clearPageMessage()
        }
    }
    Scaffold(snackbarHost = { SnackbarHost(messages) }) { inset ->
        Column(Modifier.fillMaxSize().padding(inset)) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = editor::close) { Text(stringResource(R.string.back_to_library)) }
                Text(
                    notebook.title,
                    Modifier.weight(1f).padding(horizontal = 8.dp),
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                TextButton(onClick = { study = true }) { Text("Study") }
                TextButton(onClick = openSettings) { Text("Settings") }
            }
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                TextButton(onClick = editor::undo, enabled = state.canUndo) {
                    Text(stringResource(R.string.undo))
                }
                TextButton(onClick = editor::redo, enabled = state.canRedo) {
                    Text(stringResource(R.string.redo))
                }
                FilterChip(
                    selected = settings.fingerDraw,
                    onClick = editor::toggleFingerDraw,
                    label = { Text(stringResource(R.string.finger_draw)) },
                )
            }
            AudioTools(notebook.id, clips, player, listening, { enabled ->
                changeItemMode(null)
                listening = enabled
                if (enabled) editor.showPageMessage("Tap a stroke linked to a recording.")
            }, editor::showPageMessage)
            PageControls(state, editor, notebooks,
                { backup.launch("${notebook.title}.localnote") },
                { png.launch("${notebook.title} - page ${(state.page?.index ?: 0) + 1}.png") },
            ) { annotations ->
                export(if (annotations) "${notebook.title} - comments.pdf" else "${notebook.title} - annotated.pdf", annotations)
            }
            if (!state.continuous) {
                ObjectTools(state, editor, itemMode, changeItemMode) { item ->
                    textDraft = TextDraft(null, item, item is PageItem.Sticky)
                }
                if (pendingImage != null) {
                    state.page?.let { page ->
                        TextButton(onClick = {
                            pendingImage?.let { editor.addImage(InkPoint(page.width / 2f, page.height / 2f), it, page.id) }
                            pendingImage = null
                            itemMode = null
                        }) { Text("Place at center") }
                    }
                }
                if (itemMode == null) InkToolbar(state, editor, settings.historyGestures)
            }
            if (saveFailed) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(stringResource(R.string.ink_save_error), Modifier.weight(1f))
                    TextButton(onClick = editor::retrySave) { Text(stringResource(R.string.retry)) }
                }
            }
            val page = state.page
            if (state.continuous) {
                ContinuousPages(state, editor, Modifier.weight(1f))
            } else if (page != null) {
                key(page.id, page.template) {
                    AndroidView(
                        modifier = Modifier.fillMaxWidth().weight(1f),
                        factory = { context ->
                            InkPageView(context, page, { tapObject(it) }, editor::growPage, editor::scratch, editor::erase, editor::add, editor::lasso,
                                editor::moveSelection, { if (it == 2) editor.undo() else editor.redo() }, editor::add)
                        },
                        update = { canvas ->
                            canvas.updatePaper(page)
                            canvas.objectInput = itemMode != null || listening
                            canvas.fingerDraw = settings.fingerDraw
                            canvas.tool = state.tool
                            canvas.style = state.presets.getValue(state.tool)
                            canvas.eraser = state.eraser
                            canvas.shapeTool = state.shapeTool
                            canvas.shapeOptions = state.shapeOptions
                            canvas.lasso = state.lasso
                            canvas.historyGestures = settings.historyGestures
                            canvas.palmRejection = settings.palmRejection
                            canvas.setPaperAppearance(settings.darkPaper, settings.invertPdf)
                            canvas.show(state.strokes, state.shapes, playingStroke?.bounds ?: state.selectionBounds(), state.pdf, state.items, state.images)
                        },
                    )
                }
            } else {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    if (state.loadFailed) Text(stringResource(R.string.page_load_error))
                    else CircularProgressIndicator()
                }
            }
        }
    }
}


@Composable
private fun InkToolbar(state: EditorState, editor: EditorViewModel, historyGestures: Boolean) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        InkTool.entries.forEach { tool ->
            FilterChip(
                selected = state.eraser == null && state.shapeTool == null && !state.lasso && state.tool == tool,
                onClick = { editor.select(tool, null) },
                label = { Text(stringResource(when (tool) {
                    InkTool.Fountain -> R.string.fountain_pen
                    InkTool.Highlighter -> R.string.highlighter_pen
                    InkTool.Pencil -> R.string.pencil_pen
                    InkTool.Calligraphy -> R.string.calligraphy_pen
                    else -> R.string.ballpoint_pen
                })) },
            )
        }
        EraserMode.entries.forEach { mode ->
            FilterChip(
                selected = state.eraser == mode,
                onClick = { editor.select(null, mode) },
                label = { Text(stringResource(if (mode == EraserMode.Stroke) R.string.stroke_eraser else R.string.partial_eraser)) },
            )
        }
        listOf(
            ShapeType.Line to "Line", ShapeType.Arrow to "Arrow", ShapeType.Rectangle to "Rectangle",
            ShapeType.RoundedRectangle to "Rounded rectangle", ShapeType.Ellipse to "Ellipse",
            ShapeType.Triangle to "Triangle",
        ).forEach { (type, label) ->
            FilterChip(selected = state.shapeTool == type, onClick = { editor.selectShape(type) }, label = { Text(label) })
        }
        FilterChip(selected = state.lasso, onClick = editor::selectLasso, label = { Text("Lasso") })
        FilterChip(selected = historyGestures, onClick = editor::toggleHistoryGestures, label = { Text("Tap undo/redo") })
        if (state.eraser == null) {
            val preset = state.presets.getValue(state.tool)
            TextButton(onClick = {
                val next = when (preset.color) {
                    0xff202238.toInt() -> 0xff2262be.toInt()
                    0xff2262be.toInt() -> 0xffbc2d4f.toInt()
                    0xffbc2d4f.toInt() -> 0xffffd440.toInt()
                    else -> 0xff202238.toInt()
                }
                editor.setStyle(preset.copy(color = next))
            }) {
                val label = when (preset.color) {
                    0xff20396b.toInt(), 0xff2262be.toInt() -> R.string.ink_blue
                    0xffbc2d4f.toInt() -> R.string.ink_red
                    0xffffd440.toInt() -> R.string.ink_yellow
                    else -> R.string.ink_black
                }
                Text(stringResource(label))
            }
            TextButton(onClick = {
                editor.setStyle(preset.copy(width = if (preset.width >= 24f) 1f else preset.width * 1.5f))
            }) { Text(stringResource(R.string.ink_width, preset.width)) }
        }
    }
    if (state.lasso) {
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp)) {
            val enabled = state.selection.isNotEmpty()
            listOf<Pair<String, () -> Unit>>(
                "Copy" to editor::copySelection, "Duplicate" to editor::duplicateSelection,
                "Scale up" to { editor.resizeSelection(1.25f) }, "Scale down" to { editor.resizeSelection(.8f) }, "Rotate 90°" to editor::rotateSelection,
                "Recolor" to editor::recolorSelection, "Delete" to editor::deleteSelection,
            ).forEach { (label, action) ->
                TextButton(onClick = action, enabled = enabled) { Text(label) }
            }
            TextButton(onClick = editor::pasteSelection) { Text("Paste") }
        }
    } else if (state.eraser == null) {
        val options = state.shapeOptions
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterChip(selected = options.fill, onClick = { editor.shapeOptions(options.copy(fill = !options.fill)) },
                label = { Text("Fill") })
            FilterChip(selected = options.constrain, onClick = { editor.shapeOptions(options.copy(constrain = !options.constrain)) },
                label = { Text("Constrain") })
            if (state.shapeTool != null) {
                FilterChip(selected = options.dashed, onClick = { editor.shapeOptions(options.copy(dashed = !options.dashed)) },
                    label = { Text("Dashed") })
            }
            if (state.shapeTool == ShapeType.Arrow) {
                FilterChip(selected = options.doubleHead, onClick = { editor.shapeOptions(options.copy(doubleHead = !options.doubleHead)) },
                    label = { Text("Double head") })
                TextButton(onClick = {
                    editor.shapeOptions(options.copy(head = ArrowHead.entries[(options.head.ordinal + 1) % ArrowHead.entries.size]))
                }) { Text(options.head.name + " head") }
            }
        }
    }
}
