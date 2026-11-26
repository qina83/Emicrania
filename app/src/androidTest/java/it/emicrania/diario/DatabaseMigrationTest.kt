package it.emicrania.diario

import android.content.Context
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import it.emicrania.diario.data.DiaryDatabase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.UUID

class DatabaseMigrationTest {
    @Test
    fun migrationPreservesLegacyEpisodesWithoutInventingIntensity() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "migration-test-${UUID.randomUUID()}.db"
        try {
            context.openOrCreateDatabase(name, Context.MODE_PRIVATE, null).use { db ->
                db.execSQL(
                    """CREATE TABLE episodes (
                        id TEXT NOT NULL PRIMARY KEY, occurredAt TEXT NOT NULL, aura INTEGER NOT NULL,
                        medicationId TEXT NOT NULL, medicationName TEXT NOT NULL, effect TEXT NOT NULL,
                        revision INTEGER NOT NULL, syncedRevision INTEGER NOT NULL
                    )"""
                )
                db.execSQL(
                    """INSERT INTO episodes VALUES (
                        'legacy', '2026-11-25T09:00:00Z', 1, 'none', 'Nessuno', 'not_applicable', 2, 1
                    )"""
                )
                db.version = 1
            }
            val db = Room.databaseBuilder(context, DiaryDatabase::class.java, name)
                .addMigrations(DiaryDatabase.MIGRATION_1_2).build()
            try {
                val old = requireNotNull(db.episodes().byId("legacy"))
                assertNull(old.intensity)
                assertEquals("", old.associatedSymptoms)
                assertEquals(2, old.revision)
                assertEquals(1, old.syncedRevision)
                db.episodes().save(old.copy(intensity = 3, associatedSymptoms = "Nausea\nVertigini"))
                assertEquals(3, db.episodes().byId("legacy")?.intensity)
                assertEquals("Nausea\nVertigini", db.episodes().byId("legacy")?.associatedSymptoms)
            } finally {
                db.close()
            }
        } finally {
            context.deleteDatabase(name)
        }
    }
}
