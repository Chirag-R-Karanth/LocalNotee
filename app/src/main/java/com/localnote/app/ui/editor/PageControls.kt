package com.localnote.app.ui.editor

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.localnote.app.data.PageEntity
import com.localnote.app.data.PaperSize
import com.localnote.app.domain.Notebook
import com.localnote.app.domain.PageTemplate
import kotlinx.coroutines.CancellationException
import kotlin.math.roundToInt

@Composable
internal fun PageControls(
    state: EditorState,
    editor: EditorViewModel,
    notebooks: List<Notebook>,
    onBackup: () -> Unit,
    onPng: () -> Unit,
    onExport: (Boolean) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    var picker by remember { mutableStateOf<String?>(null) }
    val page = state.page ?: return
    Row(
        modifier = Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        TextButton(onClick = { open = !open }) { Text("Pages ${page.index + 1}/${state.pages.size}") }
        TextButton(onClick = { state.pages.getOrNull(page.index - 1)?.let { editor.openPage(it.id) } },
            enabled = page.index > 0 && !state.pageBusy) { Text("Previous") }
        TextButton(onClick = { state.pages.getOrNull(page.index + 1)?.let { editor.openPage(it.id) } },
            enabled = page.index + 1 < state.pages.size && !state.pageBusy) { Text("Next") }
        Box {
            var menu by remember { mutableStateOf(false) }
            TextButton(onClick = { menu = true }, enabled = !state.pageBusy) { Text("Page actions") }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                fun choose(value: String) { menu = false; picker = value }
                DropdownMenuItem(text = { Text("Insert blank page") }, onClick = { choose("add") })
                DropdownMenuItem(text = { Text("Duplicate page") }, onClick = { menu = false; editor.duplicatePage() })
                DropdownMenuItem(text = { Text("Copy to notebook") }, onClick = { choose("copy") })
                if (page.pdfPageIndex == null) {
                    DropdownMenuItem(text = { Text("Change template") }, onClick = { choose("template") })
                }
                DropdownMenuItem(text = { Text("Move page left") }, enabled = page.index > 0,
                    onClick = { menu = false; editor.movePage(page.id, -1) })
                DropdownMenuItem(text = { Text("Move page right") }, enabled = page.index + 1 < state.pages.size,
                    onClick = { menu = false; editor.movePage(page.id, 1) })
                DropdownMenuItem(text = { Text("Delete page") }, enabled = state.pages.size > 1, onClick = { choose("delete") })
                DropdownMenuItem(text = { Text(if (state.continuous) "Single page" else "Continuous pages") },
                    onClick = { menu = false; editor.toggleContinuous() })
                DropdownMenuItem(text = { Text("Export page PNG") }, onClick = { menu = false; onPng() })
                DropdownMenuItem(text = { Text("Export notebook backup") }, onClick = { menu = false; onBackup() })
                DropdownMenuItem(text = { Text("Export flattened PDF") }, onClick = { menu = false; onExport(false) })
                DropdownMenuItem(text = { Text("Export PDF with comments") }, onClick = { menu = false; onExport(true) })
            }
        }
    }
    if (open) PageStrip(state, editor)
    when (picker) {
        "add" -> PaperDialog(onDismiss = { picker = null }) { size, style ->
            picker = null
            editor.addPage(size, style)
        }
        "template" -> OptionDialog("Page template", PageTemplate.entries.map { it.name }, { picker = null }) {
            picker = null
            editor.template(PageTemplate.entries[it])
        }
        "copy" -> {
            val targets = notebooks.filter { it.id != state.notebook?.id }
            OptionDialog("Copy page to notebook", targets.map(Notebook::title), { picker = null }) {
                picker = null
                editor.duplicatePage(targets[it].id)
            }
        }
        "delete" -> AlertDialog(
            onDismissRequest = { picker = null },
            title = { Text("Delete page?") },
            text = { Text("The page and its annotations will be removed.") },
            confirmButton = {
                TextButton(onClick = { picker = null; editor.deletePage() }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { picker = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun PageStrip(state: EditorState, editor: EditorViewModel) {
    LazyRow(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(state.pages, key = PageEntity::id) { page ->
            Card(
                onClick = { editor.openPage(page.id) },
                enabled = !state.pageBusy,
                modifier = Modifier.width(82.dp).pointerInput(page.id, state.pageBusy) {
                    if (!state.pageBusy) {
                        var delta = 0f
                        val spacing = 90.dp.toPx()
                        detectDragGesturesAfterLongPress(
                            onDragStart = { delta = 0f },
                            onDragEnd = {
                                val shift = (delta / spacing).roundToInt()
                                if (shift != 0) editor.movePage(page.id, shift)
                            },
                        ) { change, drag ->
                            delta += drag.x
                            change.consume()
                        }
                    }
                },
            ) {
                val revision = if (state.page?.id == page.id) state.strokes to state.shapes else null
                PageImage(page, editor, 130, Modifier.fillMaxWidth().height(65.dp), revision)
                Text("Page ${page.index + 1}", Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
            }
        }
    }
}

@Composable
internal fun ContinuousPages(state: EditorState, editor: EditorViewModel, modifier: Modifier) {
    LazyColumn(modifier.padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        items(state.pages, key = PageEntity::id) { page ->
            Card(onClick = { editor.openPage(page.id) }) {
                Text("Page ${page.index + 1}", Modifier.padding(8.dp))
                PageImage(page, editor, 840, Modifier.fillMaxWidth().aspectRatio((page.width / page.height).coerceAtLeast(.18f)), 0)
            }
        }
    }
}

@Composable
private fun PageImage(page: PageEntity, editor: EditorViewModel, maxSide: Int, modifier: Modifier, revision: Any?) {
    val bitmap by produceState<Bitmap?>(null, page, maxSide, revision) {
        value = try {
            editor.thumbnail(page, maxSide)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
    }
    Box(modifier.background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
        bitmap?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize()) }
    }
}

@Composable
private fun PaperDialog(onDismiss: () -> Unit, onConfirm: (PaperSize, PageTemplate) -> Unit) {
    var paper by remember { mutableStateOf(PaperSize.A4) }
    var template by remember { mutableStateOf(PageTemplate.Blank) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Insert blank page") },
        text = {
            Column {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    PaperSize.entries.forEach { size ->
                        FilterChip(selected = paper == size, onClick = { paper = size }, label = { Text(size.name) })
                    }
                }
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    PageTemplate.entries.forEach { style ->
                        FilterChip(selected = template == style, onClick = { template = style }, label = { Text(style.name) })
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onConfirm(paper, template) }) { Text("Add page") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun OptionDialog(title: String, options: List<String>, onDismiss: () -> Unit, onPick: (Int) -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            if (options.isEmpty()) Text("No other notebooks")
            else LazyColumn(Modifier.height(210.dp)) {
                items(options.size) { index ->
                    TextButton(onClick = { onPick(index) }) { Text(options[index]) }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
