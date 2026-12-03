package com.localnote.app.domain

data class Stroke(
    val id: String,
    val pageId: String,
    val tool: InkTool,
    val style: StrokeStyle,
    val bounds: PageRect,
    val createdAt: Long,
    val audioClipId: String? = null,
    val audioOffsetMs: Long? = null,
)

/** Stroke metadata and its interleaved samples in page coordinates. */
class SampledStroke(val stroke: Stroke, val samples: FloatArray)

sealed interface StrokeEdit {
    val id: String
    val pageId: String

    data class Save(val value: SampledStroke) : StrokeEdit {
        override val id get() = value.stroke.id
        override val pageId get() = value.stroke.pageId
    }

    data class Remove(override val id: String, override val pageId: String) : StrokeEdit
}
