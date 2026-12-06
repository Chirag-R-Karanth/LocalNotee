package com.localnote.app.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface ObjectsDao {
    @Query("SELECT * FROM shapes WHERE pageId = :pageId ORDER BY rowid")
    fun observeShapes(pageId: String): Flow<List<ShapeObjectEntity>>

    @Query("SELECT * FROM stickies WHERE pageId = :pageId ORDER BY rowid")
    fun observeStickies(pageId: String): Flow<List<StickyNoteEntity>>

    @Query("SELECT * FROM text_boxes WHERE pageId = :pageId ORDER BY rowid")
    fun observeTextBoxes(pageId: String): Flow<List<TextBoxEntity>>

    @Query("SELECT * FROM images WHERE pageId = :pageId ORDER BY rowid")
    fun observeImages(pageId: String): Flow<List<ImageObjectEntity>>

    @Query("SELECT * FROM bookmarks WHERE notebookId = :notebookId ORDER BY rowid")
    fun observeBookmarks(notebookId: String): Flow<List<BookmarkEntity>>

    @Query("SELECT stickies.* FROM stickies JOIN pages ON pages.id = stickies.pageId WHERE pages.notebookId = :notebookId ORDER BY pages.`index`, stickies.rowid")
    fun observeComments(notebookId: String): Flow<List<StickyNoteEntity>>

    @Query("SELECT * FROM audio_clips WHERE notebookId = :notebookId ORDER BY startedAt, id")
    fun observeAudio(notebookId: String): Flow<List<AudioClipEntity>>

    @Query("SELECT EXISTS(SELECT 1 FROM audio_clips WHERE id = :id)")
    suspend fun hasAudio(id: String): Boolean

    @Upsert suspend fun save(shape: ShapeObjectEntity)
    @Upsert suspend fun save(sticky: StickyNoteEntity)
    @Upsert suspend fun save(textBox: TextBoxEntity)
    @Upsert suspend fun save(image: ImageObjectEntity)
    @Upsert suspend fun save(bookmark: BookmarkEntity)
    @Upsert suspend fun save(audio: AudioClipEntity)

    @Delete suspend fun delete(shape: ShapeObjectEntity)
    @Delete suspend fun delete(sticky: StickyNoteEntity)
    @Delete suspend fun delete(textBox: TextBoxEntity)
    @Delete suspend fun delete(image: ImageObjectEntity)
    @Delete suspend fun delete(bookmark: BookmarkEntity)
    @Delete suspend fun delete(audio: AudioClipEntity)
}
