package com.localnote.app.data

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [
        NotebookEntity::class, PageEntity::class, StrokeEntity::class, ShapeObjectEntity::class,
        StickyNoteEntity::class, TextBoxEntity::class, ImageObjectEntity::class,
        BookmarkEntity::class, AudioClipEntity::class, StudyEntity::class,
    ],
    version = 5,
    exportSchema = true,
)
abstract class LocalNoteDatabase : RoomDatabase() {
    abstract fun notebooks(): NotebookDao
    abstract fun pages(): PageDao
    abstract fun strokes(): StrokeDao
    abstract fun noteSearch(): NoteSearchDao
    abstract fun study(): StudyDao
    abstract fun objects(): ObjectsDao
}
