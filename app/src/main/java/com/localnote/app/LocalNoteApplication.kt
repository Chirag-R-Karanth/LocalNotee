package com.localnote.app

import android.app.Application
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import com.localnote.app.data.LocalNoteDatabase
import com.localnote.app.data.LocalNoteRepository
import com.localnote.app.data.StrokeAutosave
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

class LocalNoteApplication : Application() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    val repository by lazy {
        val db = Room.databaseBuilder(this, LocalNoteDatabase::class.java, "localnote.db")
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
