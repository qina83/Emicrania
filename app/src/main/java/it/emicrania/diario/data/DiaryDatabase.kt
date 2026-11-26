package it.emicrania.diario.data

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(entities = [Episode::class], version = 2, exportSchema = false)
abstract class DiaryDatabase : RoomDatabase() {
    abstract fun episodes(): EpisodeDao

    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE episodes ADD COLUMN intensity INTEGER")
                db.execSQL("ALTER TABLE episodes ADD COLUMN associatedSymptoms TEXT NOT NULL DEFAULT ''")
            }
        }
    }
}
