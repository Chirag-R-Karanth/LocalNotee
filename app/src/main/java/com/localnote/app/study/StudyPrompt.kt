package com.localnote.app.study

internal fun buildNotesPrompt(title: String, notes: List<NoteMatch>): String = buildString {
    appendLine("Using only the notes below, return one JSON object without Markdown or commentary.")
    appendLine("Use the following structure and omit any section the notes cannot support.")
    appendLine("""{"version":1,"flashcards":[{"front":"question","back":"answer","deck":"topic"}],"quiz":[{"prompt":"question","choices":["choice one","choice two"],"answer":"choice one"}],"mindMap":{"label":"topic","children":[{"label":"subtopic"}]}}""")
    appendLine("For short-answer questions, omit choices. A multiple-choice answer must exactly match one choice.")
    appendLine()
    appendLine(title)
    notes.forEach { note ->
        appendLine()
        appendLine("Page ${note.pageIndex + 1} · ${note.kind}")
        appendLine(note.excerpt)
    }
}
