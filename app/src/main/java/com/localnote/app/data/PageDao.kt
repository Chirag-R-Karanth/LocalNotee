package com.localnote.app.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface PageDao {
    @Insert
    suspend fun insert(page: PageEntity)

    @Query("SELECT EXISTS(SELECT 1 FROM pages WHERE id = :pageId)")
    suspend fun exists(pageId: String): Boolean

    @Query("SELECT * FROM pages WHERE notebookId = :notebookId ORDER BY `index`")
    fun observeForNotebook(notebookId: String): Flow<List<PageEntity>>
}
