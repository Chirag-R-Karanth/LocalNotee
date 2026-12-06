package com.localnote.app.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface NotebookDao {
    @Query("SELECT * FROM notebooks ORDER BY updatedAt DESC, id")
    fun observeAll(): Flow<List<NotebookEntity>>

    @Query("SELECT sourcePdfUri FROM notebooks WHERE id = :id")
    suspend fun pdfSource(id: String): String?

    @Insert
    suspend fun insert(notebook: NotebookEntity)

    @Query("UPDATE notebooks SET title = :title, updatedAt = :now WHERE id = :id")
    suspend fun rename(id: String, title: String, now: Long)

    @Query("UPDATE notebooks SET updatedAt = :now WHERE id = (SELECT notebookId FROM pages WHERE id = :pageId)")
    suspend fun touchByPage(pageId: String, now: Long)

    @Query("UPDATE notebooks SET folder = :folder WHERE id = :id")
    suspend fun move(id: String, folder: String)

    @Query("UPDATE notebooks SET favorite = NOT favorite WHERE id = :id")
    suspend fun favorite(id: String)

    @Query("UPDATE notebooks SET lastOpenedAt = :now WHERE id = :id")
    suspend fun markOpened(id: String, now: Long)

    @Query("DELETE FROM notebooks WHERE id = :id")
    suspend fun delete(id: String)
}
