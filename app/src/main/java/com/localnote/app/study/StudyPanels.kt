package com.localnote.app.study

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import java.io.File
import androidx.compose.ui.unit.dp

@Composable
internal fun FlashcardPanel(
    cards: List<Flashcard>,
    storage: File,
    canAttach: Boolean,
    add: (Flashcard, Boolean) -> Unit,
    change: ((List<Flashcard>) -> List<Flashcard>) -> Unit,
) {
    var adding by remember { mutableStateOf(false) }
    var reviewing by remember { mutableStateOf(false) }
    var deck by remember { mutableStateOf<String?>(null) }
    val inDeck = if (deck == null) cards else cards.filter { it.deck == deck }
    val due = inDeck.filter { (it.schedule?.dueAt ?: 0L) <= System.currentTimeMillis() }
    val card = due.firstOrNull()
    var revealed by remember(card?.id) { mutableStateOf(false) }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TextButton(onClick = { adding = true }) { Text("New flashcard") }
        TextButton(onClick = { reviewing = !reviewing }, enabled = reviewing || due.isNotEmpty()) {
            Text(if (reviewing) "End review" else "Review due (${due.size})")
        }
    }
    if (cards.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        FilterChip(selected = deck == null, onClick = { deck = null }, label = { Text("All decks") })
        cards.map { it.deck }.distinct().sorted().forEach { value ->
            FilterChip(selected = value == deck, onClick = { deck = value }, label = { Text(value) })
        }
    }
    if (reviewing) {
        if (card == null) Text("No cards due in this deck.")
        else Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp)) {
                Text(card.front, style = MaterialTheme.typography.titleMedium)
                CardAttachment(card.image, storage)
                if (revealed) {
                    Text(card.back, Modifier.padding(vertical = 12.dp))
                    Row(Modifier.horizontalScroll(rememberScrollState())) {
                        Rating.entries.forEach { rating ->
                            TextButton(onClick = {
                                revealed = false
                                val now = System.currentTimeMillis()
                                change { list ->
                                    list.map { if (it.id == card.id) it.copy(schedule = Fsrs.review(it.schedule, rating, now)) else it }
                                }
                            }) { Text(rating.name) }
                        }
                    }
                } else TextButton(onClick = { revealed = true }) { Text("Show answer") }
            }
        }
    } else if (inDeck.isEmpty()) Text("No flashcards in this deck.")
    else LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items(inDeck, key = { it.id }) { item ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp)) {
                    Text(item.front, style = MaterialTheme.typography.titleMedium)
                    Text(item.back)
                    CardAttachment(item.image, storage)
                }
            }
        }
    }
    if (adding) {
        var front by remember { mutableStateOf("") }
        var back by remember { mutableStateOf("") }
        var group by remember { mutableStateOf(deck ?: "Default") }
        var attach by remember { mutableStateOf(false) }
        StudyEntryDialog("New flashcard", { adding = false },
            front.isNotBlank() && back.isNotBlank() && group.isNotBlank(), {
                add(Flashcard(front.trim(), back.trim(), deck = group.trim()), attach)
                adding = false
            },
        ) {
            OutlinedTextField(front, { if (it.length <= 4000) front = it }, label = { Text("Front") })
            OutlinedTextField(back, { if (it.length <= 4000) back = it }, label = { Text("Back") })
            OutlinedTextField(group, { if (it.length <= 120) group = it }, label = { Text("Deck") }, singleLine = true)
            if (canAttach) Row {
                Checkbox(checked = attach, onCheckedChange = { attach = it })
                Text("Attach selected page region", Modifier.padding(top = 12.dp))
            }
        }
    }
}

@Composable
private fun CardAttachment(name: String?, storage: File) {
    if (name == null) return
    val image = remember(name) { BitmapFactory.decodeFile(File(storage, "card-images/$name").absolutePath)?.asImageBitmap() }
    if (image != null) Image(image, contentDescription = "Attached page region",
        modifier = Modifier.fillMaxWidth().heightIn(max = 180.dp))
}

@Composable
internal fun QuizPanel(questions: List<QuizItem>, add: (QuizItem) -> Unit) {
    var adding by remember { mutableStateOf(false) }
    var current by remember { mutableStateOf<Int?>(null) }
    var score by remember { mutableStateOf(0) }
    val index = current
    Row {
        TextButton(onClick = { adding = true }) { Text("New question") }
        TextButton(enabled = questions.isNotEmpty(), onClick = {
            current = if (index == null) 0 else null
            score = 0
        }) { Text(if (index == null) "Start quiz" else "End quiz") }
    }
    val question = index?.let { questions.getOrNull(it) }
    when {
        question != null -> {
            var response by remember(index) { mutableStateOf("") }
            var checked by remember(index) { mutableStateOf(false) }
            val position = requireNotNull(index)
            Text("Question ${position + 1} of ${questions.size}")
            Text(question.prompt, style = MaterialTheme.typography.titleMedium)
            if (question.choices.isEmpty()) {
                OutlinedTextField(response, { response = it }, enabled = !checked, label = { Text("Your answer") })
            } else Column(Modifier.heightIn(max = 260.dp).verticalScroll(rememberScrollState())) {
                question.choices.forEach { choice ->
                    FilterChip(selected = choice == response, onClick = { response = choice }, enabled = !checked, label = { Text(choice) })
                }
            }
            if (checked) {
                Text(if (response.trim().equals(question.answer, ignoreCase = question.choices.isEmpty())) "Correct" else "Answer: ${question.answer}")
                TextButton(onClick = { current = position + 1 }) { Text("Next question") }
            } else TextButton(enabled = response.isNotBlank(), onClick = {
                if (response.trim().equals(question.answer, ignoreCase = question.choices.isEmpty())) score++
                checked = true
            }) { Text("Check answer") }
        }
        index != null -> Text("Score: $score / ${questions.size}")
        questions.isEmpty() -> Text("No quiz questions yet.")
        else -> LazyColumn {
            items(questions) { Text(it.prompt, Modifier.padding(vertical = 8.dp)) }
        }
    }
    if (adding) {
        var prompt by remember { mutableStateOf("") }
        var answer by remember { mutableStateOf("") }
        var choicesText by remember { mutableStateOf("") }
        val choices = choicesText.lines().map(String::trim).filter(String::isNotEmpty)
        val valid = prompt.isNotBlank() && answer.isNotBlank() &&
            (choices.isEmpty() || choices.size in 2..6 && choices.distinct().size == choices.size && answer.trim() in choices && choices.all { it.length <= 1000 })
        StudyEntryDialog("New quiz question", { adding = false }, valid, {
            add(QuizItem(prompt.trim(), choices, answer.trim()))
            adding = false
        }) {
            OutlinedTextField(prompt, { if (it.length <= 4000) prompt = it }, label = { Text("Question") })
            OutlinedTextField(choicesText, { if (it.length <= 6006) choicesText = it }, label = { Text("Choices, one per line (optional)") })
            OutlinedTextField(answer, { if (it.length <= 1000) answer = it }, label = { Text("Answer") })
        }
    }
}

@Composable
internal fun StudyEntryDialog(
    title: String,
    close: () -> Unit,
    valid: Boolean,
    save: () -> Unit,
    fields: @Composable () -> Unit,
) {
    AlertDialog(
        onDismissRequest = close,
        title = { Text(title) },
        text = { Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) { fields() } },
        confirmButton = { TextButton(onClick = save, enabled = valid) { Text("Save") } },
        dismissButton = { TextButton(onClick = close) { Text("Cancel") } },
    )
}
