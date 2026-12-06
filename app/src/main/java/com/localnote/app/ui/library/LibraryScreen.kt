package com.localnote.app.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.localnote.app.R
import com.localnote.app.LocalNoteApplication
import kotlinx.coroutines.flow.flowOf
import com.localnote.app.domain.Notebook

@Composable
fun LibraryScreen(
    state: LibraryState,
    onOpen: (Notebook, String?) -> Unit,
    onCreate: (String) -> Unit,
    onImport: () -> Unit,
    onImages: () -> Unit,
    onRestore: () -> Unit,
    onRename: (String, String) -> Unit,
    onDelete: (String) -> Unit,
    onErrorShown: () -> Unit,
    onSettings: () -> Unit,
    onMove: (String, String) -> Unit,
    onFavorite: (String) -> Unit,
) {
    val snackbar = remember { SnackbarHostState() }
    val message = state.error?.let { stringResource(it) }
    LaunchedEffect(message) {
        if (message != null) {
            snackbar.showSnackbar(message)
            onErrorShown()
        }
    }
    val app = LocalContext.current.applicationContext as LocalNoteApplication
    var query by remember { mutableStateOf("") }
    val matches by remember(query) {
        if (query.isBlank()) flowOf(emptyList()) else app.repository.searchNotes(query.trim())
    }.collectAsState(emptyList())
    var filter by remember { mutableStateOf("All") }
    var folder by remember { mutableStateOf<String?>(null) }
    val folders = state.notebooks.map(Notebook::folder).filter(String::isNotBlank).distinct().sorted()
    val notebooks = state.notebooks.filter {
        when (filter) {
            "Favorites" -> it.favorite
            "Recents" -> it.lastOpenedAt > 0L
            else -> true
        } && (folder == null || it.folder == folder)
    }.let { if (filter == "Recents") it.sortedByDescending(Notebook::lastOpenedAt) else it }
    var dialog by remember { mutableStateOf<LibraryDialog?>(null) }

    Scaffold(snackbarHost = { SnackbarHost(snackbar) }) { inset ->
        Column(
            modifier = Modifier.fillMaxSize().padding(inset).padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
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
                TextButton(onClick = onSettings) { Text("Settings") }
            }
            Row(Modifier.horizontalScroll(rememberScrollState())) {
                TextButton(onClick = onImport, enabled = !state.loading && !state.saving) { Text("Import PDF") }
                TextButton(onClick = onImages, enabled = !state.loading && !state.saving) { Text("Import images") }
                TextButton(onClick = onRestore, enabled = !state.loading && !state.saving) { Text("Restore backup") }

            }
            if (state.notebooks.isNotEmpty()) OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(),
                label = { Text("Search notebooks and notes") }, singleLine = true)
            if (query.isBlank() && state.notebooks.isNotEmpty()) Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                listOf("All", "Favorites", "Recents").forEach { mode ->
                    FilterChip(selected = mode == filter && folder == null, onClick = { filter = mode; folder = null },
                        label = { Text(mode) })
                }
                folders.forEach { name ->
                    FilterChip(selected = folder == name, onClick = { filter = "All"; folder = name },
                        label = { Text(name) })
                }
            }
            when {
                query.isNotBlank() -> {
                    if (matches.isEmpty()) Text("No matches")
                    else LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(matches) { match ->
                            val notebook = state.notebooks.firstOrNull { it.id == match.notebookId }
                            Card(onClick = { notebook?.let { onOpen(it, match.pageId) } }, modifier = Modifier.fillMaxWidth()) {
                                Column(Modifier.padding(12.dp)) {
                                    Text(match.excerpt, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    if (match.pageId != null) Text(
                                        "${notebook?.title.orEmpty()} · Page ${match.pageIndex + 1} · ${match.kind}",
                                        style = MaterialTheme.typography.labelMedium,
                                    )
                                }
                            }
                        }
                    }
                }
                state.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
                state.notebooks.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(stringResource(R.string.no_notebooks), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                notebooks.isEmpty() -> Text("No notebooks in this view.")
                else -> LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(notebooks, key = Notebook::id) { notebook ->
                        NotebookRow(
                            notebook,
                            enabled = !state.saving,
                            onOpen = { onOpen(notebook, null) },
                            onRename = { dialog = LibraryDialog.Rename(notebook) },
                            onDelete = { dialog = LibraryDialog.Delete(notebook) },
                            onMove = { dialog = LibraryDialog.Move(notebook) },
                            onFavorite = { onFavorite(notebook.id) },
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
        onMove = onMove,
    )
}

@Composable
private fun NotebookRow(
    notebook: Notebook,
    enabled: Boolean,
    onOpen: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    onMove: () -> Unit,
    onFavorite: () -> Unit,
) {
    var actions by remember { mutableStateOf(false) }
    Card(onClick = onOpen, modifier = Modifier.fillMaxWidth(), enabled = enabled) {
        Row(
            Modifier.padding(start = 12.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(Modifier.size(width = 28.dp, height = 38.dp).background(Color(notebook.coverColor), RoundedCornerShape(4.dp)))
            Column(Modifier.weight(1f)) {
                Text(notebook.title, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.titleMedium)
                if (notebook.folder.isNotBlank()) {
                    Text(notebook.folder, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.labelMedium)
                }
            }
            Box {
                TextButton(onClick = { actions = true }, enabled = enabled) { Text("Actions") }
                DropdownMenu(expanded = actions, onDismissRequest = { actions = false }) {
                    DropdownMenuItem(text = { Text(if (notebook.favorite) "Remove favorite" else "Add to favorites") },
                        onClick = { actions = false; onFavorite() })
                    DropdownMenuItem(text = { Text("Move to folder") }, onClick = { actions = false; onMove() })
                    DropdownMenuItem(text = { Text(stringResource(R.string.rename_notebook)) }, onClick = { actions = false; onRename() })
                    DropdownMenuItem(text = { Text(stringResource(R.string.delete_notebook)) }, onClick = { actions = false; onDelete() })
                }
            }
        }
    }
}
