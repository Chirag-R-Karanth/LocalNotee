package com.localnote.app.domain

data class Notebook(
    val id: String,
    val title: String,
    val createdAt: Long,
    val updatedAt: Long,
    val sourcePdfUri: String?,
    val coverColor: Int,
    val folder: String = "",
    val favorite: Boolean = false,
    val lastOpenedAt: Long = 0L,
)
