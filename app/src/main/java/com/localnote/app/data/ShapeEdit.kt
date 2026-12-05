package com.localnote.app.data

internal sealed interface ShapeEdit {
    val shape: ShapeObjectEntity

    data class Save(override val shape: ShapeObjectEntity) : ShapeEdit
    data class Remove(override val shape: ShapeObjectEntity) : ShapeEdit
}
