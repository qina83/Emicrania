package it.emicrania.diario.data

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(entities = [Episode::class], version = 3, exportSchema = false)
abstract class DiaryDatabase : RoomDatabase() {
    abstract fun episodes(): EpisodeDao

    companion object {
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """CREATE TABLE episodes_local (
                        id TEXT NOT NULL PRIMARY KEY, occurredAt TEXT NOT NULL, aura INTEGER NOT NULL,
                        medicationId TEXT NOT NULL, medicationName TEXT NOT NULL, effect TEXT NOT NULL,
                        intensity INTEGER, associatedSymptoms TEXT NOT NULL DEFAULT ''
                    )"""
                )
                db.execSQL(
                    """INSERT INTO episodes_local
                        SELECT id, occurredAt, aura, medicationId, medicationName, effect,
                            intensity, associatedSymptoms FROM episodes"""
                )
                db.execSQL("DROP TABLE episodes")
                db.execSQL("ALTER TABLE episodes_local RENAME TO episodes")
            }
        }

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE episodes ADD COLUMN intensity INTEGER")
                db.execSQL("ALTER TABLE episodes ADD COLUMN associatedSymptoms TEXT NOT NULL DEFAULT ''")
            }
        }
    }
}
