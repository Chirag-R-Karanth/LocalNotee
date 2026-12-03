package com.localnote.app.ui.editor

import androidx.activity.compose.BackHandler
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
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.localnote.app.R
import com.localnote.app.ink.InkPageView

@Composable
internal fun EditorScreen(state: EditorState, saveFailed: Boolean, editor: EditorViewModel) {
    val notebook = state.notebook ?: return
    BackHandler(onBack = editor::close)
    Scaffold { inset ->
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
                    selected = state.fingerDraw,
                    onClick = editor::toggleFingerDraw,
                    label = { Text(stringResource(R.string.finger_draw)) },
                )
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
            if (page != null) {
                key(page.id) {
                    AndroidView(
                        modifier = Modifier.fillMaxWidth().weight(1f),
                        factory = { context -> InkPageView(context, page, editor::add) },
                        update = { canvas ->
                            canvas.fingerDraw = state.fingerDraw
                            canvas.show(state.strokes)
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
