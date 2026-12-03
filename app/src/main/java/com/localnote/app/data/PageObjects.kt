package com.localnote.app.data

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.localnote.app.domain.PageRect
import com.localnote.app.domain.ShapeType
import com.localnote.app.domain.StrokeStyle
import com.localnote.app.domain.TextStyle

@Entity(
    tableName = "shapes",
    foreignKeys = [ForeignKey(PageEntity::class, ["id"], ["pageId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("pageId")],
)
data class ShapeObjectEntity(
    @PrimaryKey val id: String,
    val pageId: String,
    val type: ShapeType,
    val geometry: ByteArray,
    @Embedded(prefix = "stroke_") val strokeStyle: StrokeStyle,
    val fillColor: Int?,
)

@Entity(
    tableName = "stickies",
    foreignKeys = [ForeignKey(PageEntity::class, ["id"], ["pageId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("pageId")],
)
data class StickyNoteEntity(
    @PrimaryKey val id: String,
    val pageId: String,
    val x: Float,
    val y: Float,
    val text: String,
    val color: Int,
    val collapsed: Boolean,
)

@Entity(
    tableName = "text_boxes",
    foreignKeys = [ForeignKey(PageEntity::class, ["id"], ["pageId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("pageId")],
)
data class TextBoxEntity(
    @PrimaryKey val id: String,
    val pageId: String,
    @Embedded val rect: PageRect,
    val text: String,
    @Embedded(prefix = "style_") val style: TextStyle,
)

@Entity(
    tableName = "images",
    foreignKeys = [ForeignKey(PageEntity::class, ["id"], ["pageId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("pageId")],
)
data class ImageObjectEntity(
    @PrimaryKey val id: String,
    val pageId: String,
    @Embedded val rect: PageRect,
    val uri: String,
    val rotation: Float,
)
