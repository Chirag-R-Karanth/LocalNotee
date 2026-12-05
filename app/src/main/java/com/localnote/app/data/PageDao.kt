package com.localnote.app.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface PageDao {
    @Insert
    suspend fun insert(page: PageEntity)

    @Insert
    suspend fun insertAll(pages: List<PageEntity>)

    @Query("SELECT * FROM pages WHERE notebookId = :notebookId ORDER BY `index`")
    suspend fun list(notebookId: String): List<PageEntity>

    @Query("SELECT * FROM pages WHERE id = :id")
    suspend fun find(id: String): PageEntity?

    @Query("UPDATE pages SET `index` = -1 - `index` WHERE notebookId = :notebookId")
    suspend fun stageOrder(notebookId: String)

    @Query("UPDATE pages SET `index` = :index WHERE id = :id")
    suspend fun setIndex(id: String, index: Int)

    @Query("DELETE FROM pages WHERE id = :id")
    suspend fun delete(id: String)

    @Query("UPDATE pages SET height = MAX(height, :height) WHERE id = :id AND extendable = 1")
    suspend fun grow(id: String, height: Float)

    @Query("UPDATE pages SET template = :template WHERE id = :id AND pdfPageIndex IS NULL")
    suspend fun setTemplate(id: String, template: com.localnote.app.domain.PageTemplate)

    @Query("SELECT EXISTS(SELECT 1 FROM pages WHERE id = :pageId)")
    suspend fun exists(pageId: String): Boolean

    @Query("SELECT * FROM pages WHERE notebookId = :notebookId ORDER BY `index`")
    fun observeForNotebook(notebookId: String): Flow<List<PageEntity>>
}
