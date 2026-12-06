package com.localnote.app.ui.editor

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.localnote.app.data.PageItem
import com.localnote.app.ink.InkPoint

internal enum class ItemMode(val hint: String) {
    Sticky("Tap the page to place a sticky note"),
    Text("Tap the page to place a text box"),
    Files("Tap the page to place an image"),
    Camera("Tap the page to place a photo"),
    Select("Tap an object to select it"),
}

internal data class TextDraft(val point: InkPoint?, val item: PageItem?, val sticky: Boolean)

@Composable
internal fun ObjectTools(
    state: EditorState,
    editor: EditorViewModel,
    mode: ItemMode?,
    onMode: (ItemMode?) -> Unit,
    onEdit: (PageItem) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    var panel by remember { mutableStateOf<String?>(null) }
    val page = state.page ?: return
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
    ) {
        Box {
            TextButton(onClick = { open = true }, enabled = !state.pageBusy) { Text("Objects") }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                val modes = listOf(
                    ItemMode.Sticky to "Sticky note", ItemMode.Text to "Text box",
                    ItemMode.Files to "Image from files", ItemMode.Camera to "Take photo",
                    ItemMode.Select to "Select object",
                )
                for ((value, label) in modes) {
                    DropdownMenuItem(
                        text = { Text(label) },
                        onClick = { open = false; editor.clearSelection(); onMode(value) },
                    )
                }
                val bookmarked = state.bookmarks.any { it.pageId == page.id }
                DropdownMenuItem(
                    text = { Text(if (bookmarked) "Remove bookmark" else "Bookmark this page") },
                    onClick = { open = false; editor.toggleBookmark() },
                )
                DropdownMenuItem(text = { Text("Bookmarks") }, onClick = { open = false; panel = "Bookmarks" })
                if (state.outline.isNotEmpty()) {
                    DropdownMenuItem(text = { Text("PDF outline") }, onClick = { open = false; panel = "PDF outline" })
                }
                DropdownMenuItem(text = { Text("Comments") }, onClick = {
                    open = false
                    editor.refreshComments()
                    panel = "Comments"
                })
            }
        }
        val selected = state.items.singleOrNull { it.id in state.selection }
        if (mode != null) {
            TextButton(onClick = { onMode(null); editor.clearSelection() }) { Text("Done") }
            if (selected == null) Text(mode.hint)
        }
        if (selected != null && mode == ItemMode.Select) {
            if (selected !is PageItem.Image) TextButton(onClick = { onEdit(selected) }) { Text("Edit") }
            if (selected is PageItem.Sticky) {
                TextButton(onClick = {
                    editor.saveItem(PageItem.Sticky(selected.row.copy(collapsed = !selected.row.collapsed)))
                }) { Text(if (selected.row.collapsed) "Expand" else "Collapse") }
            } else {
                TextButton(onClick = { editor.resizeSelection(1.25f) }) { Text("Enlarge") }
                TextButton(onClick = { editor.resizeSelection(.8f) }) { Text("Shrink") }
                TextButton(onClick = editor::rotateSelection) { Text("Rotate") }
            }
            TextButton(onClick = editor::deleteSelection) { Text("Delete object") }
        }
    }

    val active = panel
    if (active != null) {
        AlertDialog(
            onDismissRequest = { panel = null },
            title = { Text(active) },
            text = {
                if (active == "Comments") {
                    if (state.comments.isEmpty()) Text("No comments")
                    else LazyColumn {
                        items(state.comments, key = { it.id }) { note ->
                            val index = state.pages.firstOrNull { it.id == note.pageId }?.index ?: 0
                            TextButton(onClick = {
                                panel = null
                                editor.openPage(note.pageId)
                                editor.selectItem(note.id)
                                onMode(ItemMode.Select)
                            }) { Text("Page ${index + 1} · ${note.text}") }
                        }
                    }
                } else if (active == "PDF outline") {
                    LazyColumn {
                        items(state.outline) { entry ->
                            val target = state.pages.firstOrNull {
                                it.pdfPageIndex == entry.pageIndex && (it.pdfSourceUri ?: state.notebook?.sourcePdfUri) == state.notebook?.sourcePdfUri
                            }
                            TextButton(
                                enabled = target != null,
                                onClick = { panel = null; target?.let { editor.openPage(it.id) } },
                            ) { Text("  ".repeat(entry.depth.coerceAtMost(6)) + entry.title) }
                        }
                    }
                } else if (state.bookmarks.isEmpty()) Text("No bookmarks")
                else LazyColumn {
                    items(state.bookmarks, key = { it.id }) { bookmark ->
                        TextButton(onClick = { panel = null; editor.openPage(bookmark.pageId) }) {
                            Text(bookmark.title)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { panel = null }) { Text("Close") } },
        )
    }
}

@Composable
internal fun ObjectTextDialog(draft: TextDraft, editor: EditorViewModel, onDismiss: () -> Unit) {
    val existing = draft.item
    var text by remember(existing) {
        mutableStateOf(when (existing) {
            is PageItem.Sticky -> existing.row.text
            is PageItem.Text -> existing.row.text
            else -> ""
        })
    }
    val colors = listOf(0xffffe089.toInt(), 0xffa9decc.toInt(), 0xfff6bacc.toInt(), 0xffbfcbff.toInt())
    var color by remember(existing) { mutableStateOf((existing as? PageItem.Sticky)?.row?.color ?: colors.first()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (draft.sticky) "Sticky note" else "Text box") },
        text = {
            androidx.compose.foundation.layout.Column {
                OutlinedTextField(
                    text, { if (it.length <= 4000) text = it },
                    label = { Text(if (draft.sticky) "Comment" else "Text") },
                )
                if (draft.sticky) TextButton(onClick = { color = colors[(colors.indexOf(color) + 1) % colors.size] }) {
                    Text(listOf("Yellow", "Mint", "Pink", "Lavender")[colors.indexOf(color).coerceAtLeast(0)])
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = text.isNotBlank(),
                onClick = {
                    when (existing) {
                        is PageItem.Sticky -> editor.saveItem(PageItem.Sticky(existing.row.copy(text = text, color = color)))
                        is PageItem.Text -> editor.saveItem(PageItem.Text(existing.row.copy(text = text)))
                        else -> draft.point?.let { if (draft.sticky) editor.addSticky(it, text, color) else editor.addText(it, text) }
                    }
                    onDismiss()
                },
            ) { Text("Save object") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
