package com.localnote.app.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.localnote.app.R
import com.localnote.app.domain.Notebook

@Composable
fun LibraryScreen(
    state: LibraryState,
    onOpen: (Notebook) -> Unit,
    onCreate: (String) -> Unit,
    onImport: () -> Unit,
    onRename: (String, String) -> Unit,
    onDelete: (String) -> Unit,
    onErrorShown: () -> Unit,
) {
    val snackbar = remember { SnackbarHostState() }
    val message = state.error?.let { stringResource(it) }
    LaunchedEffect(message) {
        if (message != null) {
            snackbar.showSnackbar(message)
            onErrorShown()
        }
    }
    var dialog by remember { mutableStateOf<LibraryDialog?>(null) }

    Scaffold(snackbarHost = { SnackbarHost(snackbar) }) { inset ->
        Column(
            modifier = Modifier.fillMaxSize().padding(inset).padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    stringResource(R.string.app_name),
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.headlineMedium,
                )
                Button(onClick = { dialog = LibraryDialog.Create }, enabled = !state.loading && !state.saving) {
                    Text(stringResource(R.string.new_notebook))
                }
            }
            TextButton(onClick = onImport, enabled = !state.loading && !state.saving) { Text("Import PDF") }
            when {
                state.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
                state.notebooks.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(stringResource(R.string.no_notebooks), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                else -> LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(state.notebooks, key = Notebook::id) { notebook ->
                        NotebookRow(
                            notebook,
                            enabled = !state.saving,
                            onOpen = { onOpen(notebook) },
                            onRename = { dialog = LibraryDialog.Rename(notebook) },
                            onDelete = { dialog = LibraryDialog.Delete(notebook) },
                        )
                    }
                }
            }
        }
    }

    LibraryDialogs(
        dialog = dialog,
        onDismiss = { dialog = null },
        onCreate = onCreate,
        onRename = onRename,
        onDelete = onDelete,
    )
}

@Composable
private fun NotebookRow(
    notebook: Notebook,
    enabled: Boolean,
    onOpen: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
) {
    Card(onClick = onOpen, modifier = Modifier.fillMaxWidth(), enabled = enabled) {
        Row(
            Modifier.padding(start = 12.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(Modifier.size(width = 28.dp, height = 38.dp).background(Color(notebook.coverColor), RoundedCornerShape(4.dp)))
            Text(notebook.title, Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
            TextButton(onClick = onRename, enabled = enabled) { Text(stringResource(R.string.rename_notebook)) }
            TextButton(onClick = onDelete, enabled = enabled) { Text(stringResource(R.string.delete_notebook)) }
        }
    }
}
