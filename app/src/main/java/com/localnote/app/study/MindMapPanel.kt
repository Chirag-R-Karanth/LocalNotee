package com.localnote.app.study

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

private data class MapRow(val path: List<Int>, val node: MindNode, val position: Offset)

@Composable
internal fun MindMapPanel(root: MindNode?, change: ((MindNode?) -> MindNode?) -> Unit) {
    var selected by remember(root?.label) { mutableStateOf<List<Int>>(emptyList()) }
    var collapsed by remember { mutableStateOf<Set<List<Int>>>(emptySet()) }
    var draft by remember { mutableStateOf<String?>(null) }
    var scale by remember { mutableStateOf(1f) }
    var origin by remember { mutableStateOf(Offset(16f, 28f)) }
    val density = LocalDensity.current.density
    val currentScale by rememberUpdatedState(scale)
    Row(Modifier.horizontalScroll(rememberScrollState())) {
        if (root == null) TextButton(onClick = { draft = "New mind map" }) { Text("New mind map") }
        else {
            TextButton(onClick = { draft = "Add child" }) { Text("Add child") }
            TextButton(onClick = { draft = "Add sibling" }, enabled = selected.isNotEmpty()) { Text("Add sibling") }
            TextButton(onClick = {
                collapsed = if (selected in collapsed) collapsed - setOf(selected) else collapsed + setOf(selected)
            }) { Text(if (selected in collapsed) "Expand branch" else "Collapse branch") }
            TextButton(onClick = {
                val colors = listOf(0xff365a85.toInt(), 0xff356d5b.toInt(), 0xff9a4d54.toInt(), 0xff6c4b98.toInt())
                change { tree -> tree?.editAt(selected) { it.copy(color = colors[(colors.indexOf(it.color) + 1) % colors.size]) } }
            }) { Text("Color") }
        }
    }
    if (root == null) Text("Create a topic to start a mind map.")
    else {
        val rows = remember(root, collapsed) {
            buildList {
                fun addNode(node: MindNode, path: List<Int>) {
                    add(MapRow(path, node, Offset(path.size * 160f + node.x, size * 56f + node.y)))
                    if (path !in collapsed) node.children.forEachIndexed { index, child -> addNode(child, path + index) }
                }
                addNode(root, emptyList())
            }
        }
        Box(Modifier.fillMaxSize().clipToBounds().pointerInput(Unit) {
            detectTransformGestures { centroid, pan, zoom, _ ->
                val at = centroid / density
                val next = (scale * zoom).coerceIn(.5f, 2.5f)
                origin = at + (origin - at) * (next / scale) + pan / density
                scale = next
            }
        }) {
            val ink = MaterialTheme.colorScheme.outline
            val byPath = remember(rows) { rows.associateBy(MapRow::path) }
            Canvas(Modifier.fillMaxSize()) {
                for (row in rows) {
                    if (row.path.isEmpty()) continue
                    val parent = byPath[row.path.dropLast(1)] ?: continue
                    val from = origin + (parent.position + Offset(140f, 20f)) * scale
                    val to = origin + (row.position + Offset(0f, 20f)) * scale
                    drawLine(ink, from * density, to * density, 1.5.dp.toPx())
                }
            }
            for (row in rows) {
                var delta by remember(row.path, row.position) { mutableStateOf(Offset.Zero) }
                val at = (origin + (row.position + delta) * scale) * density
                Surface(
                    modifier = Modifier.offset { IntOffset(at.x.roundToInt(), at.y.roundToInt()) }
                        .width((140 * scale).dp).clickable { selected = row.path }
                        .pointerInput(row.path) {
                            detectDragGestures(
                                onDragStart = { selected = row.path },
                                onDragCancel = { delta = Offset.Zero },
                                onDragEnd = {
                                    val shift = delta
                                    change { tree ->
                                        tree?.editAt(row.path) {
                                            it.copy(x = (it.x + shift.x).coerceIn(-10_000f, 10_000f),
                                                y = (it.y + shift.y).coerceIn(-10_000f, 10_000f))
                                        }
                                    }
                                    delta = Offset.Zero
                                },
                            ) { event, move ->
                                event.consume()
                                delta += move / (density * currentScale)
                            }
                        },
                    shape = RoundedCornerShape(8.dp),
                    color = Color(row.node.color),
                    tonalElevation = if (selected == row.path) 6.dp else 0.dp,
                    border = if (selected == row.path) androidx.compose.foundation.BorderStroke(2.dp, ink) else null,
                ) {
                    Text(row.node.label, Modifier.padding(8.dp), color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
    draft?.let { title ->
        var label by remember(title) { mutableStateOf("") }
        StudyEntryDialog(title, { draft = null }, label.isNotBlank(), {
            val target = if (title == "Add sibling") selected.dropLast(1) else selected
            val node = MindNode(label.trim())
            change { tree ->
                if (tree == null) node else {
                    require(tree.countNodes() < 500 && target.size < 19) { "Mind map limit reached." }
                    tree.editAt(target) { it.copy(children = it.children + node) }
                }
            }
            collapsed = collapsed - setOf(target)
            draft = null
        }) {
            Column { OutlinedTextField(label, { if (it.length <= 250) label = it }, label = { Text("Node label") }) }
        }
    }
}

private fun MindNode.countNodes(): Int = 1 + children.sumOf { it.countNodes() }

private fun MindNode.editAt(path: List<Int>, edit: (MindNode) -> MindNode): MindNode {
    val index = path.firstOrNull() ?: return edit(this)
    return copy(children = children.mapIndexed { i, child -> if (i == index) child.editAt(path.drop(1), edit) else child })
}
