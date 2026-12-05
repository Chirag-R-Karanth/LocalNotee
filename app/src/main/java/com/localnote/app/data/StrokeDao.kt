package com.localnote.app.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface StrokeDao {
    @Insert
    suspend fun insertAll(strokes: List<StrokeEntity>)

    @Query("SELECT * FROM strokes WHERE pageId = :pageId ORDER BY createdAt, rowid")
    fun observeForPage(pageId: String): Flow<List<StrokeEntity>>

    @Query("SELECT * FROM strokes WHERE pageId = :pageId ORDER BY createdAt, rowid")
    suspend fun list(pageId: String): List<StrokeEntity>

    @Query("SELECT pointsBlobRef FROM strokes WHERE pageId = :pageId AND id IN (:ids)")
    suspend fun referencesForStrokes(pageId: String, ids: List<String>): List<String>

    @Query("SELECT strokes.pointsBlobRef FROM strokes JOIN pages ON strokes.pageId = pages.id WHERE pages.notebookId = :notebookId")
    suspend fun referencesForNotebook(notebookId: String): List<String>

    @Query("SELECT pointsBlobRef FROM strokes WHERE pageId = :pageId")
    suspend fun referencesForPage(pageId: String): List<String>

    @Query("SELECT pointsBlobRef FROM strokes")
    suspend fun allReferences(): List<String>

    @Query("DELETE FROM strokes WHERE pageId = :pageId AND id IN (:ids)")
    suspend fun deleteAll(pageId: String, ids: List<String>)
}
