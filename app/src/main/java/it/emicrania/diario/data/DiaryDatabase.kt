package it.emicrania.diario.data

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(entities = [Episode::class], version = 4, exportSchema = false)
abstract class DiaryDatabase : RoomDatabase() {
    abstract fun episodes(): EpisodeDao
}
