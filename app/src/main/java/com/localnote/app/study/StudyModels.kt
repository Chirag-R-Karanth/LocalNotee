package com.localnote.app.study

import java.util.UUID

internal data class Flashcard(
    val front: String,
    val back: String,
    val schedule: Schedule? = null,
    val id: String = UUID.randomUUID().toString(),
    val deck: String = "Default",
    val image: String? = null,
)

internal data class QuizItem(
    val prompt: String,
    val choices: List<String>,
    val answer: String,
)

internal data class MindNode(
    val label: String,
    val children: List<MindNode> = emptyList(),
    val color: Int = 0xff365a85.toInt(),
    val x: Float = 0f,
    val y: Float = 0f,
)

internal data class StudyContent(
    val flashcards: List<Flashcard> = emptyList(),
    val quiz: List<QuizItem> = emptyList(),
    val mindMap: MindNode? = null,
)
