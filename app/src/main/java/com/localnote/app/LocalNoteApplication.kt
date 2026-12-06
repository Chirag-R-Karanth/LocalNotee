package com.localnote.app

import android.app.Application
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import com.localnote.app.pdf.PdfPages
import com.localnote.app.ink.ObjectImages
import androidx.sqlite.db.SupportSQLiteDatabase
import com.localnote.app.data.LocalNoteDatabase
import com.localnote.app.data.LocalNoteRepository
import com.localnote.app.data.StrokeAutosave
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

class LocalNoteApplication : Application() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    internal val settings by lazy { com.localnote.app.ui.LocalSettings(this) }

    internal val audioScope get() = scope

    internal val pdfPages by lazy { PdfPages(contentResolver) }

    internal val objectImages by lazy { ObjectImages(contentResolver) }

    val repository by lazy {
        val db = Room.databaseBuilder(this, LocalNoteDatabase::class.java, "localnote.db")
            .addMigrations(object : Migration(1, 2) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL("ALTER TABLE pages ADD COLUMN pdfSourceUri TEXT")
                    db.execSQL("ALTER TABLE pages ADD COLUMN extendable INTEGER NOT NULL DEFAULT 0")
                }
            })
            .addMigrations(object : Migration(2, 3) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL("ALTER TABLE text_boxes ADD COLUMN style_rotation REAL NOT NULL DEFAULT 0")
                }
            })
            .addMigrations(object : Migration(3, 4) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL("CREATE TABLE IF NOT EXISTS study (notebookId TEXT NOT NULL PRIMARY KEY, content TEXT NOT NULL, FOREIGN KEY(notebookId) REFERENCES notebooks(id) ON UPDATE NO ACTION ON DELETE CASCADE)")
                }
            })
            .addMigrations(object : Migration(4, 5) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL("ALTER TABLE notebooks ADD COLUMN folder TEXT NOT NULL DEFAULT ''")
                    db.execSQL("ALTER TABLE notebooks ADD COLUMN favorite INTEGER NOT NULL DEFAULT 0")
                    db.execSQL("ALTER TABLE notebooks ADD COLUMN lastOpenedAt INTEGER NOT NULL DEFAULT 0")
                }
            })
            .setJournalMode(RoomDatabase.JournalMode.TRUNCATE)
            .addCallback(object : RoomDatabase.Callback() {
                override fun onOpen(db: SupportSQLiteDatabase) {
                    db.execSQL("PRAGMA synchronous = FULL")
                }
            })
            .build()
        LocalNoteRepository(db, filesDir)
    }

    val strokeAutosave by lazy { StrokeAutosave(repository, scope) }
}
