package com.localnote.app.data

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Entity(
    tableName = "study",
    foreignKeys = [ForeignKey(NotebookEntity::class, ["id"], ["notebookId"], onDelete = ForeignKey.CASCADE)],
)
data class StudyEntity(@PrimaryKey val notebookId: String, val content: String)

@Dao
interface StudyDao {
    @Query("SELECT * FROM study WHERE notebookId = :id")
    fun observe(id: String): Flow<StudyEntity?>

    @Query("SELECT * FROM study WHERE notebookId = :id")
    suspend fun find(id: String): StudyEntity?

    @Upsert suspend fun save(item: StudyEntity)
}
