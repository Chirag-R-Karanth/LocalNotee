package com.localnote.app.data

import android.content.ContentResolver
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.util.Base64
import androidx.room.withTransaction
import com.localnote.app.backup.BackupArchive
import com.localnote.app.domain.InkTool
import com.localnote.app.domain.PageTemplate
import com.localnote.app.domain.ShapeType
import com.localnote.app.study.StudyJson
import java.io.File
import java.io.InputStream
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject

internal class NotebookBackup(
    private val db: LocalNoteDatabase,
    private val storage: File,
    private val strokes: StrokeFiles,
    private val write: suspend (suspend () -> Unit) -> Unit,
) {
    private val tables = listOf("notebooks", "pages", "audio_clips", "strokes", "shapes", "stickies", "text_boxes", "images", "bookmarks", "study")
    private val pageTables = setOf("strokes", "shapes", "stickies", "text_boxes", "images")

    suspend fun export(id: String, resolver: ContentResolver, destination: Uri) = write {
        val assets = linkedMapOf<String, () -> InputStream>()
        fun reference(key: String, open: () -> InputStream): Int {
            if (!assets.containsKey(key)) assets[key] = open
            return assets.keys.indexOf(key)
        }
        fun uriAsset(row: JSONObject, column: String) {
            val raw = row.optString(column).takeIf { !row.isNull(column) && it.isNotEmpty() } ?: return
            row.put(column, reference("uri:$raw") {
                requireNotNull(resolver.openInputStream(Uri.parse(raw))) { "Couldn't open a notebook attachment." }
            })
        }
        val manifest = JSONObject().put("version", 1)
        val contents = JSONObject()
        db.withTransaction {
            for (table in tables) {
                val where = when (table) {
                    "notebooks" -> "id = ?"
                    in pageTables -> "pageId IN (SELECT id FROM pages WHERE notebookId = ?)"
                    else -> "notebookId = ?"
                }
                val rows = db.openHelper.writableDatabase.query("SELECT * FROM $table WHERE $where", arrayOf(id)).use {
                    JSONArray(it.toRows())
                }
                for (index in 0 until rows.length()) {
                    val row = rows.getJSONObject(index)
                    when (table) {
                        "notebooks" -> uriAsset(row, "sourcePdfUri")
                        "pages" -> uriAsset(row, "pdfSourceUri")
                        "images" -> uriAsset(row, "uri")
                        "strokes" -> {
                            val blob = row.getString("pointsBlobRef")
                            row.put("pointsBlobRef", reference("stroke:$blob") {
                                StrokeCodec.encode(strokes.read(blob)).inputStream()
                            })
                        }
                        "study" -> {
                            val study = JSONObject(row.getString("content"))
                            val cards = study.optJSONArray("flashcards")
                            for (cardIndex in 0 until (cards?.length() ?: 0)) {
                                val card = requireNotNull(cards).getJSONObject(cardIndex)
                                if (!card.isNull("image")) {
                                    val file = File(storage, "card-images/${card.getString("image")}")
                                    card.put("image", reference("card:${file.name}") { file.inputStream() })
                                }
                            }
                            row.put("content", study.toString())
                        }
                        "audio_clips" -> {
                            val file = File(row.getString("filePath"))
                            row.put("filePath", reference("audio:${file.absolutePath}") { file.inputStream() })
                        }
                    }
                }
                contents.put(table, rows)
            }
        }
        require(contents.getJSONArray("notebooks").length() == 1) { "Notebook no longer exists." }
        manifest.put("tables", contents)
        val output = requireNotNull(resolver.openOutputStream(destination, "wt")) { "Couldn't create the backup." }
        output.use { BackupArchive.write(it, manifest, assets.values.toList()) }
    }

    suspend fun restore(resolver: ContentResolver, source: Uri): String {
        var restored = ""
        write {
            val notebookId = UUID.randomUUID().toString()
            val stage = File(storage, "restore-$notebookId")
            val audioDirectory = File(storage, "audio")
            val assets = File(storage, "backup-assets/$notebookId")
            val writtenBlobs = mutableListOf<String>()
            val writtenAudio = mutableListOf<File>()
            val writtenCardImages = mutableListOf<File>()
            var committed = false
            try {
                val manifest = requireNotNull(resolver.openInputStream(source)).use { BackupArchive.extract(it, stage) }
                require(manifest.opt("version") == 1) { "This backup version is unsupported." }
                val rows = manifest.getJSONObject("tables")
                require(rows.keys().asSequence().toSet() == tables.toSet()) { "Backup tables are incomplete." }
                val notebook = rows.getJSONArray("notebooks")
                require(notebook.length() == 1) { "Backup must contain one notebook." }
                val oldNotebook = notebook.getJSONObject(0).getString("id")
                val pageIds = mutableMapOf<String, String>()
                val audioIds = mutableMapOf<String, String>()
                fun asset(index: Int): File {
                    require(index in 0..14_999) { "Invalid asset ID." }
                    return File(stage, index.toString()).also { require(it.isFile) { "Backup is missing an attachment." } }
                }
                fun remapUri(values: ContentValues, column: String) {
                    if (values.get(column) == null) return
                    val input = asset(requireNotNull(values.getAsInteger(column)))
                    check(assets.isDirectory || assets.mkdirs())
                    val destination = File(assets, input.name)
                    if (!destination.exists()) input.copyTo(destination)
                    values.put(column, Uri.fromFile(destination).toString())
                }
                db.withTransaction {
                    val sql = db.openHelper.writableDatabase
                    for (table in tables) {
                        val list = rows.getJSONArray(table)
                        require(list.length() <= 50_000 && (table != "pages" || list.length() > 0)) {
                            "Invalid row count for $table."
                        }
                        val columns = sql.query("PRAGMA table_info($table)").use { cursor ->
                            buildSet { while (cursor.moveToNext()) add(cursor.getString(1)) }
                        }
                        for (index in 0 until list.length()) {
                            val row = list.getJSONObject(index)
                            val values = row.toValues(columns)
                            if (row.has("notebookId")) {
                                require(row.getString("notebookId") == oldNotebook) { "Backup includes an unrelated notebook." }
                                values.put("notebookId", notebookId)
                            }
                            if (row.has("pageId")) values.put("pageId", requireNotNull(pageIds[row.getString("pageId")]))
                            val id = UUID.randomUUID().toString()
                            if (row.has("id")) values.put("id", id)
                            when (table) {
                                "notebooks" -> {
                                    val title = row.getString("title").trim()
                                    require(title.isNotEmpty() && title.length <= 120)
                                    values.put("id", notebookId)
                                    values.put("title", "${title.take(109)} (restored)")
                                    values.put("updatedAt", System.currentTimeMillis())
                                    remapUri(values, "sourcePdfUri")
                                }
                                "pages" -> {
                                    require(pageIds.put(row.getString("id"), id) == null)
                                    PageTemplate.valueOf(row.getString("template"))
                                    require(row.getDouble("width") in 1.0..100_000.0 && row.getDouble("height") in 1.0..100_000.0)
                                    remapUri(values, "pdfSourceUri")
                                }
                                "audio_clips" -> {
                                    require(audioIds.put(row.getString("id"), id) == null)
                                    check(audioDirectory.isDirectory || audioDirectory.mkdirs())
                                    val file = File(audioDirectory, "$id.m4a")
                                    writtenAudio += file
                                    asset(row.getInt("filePath")).copyTo(file)
                                    values.put("filePath", file.absolutePath)
                                }
                                "strokes" -> {
                                    InkTool.valueOf(row.getString("tool"))
                                    val input = asset(row.getInt("pointsBlobRef"))
                                    require(input.length() in 16L..StrokeCodec.MAX_BYTES.toLong())
                                    val reference = strokes.write(StrokeCodec.decode(input.readBytes()))
                                    writtenBlobs += reference
                                    values.put("pointsBlobRef", reference)
                                    if (!row.isNull("audioClipId")) {
                                        values.put("audioClipId", requireNotNull(audioIds[row.getString("audioClipId")]))
                                    }
                                }
                                "images" -> remapUri(values, "uri")
                                "shapes" -> {
                                    ShapeType.valueOf(row.getString("type"))
                                    val geometry = Base64.decode(row.getString("geometry"), Base64.DEFAULT)
                                    require(geometry.size in 18..514 && (geometry.size - 2) % 8 == 0)
                                    values.put("geometry", geometry)
                                }
                                "study" -> {
                                    val content = JSONObject(row.getString("content"))
                                    val cards = content.optJSONArray("flashcards")
                                    val directory = File(storage, "card-images")
                                    for (cardIndex in 0 until (cards?.length() ?: 0)) {
                                        val card = requireNotNull(cards).getJSONObject(cardIndex)
                                        if (!card.isNull("image")) {
                                            val input = asset(card.getInt("image"))
                                            require(input.length() in 1L..4_194_304L)
                                            check(directory.isDirectory || directory.mkdirs())
                                            val file = File(directory, "${UUID.randomUUID()}.png")
                                            writtenCardImages += file
                                            input.copyTo(file)
                                            card.put("image", file.name)
                                        }
                                    }
                                    val serialized = content.toString()
                                    StudyJson.decode(serialized)
                                    values.put("content", serialized)
                                }
                            }
                            val fields = values.keySet().toList()
                            val identifiers = fields.joinToString { "`$it`" }
                            val placeholders = fields.joinToString { "?" }
                            sql.execSQL("INSERT INTO `$table` ($identifiers) VALUES ($placeholders)",
                                fields.map(values::get).toTypedArray())
                        }
                    }
                }
                committed = true
                restored = notebookId
            } finally {
                stage.deleteRecursively()
                if (!committed) {
                    strokes.remove(writtenBlobs)
                    writtenAudio.forEach { it.delete() }
                    writtenCardImages.forEach { it.delete() }
                    assets.deleteRecursively()
                }
            }
        }
        db.invalidationTracker.refreshAsync()
        return restored
    }

    private fun Cursor.toRows(): List<JSONObject> = buildList {
        while (moveToNext()) {
            val row = JSONObject()
            for (index in 0 until columnCount) {
                val value = when (getType(index)) {
                    Cursor.FIELD_TYPE_INTEGER -> getLong(index)
                    Cursor.FIELD_TYPE_FLOAT -> getDouble(index)
                    Cursor.FIELD_TYPE_STRING -> getString(index)
                    Cursor.FIELD_TYPE_BLOB -> Base64.encodeToString(getBlob(index), Base64.NO_WRAP)
                    Cursor.FIELD_TYPE_NULL -> JSONObject.NULL
                    else -> error("Unsupported backup field.")
                }
                row.put(getColumnName(index), value)
            }
            add(row)
        }
    }

    private fun JSONObject.toValues(allowed: Set<String>): ContentValues = ContentValues().also { values ->
        for (key in keys()) {
            require(key in allowed) { "Unknown backup field $key." }
            when (val value = get(key)) {
                JSONObject.NULL -> values.putNull(key)
                is String -> values.put(key, value)
                is Int -> values.put(key, value)
                is Long -> values.put(key, value)
                is Double -> {
                    require(value.isFinite())
                    values.put(key, value)
                }
                else -> error("Invalid backup field $key.")
            }
        }
    }
}
