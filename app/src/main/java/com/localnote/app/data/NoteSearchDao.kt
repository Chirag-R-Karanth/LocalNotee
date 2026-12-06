package com.localnote.app.data

import androidx.room.Dao
import androidx.room.Query
import com.localnote.app.study.NoteMatch
import kotlinx.coroutines.flow.Flow

@Dao
interface NoteSearchDao {
    @Query("""
        SELECT id AS notebookId, NULL AS pageId, 0 AS pageIndex, 'Notebook' AS kind, title AS excerpt
        FROM notebooks WHERE instr(lower(title), lower(:query)) > 0
        UNION ALL
        SELECT p.notebookId, p.id, p.`index`, 'Text', t.text
        FROM text_boxes t JOIN pages p ON p.id = t.pageId WHERE instr(lower(t.text), lower(:query)) > 0
        UNION ALL
        SELECT p.notebookId, p.id, p.`index`, 'Comment', s.text
        FROM stickies s JOIN pages p ON p.id = s.pageId WHERE instr(lower(s.text), lower(:query)) > 0
        UNION ALL
        SELECT p.notebookId, p.id, p.`index`, 'Bookmark', b.title
        FROM bookmarks b JOIN pages p ON p.id = b.pageId WHERE instr(lower(b.title), lower(:query)) > 0
        ORDER BY kind DESC, pageIndex LIMIT 150
    """)
    fun search(query: String): Flow<List<NoteMatch>>

    @Query("""
        SELECT p.notebookId AS notebookId, p.id AS pageId, p.`index` AS pageIndex, 'Text' AS kind, t.text AS excerpt
        FROM text_boxes t JOIN pages p ON p.id = t.pageId WHERE p.notebookId = :id
        UNION ALL
        SELECT p.notebookId, p.id, p.`index`, 'Comment', s.text
        FROM stickies s JOIN pages p ON p.id = s.pageId WHERE p.notebookId = :id
        UNION ALL
        SELECT p.notebookId, p.id, p.`index`, 'Bookmark', b.title
        FROM bookmarks b JOIN pages p ON p.id = b.pageId WHERE p.notebookId = :id
        ORDER BY pageIndex, kind
    """)
    suspend fun notes(id: String): List<NoteMatch>
}
