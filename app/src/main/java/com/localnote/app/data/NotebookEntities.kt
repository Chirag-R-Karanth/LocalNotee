package com.localnote.app.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.localnote.app.domain.Notebook
import com.localnote.app.domain.PageTemplate

@Entity(tableName = "notebooks")
data class NotebookEntity(
    @PrimaryKey val id: String,
    val title: String,
    val createdAt: Long,
    val updatedAt: Long,
    val sourcePdfUri: String?,
    val coverColor: Int,
    @ColumnInfo(defaultValue = "''") val folder: String = "",
    @ColumnInfo(defaultValue = "0") val favorite: Boolean = false,
    @ColumnInfo(defaultValue = "0") val lastOpenedAt: Long = 0L,
) {
    fun toDomain() = Notebook(id, title, createdAt, updatedAt, sourcePdfUri, coverColor, folder, favorite, lastOpenedAt)
}

@Entity(
    tableName = "pages",
    foreignKeys = [
        ForeignKey(
            entity = NotebookEntity::class,
            parentColumns = ["id"],
            childColumns = ["notebookId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(value = ["notebookId", "index"], unique = true)],
)
data class PageEntity(
    @PrimaryKey val id: String,
    val notebookId: String,
    val index: Int,
    val width: Float,
    val height: Float,
    val template: PageTemplate,
    val pdfPageIndex: Int?,
    val pdfSourceUri: String? = null,
    @ColumnInfo(defaultValue = "0") val extendable: Boolean = false,
)
