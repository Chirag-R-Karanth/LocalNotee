package com.localnote.app.data

import com.localnote.app.domain.PageRect

internal sealed interface PageItem {
    val id: String
    val pageId: String
    val rect: PageRect

    data class Sticky(val row: StickyNoteEntity) : PageItem {
        override val id get() = row.id
        override val pageId get() = row.pageId
        override val rect get() = PageRect(row.x, row.y, row.x + if (row.collapsed) 30f else 172f, row.y + if (row.collapsed) 30f else 112f)
    }

    data class Text(val row: TextBoxEntity) : PageItem {
        override val id get() = row.id
        override val pageId get() = row.pageId
        override val rect get() = row.rect
    }

    data class Image(val row: ImageObjectEntity) : PageItem {
        override val id get() = row.id
        override val pageId get() = row.pageId
        override val rect get() = row.rect
    }
}

internal data class ItemEdit(val item: PageItem, val remove: Boolean = false)
