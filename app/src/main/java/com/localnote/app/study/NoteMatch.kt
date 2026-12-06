package com.localnote.app.study

data class NoteMatch(
    val notebookId: String,
    val pageId: String?,
    val pageIndex: Int,
    val kind: String,
    val excerpt: String,
)
