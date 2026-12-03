package com.localnote.app.data

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.localnote.app.domain.InkTool
import com.localnote.app.domain.PageRect

@Entity(
    tableName = "strokes",
    foreignKeys = [
        ForeignKey(PageEntity::class, ["id"], ["pageId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(AudioClipEntity::class, ["id"], ["audioClipId"], onDelete = ForeignKey.SET_NULL),
    ],
    indices = [Index("pageId"), Index("audioClipId"), Index(value = ["pointsBlobRef"], unique = true)],
)
data class StrokeEntity(
    @PrimaryKey val id: String,
    val pageId: String,
    val tool: InkTool,
    val color: Int,
    val width: Float,
    val opacity: Float,
    val pointsBlobRef: String,
    @Embedded(prefix = "bounds_") val bounds: PageRect,
    val createdAt: Long,
    val audioClipId: String?,
    val audioOffsetMs: Long?,
)
