package com.example.sprach_tagebuch

import android.app.Application
import android.app.KeyguardManager
import androidx.room.Room
import com.example.sprach_tagebuch.data.Backup
import com.example.sprach_tagebuch.data.DiaryDatabase
import com.example.sprach_tagebuch.data.DiaryRepository
import com.example.sprach_tagebuch.data.Settings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

class DiaryApp : Application() {
    /** Für Speichervorgänge, die auch nach dem Schließen eines Bildschirms fertig werden müssen. */
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    /** Ob das Handy selbst eine PIN, ein Muster oder ein Passwort hat. */
    val isPhoneSecured get() = getSystemService(KeyguardManager::class.java).isDeviceSecure

    val settings by lazy { Settings(this) }

    private val database by lazy {
        Room.databaseBuilder(this, DiaryDatabase::class.java, "diary.db")
            .addMigrations(DiaryDatabase.ADD_MOOD, DiaryDatabase.ADD_TAGS, DiaryDatabase.ADD_PLACE)
            .build()
    }

    val repository by lazy { DiaryRepository(this, database.dao()) }

    val backup by lazy { Backup(database, repository.folder, cacheDir) }
}
