package com.localnote.app.ui.library

import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import com.localnote.app.R
import com.localnote.app.data.LocalNoteRepository
import com.localnote.app.domain.Notebook

internal sealed interface LibraryDialog {
    data object Create : LibraryDialog
    data class Rename(val notebook: Notebook) : LibraryDialog
    data class Move(val notebook: Notebook) : LibraryDialog
    data class Delete(val notebook: Notebook) : LibraryDialog
}

@Composable
internal fun LibraryDialogs(
    dialog: LibraryDialog?,
    onDismiss: () -> Unit,
    onCreate: (String) -> Unit,
    onRename: (String, String) -> Unit,
    onDelete: (String) -> Unit,
    onMove: (String, String) -> Unit,
) {
    when (dialog) {
        LibraryDialog.Create -> TitleDialog("", R.string.new_notebook, R.string.create, onDismiss, onCreate)
        is LibraryDialog.Rename -> TitleDialog(
            dialog.notebook.title, R.string.rename_notebook, R.string.save, onDismiss,
        ) { onRename(dialog.notebook.id, it) }
        is LibraryDialog.Move -> {
            var folder by rememberSaveable(dialog.notebook.id) { mutableStateOf(dialog.notebook.folder) }
            AlertDialog(
                onDismissRequest = onDismiss,
                title = { Text("Move notebook") },
                text = {
                    OutlinedTextField(folder, { if (it.length <= 80) folder = it }, singleLine = true,
                        label = { Text("Folder name") },
                        supportingText = { Text("Leave blank to move to the library root.") },
                    )
                },
                confirmButton = { TextButton(onClick = { onMove(dialog.notebook.id, folder); onDismiss() }) { Text("Move") } },
                dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
            )
        }
        is LibraryDialog.Delete -> AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(stringResource(R.string.delete_confirmation_title)) },
            text = { Text(stringResource(R.string.delete_confirmation_body, dialog.notebook.title)) },
            confirmButton = {
                TextButton(onClick = {
                    onDelete(dialog.notebook.id)
                    onDismiss()
                }) { Text(stringResource(R.string.delete_notebook)) }
            },
            dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
        )
        null -> Unit
    }
}

@Composable
private fun TitleDialog(
    initial: String,
    heading: Int,
    confirm: Int,
    onDismiss: () -> Unit,
    onSubmit: (String) -> Unit,
) {
    var title by rememberSaveable(initial) { mutableStateOf(initial) }
    val focus = remember { FocusRequester() }
    val submit = {
        if (title.isNotBlank()) {
            onSubmit(title)
            onDismiss()
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(heading)) },
        text = {
            OutlinedTextField(
                value = title,
                onValueChange = { if (it.length <= LocalNoteRepository.MAX_TITLE_LENGTH) title = it },
                label = { Text(stringResource(R.string.notebook_title)) },
                modifier = Modifier.focusRequester(focus),
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { submit() }),
            )
            LaunchedEffect(Unit) { focus.requestFocus() }
        },
        confirmButton = {
            TextButton(
                enabled = title.isNotBlank(),
                onClick = submit,
            ) { Text(stringResource(confirm)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
