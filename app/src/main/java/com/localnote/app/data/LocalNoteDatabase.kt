package com.localnote.app.data

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [
        NotebookEntity::class, PageEntity::class, StrokeEntity::class, ShapeObjectEntity::class,
        StickyNoteEntity::class, TextBoxEntity::class, ImageObjectEntity::class,
        BookmarkEntity::class, AudioClipEntity::class,
    ],
    version = 2,
    exportSchema = true,
)
abstract class LocalNoteDatabase : RoomDatabase() {
    abstract fun notebooks(): NotebookDao
    abstract fun pages(): PageDao
    abstract fun strokes(): StrokeDao
    abstract fun objects(): ObjectsDao
}
