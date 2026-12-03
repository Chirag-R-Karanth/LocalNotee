package com.localnote.app.data

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "bookmarks",
    foreignKeys = [
        ForeignKey(NotebookEntity::class, ["id"], ["notebookId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(PageEntity::class, ["id"], ["pageId"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("notebookId"), Index(value = ["pageId"], unique = true)],
)
data class BookmarkEntity(
    @PrimaryKey val id: String,
    val notebookId: String,
    val pageId: String,
    val title: String,
)

@Entity(
    tableName = "audio_clips",
    foreignKeys = [
        ForeignKey(NotebookEntity::class, ["id"], ["notebookId"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("notebookId")],
)
data class AudioClipEntity(
    @PrimaryKey val id: String,
    val notebookId: String,
    val filePath: String,
    val startedAt: Long,
    val durationMs: Long,
)
